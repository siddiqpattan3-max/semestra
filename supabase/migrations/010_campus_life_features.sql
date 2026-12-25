-- 010_campus_life_features.sql
-- Features inspired by Campus.Life:
-- 1. Clubs, Events & Internships directory (`campus_clubs_events`)
-- 2. Student Activities & Rewards Points (`campus_activities`)
-- 3. Quick Help / Support Requests (`campus_help_requests`)

CREATE TABLE IF NOT EXISTS public.campus_clubs_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title TEXT NOT NULL,
    kind TEXT NOT NULL DEFAULT 'club', -- club | event | internship
    college TEXT NOT NULL DEFAULT 'VTU',
    event_date TEXT DEFAULT '',
    location TEXT DEFAULT '',
    description TEXT DEFAULT '',
    created_by UUID REFERENCES auth.users(id) ON DELETE SET NULL,
    members_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_campus_clubs_kind ON public.campus_clubs_events(kind, created_at DESC);
ALTER TABLE public.campus_clubs_events ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "campus_clubs_read" ON public.campus_clubs_events
        FOR SELECT TO authenticated USING (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "campus_clubs_insert" ON public.campus_clubs_events
        FOR INSERT TO authenticated WITH CHECK (auth.uid() = created_by);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "campus_clubs_update" ON public.campus_clubs_events
        FOR UPDATE TO authenticated USING (true) WITH CHECK (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- Seed starter VTU / Engineering Campus Clubs & Events
INSERT INTO public.campus_clubs_events (title, kind, college, event_date, location, description)
SELECT * FROM (VALUES
    ('VTU AI & ML Innovators Club', 'club', 'VTU', 'Weekly · Sat 4 PM', 'Online / Seminar Hall', 'Hands-on ML projects, Kaggle sprints, and paper reading.'),
    ('Open Source & GitHub Club', 'club', 'VTU', 'Bi-weekly · Wed 5 PM', 'CS Lab 2', 'Contribute to open-source repos, Linux, and full-stack builds.'),
    ('DSA & Competitive Coding League', 'club', 'VTU', 'Every Sunday 10 AM', 'Semestra Arena', 'Weekly coding contests, LeetCode prep, and mock interviews.'),
    ('VTU Hackathon & Project Expo', 'event', 'VTU', '2026-01-18', 'Main Auditorium', '24-hour engineering buildathon for 3rd & 4th sem teams.'),
    ('Summer Internship Prep Bootcamp', 'internship', 'VTU', 'Rolling', 'Placement Cell', 'Resume reviews, DSA roadmap, and off-campus internship tracker.')
) AS v(title, kind, college, event_date, location, description)
WHERE NOT EXISTS (SELECT 1 FROM public.campus_clubs_events LIMIT 1);

CREATE TABLE IF NOT EXISTS public.campus_activities (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    username TEXT NOT NULL DEFAULT '',
    title TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'Study', -- Study | Club | Event | Project | Sports
    points INT NOT NULL DEFAULT 15,
    note TEXT DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_campus_activities_user ON public.campus_activities(user_id, created_at DESC);
ALTER TABLE public.campus_activities ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "campus_activities_read" ON public.campus_activities
        FOR SELECT TO authenticated USING (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "campus_activities_insert" ON public.campus_activities
        FOR INSERT TO authenticated WITH CHECK (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "campus_activities_delete" ON public.campus_activities
        FOR DELETE TO authenticated USING (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

CREATE TABLE IF NOT EXISTS public.campus_help_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    username TEXT NOT NULL DEFAULT '',
    subject TEXT NOT NULL,
    message TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'open',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.campus_help_requests ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "campus_help_own" ON public.campus_help_requests
        FOR ALL TO authenticated
        USING (auth.uid() = user_id)
        WITH CHECK (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
