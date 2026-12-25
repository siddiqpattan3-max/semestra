-- 009_whatsapp_instagram_features.sql
-- WhatsApp + Instagram helpful student features:
-- 1. Supabase Storage bucket `chat-media` for compressed study photos & voice notes (free tier)
-- 2. Photo, View-Once Photo, Voice Note & Disappearing Messages columns on community_messages / dm_messages
-- 3. Starred Messages (`starred_messages`)
-- 4. 24-hour Study Stories (`study_stories`)
-- 5. Study Feed Posts & Comments (`study_posts`, `study_post_comments`)
-- 6. Follow / Followers (`user_follows`)

-- 1. Storage bucket `chat-media`
INSERT INTO storage.buckets (id, name, public)
VALUES ('chat-media', 'chat-media', true)
ON CONFLICT (id) DO NOTHING;

DO $$ BEGIN
    CREATE POLICY "chat_media_read" ON storage.objects
        FOR SELECT USING (bucket_id = 'chat-media');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "chat_media_insert" ON storage.objects
        FOR INSERT TO authenticated
        WITH CHECK (bucket_id = 'chat-media' AND auth.uid()::text = (storage.foldername(name))[1]);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "chat_media_delete" ON storage.objects
        FOR DELETE TO authenticated
        USING (bucket_id = 'chat-media' AND auth.uid()::text = (storage.foldername(name))[1]);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- 2. Media, View-Once & Disappearing Messages columns
ALTER TABLE public.communities
    ADD COLUMN IF NOT EXISTS disappear_hours INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS rules_text TEXT DEFAULT '';

ALTER TABLE public.community_messages
    ADD COLUMN IF NOT EXISTS media_url TEXT DEFAULT '',
    ADD COLUMN IF NOT EXISTS media_type TEXT DEFAULT '',
    ADD COLUMN IF NOT EXISTS media_duration_sec INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS viewed_by JSONB NOT NULL DEFAULT '[]'::jsonb;

ALTER TABLE public.dm_messages
    ADD COLUMN IF NOT EXISTS media_url TEXT DEFAULT '',
    ADD COLUMN IF NOT EXISTS media_type TEXT DEFAULT '',
    ADD COLUMN IF NOT EXISTS media_duration_sec INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS viewed_by JSONB NOT NULL DEFAULT '[]'::jsonb;

-- 3. Starred Messages (WhatsApp)
CREATE TABLE IF NOT EXISTS public.starred_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    source_label TEXT DEFAULT '',
    body TEXT DEFAULT '',
    media_url TEXT DEFAULT '',
    media_type TEXT DEFAULT '',
    attachment_doc_id TEXT DEFAULT '',
    attachment_title TEXT DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_starred_user ON public.starred_messages(user_id, created_at DESC);
ALTER TABLE public.starred_messages ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "starred_own_all" ON public.starred_messages
        FOR ALL TO authenticated
        USING (auth.uid() = user_id)
        WITH CHECK (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- 4. 24h Study Stories (WhatsApp Status / Instagram Stories)
CREATE TABLE IF NOT EXISTS public.study_stories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    username TEXT NOT NULL DEFAULT '',
    text_content TEXT DEFAULT '',
    media_url TEXT DEFAULT '',
    bg_color TEXT DEFAULT '#4f46e5',
    subject_tag TEXT DEFAULT 'General',
    views_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '24 hours')
);

CREATE INDEX IF NOT EXISTS idx_stories_expires ON public.study_stories(expires_at DESC);
ALTER TABLE public.study_stories ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "stories_read_auth" ON public.study_stories
        FOR SELECT TO authenticated USING (expires_at > now());
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "stories_insert_own" ON public.study_stories
        FOR INSERT TO authenticated WITH CHECK (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "stories_update_views" ON public.study_stories
        FOR UPDATE TO authenticated USING (true) WITH CHECK (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "stories_delete_own" ON public.study_stories
        FOR DELETE TO authenticated USING (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- 5. Study Feed Posts & Comments (Instagram Feed)
CREATE TABLE IF NOT EXISTS public.study_posts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    username TEXT NOT NULL DEFAULT '',
    caption TEXT NOT NULL DEFAULT '',
    subject_tag TEXT NOT NULL DEFAULT 'General',
    media_url TEXT DEFAULT '',
    attachment_doc_id TEXT DEFAULT '',
    attachment_title TEXT DEFAULT '',
    likes_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    saves_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_study_posts_created ON public.study_posts(created_at DESC);
ALTER TABLE public.study_posts ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "posts_read_auth" ON public.study_posts
        FOR SELECT TO authenticated USING (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "posts_insert_own" ON public.study_posts
        FOR INSERT TO authenticated WITH CHECK (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "posts_update_auth" ON public.study_posts
        FOR UPDATE TO authenticated USING (true) WITH CHECK (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "posts_delete_own" ON public.study_posts
        FOR DELETE TO authenticated USING (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

CREATE TABLE IF NOT EXISTS public.study_post_comments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id UUID NOT NULL REFERENCES public.study_posts(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    username TEXT NOT NULL DEFAULT '',
    body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_post_comments_post ON public.study_post_comments(post_id, created_at ASC);
ALTER TABLE public.study_post_comments ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "post_comments_read" ON public.study_post_comments
        FOR SELECT TO authenticated USING (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "post_comments_insert" ON public.study_post_comments
        FOR INSERT TO authenticated WITH CHECK (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "post_comments_delete_own" ON public.study_post_comments
        FOR DELETE TO authenticated USING (auth.uid() = user_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- 6. Follow / Followers (Instagram)
CREATE TABLE IF NOT EXISTS public.user_follows (
    follower_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    following_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (follower_id, following_id)
);

ALTER TABLE public.user_follows ENABLE ROW LEVEL SECURITY;

DO $$ BEGIN
    CREATE POLICY "follows_read_auth" ON public.user_follows
        FOR SELECT TO authenticated USING (true);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "follows_insert_own" ON public.user_follows
        FOR INSERT TO authenticated WITH CHECK (auth.uid() = follower_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE POLICY "follows_delete_own" ON public.user_follows
        FOR DELETE TO authenticated USING (auth.uid() = follower_id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
