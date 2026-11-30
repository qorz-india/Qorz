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
  backgroundColor: '#FFF4EC',
  plugins: {
    SplashScreen: {
      launchShowDuration: 2000,
      launchAutoHide: true,
      launchFadeOutDuration: 300,
      backgroundColor: '#FFF4EC',
      showSpinner: false,
    },
  },
  android: {
    allowMixedContent: false,
  },
};

export default config;
