-- Adds 'boarded' value to boarding_intent_status enum and RPC confirm_passenger_boarded.

alter type public.boarding_intent_status add value if not exists 'boarded';

create or replace function public.confirm_passenger_boarded(
  p_trip_id uuid,
  p_stop_id uuid
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  caller_id uuid := auth.uid();
begin
  if caller_id is null or not exists (
    select 1 from public.profiles
    where id = caller_id and role = 'passenger'::public.user_role
  ) then
    raise exception 'Authenticated passenger required' using errcode = '42501';
  end if;

  update public.boarding_intents
  set status = 'boarded'::public.boarding_intent_status
  where passenger_id = caller_id
    and trip_id = p_trip_id
    and stop_id = p_stop_id;
end;
$$;

revoke all on function public.confirm_passenger_boarded(uuid, uuid)
  from public, anon, authenticated;
grant execute on function public.confirm_passenger_boarded(uuid, uuid)
  to authenticated;

-- Update get_stop_demand to return separate waiting_passenger_count and boarded_passenger_count
drop function if exists public.get_stop_demand(uuid);

create or replace function public.get_stop_demand(p_trip_id uuid)
returns table (
  stop_id uuid,
  stop_sequence integer,
  stop_name text,
  waiting_passenger_count bigint,
  boarded_passenger_count bigint
)
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  caller_id uuid := auth.uid();
begin
  if caller_id is null or not public.current_driver_is_ready() then
    raise exception 'Active driver with changed password required'
      using errcode = '42501';
  end if;

  if not exists (
    select 1 from public.trips
    where id = p_trip_id and driver_id = caller_id
  ) then
    raise exception 'Assigned trip not found' using errcode = '42501';
  end if;

  return query
  select stops.id,
         stops.sequence,
         stops.name,
         count(boarding_intents.id) filter (
           where boarding_intents.status = 'confirmed'::public.boarding_intent_status
         ) as waiting_passenger_count,
         count(boarding_intents.id) filter (
           where boarding_intents.status = 'boarded'::public.boarding_intent_status
         ) as boarded_passenger_count
  from public.trips
  join public.stops on stops.route_id = trips.route_id
  left join public.boarding_intents
    on boarding_intents.trip_id = trips.id
   and boarding_intents.stop_id = stops.id
  where trips.id = p_trip_id
    and trips.driver_id = caller_id
  group by stops.id, stops.sequence, stops.name
  order by stops.sequence;
end;
$$;

revoke all on function public.get_stop_demand(uuid)
  from public, anon, authenticated;
grant execute on function public.get_stop_demand(uuid)
  to authenticated;
