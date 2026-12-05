"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { supabase } from "@/lib/supabase";

export default function VerifyWhatsAppLinkPage() {
  const params = useParams<{ token: string }>();
  const router = useRouter();
  const [message, setMessage] = useState("ನಿಮ್ಮ WhatsApp verification ಪರಿಶೀಲಿಸಲಾಗುತ್ತಿದೆ...");
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    async function verify() {
      try {
        const response = await fetch("/api/auth/whatsapp-verification/verify", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ token: params.token })
        });
        const result = await response.json();
        if (!response.ok) throw new Error(result.error || "Verification ವಿಫಲವಾಗಿದೆ.");
        const { error } = await supabase.auth.setSession({
          access_token: result.session.access_token,
          refresh_token: result.session.refresh_token
        });
        if (error) throw error;
        if (!active) return;
        setMessage("ನಿಮ್ಮ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಯಶಸ್ವಿಯಾಗಿ Verified ಆಗಿದೆ. QORZ ಗೆ ಸ್ವಾಗತ!");
        window.setTimeout(() => router.replace("/"), 1800);
      } catch (error) {
        if (!active) return;
        setFailed(true);
        setMessage(error instanceof Error ? error.message : "Verification ಪೂರ್ಣಗೊಳಿಸಲಾಗಲಿಲ್ಲ.");
      }
    }
    if (params?.token) void verify();
    return () => { active = false; };
  }, [params, router]);

  return (
    <main className="min-h-screen flex items-center justify-center bg-[#FFF4EC] px-6">
      <section className="w-full max-w-md rounded-2xl bg-white p-7 text-center shadow-sm">
        <h1 className="text-2xl font-semibold text-[#242424]">QORZ Phone Verification</h1>
        <p className={`mt-4 text-base ${failed ? "text-red-600" : "text-[#444]"}`}>{message}</p>
        {failed && <button onClick={() => router.replace("/")} className="mt-6 rounded-xl bg-[#E87532] px-5 py-3 font-semibold text-white">QORZ ಗೆ ಹಿಂತಿರುಗಿ</button>}
      </section>
    </main>
  );
}
