type Tone = { frequency: number; durationMs: number; pauseMs?: number };

function playPattern(tones: Tone[]): void {
  if (typeof window === 'undefined') {
    return;
  }

  const AudioContextCtor =
    window.AudioContext || (window as Window & { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!AudioContextCtor) {
    return;
  }

  try {
    const context = new AudioContextCtor();
    const startAt = context.currentTime;
    let offset = 0;

    for (const tone of tones) {
      const oscillator = context.createOscillator();
      const gain = context.createGain();
      const start = startAt + offset;
      const end = start + tone.durationMs / 1000;

      oscillator.type = 'sine';
      oscillator.frequency.setValueAtTime(tone.frequency, start);
      gain.gain.setValueAtTime(0.0001, start);
      gain.gain.exponentialRampToValueAtTime(0.22, start + 0.015);
      gain.gain.exponentialRampToValueAtTime(0.0001, end);
      oscillator.connect(gain);
      gain.connect(context.destination);
      oscillator.start(start);
      oscillator.stop(end + 0.02);

      offset += tone.durationMs / 1000 + (tone.pauseMs ?? 40) / 1000;
    }

    window.setTimeout(() => void context.close(), Math.ceil((offset + 0.2) * 1000));
  } catch {
    // Audio feedback is optional and must never affect the experiment UI.
  }
}

export function playExecutionCompletedSound(): void {
  playPattern([
    { frequency: 523.25, durationMs: 130 },
    { frequency: 659.25, durationMs: 130 },
    { frequency: 783.99, durationMs: 220, pauseMs: 80 },
    { frequency: 1046.5, durationMs: 320, pauseMs: 0 },
  ]);
}

export function playExecutionErrorSound(): void {
  playPattern([
    { frequency: 440, durationMs: 180, pauseMs: 70 },
    { frequency: 293.66, durationMs: 220, pauseMs: 70 },
    { frequency: 196, durationMs: 360, pauseMs: 0 },
  ]);
}
