-- ============================================================================
-- Semestra Migration 002: Extended Profile (Phone, Section), Full Study Sync,
-- and Privacy-Safe Classmates / University Study Progress Leaderboard
-- ============================================================================

-- 1. Extend profiles with phone number, class section, and progress-sharing opt-in
alter table public.profiles
    add column if not exists phone text not null default '',
    add column if not exists section text not null default '',
    add column if not exists share_progress boolean not null default true;

-- 2. Extend workspace_snapshots with focus stats & profile/academic preferences
alter table public.workspace_snapshots
    add column if not exists focus_stats_json jsonb not null default '{}'::jsonb,
    add column if not exists profile_prefs_json jsonb not null default '{}'::jsonb;

-- 3. Privacy-safe Classmate & University Study Progress Leaderboard
-- (Never exposes email, phone, or USN to other students)
create table if not exists public.study_leaderboard (
    user_id uuid primary key references auth.users(id) on delete cascade,
    display_name text not null default 'Student',
    college text not null default '',
    stream text not null default '',
    semester integer not null default 3,
    section text not null default '',
    focus_today integer not null default 0,
    focus_week integer not null default 0,
    streak_days integer not null default 0,
    readiness_score integer not null default 0,
    attendance_pct integer not null default 0,
    sgpa numeric(4,2) not null default 0,
    share_enabled boolean not null default true,
    updated_at timestamptz not null default now()
);

create index if not exists idx_study_leaderboard_college_class
    on public.study_leaderboard (college, stream, semester, section, focus_week desc);

alter table public.study_leaderboard enable row level security;

drop policy if exists "leaderboard_select_shared" on public.study_leaderboard;
create policy "leaderboard_select_shared"
    on public.study_leaderboard for select
    using (
        auth.role() = 'authenticated'
        and (user_id = auth.uid() or share_enabled = true)
    );

drop policy if exists "leaderboard_insert_own" on public.study_leaderboard;
create policy "leaderboard_insert_own"
    on public.study_leaderboard for insert
    with check (auth.uid() = user_id);

drop policy if exists "leaderboard_update_own" on public.study_leaderboard;
create policy "leaderboard_update_own"
    on public.study_leaderboard for update
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

drop policy if exists "leaderboard_delete_own" on public.study_leaderboard;
create policy "leaderboard_delete_own"
    on public.study_leaderboard for delete
    using (auth.uid() = user_id);
