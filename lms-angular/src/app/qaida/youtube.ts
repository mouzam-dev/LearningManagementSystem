/** The few parts of the YouTube IFrame player API this app uses. */
export interface YtPlayer {
  playVideo(): void;
  pauseVideo(): void;
  loadVideoById(videoId: string, startSeconds: number): void;
  seekTo(seconds: number, allowSeekAhead: boolean): void;
  setPlaybackRate(rate: number): void;
  getCurrentTime(): number;
  destroy(): void;
}

interface YtApi {
  Player: new (el: HTMLElement, options: object) => YtPlayer;
}
type YtWindow = Window & { YT?: YtApi; onYouTubeIframeAPIReady?: () => void };

const PLAYING = 1;
const BUFFERING = 3;
let api: Promise<YtApi> | null = null;

function loadApi(): Promise<YtApi> {
  return (api ??= new Promise<YtApi>((resolve, reject) => {
    const w = window as YtWindow;
    w.onYouTubeIframeAPIReady = () => resolve(w.YT!);
    const script = document.createElement('script');
    script.src = 'https://www.youtube.com/iframe_api';
    script.onerror = () => {
      script.remove();
      api = null; // so the next tap tries again
      reject(new Error('YouTube did not load'));
    };
    document.head.append(script);
  }));
}

/** Puts a player for `videoId` inside `box`; resolves once it accepts commands. */
export async function createPlayer(
  box: HTMLElement, videoId: string, onPlaying: (playing: boolean) => void, onError: () => void,
): Promise<YtPlayer> {
  const yt = await loadApi();
  // The API replaces the element it is given, so hand it one Angular does not own.
  const slot = document.createElement('div');
  box.replaceChildren(slot);
  return new Promise((resolve) => {
    const player = new yt.Player(slot, {
      width: '100%',
      height: '100%',
      videoId,
      host: 'https://www.youtube-nocookie.com',
      playerVars: { playsinline: 1, controls: 0, disablekb: 1, rel: 0 },
      events: {
        onReady: () => resolve(player),
        onStateChange: (e: { data: number }) => {
          if (e.data !== BUFFERING) onPlaying(e.data === PLAYING);
        },
        onError,
      },
    });
  });
}
