create table if not exists public.booking_ratings (
  id uuid primary key default gen_random_uuid(),
  booking_id uuid not null references public.bookings(id) on delete cascade,
  rater_user_id uuid not null references auth.users(id) on delete cascade,
  ratee_user_id uuid not null references auth.users(id) on delete cascade,
  rater_role text not null check (rater_role in ('customer','hero')),
  rating smallint not null check (rating between 1 and 5),
  comment text,
  created_at timestamptz not null default now(),
  constraint booking_ratings_one_per_rater unique (booking_id, rater_user_id),
  constraint booking_ratings_not_self check (rater_user_id <> ratee_user_id)
);

create index if not exists booking_ratings_ratee_created_idx
  on public.booking_ratings (ratee_user_id, created_at desc);

alter table public.booking_ratings enable row level security;

revoke all on table public.booking_ratings from anon;
revoke insert, update, delete on table public.booking_ratings from authenticated;
grant select on table public.booking_ratings to authenticated;

drop policy if exists booking_ratings_participant_read on public.booking_ratings;
create policy booking_ratings_participant_read
  on public.booking_ratings
  for select
  to authenticated
  using (auth.uid() = rater_user_id or auth.uid() = ratee_user_id);
