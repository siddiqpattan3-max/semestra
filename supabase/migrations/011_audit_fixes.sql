-- ============================================================================
-- Semestra Migration 011: Audit Fixes, Security Hardening, Admin Policies &
-- Cross-Device Realtime Sync
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. CAMPUS LIFE: Admin policies + scoped membership updates
-- ---------------------------------------------------------------------------

-- Fix overly permissive campus_clubs_update policy:
-- creators or admins can edit any column; regular students toggle RSVP via RPC.
DROP POLICY IF EXISTS "campus_clubs_update" ON public.campus_clubs_events;
CREATE POLICY "campus_clubs_update" ON public.campus_clubs_events
    FOR UPDATE TO authenticated
    USING (auth.uid() = created_by OR public.is_admin(auth.uid()))
    WITH CHECK (auth.uid() = created_by OR public.is_admin(auth.uid()));

DROP POLICY IF EXISTS "campus_clubs_delete" ON public.campus_clubs_events;
CREATE POLICY "campus_clubs_delete" ON public.campus_clubs_events
    FOR DELETE TO authenticated
    USING (auth.uid() = created_by OR public.is_admin(auth.uid()));

-- Safe RPC so any student can join/leave a club/event without editing title/owner
CREATE OR REPLACE FUNCTION public.toggle_campus_club_membership(p_club_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    uid uuid := auth.uid();
    cur jsonb;
    nxt jsonb;
    joined boolean;
BEGIN
    IF uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;
    SELECT members_json INTO cur FROM public.campus_clubs_events WHERE id = p_club_id FOR UPDATE;
    IF cur IS NULL THEN
        RAISE EXCEPTION 'Club/event not found';
    END IF;
    IF cur ? uid::text THEN
        SELECT COALESCE(jsonb_agg(elem), '[]'::jsonb)
          INTO nxt
          FROM jsonb_array_elements_text(cur) AS elem
         WHERE elem <> uid::text;
        joined := false;
    ELSE
        nxt := cur || jsonb_build_array(uid::text);
        joined := true;
    END IF;
    UPDATE public.campus_clubs_events SET members_json = nxt WHERE id = p_club_id;
    RETURN jsonb_build_object('joined', joined, 'members_json', nxt);
END;
$$;

-- Allow admins to moderate campus_activities
DROP POLICY IF EXISTS "campus_activities_delete" ON public.campus_activities;
CREATE POLICY "campus_activities_delete" ON public.campus_activities
    FOR DELETE TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()));

-- Allow admins to view, resolve, reopen, and delete any student help request
DROP POLICY IF EXISTS "campus_help_own" ON public.campus_help_requests;
CREATE POLICY "campus_help_select" ON public.campus_help_requests
    FOR SELECT TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()));
CREATE POLICY "campus_help_insert" ON public.campus_help_requests
    FOR INSERT TO authenticated
    WITH CHECK (auth.uid() = user_id);
CREATE POLICY "campus_help_update" ON public.campus_help_requests
    FOR UPDATE TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()))
    WITH CHECK (auth.uid() = user_id OR public.is_admin(auth.uid()));
CREATE POLICY "campus_help_delete" ON public.campus_help_requests
    FOR DELETE TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()));

-- ---------------------------------------------------------------------------
-- 2. SOCIAL & CHAT: Column-scoped update guards + Admin moderation policies
-- ---------------------------------------------------------------------------

-- Prevent non-owners/non-admins from modifying body/is_pinned on community_messages
-- when voting on polls or adding emoji reactions.
CREATE OR REPLACE FUNCTION public.guard_community_message_update()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND auth.uid() IS DISTINCT FROM old.sender_id
       AND NOT public.is_community_admin(old.community_id, auth.uid())
       AND NOT public.is_admin(auth.uid()) THEN
        IF new.body IS DISTINCT FROM old.body
           OR new.is_pinned IS DISTINCT FROM old.is_pinned
           OR new.sender_id IS DISTINCT FROM old.sender_id
           OR new.community_id IS DISTINCT FROM old.community_id
           OR new.attachment_doc_id IS DISTINCT FROM old.attachment_doc_id
           OR new.media_url IS DISTINCT FROM old.media_url THEN
            RAISE EXCEPTION 'Only the sender or an admin can edit message content';
        END IF;
    END IF;
    RETURN new;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_community_msg_update ON public.community_messages;
CREATE TRIGGER trg_guard_community_msg_update
    BEFORE UPDATE ON public.community_messages
    FOR EACH ROW EXECUTE FUNCTION public.guard_community_message_update();

-- Prevent DM recipients from altering sender's message body when setting read_at
CREATE OR REPLACE FUNCTION public.guard_dm_message_update()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND auth.uid() IS DISTINCT FROM old.sender_id THEN
        IF new.body IS DISTINCT FROM old.body
           OR new.sender_id IS DISTINCT FROM old.sender_id
           OR new.thread_id IS DISTINCT FROM old.thread_id
           OR new.attachment_doc_id IS DISTINCT FROM old.attachment_doc_id
           OR new.media_url IS DISTINCT FROM old.media_url THEN
            RAISE EXCEPTION 'Recipients may only update read status or reactions';
        END IF;
    END IF;
    RETURN new;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_dm_msg_update ON public.dm_messages;
CREATE TRIGGER trg_guard_dm_msg_update
    BEFORE UPDATE ON public.dm_messages
    FOR EACH ROW EXECUTE FUNCTION public.guard_dm_message_update();

-- Prevent non-owners from rewriting story text/media when recording views
CREATE OR REPLACE FUNCTION public.guard_story_update()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND auth.uid() IS DISTINCT FROM old.user_id
       AND NOT public.is_admin(auth.uid()) THEN
        IF new.text_content IS DISTINCT FROM old.text_content
           OR new.media_url IS DISTINCT FROM old.media_url
           OR new.user_id IS DISTINCT FROM old.user_id THEN
            RAISE EXCEPTION 'Only the author or an admin can edit a story';
        END IF;
    END IF;
    RETURN new;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_story_update ON public.study_stories;
CREATE TRIGGER trg_guard_story_update
    BEFORE UPDATE ON public.study_stories
    FOR EACH ROW EXECUTE FUNCTION public.guard_story_update();

-- Prevent non-owners from rewriting study post captions/media when liking/saving
CREATE OR REPLACE FUNCTION public.guard_study_post_update()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND auth.uid() IS DISTINCT FROM old.user_id
       AND NOT public.is_admin(auth.uid()) THEN
        IF new.caption IS DISTINCT FROM old.caption
           OR new.subject_tag IS DISTINCT FROM old.subject_tag
           OR new.media_url IS DISTINCT FROM old.media_url
           OR new.attachment_doc_id IS DISTINCT FROM old.attachment_doc_id
           OR new.user_id IS DISTINCT FROM old.user_id THEN
            RAISE EXCEPTION 'Only the author or an admin can edit a post';
        END IF;
    END IF;
    RETURN new;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_study_post_update ON public.study_posts;
CREATE TRIGGER trg_guard_study_post_update
    BEFORE UPDATE ON public.study_posts
    FOR EACH ROW EXECUTE FUNCTION public.guard_study_post_update();

-- Admin read/delete policies for Social & Workspaces moderation
DROP POLICY IF EXISTS "stories_delete_own" ON public.study_stories;
CREATE POLICY "stories_delete_own" ON public.study_stories
    FOR DELETE TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()));

DROP POLICY IF EXISTS "stories_read_admin" ON public.study_stories;
CREATE POLICY "stories_read_admin" ON public.study_stories
    FOR SELECT TO authenticated
    USING (public.is_admin(auth.uid()));

DROP POLICY IF EXISTS "posts_delete_own" ON public.study_posts;
CREATE POLICY "posts_delete_own" ON public.study_posts
    FOR DELETE TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()));

DROP POLICY IF EXISTS "post_comments_delete_own" ON public.study_post_comments;
CREATE POLICY "post_comments_delete_own" ON public.study_post_comments
    FOR DELETE TO authenticated
    USING (auth.uid() = user_id OR public.is_admin(auth.uid()));

DROP POLICY IF EXISTS "snapshots_select_admin" ON public.workspace_snapshots;
CREATE POLICY "snapshots_select_admin" ON public.workspace_snapshots
    FOR SELECT TO authenticated
    USING (public.is_admin(auth.uid()));

DROP POLICY IF EXISTS "community_members_admin_delete" ON public.community_members;
CREATE POLICY "community_members_admin_delete" ON public.community_members
    FOR DELETE TO authenticated
    USING (auth.uid() = user_id OR public.is_community_admin(community_id, auth.uid()) OR public.is_admin(auth.uid()));

-- ---------------------------------------------------------------------------
-- 3. REALTIME: Publish workspace_snapshots & campus_clubs_events for instant sync
-- ---------------------------------------------------------------------------
DO $$ BEGIN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.workspace_snapshots;
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.campus_clubs_events;
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
