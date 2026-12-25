-- ============================================================================
-- Semestra Supabase Backend Migration (Free Tier Compatible)
-- Project URL: https://mhoevzdipytoclebpiss.supabase.co
-- Run this entire script in: Supabase Dashboard -> SQL Editor -> New query
-- ============================================================================

-- 1. Extensions
create extension if not exists pgcrypto;

-- 2. User Profiles (1:1 linked to Supabase Auth)
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    email text,
    full_name text default '',
    usn text default '',
    college text default '',
    stream text default '',
    semester integer default 3,
    daily_focus_goal integer default 180,
    updated_at timestamptz not null default now()
);

alter table public.profiles enable row level security;

drop policy if exists "profiles_select_own" on public.profiles;
create policy "profiles_select_own"
    on public.profiles for select
    using (auth.uid() = id);

drop policy if exists "profiles_insert_own" on public.profiles;
create policy "profiles_insert_own"
    on public.profiles for insert
    with check (auth.uid() = id);

drop policy if exists "profiles_update_own" on public.profiles;
create policy "profiles_update_own"
    on public.profiles for update
    using (auth.uid() = id)
    with check (auth.uid() = id);

-- Auto-create profile row when a new user registers via Supabase Auth
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    insert into public.profiles (id, email, full_name)
    values (
        new.id,
        new.email,
        coalesce(new.raw_user_meta_data ->> 'full_name', '')
    )
    on conflict (id) do nothing;
    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_user();

-- 3. Workspace Cloud Sync Snapshots (Tasks, Flashcards, Alarms, Habits, GPA, Attendance, Results)
create table if not exists public.workspace_snapshots (
    user_id uuid primary key references auth.users(id) on delete cascade,
    tasks_json jsonb not null default '[]'::jsonb,
    cards_json jsonb not null default '[]'::jsonb,
    alarms_json jsonb not null default '[]'::jsonb,
    habits_json jsonb not null default '[]'::jsonb,
    gpa_subjects_json jsonb not null default '[]'::jsonb,
    gpa_prior_json jsonb not null default '{}'::jsonb,
    attendance_json jsonb not null default '{}'::jsonb,
    results_json jsonb not null default '{}'::jsonb,
    schedules_json jsonb not null default '[]'::jsonb,
    holidays_json jsonb not null default '[]'::jsonb,
    updated_at timestamptz not null default now()
);

alter table public.workspace_snapshots enable row level security;

drop policy if exists "snapshots_select_own" on public.workspace_snapshots;
create policy "snapshots_select_own"
    on public.workspace_snapshots for select
    using (auth.uid() = user_id);

drop policy if exists "snapshots_insert_own" on public.workspace_snapshots;
create policy "snapshots_insert_own"
    on public.workspace_snapshots for insert
    with check (auth.uid() = user_id);

drop policy if exists "snapshots_update_own" on public.workspace_snapshots;
create policy "snapshots_update_own"
    on public.workspace_snapshots for update
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

drop policy if exists "snapshots_delete_own" on public.workspace_snapshots;
create policy "snapshots_delete_own"
    on public.workspace_snapshots for delete
    using (auth.uid() = user_id);

-- 4. User Files Metadata Index (PDFs, notes, images, alarm reference photo)
create table if not exists public.study_files (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    file_name text not null,
    subject text not null default '',
    mime_type text not null default 'application/octet-stream',
    storage_path text not null unique,
    size_bytes bigint not null default 0,
    created_at timestamptz not null default now()
);

create index if not exists idx_study_files_user_created
    on public.study_files (user_id, created_at desc);

alter table public.study_files enable row level security;

drop policy if exists "study_files_select_own" on public.study_files;
create policy "study_files_select_own"
    on public.study_files for select
    using (auth.uid() = user_id);

drop policy if exists "study_files_insert_own" on public.study_files;
create policy "study_files_insert_own"
    on public.study_files for insert
    with check (auth.uid() = user_id);

drop policy if exists "study_files_delete_own" on public.study_files;
create policy "study_files_delete_own"
    on public.study_files for delete
    using (auth.uid() = user_id);

-- 5. Private Storage Bucket for User Files & Images (50 MB max per file)
insert into storage.buckets (id, name, public, file_size_limit)
values ('semestra-files', 'semestra-files', false, 52428800)
on conflict (id) do nothing;

-- Restrict storage access to each user's own folder: <auth.uid()>/<filename>
drop policy if exists "semestra_storage_select_own" on storage.objects;
create policy "semestra_storage_select_own"
    on storage.objects for select
    using (
        bucket_id = 'semestra-files'
        and auth.role() = 'authenticated'
        and (storage.foldername(name))[1] = auth.uid()::text
    );

drop policy if exists "semestra_storage_insert_own" on storage.objects;
create policy "semestra_storage_insert_own"
    on storage.objects for insert
    with check (
        bucket_id = 'semestra-files'
        and auth.role() = 'authenticated'
        and (storage.foldername(name))[1] = auth.uid()::text
    );

drop policy if exists "semestra_storage_update_own" on storage.objects;
create policy "semestra_storage_update_own"
    on storage.objects for update
    using (
        bucket_id = 'semestra-files'
        and auth.role() = 'authenticated'
        and (storage.foldername(name))[1] = auth.uid()::text
    );

drop policy if exists "semestra_storage_delete_own" on storage.objects;
create policy "semestra_storage_delete_own"
    on storage.objects for delete
    using (
        bucket_id = 'semestra-files'
        and auth.role() = 'authenticated'
        and (storage.foldername(name))[1] = auth.uid()::text
    );
