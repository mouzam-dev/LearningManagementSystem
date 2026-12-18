/** The Kaaba, Makkah. */
export const KAABA = { lat: 21.422487, lng: 39.826206 };

const rad = (d: number) => (d * Math.PI) / 180;

/** Great-circle direction from a place to the Kaaba, degrees clockwise from true north (0-360). */
export function qiblaBearing(lat: number, lng: number): number {
  const p1 = rad(lat), p2 = rad(KAABA.lat), dl = rad(KAABA.lng - lng);
  const x = Math.sin(dl) * Math.cos(p2);
  const y = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
  return ((Math.atan2(x, y) * 180) / Math.PI + 360) % 360;
}

/** Distance in km between two points (haversine). */
export function distanceKm(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const p1 = rad(lat1), p2 = rad(lat2), dp = p2 - p1, dl = rad(lng2 - lng1);
  const a = Math.sin(dp / 2) ** 2 + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) ** 2;
  return 2 * 6371.0088 * Math.asin(Math.sqrt(a));
}

/** Smallest signed turn (-180..180) from heading to target: positive = turn right. */
export function turnTo(heading: number, target: number): number {
  return ((target - heading + 540) % 360) - 180;
}

/** The phone's current position, as a promise. */
export function currentPosition(): Promise<GeolocationPosition> {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) return reject(new Error('unsupported'));
    navigator.geolocation.getCurrentPosition(resolve, reject, { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 });
  });
}

/** A friendly message for a location error. */
export function locationError(e: unknown): string {
  const code = (e as GeolocationPositionError)?.code;
  if (code === 1) return 'Location is turned off for this app. Allow location in your phone settings, then try again.';
  if (code === 3) return 'Finding your location took too long. Check that location is on and try again.';
  if ((e as Error)?.message === 'unsupported') return 'This device cannot share its location.';
  return 'Your location could not be found. Try again outdoors or with Wi-Fi on.';
}
