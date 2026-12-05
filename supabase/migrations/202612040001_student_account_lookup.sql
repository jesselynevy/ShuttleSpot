-- A failed student sign-in can distinguish an unknown address from a wrong password.
-- This intentionally reveals only whether a student email is registered.
create or replace function public.student_account_exists(p_email text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from auth.users as u
    where lower(u.email) = lower(btrim(p_email))
      and lower(u.email) like '%@student.umn.ac.id'
  );
$$;

revoke all on function public.student_account_exists(text) from public, anon, authenticated;
grant execute on function public.student_account_exists(text) to anon, authenticated;
