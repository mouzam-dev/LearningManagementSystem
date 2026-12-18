// Copies the built site (lms-angular/dist) into www/, which Capacitor packs into the app.
// Left out: Learn Arabic's recorded clips (175 MB, streamed from the site), the APK itself,
// and the website's offline service worker.
import { cpSync, existsSync, rmSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const from = fileURLToPath(new URL('../lms-angular/dist/lms-angular/browser', import.meta.url));
const to = fileURLToPath(new URL('./www', import.meta.url));
if (!existsSync(join(from, 'index.html'))) throw new Error(`Build the site first: ${from} has no index.html`);

const skip = ['learn-arabic/audio', 'app', 'ngsw.json', 'ngsw-worker.js', 'safety-worker.js', 'worker-basic.min.js'];
rmSync(to, { recursive: true, force: true });
cpSync(from, to, {
  recursive: true,
  filter: (src) => !skip.includes(relative(from, src).split(sep).join('/')),
});
console.log(`Copied ${from} -> ${to}`);
