import { useEffect, useState } from 'react';

interface LoadingScreenProps {
  ready: boolean;
  onFinished: () => void;
}

/**
 * Dark-glass app-open loading screen with a soft flowing teal, blue, and purple glow.
 * Shows only while app state loads with NO fake delay, then fades out smoothly.
 * Never rendered over the keyboard itself.
 */
export function LoadingScreen({ ready, onFinished }: LoadingScreenProps) {
  const [fading, setFading] = useState(false);

  useEffect(() => {
    if (!ready) return;
    const raf = window.requestAnimationFrame(() => {
      setFading(true);
    });
    const timer = window.setTimeout(() => {
      onFinished();
    }, 240);
    return () => {
      window.cancelAnimationFrame(raf);
      window.clearTimeout(timer);
    };
  }, [ready, onFinished]);

  return (
    <div
      className={`pointer-events-auto absolute inset-0 z-40 flex items-center justify-center overflow-hidden bg-[#0f1416] transition-opacity duration-200 ${
        fading ? 'pointer-events-none opacity-0' : 'opacity-100'
      }`}
    >
      {/* Soft flowing teal, blue, and purple ambient glow */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 top-1/2 h-64 w-64 -translate-x-2/3 -translate-y-2/3 animate-pulse rounded-full bg-[#2dd4bf]/35 blur-3xl"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 top-1/2 h-64 w-64 -translate-x-1/4 -translate-y-1/3 animate-pulse rounded-full bg-[#3b82f6]/30 blur-3xl"
        style={{ animationDelay: '180ms' }}
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute left-1/2 top-1/2 h-60 w-60 -translate-x-1/2 -translate-y-1/4 animate-pulse rounded-full bg-[#a855f7]/28 blur-3xl"
        style={{ animationDelay: '360ms' }}
      />

      {/* Centered dark-glass app icon */}
      <div className="relative flex h-24 w-24 items-center justify-center rounded-[24px] border border-white/15 bg-[#182228]/55 shadow-2xl backdrop-blur-xl">
        <svg
          viewBox="0 0 24 24"
          className="h-12 w-12 fill-[#2dd4bf]"
          aria-label="CalmKeys"
        >
          <path d="M4,6h16a2,2 0 0,1 2,2v8a2,2 0 0,1 -2,2H4a2,2 0 0,1 -2,-2V8a2,2 0 0,1 2,-2zM5,9v2h2V9H5zM8,9v2h2V9H8zM11,9v2h2V9h-2zM14,9v2h2V9h-2zM17,9v2h2V9h-2zM7,13v2h10v-2H7z" />
        </svg>
      </div>
    </div>
  );
}
