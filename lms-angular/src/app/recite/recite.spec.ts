import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { provideRouter } from '@angular/router';

import { LessonStore } from './lessons';
import { Microphone } from './microphone';
import { RecitePage } from './recite';
import { Heard } from './recite.service';

const wait = (ms: number) => new Promise((done) => setTimeout(done, ms));

describe('RecitePage', () => {
  let page: ComponentFixture<RecitePage>;
  let http: HttpTestingController;
  let buzz: jasmine.Spy;

  const click = (text: string) =>
    [...(page.nativeElement as HTMLElement).querySelectorAll('button')].find((b) => b.textContent!.includes(text))!.click();

  async function reciting(): Promise<void> {
    click('Recite');
    http.expectOne((r) => r.url.endsWith('/recite/start')).flush({ id: 7 });
    await wait(0);
  }

  /** Waits for the next piece of sound to be sent and answers it. */
  async function answer(heard: Partial<Heard>): Promise<void> {
    await wait(350);
    http.expectOne((r) => r.url.endsWith('/recite/feed')).flush({ done: 0, at: 0, words: [], ...heard });
    await wait(0);
    page.detectChanges();
  }

  beforeEach(async () => {
    spyOn(Microphone.prototype, 'open').and.resolveTo();
    spyOn(Microphone.prototype, 'take').and.callFake(() => ({ sound: new Blob(['x']), level: 0.2 }));
    buzz = spyOn(Microphone.prototype, 'buzzAndClose');
    TestBed.configureTestingModule({ imports: [RecitePage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    page = TestBed.createComponent(RecitePage);
    page.componentRef.setInput('surah', '112');
    page.detectChanges();
    http.match((r) => r.url.includes('api.quran.com')).forEach((r) => r.flush({ chapters: [] }));
    http.expectOne((r) => r.url.endsWith('/recite/ayat')).flush([['a', 'b'], ['c']]);
    await wait(0);
    page.detectChanges();
  });

  it('stops with the buzzer at a mistake and goes on from that word', async () => {
    await reciting();
    await answer({ state: 'listening', at: 1, words: [{ index: 0, word: 'a', level: 'ok', notes: [] }] });
    expect(buzz).not.toHaveBeenCalled();

    await answer({ state: 'mistake', done: 1, words: [{ index: 1, word: 'b', level: 'likely', notes: ['wrong vowel'] }] });
    expect(buzz).toHaveBeenCalledTimes(1);
    expect(page.nativeElement.textContent).toContain('Mistake · ayah 1');
    await wait(350);
    http.expectNone((r) => r.url.endsWith('/recite/feed')); // no longer listening

    click('Try again');
    expect(http.expectOne((r) => r.url.endsWith('/recite/start')).request.params.get('word')).toBe('1');
  });

  it('finishes without the buzzer', async () => {
    await reciting();
    await answer({ state: 'finished', done: 3, words: [{ index: 2, word: 'c', level: 'ok', notes: [] }] });
    expect(buzz).not.toHaveBeenCalled();
    expect(page.nativeElement.textContent).toContain('No mistakes heard');
  });
});

describe('RecitePage in a lesson', () => {
  let page: ComponentFixture<RecitePage>;
  let http: HttpTestingController;
  let store: LessonStore;
  let id: string;

  async function answer(heard: Partial<Heard>): Promise<void> {
    await wait(350);
    http.expectOne((r) => r.url.endsWith('/recite/feed')).flush({ done: 0, at: 0, words: [], ...heard });
    await wait(0);
    page.detectChanges();
  }

  beforeEach(async () => {
    localStorage.removeItem('quranLessons.guest');
    spyOn(Microphone.prototype, 'open').and.resolveTo();
    spyOn(Microphone.prototype, 'take').and.callFake(() => ({ sound: new Blob(['x']), level: 0.2 }));
    spyOn(Microphone.prototype, 'buzzAndClose');
    TestBed.configureTestingModule({ imports: [RecitePage], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(LessonStore);
    store.setTrack('hifz', { surah: 112, ayah: 1, words: 50 });
    id = store.add('hifz', 112, 1, 1, 2).id;
    page = TestBed.createComponent(RecitePage);
    page.componentRef.setInput('lesson', id);
    page.componentRef.setInput('memorize', true);
    page.detectChanges();
    http.match((r) => r.url.includes('api.quran.com')).forEach((r) => r.flush({ chapters: [] }));
    http.expectOne((r) => r.url.endsWith('/recite/ayat')).flush([['a', 'b'], ['c']]);
    await wait(0);
    page.detectChanges();
  });

  afterEach(() => localStorage.removeItem('quranLessons.guest'));

  it('ends at the lesson\'s last ayah and keeps its score, a stop counting as a wrong word', async () => {
    expect(store.track('hifz')).toEqual({ surah: 112, ayah: 2, words: 50 });
    page.componentInstance.recite();
    http.expectOne((r) => r.url.endsWith('/recite/start')).flush({ id: 7 });
    await wait(0);
    await answer({ state: 'mistake', done: 1, words: [{ index: 1, word: 'b', level: 'likely', notes: [] }] });
    page.componentInstance.goOn();
    http.expectOne((r) => r.url.endsWith('/recite/start')).flush({ id: 8 });
    await wait(0);
    // The checker would go on into ayah 2; the lesson stops after ayah 1.
    await answer({ state: 'listening', done: 2, at: 2, words: [{ index: 1, word: 'b', level: 'ok', notes: [] }] });
    expect(page.componentInstance.state()).toBe('finished');
    expect(store.lesson(id)!.attempts.map((a) => a.score)).toEqual([0.5]);
    expect(page.nativeElement.textContent).toContain('Not passed yet: 50%');
  });
});
