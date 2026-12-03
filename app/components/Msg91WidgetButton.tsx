"use client";

import { useState } from "react";

type Props = {
  identifier: string;
  disabled?: boolean;
  label: string;
  className?: string;
  onVerified: (accessToken: string) => void | Promise<void>;
  onError: (message: string) => void;
};

type Msg91Config = {
  widgetId: string;
  tokenAuth: string;
  identifier: string;
  success: (data: unknown) => void;
  failure: (error: unknown) => void;
};

declare global {
  interface Window {
    initSendOTP?: (configuration: Msg91Config) => void;
    __yrelMsg91ScriptReady?: boolean;
  }
}

const PROVIDER_SCRIPTS = [
  "https://verify.msg91.com/otp-provider.js",
  "https://verify.phone91.com/otp-provider.js",
];

function accessTokenFrom(data: unknown): string {
  if (typeof data === "string") return data.trim();
  if (!data || typeof data !== "object") return "";
  const value = data as Record<string, unknown>;
  for (const candidate of [value.message, value.access_token, value.accessToken, value.token]) {
    if (typeof candidate === "string" && candidate.trim()) return candidate.trim();
  }
  return "";
}

export default function Msg91WidgetButton({
  identifier, disabled, label, className, onVerified, onError
}: Props) {
  const [loading, setLoading] = useState(false);

  async function loadProvider(): Promise<void> {
    if (window.initSendOTP) return;
    let lastError: unknown = null;
    for (const src of PROVIDER_SCRIPTS) {
      try {
        await new Promise<void>((resolve, reject) => {
          const existing = document.querySelector<HTMLScriptElement>(`script[data-yrel-msg91-src="${src}"]`);
          if (existing?.dataset.loaded === "true" && window.initSendOTP) { resolve(); return; }
          const script = existing || document.createElement("script");
          const onLoad = () => {
            script.dataset.loaded = "true";
            if (window.initSendOTP) resolve();
            else reject(new Error("MSG91 widget provider did not initialize."));
          };
          const onError = () => reject(new Error("Could not load MSG91 widget provider."));
          script.addEventListener("load", onLoad, { once: true });
          script.addEventListener("error", onError, { once: true });
          if (!existing) {
            script.src = src;
            script.async = true;
            script.dataset.yrelMsg91Src = src;
            document.head.appendChild(script);
          }
        });
        return;
      } catch (error) {
        lastError = error;
      }
    }
    throw lastError instanceof Error ? lastError : new Error("MSG91 widget could not be loaded.");
  }

  async function openWidget() {
    let widgetId = process.env.NEXT_PUBLIC_MSG91_WIDGET_ID?.trim() || "";
    let tokenAuth = process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH?.trim() || "";
    if (!widgetId || !tokenAuth) {
      try {
        const response = await fetch("/api/partner/whatsapp-widget/config", { cache: "no-store" });
        const config = await response.json();
        if (!response.ok) throw new Error(config.error || "WhatsApp verification is not configured.");
        widgetId = String(config.widgetId || "").trim();
        tokenAuth = String(config.tokenAuth || "").trim();
      } catch (error) {
        onError(error instanceof Error ? error.message : "MSG91 WhatsApp verification is not configured.");
        return;
      }
    }
    if (!widgetId || !tokenAuth) {
      onError("MSG91 WhatsApp verification is not configured in Vercel.");
      return;
    }
    if (!/^91[6-9]\d{9}$/.test(identifier)) {
      onError("Enter a valid 10-digit Indian mobile number.");
      return;
    }

    setLoading(true);
    try {
      await loadProvider();
      const configuration: Msg91Config = {
        widgetId,
        tokenAuth,
        identifier,
        success: (data) => {
          const accessToken = accessTokenFrom(data);
          if (!accessToken) {
            onError("MSG91 did not return a verification token. Please try again.");
            return;
          }
          void onVerified(accessToken);
        },
        failure: (error) => {
          const message = typeof error === "string"
            ? error
            : error && typeof error === "object" && "message" in error
              ? String((error as { message: unknown }).message)
              : "WhatsApp OTP verification failed. Please try again.";
          onError(message);
        },
      };
      window.initSendOTP?.(configuration);
      if (!window.initSendOTP) throw new Error("MSG91 widget initialization failed.");
    } catch (error) {
      onError(error instanceof Error ? error.message : "Could not open MSG91 verification.");
    } finally {
      setLoading(false);
    }
  }

  return <button type="button" className={className} disabled={disabled || loading} onClick={() => void openWidget()}>
    {loading ? "Opening MSG91…" : label}
  </button>;
}
