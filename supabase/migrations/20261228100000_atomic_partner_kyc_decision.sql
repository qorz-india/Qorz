-- Atomic KYC decision: any failure rolls back both records and audit.
create or replace function public.qorz_admin_decide_partner(
 p_admin_id uuid, p_user_id uuid, p_status text, p_reason text, p_override boolean
) returns void language plpgsql security invoker set search_path = '' as $$
declare
 v_role text; v_email text; v_profile public.driver_profiles%rowtype;
begin
 select raw_app_meta_data->>'role', email into v_role,v_email from auth.users where id=p_admin_id;
 if coalesce(v_role,'') not in ('admin','super_admin','support_admin') then raise exception 'Unauthorized admin' using errcode='42501'; end if;
 if p_override and v_role <> 'super_admin' then raise exception 'Override requires super admin' using errcode='42501'; end if;
 if p_status not in ('approved','rejected') or ((p_override or p_status='rejected') and nullif(trim(p_reason),'') is null) then raise exception 'Invalid decision or missing reason' using errcode='22023'; end if;
 select * into v_profile from public.driver_profiles where user_id=p_user_id for update;
 if not found then raise exception 'Partner profile not found' using errcode='P0002'; end if;
 if p_status='approved' and not p_override then
  if v_profile.profile_photo_path is null or v_profile.license_front_path is null or v_profile.license_back_path is null
    or (v_profile.document_review #>> '{fields,profilePhoto}') is distinct from 'verified'
    or (v_profile.document_review #>> '{fields,licenseFront}') is distinct from 'verified'
    or (v_profile.document_review #>> '{fields,licenseBack}') is distinct from 'verified'
    or (v_profile.driver_type='cab_driver' and (v_profile.rc_document_path is null or v_profile.bank_proof_path is null
      or (v_profile.document_review #>> '{fields,rcDocument}') is distinct from 'verified'
      or (v_profile.document_review #>> '{fields,bankProof}') is distinct from 'verified')) then
   raise exception 'Mandatory KYC documents must be verified' using errcode='23514';
  end if;
 end if;
 update public.partner_applications set approval_status=p_status,rejection_reason=case when p_status='rejected' then p_reason else null end,updated_at=now() where user_id=p_user_id;
 if not found then raise exception 'Partner application not found' using errcode='P0002'; end if;
 update public.driver_profiles set approval_status=p_status,is_active=case when p_status='approved' then true else is_active end,is_online=false,deactivation_reason=case when p_status='approved' then null else deactivation_reason end where user_id=p_user_id;
 insert into public.qorz_admin_audit_log(admin_user_id,admin_email,action,target_type,target_id,details)
 values(p_admin_id,v_email,case when p_override then 'partner_kyc_override' else 'partner_kyc_'||p_status end,'driver_profile',p_user_id::text,jsonb_build_object('reason',p_reason,'previous_status',v_profile.approval_status,'new_status',p_status));
end $$;
revoke all on function public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean) from public,anon,authenticated;
grant execute on function public.qorz_admin_decide_partner(uuid,uuid,text,text,boolean) to service_role;
