import { PingTone } from '../types';

class CinemaSoundEngine {
  private ctx: AudioContext | null = null;

  private getContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      if (AudioCtx) {
        this.ctx = new AudioCtx();
      }
    }
    if (this.ctx && this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
    return this.ctx;
  }

  public playPingChime(tone: PingTone) {
    const ctx = this.getContext();
    if (!ctx) return;

    const now = ctx.currentTime;

    if (tone === 'popcorn') {
      // Warm double marimba/bell chime (C5 -> G5)
      this.triggerNote(ctx, 523.25, now, 0.18, 'triangle', 0.14);
      this.triggerNote(ctx, 783.99, now + 0.13, 0.35, 'sine', 0.16);
    } else if (tone === 'five_mins') {
      // Gentle two-step reminder pulse (D5 -> F#5)
      this.triggerNote(ctx, 587.33, now, 0.14, 'sine', 0.13);
      this.triggerNote(ctx, 739.99, now + 0.16, 0.28, 'sine', 0.15);
    } else if (tone === 'pause') {
      // Crisp downward projection-room cue (A5 -> E5)
      this.triggerNote(ctx, 880.0, now, 0.12, 'triangle', 0.15);
      this.triggerNote(ctx, 659.25, now + 0.12, 0.25, 'triangle', 0.15);
    } else if (tone === 'drinks') {
      // Soft crystal harmonic (E5 -> B5)
      this.triggerNote(ctx, 659.25, now, 0.2, 'sine', 0.12);
      this.triggerNote(ctx, 987.77, now + 0.1, 0.38, 'sine', 0.11);
    } else {
      // 'play' curtain-up triad (C5 -> E5 -> G5)
      this.triggerNote(ctx, 523.25, now, 0.14, 'sine', 0.12);
      this.triggerNote(ctx, 659.25, now + 0.09, 0.18, 'sine', 0.13);
      this.triggerNote(ctx, 783.99, now + 0.18, 0.34, 'sine', 0.14);
    }
  }

  public playVoteTap(vote: 'yes' | 'maybe' | 'pass') {
    const ctx = this.getContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    if (vote === 'yes') {
      this.triggerNote(ctx, 587.33, now, 0.12, 'sine', 0.08);
    } else if (vote === 'maybe') {
      this.triggerNote(ctx, 440.0, now, 0.1, 'sine', 0.06);
    } else {
      this.triggerNote(ctx, 329.63, now, 0.09, 'triangle', 0.05);
    }
  }

  public playMatchFanfare() {
    const ctx = this.getContext();
    if (!ctx) return;
    const now = ctx.currentTime;
    // Warm Cinema Amber major 9th arpeggio: C5 -> E5 -> G5 -> B5 -> D6
    const notes = [523.25, 659.25, 783.99, 987.77, 1174.66];
    notes.forEach((freq, idx) => {
      this.triggerNote(ctx, freq, now + idx * 0.085, 0.45, 'sine', 0.13);
    });
  }

  private triggerNote(
    ctx: AudioContext,
    frequency: number,
    startTime: number,
    duration: number,
    type: OscillatorType,
    peakGain: number
  ) {
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();

    osc.type = type;
    osc.frequency.setValueAtTime(frequency, startTime);

    gain.gain.setValueAtTime(0.0001, startTime);
    gain.gain.exponentialRampToValueAtTime(peakGain, startTime + 0.02);
    gain.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

    osc.connect(gain);
    gain.connect(ctx.destination);

    osc.start(startTime);
    osc.stop(startTime + duration + 0.02);
  }
}

export const soundEngine = new CinemaSoundEngine();
