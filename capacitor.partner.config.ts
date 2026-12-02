import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "com.yrel.partner",
  appName: "YREL Partner",
  webDir: "www",
  server: { url: "https://aveeswa.in/partner", androidScheme: "https", cleartext: false },
  backgroundColor: "#FFF8F0",
  plugins: {
    SplashScreen: { launchShowDuration: 1800, launchAutoHide: true, launchFadeOutDuration: 250, backgroundColor: "#FFF8F0", showSpinner: false }
  },
  android: { allowMixedContent: false }
};
export default config;
