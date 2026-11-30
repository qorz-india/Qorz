import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "com.yrel.hero",
  appName: "YREL Hero",
  webDir: "www",
  server: { url: "https://aveeswa.in/admin", androidScheme: "https", cleartext: false },
  backgroundColor: "#FFF4EC",
  plugins: {
    SplashScreen: { launchShowDuration: 1800, launchAutoHide: true, launchFadeOutDuration: 250, backgroundColor: "#FFF4EC", showSpinner: false }
  },
  android: { allowMixedContent: false }
};
export default config;
