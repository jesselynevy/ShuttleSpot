-- Adds driver_route_assignments table and RPC to fetch routes assigned to the authenticated driver.

create table public.driver_route_assignments (
  driver_id uuid not null references public.profiles(id) on delete cascade,
  route_id uuid not null references public.routes(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (driver_id, route_id)
);

alter table public.driver_route_assignments enable row level security;

create policy "drivers read own route assignments"
on public.driver_route_assignments
for select
to authenticated
using (driver_id = auth.uid());

create or replace function public.get_driver_assigned_routes()
returns setof public.routes
language sql
stable
security definer
set search_path = ''
as $$
  select routes.*
  from public.routes
  join public.driver_route_assignments on driver_route_assignments.route_id = routes.id
  where driver_route_assignments.driver_id = auth.uid()
    and routes.active = true;
$$;

revoke all on function public.get_driver_assigned_routes() from public, anon, authenticated;
grant execute on function public.get_driver_assigned_routes() to authenticated;
grant select on table public.driver_route_assignments to authenticated;
