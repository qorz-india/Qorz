-- Avoid synchronizing partner_applications for high-frequency Hero presence/location updates.
-- The sync trigger only needs to run when fields copied into partner_applications change.
create or replace function public.sync_partner_application_from_driver_profile()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  auth_email text;
begin
  if tg_op = 'UPDATE' and
     row(
       new.full_name, new.phone, new.driver_type, new.approval_status,
       new.vehicle_type, new.vehicle_number, new.gear_type, new.license_number,
       new.profile_details, new.date_of_birth, new.license_name, new.license_classes,
       new.license_front_path, new.license_back_path, new.present_address,
       new.address_pincode, new.family_contacts, new.rc_document_path,
       new.rc_expiry_date, new.bank_proof_path, new.bank_account_holder,
       new.bank_ifsc, new.police_verification_path, new.medical_fitness_path,
       new.document_review
     ) is not distinct from
     row(
       old.full_name, old.phone, old.driver_type, old.approval_status,
       old.vehicle_type, old.vehicle_number, old.gear_type, old.license_number,
       old.profile_details, old.date_of_birth, old.license_name, old.license_classes,
       old.license_front_path, old.license_back_path, old.present_address,
       old.address_pincode, old.family_contacts, old.rc_document_path,
       old.rc_expiry_date, old.bank_proof_path, old.bank_account_holder,
       old.bank_ifsc, old.police_verification_path, old.medical_fitness_path,
       old.document_review
     ) then
    return new;
  end if;

  select u.email into auth_email from auth.users u where u.id = new.user_id;
  insert into public.partner_applications (
    user_id, full_name, phone, email, partner_type, application_status,
    approval_status, profile_details, updated_at
  ) values (
    new.user_id, new.full_name, new.phone, auth_email, new.driver_type,
    'profile_submitted', coalesce(new.approval_status, 'pending'),
    jsonb_build_object(
      'vehicle_type', new.vehicle_type,
      'vehicle_number', new.vehicle_number,
      'gear_type', new.gear_type,
      'license_number', new.license_number,
      'profile_details', new.profile_details,
      'date_of_birth', new.date_of_birth,
      'license_name', new.license_name,
      'license_classes', new.license_classes,
      'license_front_path', new.license_front_path,
      'license_back_path', new.license_back_path,
      'present_address', new.present_address,
      'address_pincode', new.address_pincode,
      'family_contacts', new.family_contacts,
      'rc_document_path', new.rc_document_path,
      'rc_expiry_date', new.rc_expiry_date,
      'bank_proof_path', new.bank_proof_path,
      'bank_account_holder', new.bank_account_holder,
      'bank_ifsc', new.bank_ifsc,
      'police_verification_path', new.police_verification_path,
      'medical_fitness_path', new.medical_fitness_path,
      'document_review', new.document_review
    ), now()
  )
  on conflict (user_id) do update set
    full_name = excluded.full_name,
    phone = excluded.phone,
    email = excluded.email,
    partner_type = excluded.partner_type,
    application_status = 'profile_submitted',
    approval_status = excluded.approval_status,
    profile_details = excluded.profile_details,
    updated_at = now();
  return new;
end;
$$;
