import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.yrel.app',
  appName: 'YREL',
  webDir: 'www',
  server: {
    url: 'https://aveeswa.in',
    androidScheme: 'https',
    cleartext: false,
  },
  backgroundColor: '#FF6B00',
  plugins: {
    SplashScreen: {
      launchShowDuration: 2000,
      launchAutoHide: true,
      launchFadeOutDuration: 300,
      backgroundColor: '#FF6B00',
      showSpinner: false,
    },
  },
  android: {
    allowMixedContent: false,
  },
};

export default config;
