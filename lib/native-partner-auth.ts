import { createClient, SupabaseClient } from "@supabase/supabase-js";
import { NextRequest } from "next/server";

export type NativePartnerAuth = {
  supabase: SupabaseClient;
  userId: string;
};

export async function requireNativePartner(request: NextRequest): Promise<NativePartnerAuth> {
  const authorization = request.headers.get("authorization") || "";
  const token = authorization.startsWith("Bearer ") ? authorization.slice(7).trim() : "";
  if (!token) throw new Error("Sign in to your YREL Partner account.");

  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  if (!url || !anonKey) throw new Error("YREL account service is not configured.");

  const supabase = createClient(url, anonKey, {
    global: { headers: { Authorization: `Bearer ${token}` } },
    auth: { autoRefreshToken: false, persistSession: false }
  });
  const { data, error } = await supabase.auth.getUser(token);
  if (error || !data.user) throw new Error("Your YREL session has expired. Please sign in again.");
  if (data.user.user_metadata?.account_type !== "partner") {
    throw new Error("This session is not registered as a YREL Partner account.");
  }
  return { supabase, userId: data.user.id };
}
