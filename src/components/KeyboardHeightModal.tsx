import React, { useRef, useState } from 'react';
import {
  DEFAULT_LANDSCAPE_HEIGHT_PCT,
  DEFAULT_PORTRAIT_HEIGHT_PCT,
  getThemeById,
  KeyboardStyleId,
  KeyboardThemeId,
  MAX_HEIGHT_PCT,
  MIN_HEIGHT_PCT,
} from '../data/keyboardAppearance';
import { KeyboardView } from './KeyboardView';

interface KeyboardHeightModalProps {
  open: boolean;
  isLandscape: boolean;
  initialPercent: number;
  styleId: KeyboardStyleId;
  themeId: KeyboardThemeId;
  onSave: (percent: number) => void;
  onCancel: () => void;
}

export function KeyboardHeightModal({
  open,
  isLandscape,
  initialPercent,
  styleId,
  themeId,
  onSave,
  onCancel,
}: KeyboardHeightModalProps) {
  const [percent, setPercent] = useState(initialPercent);
  const frameRef = useRef<HTMLDivElement | null>(null);
  const dragStartRef = useRef<{ y: number; startPct: number } | null>(null);

  if (!open) return null;

  const theme = getThemeById(themeId);
  const defaultPct = isLandscape
    ? DEFAULT_LANDSCAPE_HEIGHT_PCT
    : DEFAULT_PORTRAIT_HEIGHT_PCT;

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    dragStartRef.current = { y: e.clientY, startPct: percent };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const start = dragStartRef.current;
    const frame = frameRef.current;
    if (!start || !frame) return;
    const deltaY = start.y - e.clientY; // drag up = taller
    const deltaPct = Math.round((deltaY / frame.clientHeight) * 100);
    const next = Math.max(MIN_HEIGHT_PCT, Math.min(MAX_HEIGHT_PCT, start.startPct + deltaPct));
    setPercent(next);
  };

  const handlePointerUp = () => {
    dragStartRef.current = null;
  };

  const noop = () => {};

  return (
    <div className="fixed inset-0 z-50 flex flex-col bg-canvas p-4 sm:p-6">
      {/* Top Action Bar: Cancel, live percentage, Reset, Save */}
      <div className="mx-auto mb-3 flex w-full max-w-3xl items-center justify-between gap-4">
        <button
          type="button"
          onClick={onCancel}
          className="rounded-lg px-3 py-2 text-sm font-medium text-ink-muted transition-colors hover:bg-surface hover:text-ink"
        >
          Cancel
        </button>

        <div className="flex items-center gap-2 text-sm">
          <span className="font-mono text-base font-semibold tabular-nums text-teal">
            {percent}%
          </span>
          <span className="text-xs text-ink-subtle">
            {isLandscape ? 'Landscape' : 'Portrait'}
          </span>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setPercent(defaultPct)}
            className="rounded-lg border border-line px-3 py-1.5 text-xs font-medium text-ink-muted transition-colors hover:bg-surface hover:text-ink"
          >
            Reset
          </button>
          <button
            type="button"
            onClick={() => onSave(percent)}
            className="rounded-lg bg-teal px-4 py-1.5 text-xs font-semibold text-[#082421] transition-colors hover:bg-teal-strong"
          >
            Save
          </button>
        </div>
      </div>

      {/* Mock phone / tablet frame matching orientation */}
      <div
        ref={frameRef}
        className={`mx-auto flex w-full flex-1 flex-col overflow-hidden rounded-[24px] border border-line bg-surface shadow-2xl ${
          isLandscape ? 'max-w-3xl' : 'max-w-[448px]'
        }`}
      >
        {/* Fake chat + text box */}
        <div className="flex flex-1 flex-col justify-end gap-2.5 p-4">
          <div className="max-w-[82%] self-start rounded-2xl bg-surface-key px-3.5 py-2 text-[13px] text-ink">
            Drag the bar at the top edge of the keyboard to resize.
          </div>
          <div className="max-w-[76%] self-end rounded-2xl bg-teal px-3.5 py-2 text-[13px] font-medium text-[#082421]">
            Saved separately for portrait and landscape.
          </div>
          <div className="mt-1 rounded-xl border border-line bg-canvas px-3.5 py-2.5 text-sm text-ink-subtle">
            Type a message…
          </div>
        </div>

        {/* Drag handle directly on top edge of keyboard */}
        <div
          role="slider"
          aria-label="Keyboard height"
          aria-valuemin={MIN_HEIGHT_PCT}
          aria-valuemax={MAX_HEIGHT_PCT}
          aria-valuenow={percent}
          tabIndex={0}
          onPointerDown={handlePointerDown}
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onPointerCancel={handlePointerUp}
          onKeyDown={(e) => {
            if (e.key === 'ArrowUp') setPercent((p) => Math.min(MAX_HEIGHT_PCT, p + 1));
            if (e.key === 'ArrowDown') setPercent((p) => Math.max(MIN_HEIGHT_PCT, p - 1));
          }}
          style={{ background: theme.bgGradient }}
          className="flex h-7 w-full cursor-ns-resize touch-none items-center justify-center border-t border-white/15"
        >
          <span className="h-1.5 w-12 rounded-full bg-teal/90" />
        </div>

        {/* Real keyboard preview scaled live */}
        <div
          style={{ height: `${percent}%` }}
          className="flex min-h-0 flex-col overflow-hidden"
        >
          <KeyboardView
            currentWord=""
            shiftMode="off"
            onShiftChange={noop}
            onInsertText={noop}
            onSpace={noop}
            onEnter={noop}
            onBackspace={noop}
            onCursorMove={noop}
            onApplySuggestion={noop}
            onSelectAll={noop}
            onCopy={noop}
            onCut={noop}
            onPaste={noop}
            onUndo={noop}
            onRedo={noop}
            clipboardHistory={[]}
            onPasteClipboardItem={noop}
            onTogglePinClipboardItem={noop}
            onDeleteClipboardItem={noop}
            vibrationEnabled={false}
            onToggleVibration={noop}
            dictationPhase="idle"
            onMicToggle={noop}
            lastTranscript=""
            onCopyTranscript={noop}
            suggestionsOverride={['hello', 'help', 'hey']}
            styleId={styleId}
            themeId={themeId}
            heightPercent={percent}
            fillContainer
          />
        </div>
      </div>
    </div>
  );
}
