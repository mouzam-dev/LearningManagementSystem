import { HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { map } from 'rxjs/operators';

import { SITE_URL, isNativeApp } from '../native';

/** Swap every "/uploads/..." string in a JSON answer for the live site's full address. */
export function absoluteUploads(value: unknown): unknown {
  if (typeof value === 'string') return value.startsWith('/uploads/') ? SITE_URL + value : value;
  if (Array.isArray(value)) return value.map(absoluteUploads);
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, absoluteUploads(v)]));
  }
  return value;
}

/**
 * The API gives uploaded files (photos, thumbnails, documents) as "/uploads/..." paths. On the
 * website those resolve against the site; the app carries its own pages, so they need the full address.
 */
export const uploadsInterceptor: HttpInterceptorFn = (req, next) =>
  isNativeApp()
    ? next(req).pipe(map((e) => (e instanceof HttpResponse && e.body ? e.clone({ body: absoluteUploads(e.body) }) : e)))
    : next(req);
