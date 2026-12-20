/**
 * Bridge to the native apps (mobile/, Capacitor: Android and iPhone). Inside the app the
 * native shell injects `window.Capacitor` with its plugins; in a normal browser it is absent
 * and every helper here falls back to plain web behaviour. No Capacitor npm package is needed
 * on this side.
 */
interface CapacitorGlobal {
  isNativePlatform(): boolean;
  getPlatform(): string;
  isPluginAvailable(name: string): boolean;
  Plugins: Record<string, any>;
}

function capacitor(): CapacitorGlobal | null {
  const c = (globalThis as { Capacitor?: CapacitorGlobal }).Capacitor;
  return c?.isNativePlatform?.() ? c : null;
}

/** The live site. The app carries its own pages, so server files (APK info, uploads) come from here. */
export const SITE_URL = 'https://duare-shariye.fly.dev';

/** True when running inside the Android or iPhone app. */
export function isNativeApp(): boolean {
  return capacitor() !== null;
}

/** `ios` or `android` inside a native app; `web` in a browser. */
export function nativePlatform(): 'ios' | 'android' | 'web' {
  const platform = capacitor()?.getPlatform?.();
  return platform === 'ios' || platform === 'android' ? platform : 'web';
}

/**
 * App layout (phone header + bottom tabs): always inside the app. In a browser, open any page
 * with ?app=1 to try it (?app=0 to leave); the choice is remembered.
 */
export function isAppMode(): boolean {
  if (isNativeApp()) return true;
  if (typeof location === 'undefined' || typeof localStorage === 'undefined') return false;
  const q = new URLSearchParams(location.search).get('app');
  if (q === '1' || q === '0') localStorage.setItem('app-mode', q);
  return localStorage.getItem('app-mode') === '1';
}

/** A native plugin by name, or null in the browser / when the APK doesn't include it. */
export function nativePlugin<T = any>(name: string): T | null {
  const c = capacitor();
  return c?.isPluginAvailable(name) ? (c.Plugins[name] as T) : null;
}

/**
 * Save a generated file. Browser: normal download. App: the web view can't download blobs,
 * so the file is written to the app's cache and handed to the system share sheet
 * (Save to Files / Drive, WhatsApp, Print, ...).
 */
export async function saveFile(blob: Blob, fileName: string): Promise<void> {
  const fs = nativePlugin('Filesystem');
  const share = nativePlugin('Share');
  if (fs && share) {
    const { uri } = await fs.writeFile({ path: fileName, data: await toBase64(blob), directory: 'CACHE' });
    try {
      await share.share({ title: fileName, files: [uri] });
    } catch {
      // The user closed the share sheet - nothing to do.
    }
    return;
  }
  if (typeof document === 'undefined') return;
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Open an outside site (e.g. a Jitsi class). App: in-app browser tab; browser: new tab. */
export function openExternal(url: string): void {
  const browser = nativePlugin('Browser');
  if (browser) void browser.open({ url });
  else window.open(url, '_blank', 'noopener,noreferrer');
}

function toBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(String(r.result).split(',')[1] ?? '');
    r.onerror = () => reject(r.error);
    r.readAsDataURL(blob);
  });
}
