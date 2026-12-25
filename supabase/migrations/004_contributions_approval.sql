-- ============================================================================
-- Semestra Migration 004: Student Contributions & Admin Approval Workflow
-- ============================================================================

-- 1. Allow 'pending_review' and 'rejected' statuses in public.documents
alter table public.documents drop constraint if exists documents_status_check;
alter table public.documents
    add constraint documents_status_check
    check (status in ('private', 'pending_review', 'published', 'rejected'));

-- 2. Update INSERT RLS policy so students can submit 'pending_review' contributions
--    (never 'shared' or 'published' directly)
drop policy if exists "documents_insert_policy" on public.documents;
create policy "documents_insert_policy"
    on public.documents for insert
    with check (
        auth.role() = 'authenticated'
        and owner_id = auth.uid()
        and (
            (visibility = 'private' and status in ('private', 'pending_review'))
            or public.is_admin(auth.uid())
        )
    );

-- 3. Update UPDATE RLS policy so students can only edit their own private/pending docs
--    and only admins can publish ('shared' + 'published') or reject
drop policy if exists "documents_update_policy" on public.documents;
create policy "documents_update_policy"
    on public.documents for update
    using (
        auth.role() = 'authenticated'
        and (
            (owner_id = auth.uid() and visibility = 'private' and status in ('private', 'pending_review'))
            or public.is_admin(auth.uid())
        )
    )
    with check (
        auth.role() = 'authenticated'
        and (
            (owner_id = auth.uid() and visibility = 'private' and status in ('private', 'pending_review'))
            or public.is_admin(auth.uid())
        )
    );
