alter table public.driver_profiles
  add column if not exists profile_photo_path text;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('partner-photos', 'partner-photos', false, 5242880, array['image/jpeg','image/png','image/webp'])
on conflict (id) do update
set public = false,
    file_size_limit = 5242880,
    allowed_mime_types = array['image/jpeg','image/png','image/webp'];

drop policy if exists "Partner photo owner upload" on storage.objects;
create policy "Partner photo owner upload"
on storage.objects for insert to authenticated
with check (
  bucket_id = 'partner-photos'
  and (storage.foldername(name))[1] = (select auth.uid())::text
);

drop policy if exists "Partner photo owner update" on storage.objects;
create policy "Partner photo owner update"
on storage.objects for update to authenticated
using (
  bucket_id = 'partner-photos'
  and (storage.foldername(name))[1] = (select auth.uid())::text
)
with check (
  bucket_id = 'partner-photos'
  and (storage.foldername(name))[1] = (select auth.uid())::text
);

drop policy if exists "Partner photo owner or admin or assigned customer read" on storage.objects;
create policy "Partner photo owner or admin or assigned customer read"
on storage.objects for select to authenticated
using (
  bucket_id = 'partner-photos'
  and (
    (storage.foldername(name))[1] = (select auth.uid())::text
    or ((select auth.jwt()) -> 'app_metadata' ->> 'role') = 'admin'
    or exists (
      select 1
      from public.bookings b
      where b.assigned_driver_id::text = (storage.foldername(name))[1]
        and b.user_id = (select auth.uid())
        and b.status in ('assigned','accepted','in_progress','completed')
        and b.created_at > now() - interval '24 hours'
    )
  )
);

drop policy if exists "Partner photo owner delete" on storage.objects;
create policy "Partner photo owner delete"
on storage.objects for delete to authenticated
using (
  bucket_id = 'partner-photos'
  and (storage.foldername(name))[1] = (select auth.uid())::text
);
