import { AfterViewInit, Component, ElementRef, OnDestroy, signal, viewChild } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import type * as Leaflet from 'leaflet';

import { environment } from '../../environments/environment';
import { openExternal } from '../core/native';
import { currentPosition, distanceKm, locationError } from './geo';

export interface Mosque { id: string; name: string; arabic: string; address: string; lat: number; lng: number; km: number }

interface DawaPlace { id: string; name: string; address: string; lat: number; lng: number }

interface OsmElement { type: string; id: number; lat?: number; lon?: number; center?: { lat: number; lon: number }; tags?: Record<string, string> }

/** Turn an OpenStreetMap answer into a list of mosques, nearest first. */
export function toMosques(elements: OsmElement[], lat: number, lng: number): Mosque[] {
  return elements
    .map((e) => {
      const p = e.center ?? { lat: e.lat!, lon: e.lon! };
      const t = e.tags ?? {};
      const name = t['name:en'] || t['name'] || 'Mosque';
      return {
        id: `${e.type}/${e.id}`,
        name,
        arabic: t['name:ar'] && t['name:ar'] !== name ? t['name:ar'] : '',
        address: [t['addr:housenumber'], t['addr:street'], t['addr:city'] ?? t['addr:suburb']].filter(Boolean).join(', '),
        lat: p.lat, lng: p.lon,
        km: distanceKm(lat, lng, p.lat, p.lon),
      };
    })
    .filter((m) => Number.isFinite(m.lat) && Number.isFinite(m.lng))
    .sort((a, b) => a.km - b.km);
}

/** Free public OpenStreetMap search servers; the first is often busy, so try the next. */
const OVERPASS = [
  'https://overpass-api.de/api/interpreter',
  'https://overpass.private.coffee/api/interpreter',
  'https://maps.mail.ru/osm/tools/overpass/api/interpreter',
];

let overpassFailedAt = 0;

async function findMosques(lat: number, lng: number, radiusM: number): Promise<OsmElement[]> {
  const q = `[out:json][timeout:20];nwr["amenity"="place_of_worship"]["religion"="muslim"](around:${radiusM},${lat},${lng});out center 60;`;
  let last: unknown;
  // All busy a moment ago: go straight to the fallback rather than waiting on each again.
  if (Date.now() - overpassFailedAt > 300_000) {
    // Ask every server at once and take the first good answer: one is often slow or busy.
    const stop = new AbortController();
    try {
      const found = await Promise.any(OVERPASS.map(async (url) => {
        const res = await fetch(url, { method: 'POST', body: new URLSearchParams({ data: q }), signal: AbortSignal.any([stop.signal, AbortSignal.timeout(9000)]) });
        if (!res.ok) throw new Error(`overpass ${res.status}`);
        // A busy server can answer 200 with an error page instead of JSON; json() then throws.
        return ((await res.json()) as { elements: OsmElement[] }).elements;
      }));
      stop.abort();
      return found;
    } catch (e) {
      last = e;
      overpassFailedAt = Date.now();
    }
  }
  try {
    return await searchByName(lat, lng, radiusM);
  } catch (e) {
    throw last ?? e;
  }
}

export const MOSQUE_NAME = /mosque|masjid|masjed|mesjid|musall|jami|jama|islamic|muslim|camii|mescit|مسجد|جامع|مصلى|مصلي/i;

interface NominatimHit { osm_type: string; osm_id: number; lat: string; lon: string; name: string; category: string; type: string }

/**
 * Fallback when every search server is busy: OpenStreetMap's place search (Nominatim), by the
 * words mosques are usually named with. Finds fewer than the search above.
 */
async function searchByName(lat: number, lng: number, radiusM: number): Promise<OsmElement[]> {
  const d = radiusM / 111_000;
  const box = [lng - d * 1.5, lat + d, lng + d * 1.5, lat - d].map((n) => n.toFixed(4)).join(',');
  const seen = new Map<string, OsmElement>();
  for (const word of ['mosque', 'masjid', 'مسجد']) {
    const url = `https://nominatim.openstreetmap.org/search?format=jsonv2&bounded=1&limit=40&viewbox=${box}&q=${encodeURIComponent(word)}`;
    const res = await fetch(url, { signal: AbortSignal.timeout(9000) });
    if (!res.ok) throw new Error(`nominatim ${res.status}`);
    for (const h of (await res.json()) as NominatimHit[]) {
      // This search can't filter by religion, so keep only names that say mosque.
      if (h.category !== 'amenity' || h.type !== 'place_of_worship' || !MOSQUE_NAME.test(h.name)) continue;
      seen.set(`${h.osm_type}/${h.osm_id}`, { type: h.osm_type, id: h.osm_id, lat: +h.lat, lon: +h.lon, tags: { name: h.name } });
    }
  }
  return [...seen.values()];
}

/** Dawa / Jaliyat centres from our server (Google Places, cached there), nearest first. */
async function findDawa(lat: number, lng: number): Promise<Mosque[]> {
  const res = await fetch(`${environment.apiUrl}/places/dawa?lat=${lat}&lng=${lng}`, { signal: AbortSignal.timeout(15000) });
  if (!res.ok) throw new Error(`dawa ${res.status}`);
  return ((await res.json()) as DawaPlace[])
    .map((p) => ({ ...p, arabic: '', km: distanceKm(lat, lng, p.lat, p.lng) }))
    .sort((a, b) => a.km - b.km);
}

@Component({
  selector: 'app-mosques',
  standalone: true,
  imports: [DecimalPipe],
  template: `
    <div class="px-4 pt-4">
      <div class="mb-3 grid grid-cols-2 gap-1 rounded-2xl border border-line bg-surface p-1 text-sm font-semibold">
        <button type="button" (click)="show('mosque')" class="min-h-10 rounded-xl" [class]="kind() === 'mosque' ? 'bg-accent-600 text-white' : 'text-ink'">Mosques</button>
        <button type="button" (click)="show('dawa')" class="min-h-10 rounded-xl" [class]="kind() === 'dawa' ? 'bg-primary-600 text-white' : 'text-ink'">Dawa centres</button>
      </div>
      <div class="relative h-64 overflow-hidden rounded-3xl border border-line bg-accent-50 dark:bg-accent-900/20">
        <div #map class="h-full w-full"></div>
        @if (status() !== 'ready') {
          <div class="absolute inset-0 z-[500] flex flex-col items-center justify-center gap-3 bg-surface/80 p-6 text-center text-sm text-ink">
            @if (status() === 'error') {
              <p>{{ error() }}</p>
              <button type="button" (click)="load()" class="rounded-xl bg-primary-600 px-5 py-2.5 font-semibold text-white">Try again</button>
            } @else {
              <p class="text-muted">{{ status() === 'locating' ? 'Finding your location…' : kind() === 'dawa' ? 'Looking for Dawa centres near you…' : 'Looking for mosques near you…' }}</p>
            }
          </div>
        }
      </div>

      @if (status() === 'ready') {
        @if (mosques().length === 0) {
          <p class="mt-6 text-center text-muted">{{ kind() === 'dawa' ? 'No Dawa centres found near you yet.' : 'No mosques found within 10 km on OpenStreetMap.' }}</p>
        }
        <ul class="mt-3 divide-y divide-line rounded-2xl border border-line bg-surface px-3.5 shadow-sm">
          @for (m of mosques(); track m.id) {
            <li class="flex items-center gap-3 py-3" [class.bg-primary-50]="m.id === selected()">
              <button type="button" class="flex min-w-0 flex-1 items-center gap-3 text-left" (click)="select(m)">
                <span class="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl"
                      [class]="kind() === 'dawa' ? 'bg-primary-100 text-primary-700 dark:bg-primary-900/40 dark:text-primary-300' : 'bg-accent-50 text-accent-700 dark:bg-accent-900/40 dark:text-accent-300'">
                  @if (kind() === 'dawa') {
                    <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 21h18M5 21V8l7-5 7 5v13M9 21v-5h6v5M9 11h6"/></svg>
                  } @else {
                    <svg class="h-5 w-5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M5 21v-8a7 7 0 0 1 14 0v8zM12 6V3M10 21v-3a2 2 0 0 1 4 0v3M2 21h20"/></svg>
                  }
                </span>
                <span class="min-w-0">
                  <span class="block truncate font-semibold text-ink">{{ m.name }}</span>
                  @if (m.arabic) { <span class="font-ar block truncate text-sm text-muted" dir="rtl" lang="ar">{{ m.arabic }}</span> }
                  @else if (m.address) { <span class="block truncate text-sm text-muted">{{ m.address }}</span> }
                </span>
              </button>
              <div class="shrink-0 text-right">
                <div class="text-sm font-bold text-accent-700 dark:text-accent-300">{{ m.km < 1 ? (m.km * 1000 | number: '1.0-0') + ' m' : (m.km | number: '1.1-1') + ' km' }}</div>
                <button type="button" (click)="directions(m)" class="text-xs font-semibold text-primary-700 dark:text-primary-300">Directions</button>
              </div>
            </li>
          }
        </ul>
        <p class="mt-3 text-center text-xs text-subtle">{{ kind() === 'dawa' ? 'Dawa and Jaliyat centres from Google Maps.' : 'Mosque data © OpenStreetMap contributors. A mosque missing? Anyone can add it at openstreetmap.org.' }}</p>
      }
    </div>
  `,
})
export class MosquesPage implements AfterViewInit, OnDestroy {
  private readonly mapEl = viewChild.required<ElementRef<HTMLDivElement>>('map');
  readonly kind = signal<'mosque' | 'dawa'>('mosque');
  readonly status = signal<'locating' | 'searching' | 'ready' | 'error'>('locating');
  readonly error = signal('');
  readonly mosques = signal<Mosque[]>([]);
  readonly selected = signal('');
  private L: typeof Leaflet | null = null;
  private map: Leaflet.Map | null = null;
  private markers = new Map<string, Leaflet.Marker>();
  private here: { lat: number; lng: number } | null = null;
  private lists: Partial<Record<'mosque' | 'dawa', Mosque[]>> = {};

  ngAfterViewInit(): void {
    void this.load();
  }

  ngOnDestroy(): void {
    this.map?.remove();
  }

  show(kind: 'mosque' | 'dawa'): void {
    if (kind === this.kind()) return;
    this.kind.set(kind);
    this.selected.set('');
    void this.load();
  }

  async load(): Promise<void> {
    const kind = this.kind();
    if (!this.here) {
      this.status.set('locating');
      try {
        const { coords } = await currentPosition();
        // ~100 m precision is enough to find mosques, and is all that leaves the phone.
        this.here = { lat: Math.round(coords.latitude * 1000) / 1000, lng: Math.round(coords.longitude * 1000) / 1000 };
      } catch (e) {
        this.error.set(locationError(e));
        this.status.set('error');
        return;
      }
    }
    const { lat, lng } = this.here;
    this.status.set('searching');
    try {
      let list = this.lists[kind];
      if (!list) {
        if (kind === 'dawa') {
          list = await findDawa(lat, lng);
        } else {
          list = toMosques(await findMosques(lat, lng, 3000), lat, lng);
          if (list.length < 3) list = toMosques(await findMosques(lat, lng, 10000), lat, lng);
        }
        this.lists[kind] = list = list.slice(0, 30);
      }
      if (kind !== this.kind()) return; // switched meanwhile
      this.mosques.set(list);
      this.status.set('ready');
    } catch (e) {
      console.error('Place search failed', e);
      if (kind !== this.kind()) return;
      this.error.set(`The ${kind === 'dawa' ? 'Dawa centre' : 'mosque'} list could not be loaded. Check your internet and try again.`);
      this.status.set('error');
      return;
    }
    // The list is what matters: a map that fails to draw must not hide it.
    await this.drawMap(lat, lng).catch((e) => console.error('Map failed', e));
  }

  private async drawMap(lat: number, lng: number): Promise<void> {
    // Leaflet is an old-style module: some web views hand it over wrapped in `default`.
    if (!this.L) {
      const mod = (await import('leaflet')) as typeof Leaflet & { default?: typeof Leaflet };
      this.L = mod.default ?? mod;
    }
    const L = this.L;
    this.map?.remove();
    this.markers.clear();
    const map = (this.map = L.map(this.mapEl().nativeElement, { zoomControl: false, attributionControl: true }));
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
    }).addTo(map);
    L.circleMarker([lat, lng], { radius: 8, color: '#fff', weight: 3, fillColor: '#3b82f6', fillOpacity: 1 }).addTo(map);
    const pin = L.divIcon({
      className: '',
      iconSize: [28, 34],
      iconAnchor: [14, 34],
      html: `<svg width="28" height="34" viewBox="0 0 28 34"><path d="M14 33C5 23 1 18 1 12a13 13 0 0 1 26 0c0 6-4 11-13 21z" fill="${this.kind() === 'dawa' ? '#bd8e26' : '#1f6438'}" stroke="#fff" stroke-width="2"/><path d="M8 14h12M14 6v3" stroke="${this.kind() === 'dawa' ? '#fff' : '#ebd6a1'}" stroke-width="2" stroke-linecap="round"/></svg>`,
    });
    for (const m of this.mosques()) {
      this.markers.set(m.id, L.marker([m.lat, m.lng], { icon: pin, title: m.name }).addTo(map).bindPopup(m.name).on('click', () => this.selected.set(m.id)));
    }
    const near = this.mosques().slice(0, 6).map((m) => [m.lat, m.lng] as [number, number]);
    map.fitBounds(L.latLngBounds([[lat, lng], ...near]).pad(0.15), { maxZoom: 16 });
  }

  select(m: Mosque): void {
    this.selected.set(m.id);
    this.map?.flyTo([m.lat, m.lng], 17, { duration: 0.6 });
    this.markers.get(m.id)?.openPopup();
  }

  directions(m: Mosque): void {
    const ios = /iPhone|iPad|iPod/.test(navigator.userAgent);
    openExternal(ios
      ? `https://maps.apple.com/?daddr=${m.lat},${m.lng}&dirflg=${m.km < 2 ? 'w' : 'd'}`
      : `https://www.google.com/maps/dir/?api=1&destination=${m.lat},${m.lng}&travelmode=${m.km < 2 ? 'walking' : 'driving'}`);
  }
}
