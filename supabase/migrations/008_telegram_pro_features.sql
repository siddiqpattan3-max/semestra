-- ============================================================================
-- Semestra Migration 008: Telegram-Grade Pro Community, Channels, Polls,
-- Attachments, Read Receipts, Unread Counts, Saved Messages & Blocks
-- ============================================================================

-- 1. Profiles: bio + last_seen_at for user profile cards & online/last-seen
alter table public.profiles
    add column if not exists bio text not null default '',
    add column if not exists last_seen_at timestamptz not null default now();

-- 2. Communities: Broadcast-only Announcement Channels & Slow Mode
alter table public.communities
    add column if not exists is_broadcast boolean not null default false,
    add column if not exists slow_mode_seconds integer not null default 0;

-- 3. Community Members: unread tracking & mute
alter table public.community_members
    add column if not exists last_read_at timestamptz not null default now(),
    add column if not exists is_muted boolean not null default false;

-- 4. Community Messages: PDF attachments, polls, forwarded_from
alter table public.community_messages
    add column if not exists attachment_doc_id uuid references public.documents(id) on delete set null,
    add column if not exists attachment_title text not null default '',
    add column if not exists poll_json jsonb,
    add column if not exists forwarded_from text not null default '';

-- Enforce broadcast-only channels on INSERT
drop policy if exists "community_messages_insert" on public.community_messages;
create policy "community_messages_insert" on public.community_messages for insert
with check (
    auth.role() = 'authenticated'
    and sender_id = auth.uid()
    and public.is_community_member(community_id, auth.uid())
    and (
        not exists (select 1 from public.communities c where c.id = community_id and c.is_broadcast = true)
        or public.is_community_admin(community_id, auth.uid())
    )
);

-- Allow any member to vote on polls in their joined community
drop policy if exists "community_messages_update" on public.community_messages;
create policy "community_messages_update" on public.community_messages for update
using (
    auth.role() = 'authenticated'
    and (
        sender_id = auth.uid()
        or public.is_community_admin(community_id, auth.uid())
        or (public.is_community_member(community_id, auth.uid()) and (poll_json is not null or reactions is not null))
    )
);

-- 5. DM Messages: Read receipts (read_at), attachments, forwarded_from
alter table public.dm_messages
    add column if not exists read_at timestamptz,
    add column if not exists attachment_doc_id uuid references public.documents(id) on delete set null,
    add column if not exists attachment_title text not null default '',
    add column if not exists forwarded_from text not null default '';

drop policy if exists "dm_messages_update_read" on public.dm_messages;
create policy "dm_messages_update_read" on public.dm_messages for update
using (
    auth.role() = 'authenticated'
    and sender_id <> auth.uid()
    and exists (
        select 1 from public.dm_requests r
        where r.id = thread_id
          and r.status = 'accepted'
          and (r.requester_id = auth.uid() or r.recipient_id = auth.uid())
    )
);

-- 6. User Blocks (block unwanted DM senders)
create table if not exists public.user_blocks (
    blocker_id uuid not null references auth.users(id) on delete cascade,
    blocked_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (blocker_id, blocked_id)
);

alter table public.user_blocks enable row level security;

drop policy if exists "user_blocks_own" on public.user_blocks;
create policy "user_blocks_own" on public.user_blocks for all
using (auth.role() = 'authenticated' and blocker_id = auth.uid())
with check (auth.role() = 'authenticated' and blocker_id = auth.uid());

-- Prevent blocked users from sending DM requests
drop policy if exists "dm_requests_insert" on public.dm_requests;
create policy "dm_requests_insert" on public.dm_requests for insert
with check (
    auth.role() = 'authenticated'
    and requester_id = auth.uid()
    and status = 'pending'
    and not exists (
        select 1 from public.user_blocks b
        where b.blocker_id = recipient_id and b.blocked_id = auth.uid()
    )
);

-- 7. Personal Saved Messages (Telegram Saved Messages bookmark chat)
create table if not exists public.saved_messages (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    body text not null default '',
    attachment_doc_id uuid references public.documents(id) on delete set null,
    attachment_title text not null default '',
    source_label text not null default '',
    created_at timestamptz not null default now()
);

create index if not exists idx_saved_messages_user
    on public.saved_messages (user_id, created_at desc);

alter table public.saved_messages enable row level security;

drop policy if exists "saved_messages_own" on public.saved_messages;
create policy "saved_messages_own" on public.saved_messages for all
using (auth.role() = 'authenticated' and user_id = auth.uid())
with check (auth.role() = 'authenticated' and user_id = auth.uid());

-- 8. User Profile Card RPC (returns safe public profile + study streak)
create or replace function public.get_user_profile_card(p_user_id uuid)
returns table (
    id uuid,
    username text,
    full_name text,
    college text,
    stream text,
    semester integer,
    bio text,
    last_seen_at timestamptz,
    streak_days integer
)
language sql
stable
security definer
set search_path = public
as $$
    select p.id,
           coalesce(p.username, ''),
           coalesce(p.full_name, ''),
           coalesce(p.college, ''),
           coalesce(p.stream, ''),
           coalesce(p.semester, 3),
           coalesce(p.bio, ''),
           p.last_seen_at,
           coalesce(lb.streak_days, 0)
    from public.profiles p
    left join public.study_leaderboard lb on lb.user_id = p.id
    where auth.role() = 'authenticated' and p.id = p_user_id
    limit 1;
$$;

-- 9. Enable Supabase Realtime publication for live WebSocket chat
do $$
begin
    alter publication supabase_realtime add table public.community_messages;
exception when duplicate_object then null;
end $$;
do $$
begin
    alter publication supabase_realtime add table public.dm_messages;
exception when duplicate_object then null;
end $$;
do $$
begin
    alter publication supabase_realtime add table public.dm_requests;
exception when duplicate_object then null;
end $$;
