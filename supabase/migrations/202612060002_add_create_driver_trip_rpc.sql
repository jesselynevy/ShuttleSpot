-- Allows a driver to create their own 'not_started' trip for a given route and vehicle.

create or replace function public.create_driver_trip(
  p_route_id uuid,
  p_vehicle_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  caller_id uuid := auth.uid();
  new_trip_id uuid;
begin
  if caller_id is null or not public.current_driver_is_ready() then
    raise exception 'Active driver with changed password required'
      using errcode = '42501';
  end if;

  if exists (
    select 1 from public.trips
    where driver_id = caller_id
      and status in ('not_started'::public.trip_status, 'active'::public.trip_status)
  ) then
    raise exception 'Driver already has an open trip' using errcode = '23514';
  end if;

  insert into public.trips (
    route_id,
    vehicle_id,
    driver_id,
    status,
    current_stop_sequence
  ) values (
    p_route_id,
    p_vehicle_id,
    caller_id,
    'not_started'::public.trip_status,
    0
  )
  returning id into new_trip_id;

  return public.driver_trip_snapshot(new_trip_id, caller_id);
end;
$$;

revoke all on function public.create_driver_trip(uuid, uuid) from public, anon, authenticated;
grant execute on function public.create_driver_trip(uuid, uuid) to authenticated;
