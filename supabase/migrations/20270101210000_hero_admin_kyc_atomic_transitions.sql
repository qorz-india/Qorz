-- Keep Admin document review and final Hero KYC approval in atomic transactions.
create or replace function public.qorz_admin_review_hero_document(
  p_hero_user_id uuid,
  p_admin_user_id uuid,
  p_document_key text,
  p_status text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_profile public.driver_profiles%rowtype;
  v_review jsonb;
  v_fields jsonb;
  v_vehicle_keys text[] := array['rcDocument','vehicleInsurance','fitnessCertificate','roadTax','vehiclePermit'];
  v_identity_keys text[] := array['profilePhoto','aadhaarFront','aadhaarBack','panCard','licenseFront','licenseBack','bankAccount'];
  v_now timestamptz := now();
  v_rows integer;
begin
  if coalesce(auth.role(), '') <> 'service_role' then raise exception 'Service role required'; end if;
  if p_hero_user_id is null or p_admin_user_id is null
     or p_document_key is null or p_status is null
     or p_document_key not in ('profilePhoto','aadhaarFront','aadhaarBack','panCard','licenseFront','licenseBack','rcDocument','vehicleInsurance','fitnessCertificate','roadTax','vehiclePermit','bankAccount')
     or p_status not in ('verified','rejected','pending') then
    raise exception 'Invalid KYC document review input';
  end if;

  select * into v_profile from public.driver_profiles
   where user_id = p_hero_user_id for update;
  if not found then raise exception 'Hero profile not found'; end if;

  v_review := coalesce(v_profile.document_review, '{}'::jsonb);
  v_fields := coalesce(v_review->'fields', '{}'::jsonb) || jsonb_build_object(p_document_key, p_status);
  v_review := jsonb_set(v_review, '{fields}', v_fields, true)
    || jsonb_build_object('updated_at', v_now, 'last_reviewed_at', v_now, 'reviewed_by', p_admin_user_id);

  update public.driver_profiles
     set document_review = v_review,
         is_online = false,
         vehicle_documents_status = case when p_document_key = any(v_vehicle_keys) then 'admin_review' else vehicle_documents_status end,
         duty_eligibility_status = case when p_document_key = any(v_vehicle_keys) then 'blocked' else duty_eligibility_status end,
         kyc_status = case when p_document_key = any(v_vehicle_keys) then 'vehicle_pending'
                           when p_document_key = any(v_identity_keys) then 'identity_pending' else kyc_status end,
         identity_verification_status = case when p_document_key = any(v_identity_keys) then 'pending' else identity_verification_status end,
         identity_name_match_status = case when p_document_key = any(v_identity_keys) then 'pending' else identity_name_match_status end,
         identity_face_match_status = case when p_document_key = any(v_identity_keys) then 'pending' else identity_face_match_status end,
         identity_face_match_score = case when p_document_key = any(v_identity_keys) then null else identity_face_match_score end,
         identity_review_reason = case when p_document_key = any(v_identity_keys) then 'Identity or bank document review changed; Admin verification required.' else identity_review_reason end,
         approval_status = case when p_document_key = any(v_identity_keys) then 'pending' else approval_status end
   where user_id = p_hero_user_id;

  if p_document_key = any(v_identity_keys) then
    update public.partner_applications
       set approval_status = 'pending', updated_at = v_now
     where user_id = p_hero_user_id;
    get diagnostics v_rows = row_count;
    if v_rows = 0 then raise exception 'Hero partner application not found'; end if;
  end if;

  return jsonb_build_object('ok', true, 'document_key', p_document_key, 'status', p_status);
end;
$function$;

create or replace function public.qorz_admin_approve_hero_kyc(
  p_hero_user_id uuid,
  p_admin_user_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_profile public.driver_profiles%rowtype;
  v_details jsonb;
  v_paths jsonb;
  v_fields jsonb;
  v_bank public.hero_bank_details%rowtype;
  v_missing text[];
  v_today date := (now() at time zone 'Asia/Kolkata')::date;
  v_rows integer;
begin
  if coalesce(auth.role(), '') <> 'service_role' then raise exception 'Service role required'; end if;
  if p_hero_user_id is null or p_admin_user_id is null then raise exception 'Hero and Admin IDs are required'; end if;

  select * into v_profile from public.driver_profiles
   where user_id = p_hero_user_id for update;
  if not found then raise exception 'Hero profile not found'; end if;

  select * into v_bank from public.hero_bank_details
   where hero_user_id = p_hero_user_id;
  if not found or coalesce(v_bank.account_holder, '') = ''
     or coalesce(v_bank.account_number, '') = '' or coalesce(v_bank.ifsc, '') = '' then
    raise exception 'Complete private bank details are required';
  end if;

  v_details := coalesce(v_profile.profile_details, '{}'::jsonb);
  v_paths := coalesce(v_details->'document_paths', '{}'::jsonb);
  v_fields := coalesce(v_profile.document_review->'fields', '{}'::jsonb);

  if v_profile.identity_verification_status is distinct from 'auto_approved'
     or v_profile.identity_name_match_status is distinct from 'matched' then
    raise exception 'Identity verification and exact name match are required';
  end if;

  select array_agg(required.key) into v_missing
  from (values
    ('profilePhoto'),('aadhaarFront'),('aadhaarBack'),('panCard'),
    ('licenseFront'),('licenseBack'),('bankAccount')
  ) as required(key)
  where coalesce(v_fields->>required.key, '') <> 'verified';
  if coalesce(array_length(v_missing, 1), 0) > 0 then
    raise exception 'Mandatory identity and bank document reviews are incomplete: %', array_to_string(v_missing, ', ');
  end if;

  if coalesce(v_profile.profile_photo_path, v_paths->>'selfie', '') = ''
     or coalesce(v_paths->>'aadhaar_front', '') = ''
     or coalesce(v_paths->>'aadhaar_back', '') = ''
     or coalesce(v_paths->>'pan_card', '') = ''
     or coalesce(v_profile.license_front_path, '') = ''
     or coalesce(v_profile.license_back_path, '') = '' then
    raise exception 'Mandatory identity document uploads are missing';
  end if;

  if v_profile.driver_type is distinct from 'spare_driver' then
    if v_profile.vehicle_documents_status is distinct from 'approved'
       or coalesce(v_profile.rc_document_path, '') = ''
       or coalesce(v_profile.insurance_document_path, v_paths->>'insurance', '') = ''
       or coalesce(v_profile.fc_document_path, v_paths->>'fc', '') = ''
       or coalesce(v_profile.road_tax_document_path, v_paths->>'road_tax', '') = ''
       or coalesce(v_profile.permit_document_path, v_paths->>'permit', '') = '' then
      raise exception 'All five verified vehicle documents are required';
    end if;
    if v_profile.rc_expiry_date is null or v_profile.rc_expiry_date < v_today
       or v_profile.insurance_expiry_date is null or v_profile.insurance_expiry_date < v_today
       or v_profile.fitness_expiry_date is null or v_profile.fitness_expiry_date < v_today
       or v_profile.road_tax_expiry_date is null or v_profile.road_tax_expiry_date < v_today
       or v_profile.permit_expiry_date is null or v_profile.permit_expiry_date < v_today then
      raise exception 'All vehicle documents must have valid future expiry dates';
    end if;
  end if;

  update public.driver_profiles
     set approval_status = 'approved',
         is_active = true,
         is_online = false,
         deactivation_reason = null,
         kyc_status = 'approved',
         kyc_reviewed_at = now(),
         kyc_reviewed_by = p_admin_user_id
   where user_id = p_hero_user_id;

  update public.partner_applications
     set approval_status = 'approved', updated_at = now()
   where user_id = p_hero_user_id;
  get diagnostics v_rows = row_count;
  if v_rows = 0 then raise exception 'Hero partner application not found'; end if;

  return jsonb_build_object('ok', true);
end;
$function$;

revoke all on function public.qorz_admin_review_hero_document(uuid, uuid, text, text)
  from public, anon, authenticated;
grant execute on function public.qorz_admin_review_hero_document(uuid, uuid, text, text)
  to service_role;
revoke all on function public.qorz_admin_approve_hero_kyc(uuid, uuid)
  from public, anon, authenticated;
grant execute on function public.qorz_admin_approve_hero_kyc(uuid, uuid)
  to service_role;
