"use client";

import { useEffect, useState } from "react";

type InstallPromptEvent = Event & {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: "accepted" | "dismissed"; platform: string }>;
};

export default function PwaInstall({ visible = true }: { visible?: boolean }) {
  const [installPrompt, setInstallPrompt] = useState<InstallPromptEvent | null>(null);
  const [installed, setInstalled] = useState(false);
  const [showHelp, setShowHelp] = useState(false);

  useEffect(() => {
    if ("serviceWorker" in navigator) {
      window.addEventListener("load", () => {
        navigator.serviceWorker.register("/sw.js").catch((error) => {
          console.error("YREL service worker registration failed:", error);
        });
      });
    }

    const isStandalone = window.matchMedia("(display-mode: standalone)").matches
      || Boolean((navigator as Navigator & { standalone?: boolean }).standalone);
    setInstalled(isStandalone);

    const handlePrompt = (event: Event) => {
      event.preventDefault();
      setInstallPrompt(event as InstallPromptEvent);
    };
    const handleInstalled = () => {
      setInstalled(true);
      setInstallPrompt(null);
      setShowHelp(false);
    };

    window.addEventListener("beforeinstallprompt", handlePrompt);
    window.addEventListener("appinstalled", handleInstalled);
    return () => {
      window.removeEventListener("beforeinstallprompt", handlePrompt);
      window.removeEventListener("appinstalled", handleInstalled);
    };
  }, []);

  const install = async () => {
    if (installPrompt) {
      await installPrompt.prompt();
      const choice = await installPrompt.userChoice;
      if (choice.outcome === "accepted") setInstalled(true);
      setInstallPrompt(null);
      return;
    }
    setShowHelp((current) => !current);
  };

  if (!visible || installed) return null;

  return (
    <div style={{ position: "fixed", right: 16, bottom: "calc(104px + env(safe-area-inset-bottom))", zIndex: 35, display: "flex", flexDirection: "column", alignItems: "flex-end", gap: 8 }}>
      {showHelp && (
        <div role="status" style={{ maxWidth: 260, padding: "12px 14px", borderRadius: 14, background: "#FFFFFF", color: "#263238", boxShadow: "0 5px 22px rgba(0,0,0,.16)", fontSize: 12, lineHeight: 1.5 }}>
          In Chrome, tap the ⋮ menu and choose <strong>Install app</strong> or <strong>Add to Home screen</strong>.
        </div>
      )}
      <button
        type="button"
        onClick={install}
        aria-label="Install YREL app"
        style={{ display: "inline-flex", alignItems: "center", justifyContent: "center", gap: 8, minHeight: 46, padding: "0 17px", border: "1px solid #E85B00", borderRadius: 24, background: "#FF6B00", color: "#FFFFFF", boxShadow: "0 5px 18px rgba(232,91,0,.24)", fontSize: 13, fontWeight: 800, cursor: "pointer" }}
      >
        <svg width="17" height="17" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <path d="M12 3v12m0 0 4-4m-4 4-4-4M5 17v3h14v-3" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
        {installPrompt ? "Install App" : "Add to Home Screen"}
      </button>
    </div>
  );
}
