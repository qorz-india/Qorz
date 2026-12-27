-- Atomic, idempotent manual booking creation. Apply before enabling the endpoint.
create or replace function public.admin_create_direct_booking(
 p_customer_id uuid,p_request_id uuid,p_admin_id uuid,p_service_type text,
 p_vehicle_type text,p_pickup text,p_dropoff text,p_fare numeric,p_scheduled_at timestamptz
) returns jsonb language plpgsql security definer set search_path='' as $$
declare v_id uuid; v_owner uuid; v_booking public.bookings%rowtype;
begin
 if p_request_id is null or p_admin_id is null or p_customer_id is null
 or p_service_type is null or p_service_type not in ('cab','driver','rental') or nullif(trim(p_pickup),'') is null
 or nullif(trim(p_dropoff),'') is null or p_fare is null or p_fare<=0 or p_fare>1000000
 then
  raise exception 'Invalid booking';
 end if;
 if not exists(select 1 from auth.users where id=p_admin_id and raw_app_meta_data->>'role' in ('admin','super_admin')) then raise exception 'Admin unavailable'; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_request_id::text,0));
 select * into v_booking from public.bookings
 where booking_details->>'admin_request_id'=p_request_id::text limit 1;
 if found then
  if v_booking.user_id is distinct from p_customer_id
     or v_booking.booking_details->>'admin_id' is distinct from p_admin_id::text
     or v_booking.service_type::text is distinct from p_service_type
     or v_booking.vehicle_type is distinct from p_vehicle_type
     or v_booking.pickup is distinct from p_pickup
     or v_booking.dropoff is distinct from p_dropoff
     or v_booking.estimated_fare is distinct from p_fare
     or v_booking.scheduled_at is distinct from p_scheduled_at then
    raise exception 'Request conflict';
  end if;
  return jsonb_build_object('booking_id',v_booking.id,'replayed',true);
 end if;
 if p_scheduled_at is not null and p_scheduled_at<=now() then
  raise exception 'Invalid booking';
 end if;
 if not exists(select 1 from public.customers where id=p_customer_id and coalesce(is_blocked,false)=false) then
  raise exception 'Customer unavailable';
 end if;
 insert into public.bookings(user_id,service_type,vehicle_type,pickup,dropoff,estimated_fare,payment_amount,payment_status,scheduled_at,status,booking_details)
 values(p_customer_id,p_service_type,p_vehicle_type,p_pickup,p_dropoff,p_fare,0,'pending',p_scheduled_at,'requested',
 jsonb_build_object('created_by_admin',true,'entry_type','direct_admin','admin_id',p_admin_id,'admin_request_id',p_request_id))
 returning id into v_id;
 insert into public.qorz_admin_audit_log(admin_user_id,admin_email,action,target_type,target_id,details)
 select p_admin_id,u.email,'direct_booking_created','booking',v_id::text,jsonb_build_object('request_id',p_request_id,'customer_id',p_customer_id,'service_type',p_service_type,'fare',p_fare) from auth.users u where u.id=p_admin_id;
 if not found then raise exception 'Admin unavailable'; end if;
 return jsonb_build_object('booking_id',v_id,'replayed',false);
end $$;
revoke all on function public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,numeric,timestamptz) from public,anon,authenticated;
grant execute on function public.admin_create_direct_booking(uuid,uuid,uuid,text,text,text,text,numeric,timestamptz) to service_role;
