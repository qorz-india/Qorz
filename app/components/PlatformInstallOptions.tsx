"use client";

import { useEffect, useState } from "react";

type InstallPromptEvent = Event & {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: "accepted" | "dismissed"; platform: string }>;
};

export default function PlatformInstallOptions({ className = "" }: { className?: string }) {
  const [installPrompt, setInstallPrompt] = useState<InstallPromptEvent | null>(null);
  const [help, setHelp] = useState<"android" | "ios" | null>(null);

  useEffect(() => {
    if ("serviceWorker" in navigator) {
      navigator.serviceWorker.register("/sw.js").catch((error) => {
        console.error("YREL service worker registration failed:", error);
      });
    }
    const handlePrompt = (event: Event) => {
      event.preventDefault();
      setInstallPrompt(event as InstallPromptEvent);
    };
    window.addEventListener("beforeinstallprompt", handlePrompt);
    return () => window.removeEventListener("beforeinstallprompt", handlePrompt);
  }, []);

  const installAndroid = async () => {
    if (installPrompt) {
      await installPrompt.prompt();
      await installPrompt.userChoice;
      setInstallPrompt(null);
      return;
    }
    setHelp((current) => current === "android" ? null : "android");
  };

  return (
    <section className={`yrel-platform-install ${className}`} aria-label="Install YREL app">
      <div className="yrel-platform-install-buttons">
        <button type="button" className="yrel-platform-install-button" onClick={installAndroid}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M17.6 9.48 19.44 6.3a.5.5 0 0 0-.87-.5l-1.86 3.22a11.2 11.2 0 0 0-9.42 0L5.43 5.8a.5.5 0 1 0-.87.5L6.4 9.48A9.2 9.2 0 0 0 2.5 17h19a9.2 9.2 0 0 0-3.9-7.52ZM7 13.5a.9.9 0 1 1 0-1.8.9.9 0 0 1 0 1.8Zm10 0a.9.9 0 1 1 0-1.8.9.9 0 0 1 0 1.8ZM5 18h14v1.5a1.5 1.5 0 0 1-1.5 1.5H6.5A1.5 1.5 0 0 1 5 19.5V18Z"/></svg>
          <span><strong>Android</strong><small>Install YREL</small></span>
        </button>
        <button type="button" className="yrel-platform-install-button" onClick={() => setHelp((current) => current === "ios" ? null : "ios")}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M16.37 12.5c.02 2.2 1.93 2.94 1.95 2.95-.02.05-.3 1.04-.99 2.06-.6.9-1.23 1.8-2.22 1.82-.97.02-1.28-.59-2.39-.59-1.1 0-1.45.57-2.36.61-.95.04-1.67-.97-2.27-1.87-1.23-1.8-2.17-5.08-.9-7.3.63-1.1 1.76-1.8 2.98-1.82.93-.02 1.8.65 2.38.65.58 0 1.65-.8 2.78-.68.47.02 1.8.19 2.65 1.43-.07.04-1.58.92-1.61 2.74ZM14.83 6.9c.5-.6.84-1.43.75-2.26-.72.03-1.6.48-2.12 1.08-.46.53-.86 1.37-.75 2.18.8.06 1.62-.4 2.12-1Z"/></svg>
          <span><strong>iPhone / iOS</strong><small>Add to Home Screen</small></span>
        </button>
      </div>
      {help === "android" && <p className="yrel-platform-help">Android: open this website in Chrome, tap ⋮, then choose <b>Install app</b> or <b>Add to Home screen</b>.</p>}
      {help === "ios" && <p className="yrel-platform-help">iPhone: open aveeswa.in in Safari, tap <b>Share</b>, then choose <b>Add to Home Screen</b>.</p>}
      <style jsx>{`
        .yrel-platform-install{width:100%;max-width:760px;margin:22px auto;padding:0 16px;box-sizing:border-box}
        .yrel-platform-install-buttons{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}
        .yrel-platform-install-button{min-height:64px;display:flex;align-items:center;justify-content:center;gap:10px;padding:10px 14px;border:1px solid #f2c9ad;border-radius:16px;background:#fffaf5;color:#e85b00;box-shadow:0 3px 12px rgba(60,35,15,.06);cursor:pointer;text-align:left}
        .yrel-platform-install-button svg{width:25px;height:25px;flex:none}
        .yrel-platform-install-button span{display:flex;flex-direction:column;gap:3px}
        .yrel-platform-install-button strong{font-size:14px;font-weight:800;line-height:1.15}
        .yrel-platform-install-button small{font-size:11px;color:#78685e;font-weight:600}
        .yrel-platform-help{margin:10px 0 0;padding:12px 14px;border:1px solid #f2d7c5;border-radius:12px;background:#fffaf5;color:#57463b;font-size:12px;line-height:1.55}
        @media(max-width:360px){.yrel-platform-install-buttons{gap:8px}.yrel-platform-install-button{padding:9px 8px;gap:7px}.yrel-platform-install-button strong{font-size:12px}}
      `}</style>
    </section>
  );
}
