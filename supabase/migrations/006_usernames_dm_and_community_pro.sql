-- ============================================================================
-- Semestra Migration 006: Unique @Usernames, Private DM Requests & Pro Community
-- ============================================================================

-- 1. Unique lowercase @username on public.profiles
alter table public.profiles
    add column if not exists username text;

create unique index if not exists idx_profiles_username_unique
    on public.profiles (lower(username))
    where username is not null and username <> '';

-- Helper to look up users by @username safely (returns only id, username, full_name, college)
create or replace function public.search_users_by_username(p_query text)
returns table (
    id uuid,
    username text,
    full_name text,
    college text
)
language sql
stable
security definer
set search_path = public
as $$
    select p.id, p.username, coalesce(p.full_name, ''), coalesce(p.college, '')
    from public.profiles p
    where auth.role() = 'authenticated'
      and p.username is not null
      and p.username <> ''
      and p.id <> auth.uid()
      and lower(p.username) like '%' || lower(trim(regexp_replace(coalesce(p_query, ''), '^@', ''))) || '%'
    order by lower(p.username) asc
    limit 20;
$$;

-- Helper to list community members with their @username
create or replace function public.get_community_members(p_community_id uuid)
returns table (
    user_id uuid,
    username text,
    full_name text,
    role text,
    joined_at timestamptz
)
language sql
stable
security definer
set search_path = public
as $$
    select m.user_id,
           coalesce(p.username, ''),
           coalesce(p.full_name, ''),
           m.role,
           m.joined_at
    from public.community_members m
    left join public.profiles p on p.id = m.user_id
    where auth.role() = 'authenticated'
      and m.community_id = p_community_id
      and (
          public.is_community_member(p_community_id, auth.uid())
          or exists (select 1 from public.communities c where c.id = p_community_id and c.is_public = true)
      )
    order by
        case m.role when 'owner' then 0 when 'admin' then 1 else 2 end,
        m.joined_at asc;
$$;

-- 2. Enhance community_messages with reactions (jsonb) and message_type (text | poll)
alter table public.community_messages
    add column if not exists reactions jsonb not null default '{}'::jsonb,
    add column if not exists message_type text not null default 'text';

-- 3. Private 1-on-1 DM Requests & Threads
create table if not exists public.dm_requests (
    id uuid primary key default gen_random_uuid(),
    requester_id uuid not null references auth.users(id) on delete cascade,
    recipient_id uuid not null references auth.users(id) on delete cascade,
    requester_username text not null default '',
    recipient_username text not null default '',
    status text not null default 'pending' check (status in ('pending', 'accepted', 'declined')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint dm_no_self check (requester_id <> recipient_id),
    unique (requester_id, recipient_id)
);

create index if not exists idx_dm_requests_users
    on public.dm_requests (requester_id, recipient_id, status);

create table if not exists public.dm_messages (
    id uuid primary key default gen_random_uuid(),
    thread_id uuid not null references public.dm_requests(id) on delete cascade,
    sender_id uuid not null references auth.users(id) on delete cascade,
    sender_username text not null default '',
    body text not null check (char_length(body) between 1 and 2000),
    created_at timestamptz not null default now()
);

create index if not exists idx_dm_messages_thread_created
    on public.dm_messages (thread_id, created_at asc);

alter table public.dm_requests enable row level security;
alter table public.dm_messages enable row level security;

drop policy if exists "dm_requests_select" on public.dm_requests;
create policy "dm_requests_select" on public.dm_requests for select
using (auth.role() = 'authenticated' and (requester_id = auth.uid() or recipient_id = auth.uid()));

drop policy if exists "dm_requests_insert" on public.dm_requests;
create policy "dm_requests_insert" on public.dm_requests for insert
with check (auth.role() = 'authenticated' and requester_id = auth.uid() and status = 'pending');

drop policy if exists "dm_requests_update" on public.dm_requests;
create policy "dm_requests_update" on public.dm_requests for update
using (auth.role() = 'authenticated' and (recipient_id = auth.uid() or requester_id = auth.uid()));

drop policy if exists "dm_requests_delete" on public.dm_requests;
create policy "dm_requests_delete" on public.dm_requests for delete
using (auth.role() = 'authenticated' and (requester_id = auth.uid() or recipient_id = auth.uid()));

drop policy if exists "dm_messages_select" on public.dm_messages;
create policy "dm_messages_select" on public.dm_messages for select
using (
    auth.role() = 'authenticated'
    and exists (
        select 1 from public.dm_requests r
        where r.id = thread_id
          and r.status = 'accepted'
          and (r.requester_id = auth.uid() or r.recipient_id = auth.uid())
    )
);

drop policy if exists "dm_messages_insert" on public.dm_messages;
create policy "dm_messages_insert" on public.dm_messages for insert
with check (
    auth.role() = 'authenticated'
    and sender_id = auth.uid()
    and exists (
        select 1 from public.dm_requests r
        where r.id = thread_id
          and r.status = 'accepted'
          and (r.requester_id = auth.uid() or r.recipient_id = auth.uid())
    )
);

drop policy if exists "dm_messages_delete" on public.dm_messages;
create policy "dm_messages_delete" on public.dm_messages for delete
using (auth.role() = 'authenticated' and sender_id = auth.uid());
