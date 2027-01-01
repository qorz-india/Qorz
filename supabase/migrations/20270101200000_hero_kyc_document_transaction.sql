-- Atomically commit Hero KYC document metadata and review state after Storage upload.
create or replace function public.qorz_commit_hero_kyc_document(
  p_hero_user_id uuid,
  p_doc_type text,
  p_storage_path text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_profile public.driver_profiles%rowtype;
  v_vehicle_only boolean;
  v_review_key text;
  v_review_status text;
  v_now timestamptz := now();
  v_review jsonb;
  v_details jsonb;
  v_rows integer;
begin
  if coalesce(auth.role(), '') <> 'service_role' then
    raise exception 'Service role required';
  end if;
  if p_hero_user_id is null or coalesce(p_storage_path, '') = '' then
    raise exception 'Hero ID and storage path are required';
  end if;

  v_vehicle_only := p_doc_type in ('rc', 'insurance', 'fc', 'road_tax', 'permit');
  v_review_key := case p_doc_type
    when 'selfie' then 'profilePhoto'
    when 'aadhaar_front' then 'aadhaarFront'
    when 'aadhaar_back' then 'aadhaarBack'
    when 'pan_card' then 'panCard'
    when 'license_front' then 'licenseFront'
    when 'license_back' then 'licenseBack'
    when 'rc' then 'rcDocument'
    when 'insurance' then 'vehicleInsurance'
    when 'fc' then 'fitnessCertificate'
    when 'road_tax' then 'roadTax'
    when 'permit' then 'vehiclePermit'
    else null
  end;
  if v_review_key is null then
    raise exception 'Unsupported KYC document type';
  end if;

  select * into v_profile
    from public.driver_profiles
   where user_id = p_hero_user_id
   for update;
  if not found then
    raise exception 'Hero profile not found';
  end if;
  if v_profile.driver_type = 'spare_driver' and v_vehicle_only then
    raise exception 'Spare Driver accounts do not require vehicle documents';
  end if;

  v_details := coalesce(v_profile.profile_details, '{}'::jsonb);
  v_details := jsonb_set(
    v_details,
    '{document_paths}',
    coalesce(v_details->'document_paths', '{}'::jsonb) || jsonb_build_object(p_doc_type, p_storage_path),
    true
  );

  v_review := coalesce(v_profile.document_review, '{}'::jsonb);
  v_review_status := case when p_doc_type = 'selfie' then 'captured' else 'pending' end;
  v_review := jsonb_set(
    v_review,
    '{fields}',
    coalesce(v_review->'fields', '{}'::jsonb) || jsonb_build_object(v_review_key, v_review_status),
    true
  );
  v_review := v_review || jsonb_build_object('updated_at', v_now);

  update public.driver_profiles
     set profile_details = v_details,
         document_review = v_review,
         kyc_status = 'identity_pending',
         kyc_submitted_at = v_now,
         is_online = false,
         profile_photo_path = case when p_doc_type = 'selfie' then p_storage_path else profile_photo_path end,
         license_front_path = case when p_doc_type = 'license_front' then p_storage_path else license_front_path end,
         license_back_path = case when p_doc_type = 'license_back' then p_storage_path else license_back_path end,
         rc_document_path = case when p_doc_type = 'rc' then p_storage_path else rc_document_path end,
         insurance_document_path = case when p_doc_type = 'insurance' then p_storage_path else insurance_document_path end,
         fc_document_path = case when p_doc_type = 'fc' then p_storage_path else fc_document_path end,
         road_tax_document_path = case when p_doc_type = 'road_tax' then p_storage_path else road_tax_document_path end,
         permit_document_path = case when p_doc_type = 'permit' then p_storage_path else permit_document_path end,
         vehicle_documents_status = case when v_vehicle_only then 'pending' else vehicle_documents_status end,
         duty_eligibility_status = case when v_vehicle_only then 'blocked' else duty_eligibility_status end,
         identity_verification_status = case when not v_vehicle_only then 'pending' else identity_verification_status end,
         identity_name_match_status = case when not v_vehicle_only then 'pending' else identity_name_match_status end,
         identity_face_match_status = case when not v_vehicle_only then 'pending' else identity_face_match_status end,
         identity_face_match_score = case when not v_vehicle_only then null else identity_face_match_score end,
         identity_review_reason = case when not v_vehicle_only then null else identity_review_reason end,
         approval_status = case when not v_vehicle_only then 'pending' else approval_status end
   where user_id = p_hero_user_id;

  if not v_vehicle_only then
    update public.partner_applications
       set approval_status = 'pending',
           updated_at = v_now
     where user_id = p_hero_user_id;
    get diagnostics v_rows = row_count;
    if v_rows = 0 then
      raise exception 'Hero partner application not found';
    end if;
  end if;

  return jsonb_build_object(
    'ok', true,
    'doc_type', p_doc_type,
    'status', 'pending',
    'message', 'KYC document uploaded. Admin verification pending.'
  );
end;
$function$;

revoke all on function public.qorz_commit_hero_kyc_document(uuid, text, text)
  from public, anon, authenticated;
grant execute on function public.qorz_commit_hero_kyc_document(uuid, text, text)
  to service_role;
