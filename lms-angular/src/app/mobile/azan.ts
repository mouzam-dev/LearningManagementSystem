import { nativePlugin } from '../core/native';

export const AZAN = 'prayer.azan';
const DAYS = 7;
const FIRST_ID = 1000;
const SALAWAT = ['fajr', 'dhuhr', 'asr', 'maghrib', 'isha'] as const;
const NAMES: Record<(typeof SALAWAT)[number], string> = { fajr: 'Fajr', dhuhr: 'Dhuhr', asr: 'Asr', maghrib: 'Maghrib', isha: 'Isha' };

/** Is the azan on? Default on. */
export const azanOn = () => localStorage.getItem(AZAN) !== 'off';

/** The alarms for the next week: one per prayer, from `times(day)`. Pure, so it is tested without a phone. */
export function azanAlarms(times: (day: Date) => Record<(typeof SALAWAT)[number], Date>, from: Date, place: string) {
  const alarms = [];
  for (let d = 0; d < DAYS; d++) {
    const day = new Date(from.getFullYear(), from.getMonth(), from.getDate() + d, 12);
    const t = times(day);
    for (const key of SALAWAT) {
      if (t[key].getTime() <= from.getTime()) continue;
      alarms.push({
        id: FIRST_ID + d * 10 + SALAWAT.indexOf(key),
        title: `${NAMES[key]} — time for prayer`,
        body: place || 'Prayer time',
        channelId: 'azan',
        schedule: { at: t[key], allowWhileIdle: true },
      });
    }
  }
  return alarms;
}

/**
 * Sets the phone to play the azan at each prayer time for the next week (the app renews it each time it
 * opens). In a browser, or with the azan off, it only clears old alarms.
 * shortcut: unopened for over a week, the azan stops; add a daily background job if users ask.
 */
export async function scheduleAzan(times: (day: Date) => Record<(typeof SALAWAT)[number], Date>, place: string): Promise<boolean> {
  const n = nativePlugin('LocalNotifications');
  if (!n) return false;
  const old = (await n.getPending()).notifications.filter((p: { id: number }) => p.id >= FIRST_ID && p.id < FIRST_ID + 100);
  if (old.length) await n.cancel({ notifications: old.map((p: { id: number }) => ({ id: p.id })) });
  if (!azanOn()) return true;
  if ((await n.requestPermissions()).display !== 'granted') return false;
  await n.createChannel({ id: 'azan', name: 'Azan', description: 'The call to prayer at each prayer time', importance: 5, sound: 'azan.mp3', visibility: 1, vibration: true });
  await n.schedule({ notifications: azanAlarms(times, new Date(), place) });
  return true;
}
