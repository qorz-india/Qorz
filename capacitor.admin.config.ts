import type { CapacitorConfig } from "@capacitor/cli";

// Temporary migration bridge. Replace with a verified local Admin UI bundle
// before removing server.url; the current www directory is only a placeholder.
const config: CapacitorConfig = {
  appId: "com.yrel.hero",
  appName: "QORZ Admin",
  webDir: "www",
  server: { url: "https://aveeswa.in/admin", androidScheme: "https", cleartext: false },
  backgroundColor: "#FFF8F0",
  plugins: {
    SplashScreen: { launchShowDuration: 1800, launchAutoHide: true, launchFadeOutDuration: 250, backgroundColor: "#FFF8F0", showSpinner: false }
  },
  android: { allowMixedContent: false }
};
export default config;
