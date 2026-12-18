export const environment = {
  production: true,
  // Inside the app the pages are packed in the APK, so the API is on the live site.
  apiUrl: (globalThis as { Capacitor?: unknown }).Capacitor ? 'https://duare-shariye.fly.dev/api' : '/api',
  libraryAi: false,
};
