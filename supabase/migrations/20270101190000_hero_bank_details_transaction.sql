-- Save Hero bank details and reset KYC review state atomically.
-- Full account data remains in the service-role-only hero_bank_details table.
create or replace function public.qorz_save_hero_bank_details(
  p_hero_user_id uuid,
  p_account_holder text,
  p_account_number text,
  p_ifsc text
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_profile public.driver_profiles%rowtype;
  v_now timestamptz := now();
  v_review jsonb;
  v_rows integer;
begin
  if coalesce(auth.role(), '') <> 'service_role' then
    raise exception 'Service role required';
  end if;

  if p_hero_user_id is null
     or length(btrim(coalesce(p_account_holder, ''))) not between 2 and 80
     or coalesce(p_account_number, '') !~ '^[0-9]{9,18}$'
     or coalesce(p_ifsc, '') !~ '^[A-Z]{4}0[A-Z0-9]{6}$' then
    raise exception 'Invalid Hero bank details';
  end if;

  select *
    into v_profile
    from public.driver_profiles
   where user_id = p_hero_user_id
   for update;

  if not found then
    raise exception 'Hero profile not found';
  end if;

  v_review := coalesce(v_profile.document_review, '{}'::jsonb);
  v_review := jsonb_set(
    v_review,
    '{fields}',
    coalesce(v_review->'fields', '{}'::jsonb) || jsonb_build_object('bankAccount', 'pending'),
    true
  );
  v_review := v_review || jsonb_build_object('updated_at', v_now);

  insert into public.hero_bank_details (
    hero_user_id, account_holder, account_number, account_last4, ifsc, updated_at
  ) values (
    p_hero_user_id, btrim(regexp_replace(p_account_holder, '\s+', ' ', 'g')),
    p_account_number, right(p_account_number, 4), p_ifsc, v_now
  )
  on conflict (hero_user_id) do update
    set account_holder = excluded.account_holder,
        account_number = excluded.account_number,
        account_last4 = excluded.account_last4,
        ifsc = excluded.ifsc,
        updated_at = excluded.updated_at;

  update public.driver_profiles
     set bank_account_holder = btrim(regexp_replace(p_account_holder, '\s+', ' ', 'g')),
         bank_account_number = null,
         bank_account_last4 = right(p_account_number, 4),
         bank_ifsc = p_ifsc,
         document_review = v_review,
         kyc_status = 'identity_pending',
         identity_verification_status = 'pending',
         identity_name_match_status = 'pending',
         identity_face_match_status = 'pending',
         identity_face_match_score = null,
         identity_review_reason = 'Bank details changed; Admin verification required.',
         approval_status = 'pending',
         is_online = false,
         kyc_submitted_at = v_now
   where user_id = p_hero_user_id;

  update public.partner_applications
     set approval_status = 'pending',
         updated_at = v_now
   where user_id = p_hero_user_id;
  get diagnostics v_rows = row_count;
  if v_rows = 0 then
    raise exception 'Hero partner application not found';
  end if;

  return jsonb_build_object(
    'ok', true,
    'bank_account_holder', btrim(regexp_replace(p_account_holder, '\s+', ' ', 'g')),
    'bank_account_last4', right(p_account_number, 4),
    'bank_ifsc', p_ifsc,
    'message', 'Bank details saved securely. Admin verification pending.'
  );
end;
$function$;

revoke all on function public.qorz_save_hero_bank_details(uuid, text, text, text)
  from public, anon, authenticated;
grant execute on function public.qorz_save_hero_bank_details(uuid, text, text, text)
  to service_role;
