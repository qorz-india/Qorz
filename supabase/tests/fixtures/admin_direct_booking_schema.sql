-- CI-only contract fixture; never apply to a deployed database.
create table public.customers(id uuid primary key, is_blocked boolean not null default false);
create table public.bookings(
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references public.customers(id),
 service_type text not null, vehicle_type text,
 pickup text not null, dropoff text not null,
 estimated_fare numeric not null, payment_amount numeric not null,
 payment_status text not null, scheduled_at timestamptz,
 status text not null, booking_details jsonb not null
);
insert into public.customers(id) values ('00000000-0000-4000-8000-000000000001');
