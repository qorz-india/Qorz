alter table public.driver_profiles
  add column if not exists current_bearing double precision,
  add column if not exists current_speed double precision;

comment on column public.driver_profiles.current_bearing is 'Latest GPS bearing in degrees from the persistent QORZ Hero WebSocket.';
comment on column public.driver_profiles.current_speed is 'Latest GPS speed in meters per second from the persistent QORZ Hero WebSocket.';