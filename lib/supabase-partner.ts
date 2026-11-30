import { createClient } from "@supabase/supabase-js";

// Keep the Partner session separate from the Customer App session on the same device.
const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
const key = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!;

export const partnerSupabase = createClient(url, key, {
  auth: {
    storageKey: "yrel-partner-auth",
    persistSession: true,
    autoRefreshToken: true,
    detectSessionInUrl: true,
  },
});
