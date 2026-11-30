alter table public.driver_profiles
 add column if not exists date_of_birth date,
 add column if not exists license_name text,
 add column if not exists license_classes text[] not null default '{}',
 add column if not exists license_front_path text,
 add column if not exists license_back_path text,
 add column if not exists present_address text,
 add column if not exists address_pincode text,
 add column if not exists family_contacts jsonb not null default '[]'::jsonb,
 add column if not exists rc_document_path text,
 add column if not exists rc_expiry_date date,
 add column if not exists bank_proof_path text,
 add column if not exists bank_account_holder text,
 add column if not exists bank_account_number text,
 add column if not exists bank_ifsc text,
 add column if not exists police_verification_path text,
 add column if not exists medical_fitness_path text,
 add column if not exists document_review jsonb not null default '{}'::jsonb;

insert into storage.buckets (id,name,public,file_size_limit,allowed_mime_types)
values ('partner-documents','partner-documents',false,10485760,array['image/jpeg','image/png','image/webp','application/pdf'])
on conflict(id) do update set public=false,file_size_limit=10485760,allowed_mime_types=array['image/jpeg','image/png','image/webp','application/pdf'];

drop policy if exists "Partner documents owner upload" on storage.objects;
create policy "Partner documents owner upload" on storage.objects for insert to authenticated
with check(bucket_id='partner-documents' and (storage.foldername(name))[1]=(select auth.uid())::text);
drop policy if exists "Partner documents owner update" on storage.objects;
create policy "Partner documents owner update" on storage.objects for update to authenticated
using(bucket_id='partner-documents' and (storage.foldername(name))[1]=(select auth.uid())::text)
with check(bucket_id='partner-documents' and (storage.foldername(name))[1]=(select auth.uid())::text);
drop policy if exists "Partner documents owner admin read" on storage.objects;
create policy "Partner documents owner admin read" on storage.objects for select to authenticated
using(bucket_id='partner-documents' and ((storage.foldername(name))[1]=(select auth.uid())::text or ((select auth.jwt())->'app_metadata'->>'role')='admin'));
drop policy if exists "Partner documents owner delete" on storage.objects;
create policy "Partner documents owner delete" on storage.objects for delete to authenticated
using(bucket_id='partner-documents' and (storage.foldername(name))[1]=(select auth.uid())::text);
