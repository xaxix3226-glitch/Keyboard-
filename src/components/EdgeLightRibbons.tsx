import { useEffect, useRef } from 'react';
import type { DictationPhase } from './KeyboardView';

interface EdgeLightRibbonsProps {
  phase: DictationPhase;
  voiceLevel: number; // 0..1 smoothed microphone RMS
}

const RIBBON_COLORS = [
  'rgba(59, 130, 246, ALPHA)',  // blue
  'rgba(34, 197, 94, ALPHA)',   // green
  'rgba(236, 72, 153, ALPHA)',  // pink
  'rgba(168, 85, 247, ALPHA)',  // purple
  'rgba(20, 184, 166, ALPHA)',  // teal
];

/**
 * Lightweight flowing ribbons of light hugging all four outer edges of the keyboard.
 * - Soft overlapping translucent waves in blue, green, pink, purple, and teal.
 * - Continuously drift and swell with voice volume during recording.
 * - Calm down during "Finishing..." and fade out cleanly to zero animation overhead on idle.
 * - pointer-events-none so taps never get blocked and glyphs stay uncovered.
 */
export function EdgeLightRibbons({ phase, voiceLevel }: EdgeLightRibbonsProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const stateRef = useRef({
    phase,
    voiceLevel,
    alpha: 0,
    energy: 0.25,
    wavePhase: 0,
    lastMs: 0,
  });
  const rafRef = useRef<number | null>(null);

  useEffect(() => {
    stateRef.current.phase = phase;
    stateRef.current.voiceLevel = voiceLevel;

    const ensureLoop = () => {
      if (rafRef.current !== null) return;
      stateRef.current.lastMs = performance.now();
      rafRef.current = window.requestAnimationFrame(drawFrame);
    };

    const drawFrame = (now: number) => {
      const canvas = canvasRef.current;
      const st = stateRef.current;
      if (!canvas) {
        rafRef.current = null;
        return;
      }

      const dt = Math.min(0.064, Math.max(0.001, (now - st.lastMs) / 1000));
      st.lastMs = now;

      const targetAlpha =
        st.phase === 'listening' ? 1 : st.phase === 'draining' ? 0.52 : 0;
      const targetEnergy =
        st.phase === 'listening'
          ? Math.max(0.22, Math.min(1, st.voiceLevel))
          : st.phase === 'draining'
            ? 0.14
            : 0;

      st.alpha += (targetAlpha - st.alpha) * Math.min(1, dt * 4.8);
      st.energy += (targetEnergy - st.energy) * Math.min(1, dt * 6.5);

      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const rect = canvas.getBoundingClientRect();
      const targetW = Math.max(1, Math.round(rect.width * dpr));
      const targetH = Math.max(1, Math.round(rect.height * dpr));
      if (canvas.width !== targetW || canvas.height !== targetH) {
        canvas.width = targetW;
        canvas.height = targetH;
      }

      const ctx = canvas.getContext('2d');
      if (!ctx) {
        rafRef.current = null;
        return;
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, rect.width, rect.height);

      if (st.alpha < 0.01 && st.phase === 'idle') {
        st.alpha = 0;
        rafRef.current = null;
        return;
      }

      const speed = st.phase === 'draining' ? 1.2 : 2.5 + st.energy * 1.8;
      st.wavePhase += dt * speed;

      const w = rect.width;
      const h = rect.height;
      const inset = 2;
      const maxAmp = 3 + st.energy * 5.5;

      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';

      for (let i = 0; i < RIBBON_COLORS.length; i++) {
        const offset = (i * Math.PI * 2) / RIBBON_COLORS.length;
        const alpha = ((0.34 + i * 0.04) * st.alpha).toFixed(3);
        ctx.strokeStyle = RIBBON_COLORS[i].replace('ALPHA', alpha);
        ctx.lineWidth = 4 + (i % 2) * 1.5;

        const amp = maxAmp * (0.65 + (i % 3) * 0.16);
        const p = st.wavePhase + offset;

        // Top edge
        ctx.beginPath();
        for (let s = 0; s <= 12; s++) {
          const t = s / 12;
          const x = t * w;
          const y = inset + (Math.sin(t * Math.PI * 3 + p) * 0.5 + 0.5) * amp;
          if (s === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.stroke();

        // Bottom edge
        ctx.beginPath();
        for (let s = 0; s <= 12; s++) {
          const t = s / 12;
          const x = t * w;
          const y = h - inset - (Math.sin(t * Math.PI * 3 - p * 0.9) * 0.5 + 0.5) * amp;
          if (s === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.stroke();

        // Left edge
        ctx.beginPath();
        for (let s = 0; s <= 8; s++) {
          const t = s / 8;
          const x = inset + (Math.sin(t * Math.PI * 2.5 + p * 1.1) * 0.5 + 0.5) * amp;
          const y = t * h;
          if (s === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.stroke();

        // Right edge
        ctx.beginPath();
        for (let s = 0; s <= 8; s++) {
          const t = s / 8;
          const x = w - inset - (Math.sin(t * Math.PI * 2.5 - p * 1.05) * 0.5 + 0.5) * amp;
          const y = t * h;
          if (s === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.stroke();
      }

      rafRef.current = window.requestAnimationFrame(drawFrame);
    };

    if (phase !== 'idle' || stateRef.current.alpha > 0.01) {
      ensureLoop();
    }
  }, [phase, voiceLevel]);

  useEffect(() => {
    return () => {
      if (rafRef.current !== null) {
        window.cancelAnimationFrame(rafRef.current);
      }
    };
  }, []);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      className="pointer-events-none absolute inset-0 z-20 h-full w-full"
    />
  );
}
