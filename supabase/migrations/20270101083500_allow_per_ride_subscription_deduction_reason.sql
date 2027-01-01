-- The per-ride subscription RPC records this exact reason; allow it in the deductions ledger.
-- Keep the legacy per_ride_fee value for existing reporting and compatibility.
alter table public.deductions
  drop constraint if exists deductions_reason_check;

alter table public.deductions
  add constraint deductions_reason_check
  check (reason in ('daily_subscription', 'per_ride_fee', 'per_ride_subscription', 'commission'));
