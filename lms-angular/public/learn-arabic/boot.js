// Starts the embedded Learn Arabic app inside the LMS: requires the site login, loads the course from
// our API into window.CATALOG (the format app.js expects), seeds this user's best scores from the
// server, then runs app.js. Quiz results are saved back to the server by saveScore() in app.js.
(async () => {
  // Dev runs the Angular dev server (4201) and the API (5116) separately; production serves both from one origin.
  // Android app (https://localhost, no port) / iPhone app (capacitor://): pages are packed in the app.
  const inApp = location.protocol === 'capacitor:' || (location.hostname === 'localhost' && !location.port);
  const API = location.port === '4201' ? 'http://localhost:5116/api' : inApp ? 'https://duare-shariye.fly.dev/api' : '/api';
  const read = (k) => { try { return localStorage.getItem(k); } catch { return null; } };
  const write = (k, v) => { try { localStorage.setItem(k, v); } catch { /* storage blocked: app still runs */ } };
  const toLogin = () => (top || self).location.replace('/login?returnUrl=' + encodeURIComponent('/arabic'));
  const fail = (msg) => { document.getElementById('app').innerHTML = `<p style="padding:24px">${msg}</p>`; };

  const token = read('lms.accessToken');
  if (!token) return toLogin();

  const get = (path) => fetch(API + path, { headers: { Authorization: 'Bearer ' + token } });
  let catalog, progress;
  try {
    [catalog, progress] = await Promise.all([get('/arabic/catalog'), get('/arabic/progress')]);
  } catch {
    return fail('Could not reach the server. Please check your connection and reload.');
  }
  if (catalog.status === 401 || progress.status === 401) return toLogin();
  if (!catalog.ok) return fail('The course could not be loaded. Please reload the page.');

  window.CATALOG = await catalog.json();
  // The API sends [] for a lesson without dialogue or words; app.js treats any array as "has a section",
  // so empty ones would show an empty Dialogue / New words section. Drop them, as the original data did.
  for (const b of window.CATALOG) for (const u of b.units) for (const l of u.lessons)
    for (const k of ['dialogue', 'vocab']) if (Array.isArray(l[k]) && !l[k].length) delete l[k];
  const rows = progress.ok ? await progress.json() : [];
  // app.js keys scores as "<unitId>-<lesson>", with "test" for the unit test (lesson 0 on the server).
  write('la.scores', JSON.stringify(Object.fromEntries(
    rows.map((r) => [`${r.unitId}-${r.lessonNumber || 'test'}`, r.bestScore]))));
  // First visit: follow the site's light/dark choice; afterwards the app's own theme button decides.
  const siteTheme = read('lms.theme');
  if (read('la.theme') == null && siteTheme) write('la.theme', JSON.stringify(siteTheme));

  window.LMS = { api: API, token, home: '/' };

  // Visit tracking for the admin Analytics page: one page view per Learn Arabic screen.
  let visitor = read('lms.visitorId');
  if (!visitor) { visitor = crypto.randomUUID(); write('lms.visitorId', visitor); }
  const SCREENS = { '': 'home', b: 'book', u: 'unit', l: 'lesson', q: 'quiz', words: 'words', search: 'search' };
  const track = () => fetch(API + '/analytics/pageview', {
    method: 'POST', keepalive: true,
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
    body: JSON.stringify({ visitorId: visitor, path: '/learn-arabic/' + (SCREENS[location.hash.slice(2).split('/')[0]] || 'other') }),
  }).catch(() => {});
  track();
  addEventListener('hashchange', track);
  const s = document.createElement('script');
  s.src = 'app.js?v=lms2';
  document.body.appendChild(s);
})();
