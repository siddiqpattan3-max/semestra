-- ============================================================================
-- Semestra Migration 005: Community & Group Chat (WhatsApp / Telegram Style)
-- ============================================================================

create table if not exists public.communities (
    id uuid primary key default gen_random_uuid(),
    name text not null,
    description text not null default '',
    kind text not null default 'community' check (kind in ('community', 'group')),
    parent_id uuid references public.communities(id) on delete cascade,
    invite_code text not null unique,
    is_public boolean not null default true,
    college text not null default '',
    created_by uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now()
);

create index if not exists idx_communities_public_created
    on public.communities (is_public, created_at desc);

create index if not exists idx_communities_parent
    on public.communities (parent_id, created_at asc);

create table if not exists public.community_members (
    community_id uuid not null references public.communities(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    role text not null default 'member' check (role in ('owner', 'admin', 'member')),
    joined_at timestamptz not null default now(),
    primary key (community_id, user_id)
);

create index if not exists idx_community_members_user
    on public.community_members (user_id);

create table if not exists public.community_messages (
    id uuid primary key default gen_random_uuid(),
    community_id uuid not null references public.communities(id) on delete cascade,
    sender_id uuid not null references auth.users(id) on delete cascade,
    sender_name text not null default 'Student',
    body text not null check (char_length(body) between 1 and 2000),
    reply_to_id uuid references public.community_messages(id) on delete set null,
    reply_preview text not null default '',
    is_pinned boolean not null default false,
    created_at timestamptz not null default now()
);

create index if not exists idx_community_messages_room_created
    on public.community_messages (community_id, created_at asc);

-- Helper function (security definer avoids RLS recursion on community_members)
create or replace function public.is_community_member(cid uuid, uid uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.community_members
        where community_id = cid and user_id = uid
    );
$$;

create or replace function public.is_community_admin(cid uuid, uid uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.community_members
        where community_id = cid and user_id = uid and role in ('owner', 'admin')
    );
$$;

-- RPC to join any community or group by invite code (supports private invite-only groups!)
create or replace function public.join_community_by_code(p_code text)
returns public.communities
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_norm text := upper(trim(coalesce(p_code, '')));
    v_row public.communities;
begin
    if v_uid is null then
        raise exception 'Authentication required';
    end if;
    select * into v_row
    from public.communities
    where upper(invite_code) = v_norm
    limit 1;

    if not found then
        raise exception 'Invalid invite code or link';
    end if;

    insert into public.community_members (community_id, user_id, role)
    values (v_row.id, v_uid, 'member')
    on conflict (community_id, user_id) do nothing;

    return v_row;
end;
$$;

alter table public.communities enable row level security;
alter table public.community_members enable row level security;
alter table public.community_messages enable row level security;

-- communities RLS
drop policy if exists "communities_select" on public.communities;
create policy "communities_select" on public.communities for select
using (
    auth.role() = 'authenticated'
    and (is_public = true or created_by = auth.uid() or public.is_community_member(id, auth.uid()))
);

drop policy if exists "communities_insert" on public.communities;
create policy "communities_insert" on public.communities for insert
with check (auth.role() = 'authenticated' and created_by = auth.uid());

drop policy if exists "communities_update" on public.communities;
create policy "communities_update" on public.communities for update
using (auth.role() = 'authenticated' and (created_by = auth.uid() or public.is_community_admin(id, auth.uid())));

drop policy if exists "communities_delete" on public.communities;
create policy "communities_delete" on public.communities for delete
using (auth.role() = 'authenticated' and created_by = auth.uid());

-- community_members RLS
drop policy if exists "community_members_select" on public.community_members;
create policy "community_members_select" on public.community_members for select
using (
    auth.role() = 'authenticated'
    and (
        user_id = auth.uid()
        or public.is_community_member(community_id, auth.uid())
        or exists (select 1 from public.communities c where c.id = community_id and c.is_public = true)
    )
);

drop policy if exists "community_members_insert" on public.community_members;
create policy "community_members_insert" on public.community_members for insert
with check (
    auth.role() = 'authenticated'
    and user_id = auth.uid()
    and (
        exists (select 1 from public.communities c where c.id = community_id and (c.is_public = true or c.created_by = auth.uid()))
    )
);

drop policy if exists "community_members_delete" on public.community_members;
create policy "community_members_delete" on public.community_members for delete
using (
    auth.role() = 'authenticated'
    and (user_id = auth.uid() or public.is_community_admin(community_id, auth.uid()))
);

-- community_messages RLS
drop policy if exists "community_messages_select" on public.community_messages;
create policy "community_messages_select" on public.community_messages for select
using (
    auth.role() = 'authenticated'
    and (
        public.is_community_member(community_id, auth.uid())
        or exists (select 1 from public.communities c where c.id = community_id and c.is_public = true)
    )
);

drop policy if exists "community_messages_insert" on public.community_messages;
create policy "community_messages_insert" on public.community_messages for insert
with check (
    auth.role() = 'authenticated'
    and sender_id = auth.uid()
    and public.is_community_member(community_id, auth.uid())
);

drop policy if exists "community_messages_update" on public.community_messages;
create policy "community_messages_update" on public.community_messages for update
using (
    auth.role() = 'authenticated'
    and (sender_id = auth.uid() or public.is_community_admin(community_id, auth.uid()))
);

drop policy if exists "community_messages_delete" on public.community_messages;
create policy "community_messages_delete" on public.community_messages for delete
using (
    auth.role() = 'authenticated'
    and (sender_id = auth.uid() or public.is_community_admin(community_id, auth.uid()))
);

-- Seed starter public VTU Community if an admin/owner user exists
do $$
declare
    v_owner uuid;
    v_comm_id uuid;
begin
    select id into v_owner from auth.users order by created_at asc limit 1;
    if v_owner is not null and not exists (select 1 from public.communities where invite_code = 'VTUHUB25') then
        insert into public.communities (name, description, kind, invite_code, is_public, college, created_by)
        values ('VTU Engineering Hub', 'Official open community for VTU students to share notes, doubts, exam updates & study groups.', 'community', 'VTUHUB25', true, 'VTU', v_owner)
        returning id into v_comm_id;

        insert into public.community_members (community_id, user_id, role)
        values (v_comm_id, v_owner, 'owner') on conflict do nothing;

        insert into public.community_messages (community_id, sender_id, sender_name, body, is_pinned)
        values (v_comm_id, v_owner, 'Semestra Admin', 'Welcome to VTU Engineering Hub! Share this invite code VTUHUB25 or link semestra://join?code=VTUHUB25 with classmates.', true);
    end if;
end $$;
