import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { DomSanitizer } from '@angular/platform-browser';

/**
 * In the app, Learn Arabic and Salah (separate pages under public/) open inside the app frame,
 * between the app header and the bottom tabs, instead of replacing the whole screen.
 */
@Component({
  selector: 'app-embed',
  standalone: true,
  template: `
    <iframe [src]="src()" [title]="title" allow="autoplay; microphone"
            class="block w-full border-0 bg-surface"
            style="height: calc(100dvh - 3.5rem - var(--safe-top) - 60px - var(--safe-bottom))"></iframe>
  `,
  host: { class: 'block -mb-24' },
})
export class EmbedPage {
  private readonly route = inject(ActivatedRoute);
  private readonly sanitizer = inject(DomSanitizer);
  readonly title = this.route.snapshot.data['title'] as string;
  // Only our own same-site pages, set in the route table.
  readonly src = computed(() => this.sanitizer.bypassSecurityTrustResourceUrl(this.route.snapshot.data['src'] as string));
}
