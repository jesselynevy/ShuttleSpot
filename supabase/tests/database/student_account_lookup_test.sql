begin;

select plan(5);

insert into auth.users (
  id, instance_id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) values (
  '90000000-0000-0000-0000-000000000091',
  '00000000-0000-0000-0000-000000000000',
  'authenticated', 'authenticated', 'lookup.student@student.umn.ac.id',
  crypt('Password1', gen_salt('bf')), now(), '{}'::jsonb,
  '{"display_name":"Lookup Student"}'::jsonb, now(), now()
);

select ok(has_function_privilege('anon', 'public.student_account_exists(text)', 'EXECUTE'),
  'anonymous login can check whether a student account exists');
select ok(has_function_privilege('authenticated', 'public.student_account_exists(text)', 'EXECUTE'),
  'an existing session can also check a student login');

set local role anon;

select is(public.student_account_exists(' LOOKUP.STUDENT@student.umn.ac.id '), true,
  'existing student email is found after normalization');
select is(public.student_account_exists('unknown@student.umn.ac.id'), false,
  'unknown student email is absent');
select is(public.student_account_exists('driver.628123456789@shuttlespot.internal'), false,
  'driver aliases are never identified as student accounts');

select * from finish();
rollback;
