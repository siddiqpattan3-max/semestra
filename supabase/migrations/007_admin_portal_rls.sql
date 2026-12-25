-- ============================================================================
-- Semestra Migration 007: Admin Web Console RLS Policies
-- ============================================================================

-- 1. Allow verified admins to update roles safely (students still blocked)
create or replace function public.prevent_role_self_escalation()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    if new.role is distinct from old.role
       and current_setting('request.jwt.claim.role', true) = 'authenticated'
       and not public.is_admin(auth.uid()) then
        raise exception 'Only server administrators can change user roles';
    end if;
    return new;
end;
$$;

-- 2. Allow admins to view and edit all user profiles
drop policy if exists "profiles_select_admin" on public.profiles;
create policy "profiles_select_admin"
    on public.profiles for select
    using (auth.role() = 'authenticated' and public.is_admin(auth.uid()));

drop policy if exists "profiles_update_admin" on public.profiles;
create policy "profiles_update_admin"
    on public.profiles for update
    using (auth.role() = 'authenticated' and public.is_admin(auth.uid()))
    with check (auth.role() = 'authenticated' and public.is_admin(auth.uid()));

-- 3. Allow admins to moderate any community or message
drop policy if exists "communities_admin_all" on public.communities;
create policy "communities_admin_all"
    on public.communities for all
    using (auth.role() = 'authenticated' and public.is_admin(auth.uid()))
    with check (auth.role() = 'authenticated' and public.is_admin(auth.uid()));

drop policy if exists "community_messages_admin_all" on public.community_messages;
create policy "community_messages_admin_all"
    on public.community_messages for all
    using (auth.role() = 'authenticated' and public.is_admin(auth.uid()))
    with check (auth.role() = 'authenticated' and public.is_admin(auth.uid()));
