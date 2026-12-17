// Passes the microphone's sound to the page as 16-bit samples.
const WORKLET = `registerProcessor('mic', class extends AudioWorkletProcessor {
  process([input]) { if (input[0]) this.port.postMessage(Int16Array.from(input[0], (v) => Math.max(-1, Math.min(1, v)) * 32767)); return true; }
})`;

/** The microphone at 16 kHz, kept in memory until `take()`. The same audio context sounds the buzzer. */
export class Microphone {
  private chunks: Int16Array<ArrayBuffer>[] = [];
  private stream?: MediaStream;
  private readonly context = new AudioContext({ sampleRate: 16000 });

  /** Rejects when the browser or the person does not allow the microphone. */
  async open(): Promise<void> {
    try {
      // The browser's voice clean-up changes the sound of the letters, so it stays off.
      this.stream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: true },
      });
      const url = URL.createObjectURL(new Blob([WORKLET], { type: 'text/javascript' }));
      await this.context.audioWorklet.addModule(url);
      URL.revokeObjectURL(url);
      const node = new AudioWorkletNode(this.context, 'mic');
      node.port.onmessage = (e) => this.chunks.push(e.data);
      this.context.createMediaStreamSource(this.stream).connect(node);
      await this.context.resume();
    } catch (e) {
      this.close();
      throw e;
    }
  }

  /** The sound since the last call, or null when there is none. */
  take(): { sound: Blob; level: number } | null {
    if (!this.chunks.length) return null;
    const chunks = this.chunks;
    this.chunks = [];
    const loudest = chunks.reduce((max, c) => c.reduce((m, v) => Math.max(m, Math.abs(v)), max), 0);
    return { sound: new Blob(chunks), level: loudest / 32767 };
  }

  close(): void {
    this.stream?.getTracks().forEach((t) => t.stop());
    if (this.context.state !== 'closed') void this.context.close();
  }

  /** Stops listening with a loud, rough "wrong answer" buzz, and a vibration on phones. */
  buzzAndClose(): void {
    this.stream?.getTracks().forEach((t) => t.stop());
    navigator.vibrate?.([250, 100, 250]);
    const { context } = this;
    const volume = context.createGain();
    volume.connect(context.destination);
    const start = context.currentTime + 0.02;
    const end = start + 0.7;
    volume.gain.setValueAtTime(0.45, start);
    volume.gain.setValueAtTime(0.45, end - 0.05);
    volume.gain.linearRampToValueAtTime(0, end);
    // Two notes slightly apart beat against each other: that is what makes it a buzzer and not a beep.
    for (const pitch of [155, 164]) {
      const tone = context.createOscillator();
      tone.type = 'sawtooth';
      tone.frequency.value = pitch;
      tone.connect(volume);
      tone.start(start);
      tone.stop(end);
    }
    setTimeout(() => this.close(), 900);
  }
}
