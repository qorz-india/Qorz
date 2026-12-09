-- QORZ brand migration. Preserve WhatsApp OTP identifiers and compatibility views during rollout.
begin;
alter table public.yrel_admin_audit_log rename to qorz_admin_audit_log;
alter table public.yrel_admin_roles rename to qorz_admin_roles;
alter table public.yrel_business_settings rename to qorz_business_settings;
alter table public.yrel_notifications rename to qorz_notifications;
alter table public.yrel_promo_codes rename to qorz_promo_codes;
alter table public.yrel_sos_alerts rename to qorz_sos_alerts;
do $$
declare r record; new_name text; owner_name text; acl text;
begin
  for r in select schemaname,indexname from pg_indexes where schemaname='public' and indexname like 'yrel%' and tablename not in ('yrel_otp_challenges','yrel_partner_otp_challenges','yrel_whatsapp_verification_tokens')
  loop
    new_name:=replace(r.indexname,'yrel_','qorz_');
    execute format('alter index %I.%I rename to %I',r.schemaname,r.indexname,new_name);
  end loop;
  for r in select n.nspname schema_name,c.relname table_name,con.conname from pg_constraint con join pg_class c on c.oid=con.conrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relname like 'qorz_%' and con.conname like 'yrel%'
  loop
    new_name:=replace(r.conname,'yrel_','qorz_');
    execute format('alter table %I.%I rename constraint %I to %I',r.schema_name,r.table_name,r.conname,new_name);
  end loop;
  for r in
    select p.oid,n.nspname,p.proname,pg_get_function_identity_arguments(p.oid) args,pg_get_functiondef(p.oid) definition,p.proowner,p.proacl
    from pg_proc p join pg_namespace n on n.oid=p.pronamespace
    where n.nspname in ('public','private') and p.proname in (
      'yrel_partner_decline_booking','yrel_enforce_customer_search_window','yrel_guard_booking_updates',
      'yrel_mark_seat_share_payment_collected','yrel_partner_accept_booking','yrel_partner_can_receive_booking',
      'yrel_partner_dispatch_targets','yrel_partner_distance_km','yrel_partner_mark_arrived',
      'yrel_partner_open_bookings','yrel_partner_safe_number','yrel_partner_start_trip',
      'yrel_partner_vehicle_class','yrel_record_seat_share_commission','yrel_record_trip_commission',
      'yrel_report_route_deviation','yrel_set_seat_share_commission_snapshot'
    ) order by case when n.nspname='private' then 0 else 1 end
  loop
    new_name:=replace(r.proname,'yrel_','qorz_');
    execute replace(replace(r.definition,r.proname,new_name),'yrel_','qorz_');
    select rolname into owner_name from pg_roles where oid=r.proowner;
    execute format('alter function %I.%I(%s) owner to %I',r.nspname,new_name,r.args,owner_name);
    if r.proacl is not null then
      execute format('revoke all on function %I.%I(%s) from public',r.nspname,new_name,r.args);
      for acl in select case when x.grantee=0 then 'PUBLIC' else quote_ident(pg_get_userbyid(x.grantee)) end from aclexplode(r.proacl) x where x.privilege_type='EXECUTE' and x.grantee<>r.proowner
      loop execute format('grant execute on function %I.%I(%s) to %s',r.nspname,new_name,r.args,acl); end loop;
    end if;
  end loop;
end $$;
alter trigger yrel_customer_search_window_guard on public.bookings rename to qorz_customer_search_window_guard;
drop trigger qorz_customer_search_window_guard on public.bookings;
create trigger qorz_customer_search_window_guard before update of assigned_driver_id,status on public.bookings for each row execute function public.qorz_enforce_customer_search_window();
alter trigger yrel_guard_booking_updates on public.bookings rename to qorz_guard_booking_updates;
drop trigger qorz_guard_booking_updates on public.bookings;
create trigger qorz_guard_booking_updates before update on public.bookings for each row execute function public.qorz_guard_booking_updates();
alter trigger yrel_set_seat_share_commission_snapshot on public.seat_share_trips rename to qorz_set_seat_share_commission_snapshot;
drop trigger qorz_set_seat_share_commission_snapshot on public.seat_share_trips;
create trigger qorz_set_seat_share_commission_snapshot before insert on public.seat_share_trips for each row execute function public.qorz_set_seat_share_commission_snapshot();
create view public.yrel_admin_audit_log as select * from public.qorz_admin_audit_log;
create view public.yrel_admin_roles as select * from public.qorz_admin_roles;
create view public.yrel_business_settings as select * from public.qorz_business_settings;
create view public.yrel_notifications as select * from public.qorz_notifications;
create view public.yrel_promo_codes as select * from public.qorz_promo_codes;
create view public.yrel_sos_alerts as select * from public.qorz_sos_alerts;
comment on view public.yrel_admin_audit_log is 'Legacy compatibility view; use qorz_admin_audit_log.';
comment on view public.yrel_admin_roles is 'Legacy compatibility view; use qorz_admin_roles.';
comment on view public.yrel_business_settings is 'Legacy compatibility view; use qorz_business_settings.';
comment on view public.yrel_notifications is 'Legacy compatibility view; use qorz_notifications.';
comment on view public.yrel_promo_codes is 'Legacy compatibility view; use qorz_promo_codes.';
comment on view public.yrel_sos_alerts is 'Legacy compatibility view; use qorz_sos_alerts.';
end;