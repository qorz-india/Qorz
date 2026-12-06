import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.qorz.customer',
  appName: 'QORZ Customer',
  webDir: 'www',
  server: {
    url: 'https://aveeswa.in',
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
