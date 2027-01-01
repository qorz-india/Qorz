-- Ensure the booking ratings API can safely use the service-role client.
create table if not exists public.booking_ratings (
  id uuid primary key default gen_random_uuid(),
  booking_id uuid not null references public.bookings(id) on delete cascade,
  rater_user_id uuid not null references auth.users(id) on delete cascade,
  ratee_user_id uuid not null references auth.users(id) on delete cascade,
  rater_role text not null check (rater_role in ('customer', 'hero')),
  rating smallint not null check (rating between 1 and 5),
  comment text,
  created_at timestamptz not null default now(),
  constraint booking_ratings_one_per_rater unique (booking_id, rater_user_id),
  constraint booking_ratings_not_self check (rater_user_id <> ratee_user_id),
  constraint booking_ratings_comment_length check (comment is null or char_length(comment) <= 500)
);

create index if not exists booking_ratings_ratee_created_idx
  on public.booking_ratings (ratee_user_id, created_at desc);
create index if not exists booking_ratings_booking_idx
  on public.booking_ratings (booking_id);

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conrelid = 'public.booking_ratings'::regclass
      and conname = 'booking_ratings_comment_length'
  ) then
    alter table public.booking_ratings
      add constraint booking_ratings_comment_length
      check (comment is null or char_length(comment) <= 500);
  end if;
end;
$$;

alter table public.booking_ratings enable row level security;
revoke all on table public.booking_ratings from public, anon, authenticated;
grant all on table public.booking_ratings to service_role;
