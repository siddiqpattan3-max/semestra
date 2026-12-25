-- ============================================================================
-- Semestra Migration 003: Tigris + Supabase Documents System & Server-Side Admin Role
-- ============================================================================

-- 1. Add server-controlled role column to public.profiles (student | admin)
alter table public.profiles
    add column if not exists role text not null default 'student'
    check (role in ('student', 'admin'));

-- Prevent clients from escalating their own role via REST API
create or replace function public.prevent_role_self_escalation()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    if new.role is distinct from old.role and current_setting('request.jwt.claim.role', true) = 'authenticated' then
        raise exception 'Only server administrators can change user roles';
    end if;
    return new;
end;
$$;

drop trigger if exists trg_prevent_role_escalation on public.profiles;
create trigger trg_prevent_role_escalation
    before update on public.profiles
    for each row execute function public.prevent_role_self_escalation();

-- Helper function to check admin role safely inside RLS policies
create or replace function public.is_admin(uid uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.profiles
        where id = uid and role = 'admin'
    );
$$;

-- 2. Documents metadata table (backed by private Tigris bucket 'student-materials')
create table if not exists public.documents (
    id uuid primary key default gen_random_uuid(),
    title text not null,
    description text not null default '',
    file_key text not null unique,
    owner_id uuid not null references auth.users(id) on delete cascade,
    subject text not null default '',
    file_size bigint not null default 0 check (file_size >= 0 and file_size <= 52428800),
    visibility text not null default 'private' check (visibility in ('private', 'shared')),
    status text not null default 'private' check (status in ('private', 'published')),
    created_at timestamptz not null default now()
);

create index if not exists idx_documents_shared_subject
    on public.documents (visibility, status, subject, created_at desc);

create index if not exists idx_documents_owner_created
    on public.documents (owner_id, created_at desc);

create index if not exists idx_documents_title_lower
    on public.documents (lower(title));

alter table public.documents enable row level security;

-- Students see published shared materials OR their own private uploads; admins see all
drop policy if exists "documents_select_policy" on public.documents;
create policy "documents_select_policy"
    on public.documents for select
    using (
        auth.role() = 'authenticated'
        and (
            owner_id = auth.uid()
            or (visibility = 'shared' and status = 'published')
            or public.is_admin(auth.uid())
        )
    );

-- Students can only insert private documents for themselves; admins can insert shared/published
drop policy if exists "documents_insert_policy" on public.documents;
create policy "documents_insert_policy"
    on public.documents for insert
    with check (
        auth.role() = 'authenticated'
        and owner_id = auth.uid()
        and (
            (visibility = 'private' and status = 'private')
            or public.is_admin(auth.uid())
        )
    );

-- Students can only update their own private docs (cannot publish); admins can update any
drop policy if exists "documents_update_policy" on public.documents;
create policy "documents_update_policy"
    on public.documents for update
    using (
        auth.role() = 'authenticated'
        and (
            (owner_id = auth.uid() and visibility = 'private' and status = 'private')
            or public.is_admin(auth.uid())
        )
    )
    with check (
        auth.role() = 'authenticated'
        and (
            (owner_id = auth.uid() and visibility = 'private' and status = 'private')
            or public.is_admin(auth.uid())
        )
    );

-- Students can delete their own private uploads; only admins can delete shared materials
drop policy if exists "documents_delete_policy" on public.documents;
create policy "documents_delete_policy"
    on public.documents for delete
    using (
        auth.role() = 'authenticated'
        and (
            (owner_id = auth.uid() and visibility = 'private')
            or public.is_admin(auth.uid())
        )
    );

-- 3. Promote the project owner account to admin (safe if user exists)
update public.profiles
set role = 'admin'
where lower(email) in ('siddiqpattan3@gmail.com', '2ab25ci008@anjuman.edu.in');
