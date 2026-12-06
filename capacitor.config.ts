import type { CapacitorConfig } from '@capacitor/cli';

// Keep the existing remote URL only as a temporary migration bridge.
// Remove server.url only after the real QORZ customer UI is built into webDir
// and verified locally; www/index.html is currently only a placeholder.
const config: CapacitorConfig = {
  appId: 'com.yrel.app',
  appName: 'QORZ Customer',
  webDir: 'www',
  server: {
    url: 'https://qorz.in',
    androidScheme: 'https',
    cleartext: false,
  },
  backgroundColor: '#FFF8F0',
  plugins: {
    SplashScreen: {
      launchShowDuration: 1500,
      launchAutoHide: true,
      launchFadeOutDuration: 300,
      backgroundColor: '#FFF8F0',
      showSpinner: false,
    },
  },
  android: {
    allowMixedContent: false,
  },
};

export default config;
