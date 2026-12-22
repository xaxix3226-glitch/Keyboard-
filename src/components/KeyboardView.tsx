import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  Copy,
  CornerDownLeft,
  Delete,
  Loader2,
  Menu,
  Mic,
  Pin,
  Redo2,
  Scissors,
  Smile,
  Square,
  Trash2,
  Undo2,
} from 'lucide-react';
import { getSuggestions } from '../data/englishDictionary';
import {
  getThemeById,
  KeyboardStyleId,
  KeyboardThemeId,
} from '../data/keyboardAppearance';
import { EdgeLightRibbons } from './EdgeLightRibbons';

export interface ClipboardEntry {
  id: string;
  text: string;
  pinned: boolean;
  timestamp: number;
}

export type DictationPhase = 'idle' | 'listening' | 'draining';

export type InputFieldType =
  | 'text'
  | 'number'
  | 'decimal'
  | 'signed'
  | 'signed_decimal'
  | 'phone'
  | 'pin'
  | 'otp'
  | 'date'
  | 'time'
  | 'datetime'
  | 'password';

interface KeyboardViewProps {
  currentWord: string;
  shiftMode: 'off' | 'shift' | 'caps';
  onShiftChange: (mode: 'off' | 'shift' | 'caps') => void;
  onInsertText: (text: string) => void;
  onSpace: () => void;
  onEnter: () => void;
  onBackspace: () => void;
  onCursorMove: (direction: 'left' | 'right') => void;
  onApplySuggestion: (suggestion: string) => void;
  onSelectAll: () => void;
  onCopy: () => void;
  onCut: () => void;
  onPaste: () => void;
  onUndo: () => void;
  onRedo: () => void;
  clipboardHistory: ClipboardEntry[];
  onPasteClipboardItem: (text: string) => void;
  onTogglePinClipboardItem: (id: string) => void;
  onDeleteClipboardItem: (id: string) => void;
  vibrationEnabled: boolean;
  onToggleVibration: () => void;
  dictationPhase: DictationPhase;
  onMicToggle: () => void;
  lastTranscript: string;
  onCopyTranscript: () => void;
  topBarMessage?: string;
  suggestionsOverride?: string[];
  styleId?: KeyboardStyleId;
  themeId?: KeyboardThemeId;
  heightPercent?: number;
  fillContainer?: boolean;
  voiceLevel?: number;
  oneHandedLeft?: boolean;
  onToggleOneHandedSide?: () => void;
  inputFieldType?: InputFieldType;
}

type PanelMode =
  | 'qwerty'
  | 'numberpad'
  | 'symbols1'
  | 'symbols2'
  | 'emoji'
  | 'edit'
  | 'clipboard';

const NUMBERS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '0'];

// Exact long-press symbol mapping from the reference screenshot
const ROW_1: Array<[string, string]> = [
  ['q', '%'], ['w', '\\'], ['e', '|'], ['r', '='], ['t', '['],
  ['y', ']'], ['u', '<'], ['i', '>'], ['o', '{'], ['p', '}'],
];

const ROW_2: Array<[string, string]> = [
  ['a', '@'], ['s', '#'], ['d', '$'], ['f', '_'], ['g', '&'],
  ['h', '-'], ['j', '+'], ['k', '('], ['l', ')'],
];

const ROW_3: Array<[string, string]> = [
  ['z', '*'], ['x', '"'], ['c', "'"], ['v', ':'], ['b', ';'],
  ['n', '!'], ['m', '?'],
];

const SYMBOLS_1 = [
  ['!', '@', '#', '$', '%', '^', '&', '*', '(', ')'],
  ['-', '_', '=', '+', '[', ']', '{', '}', ';', ':'],
  ['"', "'", '/', '\\', '?', '!'],
];

const SYMBOLS_2 = [
  ['~', '`', '|', '•', '√', 'π', '÷', '×', '¶', '△'],
  ['£', '€', '¥', '¢', '^', '°', '=', '{', '}', '\\'],
  ['%', '©', '®', '™', '✓', '…'],
];

const EMOJIS = [
  '😀', '😃', '😄', '😁', '😊', '😉', '😍', '🤔',
  '😎', '😇', '😴', '😅', '😂', '🥲', '😌', '🙏',
  '👍', '👎', '👏', '🙌', '🤝', '✌️', '👌', '💪',
  '❤️', '💙', '💚', '✨', '🎯', '🔥', '⭐', '🎉',
];

const LONG_PRESS_MS = 380;

export function KeyboardView({
  currentWord,
  shiftMode,
  onShiftChange,
  onInsertText,
  onSpace,
  onEnter,
  onBackspace,
  onCursorMove,
  onApplySuggestion,
  onSelectAll,
  onCopy,
  onCut,
  onPaste,
  onUndo,
  onRedo,
  clipboardHistory,
  onPasteClipboardItem,
  onTogglePinClipboardItem,
  onDeleteClipboardItem,
  vibrationEnabled,
  onToggleVibration,
  dictationPhase,
  onMicToggle,
  lastTranscript,
  onCopyTranscript,
  topBarMessage,
  suggestionsOverride,
  styleId = 'frost_glass',
  themeId = 'midnight_teal',
  heightPercent = 38,
  fillContainer = false,
  voiceLevel = 0.25,
  oneHandedLeft = false,
  onToggleOneHandedSide,
  inputFieldType = 'text',
}: KeyboardViewProps) {
  const isSensitive = inputFieldType === 'pin' || inputFieldType === 'password';
  const isNumericField =
    inputFieldType !== 'text' && inputFieldType !== 'password';
  const [panel, setPanel] = useState<PanelMode>(isNumericField ? 'numberpad' : 'qwerty');

  useEffect(() => {
    setPanel(isNumericField ? 'numberpad' : 'qwerty');
  }, [inputFieldType, isNumericField]);

  const [popup, setPopup] = useState<{ keyId: string; text: string; teal: boolean } | null>(null);
  const [activeClipId, setActiveClipId] = useState<string | null>(null);
  const [copiedTranscriptFlash, setCopiedTranscriptFlash] = useState(false);

  const longPressTimerRef = useRef<number | null>(null);
  const longPressedRef = useRef(false);
  const repeatTimeoutRef = useRef<number | null>(null);
  const repeatIntervalRef = useRef<number | null>(null);
  const clipPressTimerRef = useRef<number | null>(null);

  const theme = getThemeById(themeId);
  const isLight = Boolean(theme.isLight);
  const isFinishing = dictationPhase === 'draining';
  const isSplit = styleId === 'split';
  const isOneHanded = styleId === 'one_handed';
  const isOnePane = styleId === 'one_pane';
  const isCrystal = styleId === 'crystal_edge';
  const isFloating = styleId === 'floating';
  const isBubble = styleId === 'bubble';
  const isPill = styleId === 'pill';

  // Even scaling across rows, keys, and typography from saved height %
  const scale = Math.max(0.76, Math.min(1.32, heightPercent / 38));
  const rowHeightPx = Math.round(40 * scale);
  const numRowHeightPx = Math.round(35 * scale);
  const letterFontPx = Math.round(17.5 * scale);
  const numFontPx = Math.round(15.5 * scale);
  const symFontPx = Math.max(8, Math.round(9 * scale));
  const altFontPx = Math.max(10, Math.round(11.5 * scale));
  const iconSizePx = Math.max(14, Math.round(17 * scale));
  const topBarHeightPx = Math.max(32, Math.min(40, Math.round(36 * (0.9 + (scale - 1) * 0.25))));
  const splitGapPx = isSplit ? 18 : 0;

  const keyRadiusClass =
    isPill || isBubble
      ? 'rounded-full'
      : isOnePane
        ? 'rounded-none'
        : isFloating
          ? 'rounded-[9px]'
          : isCrystal
            ? 'rounded-[8px]'
            : 'rounded-[7px]';

  const rowGapClass = isOnePane
    ? 'gap-px'
    : isFloating
      ? 'gap-1.5'
      : isBubble
        ? 'gap-[5px]'
        : 'gap-1';

  const colGapClass = isOnePane
    ? 'gap-px'
    : isFloating
      ? 'gap-2'
      : isBubble
        ? 'gap-1.5'
        : 'gap-1.5';

  const keyBorderColor = isCrystal ? theme.crystalBorder : theme.keyBorder;
  const keyShadow = isFloating
    ? isLight
      ? '0 2px 5px rgba(15, 23, 42, 0.14)'
      : '0 2px 6px rgba(0, 0, 0, 0.34)'
    : undefined;

  const makeKeyStyle = (
    variant: 'letter' | 'alt' | 'space' | 'enter' | 'active',
    extra?: React.CSSProperties
  ): React.CSSProperties => {
    if (variant === 'enter') {
      return {
        background: theme.enterBg,
        color: theme.enterGlyph,
        border: `1px solid ${isCrystal ? theme.crystalBorder : 'transparent'}`,
        boxShadow: isFloating ? '0 2px 7px rgba(0,0,0,0.28)' : undefined,
        opacity: isFinishing ? 0.42 : 1,
        ...extra,
      };
    }

    let background = theme.letterBg;
    if (variant === 'alt') {
      background = isCrystal
        ? isLight
          ? 'rgba(255,255,255,0.22)'
          : 'rgba(255,255,255,0.06)'
        : theme.altBg;
    } else if (variant === 'space') {
      background = isCrystal
        ? isLight
          ? 'rgba(255,255,255,0.28)'
          : 'rgba(255,255,255,0.08)'
        : theme.spaceBg;
    } else if (variant === 'active') {
      background = isLight ? 'rgba(13, 148, 136, 0.22)' : 'rgba(45, 212, 191, 0.26)';
    } else if (isCrystal) {
      background = isLight ? 'rgba(255,255,255,0.34)' : 'rgba(255,255,255,0.10)';
    }

    const color =
      variant === 'active'
        ? isLight
          ? '#0f766e'
          : '#5eead4'
        : variant === 'alt'
          ? theme.glyphMuted
          : theme.glyphColor;

    return {
      background,
      color,
      border: `1px solid ${keyBorderColor}`,
      backdropFilter: 'blur(8px)',
      WebkitBackdropFilter: 'blur(8px)',
      boxShadow: keyShadow,
      ...extra,
    };
  };

  const accentTextColor = isLight ? '#0f766e' : '#5eead4';
  const topBarBg = isLight ? 'rgba(255, 255, 255, 0.45)' : 'rgba(0, 0, 0, 0.20)';
  const topBarBorder = isLight ? 'rgba(148, 163, 184, 0.30)' : 'rgba(255, 255, 255, 0.08)';
  const topIconColor = isLight ? 'rgba(30, 41, 59, 0.72)' : 'rgba(255, 255, 255, 0.76)';

  const vibrate = () => {
    if (vibrationEnabled && typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      navigator.vibrate(12);
    }
  };

  const clearTimers = () => {
    if (longPressTimerRef.current !== null) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
    if (repeatTimeoutRef.current !== null) {
      window.clearTimeout(repeatTimeoutRef.current);
      repeatTimeoutRef.current = null;
    }
    if (repeatIntervalRef.current !== null) {
      window.clearInterval(repeatIntervalRef.current);
      repeatIntervalRef.current = null;
    }
    if (clipPressTimerRef.current !== null) {
      window.clearTimeout(clipPressTimerRef.current);
      clipPressTimerRef.current = null;
    }
  };

  useEffect(() => clearTimers, []);

  const suggestions = suggestionsOverride ?? getSuggestions(currentWord, 3);

  const handleCharDown = (
    e: React.PointerEvent<HTMLButtonElement>,
    keyId: string,
    primary: string,
    secondary?: string
  ) => {
    e.preventDefault();
    vibrate();
    longPressedRef.current = false;
    setPopup({ keyId, text: primary, teal: false });

    if (secondary) {
      longPressTimerRef.current = window.setTimeout(() => {
        longPressedRef.current = true;
        vibrate();
        setPopup({ keyId, text: secondary, teal: true });
        onInsertText(secondary);
      }, LONG_PRESS_MS);
    }
  };

  const handleCharUp = (primary: string, isLetter = false) => {
    if (longPressTimerRef.current !== null) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
    setPopup(null);
    if (!longPressedRef.current) {
      onInsertText(primary);
      if (isLetter && shiftMode === 'shift') {
        onShiftChange('off');
      }
    }
    longPressedRef.current = false;
  };

  const handleCharCancel = () => {
    if (longPressTimerRef.current !== null) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
    setPopup(null);
  };

  const handleBackspaceDown = (e: React.PointerEvent<HTMLButtonElement>) => {
    e.preventDefault();
    vibrate();
    onBackspace();
    repeatTimeoutRef.current = window.setTimeout(() => {
      repeatIntervalRef.current = window.setInterval(() => {
        onBackspace();
      }, 65);
    }, 340);
  };

  const handleBackspaceUp = () => {
    if (repeatTimeoutRef.current !== null) {
      window.clearTimeout(repeatTimeoutRef.current);
      repeatTimeoutRef.current = null;
    }
    if (repeatIntervalRef.current !== null) {
      window.clearInterval(repeatIntervalRef.current);
      repeatIntervalRef.current = null;
    }
  };

  const handleEnterDown = (e: React.PointerEvent<HTMLButtonElement>) => {
    e.preventDefault();
    if (isFinishing) return;
    vibrate();
    onEnter();
  };

  const handleCopyTranscriptClick = () => {
    if (dictationPhase !== 'idle' || !lastTranscript) return;
    vibrate();
    onCopyTranscript();
    setCopiedTranscriptFlash(true);
    window.setTimeout(() => setCopiedTranscriptFlash(false), 1200);
  };

  const toggleShift = (e: React.PointerEvent<HTMLButtonElement>) => {
    e.preventDefault();
    vibrate();
    onShiftChange(shiftMode === 'shift' ? 'off' : 'shift');
  };

  const rowFlexStyle = (basePx: number): React.CSSProperties =>
    fillContainer ? { minHeight: 0, flex: '1 1 0%' } : { height: `${basePx}px` };

  const renderCharKey = (
    keyId: string,
    primary: string,
    secondary?: string,
    options?: {
      isLetter?: boolean;
      isNumber?: boolean;
      alt?: boolean;
      grow?: number;
      fontPx?: number;
    }
  ) => {
    const isPopped = popup?.keyId === keyId;
    const glyphSize =
      options?.fontPx ??
      (options?.alt ? altFontPx + 2 : options?.isNumber ? numFontPx : letterFontPx);

    return (
      <div
        key={keyId}
        className="relative flex min-w-0"
        style={{ flex: `${options?.grow ?? 1} 1 0%` }}
      >
        {isPopped && (
          <div
            style={{
              background: isLight ? '#ffffff' : '#1e293b',
              color: popup.teal ? accentTextColor : theme.glyphColor,
              borderColor: keyBorderColor,
            }}
            className="pointer-events-none absolute -top-11 left-1/2 z-30 flex h-10 min-w-[36px] -translate-x-1/2 items-center justify-center rounded-xl border px-2 text-lg font-medium shadow-lg"
          >
            {popup.text}
          </div>
        )}
        <button
          type="button"
          onPointerDown={(e) => handleCharDown(e, keyId, primary, secondary)}
          onPointerUp={() => handleCharUp(primary, options?.isLetter)}
          onPointerLeave={handleCharCancel}
          onPointerCancel={handleCharCancel}
          onContextMenu={(e) => {
            if (!secondary) return;
            e.preventDefault();
            vibrate();
            onInsertText(secondary);
          }}
          style={makeKeyStyle(options?.alt ? 'alt' : 'letter', {
            fontSize: `${glyphSize}px`,
          })}
          className={`relative flex h-full w-full select-none items-center justify-center transition-opacity duration-75 active:opacity-75 ${keyRadiusClass} ${
            options?.isLetter || options?.isNumber ? 'font-light' : 'font-normal'
          }`}
        >
          {secondary && (
            <span
              style={{ fontSize: `${symFontPx}px`, opacity: isLight ? 0.65 : 0.88 }}
              className="pointer-events-none absolute right-[3px] top-[2px] font-bold leading-none"
            >
              {secondary}
            </span>
          )}
          <span className="leading-none">{primary}</span>
        </button>
      </div>
    );
  };

  const renderBackspaceKey = (grow = 1.25) => (
    <button
      type="button"
      aria-label="Backspace"
      style={makeKeyStyle('alt', { flex: `${grow} 1 0%` })}
      onPointerDown={handleBackspaceDown}
      onPointerUp={handleBackspaceUp}
      onPointerLeave={handleBackspaceUp}
      onPointerCancel={handleBackspaceUp}
      className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
    >
      <Delete style={{ width: iconSizePx - 1, height: iconSizePx - 1 }} />
    </button>
  );

  const renderEnterKey = (grow = 1.85) => (
    <button
      type="button"
      aria-label="Enter"
      aria-disabled={isFinishing}
      disabled={isFinishing}
      style={makeKeyStyle('enter', { flex: `${grow} 1 0%` })}
      onPointerDown={handleEnterDown}
      className={`flex h-full min-w-0 items-center justify-center rounded-full transition-opacity ${
        isFinishing ? 'cursor-not-allowed' : 'active:opacity-80'
      }`}
    >
      <CornerDownLeft style={{ width: iconSizePx, height: iconSizePx }} />
    </button>
  );

  const renderSpaceKey = (grow: number, keyName = 'space') => (
    <button
      key={keyName}
      type="button"
      aria-label="Space"
      style={makeKeyStyle('space', { flex: `${grow} 1 0%` })}
      onPointerDown={(e) => {
        e.preventDefault();
        vibrate();
        onSpace();
      }}
      className={`h-full min-w-0 transition-opacity active:opacity-70 ${keyRadiusClass}`}
    />
  );

  const renderSplitSpacer = () =>
    isSplit ? <div aria-hidden="true" style={{ width: splitGapPx, flexShrink: 0 }} /> : null;

  const renderQwertyKeys = () => {
    const numFirst = NUMBERS.slice(0, 5);
    const numSecond = NUMBERS.slice(5);
    const r1First = ROW_1.slice(0, 5);
    const r1Second = ROW_1.slice(5);
    const r2First = ROW_2.slice(0, 5);
    const r2Second = ROW_2.slice(5);
    const r3First = ROW_3.slice(0, 4);
    const r3Second = ROW_3.slice(4);

    return (
      <div
        className={`flex min-h-0 flex-col ${fillContainer ? 'flex-1' : ''} ${colGapClass} ${
          isOnePane ? 'overflow-hidden rounded-lg border' : ''
        }`}
        style={isOnePane ? { borderColor: keyBorderColor } : undefined}
      >
        {/* Row 1: `, 1–0, Backspace */}
        <div className={`flex ${rowGapClass}`} style={rowFlexStyle(numRowHeightPx)}>
          {renderCharKey('grave', '`', '~', { alt: true, grow: 1 })}
          {numFirst.map((num) => renderCharKey(`num-${num}`, num, undefined, { isNumber: true, grow: 1 }))}
          {renderSplitSpacer()}
          {numSecond.map((num) => renderCharKey(`num-${num}`, num, undefined, { isNumber: true, grow: 1 }))}
          {renderBackspaceKey(1.25)}
        </div>

        {/* Row 2: Tab, QWERTYUIOP, \ */}
        <div className={`flex ${rowGapClass}`} style={rowFlexStyle(rowHeightPx)}>
          <button
            type="button"
            aria-label="Tab"
            style={makeKeyStyle('alt', { flex: '1 1 0%', fontSize: `${altFontPx + 1}px` })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              onInsertText('\t');
            }}
            className={`flex h-full min-w-0 items-center justify-center font-normal transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ⇥
          </button>
          {r1First.map(([ch, sym]) =>
            renderCharKey(`r1-${ch}`, shiftMode === 'off' ? ch : ch.toUpperCase(), sym, {
              isLetter: true,
              grow: 1,
            })
          )}
          {renderSplitSpacer()}
          {r1Second.map(([ch, sym]) =>
            renderCharKey(`r1-${ch}`, shiftMode === 'off' ? ch : ch.toUpperCase(), sym, {
              isLetter: true,
              grow: 1,
            })
          )}
          {renderCharKey('backslash', '\\', '°', { alt: true, grow: 1 })}
        </div>

        {/* Row 3: Caps Lock, ASDFGHJKL, wide solid pill Enter */}
        <div className={`flex ${rowGapClass}`} style={rowFlexStyle(rowHeightPx)}>
          <button
            type="button"
            aria-label="Caps lock"
            style={makeKeyStyle(shiftMode === 'caps' ? 'active' : 'alt', {
              flex: '1.35 1 0%',
              fontSize: `${altFontPx + 1}px`,
            })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              onShiftChange(shiftMode === 'caps' ? 'off' : 'caps');
            }}
            className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ⇪
          </button>
          {r2First.map(([ch, sym]) =>
            renderCharKey(`r2-${ch}`, shiftMode === 'off' ? ch : ch.toUpperCase(), sym, {
              isLetter: true,
              grow: 1,
            })
          )}
          {renderSplitSpacer()}
          {r2Second.map(([ch, sym]) =>
            renderCharKey(`r2-${ch}`, shiftMode === 'off' ? ch : ch.toUpperCase(), sym, {
              isLetter: true,
              grow: 1,
            })
          )}
          {renderEnterKey(1.85)}
        </div>

        {/* Row 4: Left Shift, ZXCVBNM, comma, period, Right Shift */}
        <div className={`flex ${rowGapClass}`} style={rowFlexStyle(rowHeightPx)}>
          <button
            type="button"
            aria-label="Shift"
            style={makeKeyStyle(shiftMode === 'shift' ? 'active' : 'alt', {
              flex: '1.7 1 0%',
              fontSize: `${altFontPx + 3}px`,
            })}
            onPointerDown={toggleShift}
            className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ⇧
          </button>
          {r3First.map(([ch, sym]) =>
            renderCharKey(`r3-${ch}`, shiftMode === 'off' ? ch : ch.toUpperCase(), sym, {
              isLetter: true,
              grow: 1,
            })
          )}
          {renderSplitSpacer()}
          {r3Second.map(([ch, sym]) =>
            renderCharKey(`r3-${ch}`, shiftMode === 'off' ? ch : ch.toUpperCase(), sym, {
              isLetter: true,
              grow: 1,
            })
          )}
          {renderCharKey('comma', ',', undefined, { grow: 1 })}
          {renderCharKey('period', '.', undefined, { grow: 1 })}
          <button
            type="button"
            aria-label="Right shift"
            style={makeKeyStyle(shiftMode === 'shift' ? 'active' : 'alt', {
              flex: '1.25 1 0%',
              fontSize: `${altFontPx + 3}px`,
            })}
            onPointerDown={toggleShift}
            className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ⇧
          </button>
        </div>

        {/* Row 5: ?123, Emoji, wide (or split dual) Space, ◄, ►, ?123 */}
        <div className={`flex ${rowGapClass}`} style={rowFlexStyle(rowHeightPx)}>
          <button
            type="button"
            style={makeKeyStyle('alt', { flex: '1.25 1 0%', fontSize: `${altFontPx}px` })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              setPanel('symbols1');
            }}
            className={`flex h-full min-w-0 items-center justify-center font-medium transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ?123
          </button>
          <button
            type="button"
            aria-label="Emoji"
            style={makeKeyStyle('alt', { flex: '1.2 1 0%' })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              setPanel('emoji');
            }}
            className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            <Smile style={{ width: iconSizePx, height: iconSizePx }} />
          </button>
          {isSplit ? (
            <>
              {renderSpaceKey(3.2, 'space-left')}
              {renderSplitSpacer()}
              {renderSpaceKey(3.2, 'space-right')}
            </>
          ) : (
            renderSpaceKey(6.4, 'space')
          )}
          <button
            type="button"
            aria-label="Cursor left"
            style={makeKeyStyle('alt', { flex: '0.95 1 0%', fontSize: `${altFontPx - 1}px` })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              onCursorMove('left');
            }}
            className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ◄
          </button>
          <button
            type="button"
            aria-label="Cursor right"
            style={makeKeyStyle('alt', { flex: '0.95 1 0%', fontSize: `${altFontPx - 1}px` })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              onCursorMove('right');
            }}
            className={`flex h-full min-w-0 items-center justify-center transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ►
          </button>
          <button
            type="button"
            style={makeKeyStyle('alt', { flex: '1.25 1 0%', fontSize: `${altFontPx}px` })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              setPanel('symbols1');
            }}
            className={`flex h-full min-w-0 items-center justify-center font-medium transition-opacity active:opacity-70 ${keyRadiusClass}`}
          >
            ?123
          </button>
        </div>
      </div>
    );
  };

  const renderSymbolsKeys = () => (
    <div
      className={`flex min-h-0 flex-col ${fillContainer ? 'flex-1' : ''} ${colGapClass} ${
        isOnePane ? 'overflow-hidden rounded-lg border' : ''
      }`}
      style={isOnePane ? { borderColor: keyBorderColor } : undefined}
    >
      <div className={`flex ${rowGapClass}`} style={rowFlexStyle(numRowHeightPx)}>
        {renderCharKey('sgrave', '`', '~', { alt: true, grow: 1 })}
        {NUMBERS.map((num) =>
          renderCharKey(`snum-${num}`, num, undefined, { isNumber: true, grow: 1 })
        )}
        {renderBackspaceKey(1.25)}
      </div>
      {(panel === 'symbols1' ? SYMBOLS_1 : SYMBOLS_2).map((row, rowIdx) => (
        <div key={rowIdx} className={`flex ${rowGapClass}`} style={rowFlexStyle(rowHeightPx)}>
          {rowIdx === 2 && (
            <button
              type="button"
              style={makeKeyStyle('alt', { flex: '1.4 1 0%', fontSize: `${altFontPx}px` })}
              onPointerDown={(e) => {
                e.preventDefault();
                vibrate();
                setPanel(panel === 'symbols1' ? 'symbols2' : 'symbols1');
              }}
              className={`flex h-full min-w-0 items-center justify-center font-medium active:opacity-70 ${keyRadiusClass}`}
            >
              {panel === 'symbols1' ? '=\\<' : '?123'}
            </button>
          )}
          {row.map((sym, i) => renderCharKey(`sym-${panel}-${rowIdx}-${i}`, sym))}
          {rowIdx === 2 && renderEnterKey(1.4)}
        </div>
      ))}
      <div className={`flex ${rowGapClass}`} style={rowFlexStyle(rowHeightPx)}>
        <button
          type="button"
          style={makeKeyStyle('alt', { flex: '1.25 1 0%', fontSize: `${altFontPx}px` })}
          onPointerDown={(e) => {
            e.preventDefault();
            vibrate();
            setPanel('qwerty');
          }}
          className={`flex h-full min-w-0 items-center justify-center font-medium active:opacity-70 ${keyRadiusClass}`}
        >
          ABC
        </button>
        {renderCharKey('sym-comma', ',', undefined, { grow: 1 })}
        {renderSpaceKey(5.4, 'sym-space')}
        {renderCharKey('sym-period', '.', undefined, { grow: 1 })}
        <button
          type="button"
          aria-label="Cursor left"
          style={makeKeyStyle('alt', { flex: '0.95 1 0%', fontSize: `${altFontPx - 1}px` })}
          onPointerDown={(e) => {
            e.preventDefault();
            vibrate();
            onCursorMove('left');
          }}
          className={`flex h-full min-w-0 items-center justify-center active:opacity-70 ${keyRadiusClass}`}
        >
          ◄
        </button>
        <button
          type="button"
          aria-label="Cursor right"
          style={makeKeyStyle('alt', { flex: '0.95 1 0%', fontSize: `${altFontPx - 1}px` })}
          onPointerDown={(e) => {
            e.preventDefault();
            vibrate();
            onCursorMove('right');
          }}
          className={`flex h-full min-w-0 items-center justify-center active:opacity-70 ${keyRadiusClass}`}
        >
          ►
        </button>
      </div>
    </div>
  );

  const renderNumberPad = () => {
    const padRadiusClass = isOnePane
      ? 'rounded-none'
      : isPill || isBubble
        ? 'rounded-[20px]'
        : isFloating
          ? 'rounded-[15px]'
          : 'rounded-[14px]';
    const padGapClass = isOnePane ? 'gap-px' : isFloating ? 'gap-2.5' : 'gap-2';
    const dividerColor = isLight ? 'rgba(15, 23, 42, 0.22)' : theme.enterBg;
    const digitFontPx = Math.round(28 * scale);
    const extraFontPx = Math.round(21 * scale);
    const railLabelPx = Math.max(12, Math.round(14 * scale));
    const padHeightPx = Math.round(rowHeightPx * 4 + numRowHeightPx + 18);

    const handleNumTap = (e: React.PointerEvent<HTMLButtonElement>, value: string) => {
      e.preventDefault();
      vibrate();
      onInsertText(value);
    };

    const renderBottomKey = (value: string, grow = 1, isExtra = false) => (
      <button
        key={`numpad-bottom-${value}`}
        type="button"
        aria-label={value}
        onPointerDown={(e) => handleNumTap(e, value)}
        style={makeKeyStyle('letter', {
          flex: `${grow} 1 0%`,
          fontSize: `${isExtra ? extraFontPx : digitFontPx}px`,
        })}
        className={`flex h-full min-w-0 select-none items-center justify-center font-light transition-opacity active:opacity-70 ${padRadiusClass}`}
      >
        {value}
      </button>
    );

    const renderBottomRow = () => {
      switch (inputFieldType) {
        case 'phone':
          return (
            <>
              {renderBottomKey('+', 1, true)}
              {renderBottomKey('*', 1, true)}
              {renderBottomKey('0', 1.35)}
              {renderBottomKey('#', 1, true)}
            </>
          );
        case 'decimal':
          return (
            <>
              {renderBottomKey('.', 1, true)}
              {renderBottomKey('0', 2.15)}
            </>
          );
        case 'signed':
          return (
            <>
              {renderBottomKey('-', 1, true)}
              {renderBottomKey('0', 2.15)}
            </>
          );
        case 'signed_decimal':
          return (
            <>
              {renderBottomKey('-', 1, true)}
              {renderBottomKey('0', 1.3, false)}
              {renderBottomKey('.', 1, true)}
            </>
          );
        case 'date':
          return (
            <>
              {renderBottomKey('/', 1, true)}
              {renderBottomKey('0', 2.15)}
            </>
          );
        case 'time':
          return (
            <>
              {renderBottomKey(':', 1, true)}
              {renderBottomKey('0', 2.15)}
            </>
          );
        case 'datetime':
          return (
            <>
              {renderBottomKey('/', 1, true)}
              {renderBottomKey('0', 1.3, false)}
              {renderBottomKey(':', 1, true)}
            </>
          );
        default:
          return renderBottomKey('0', 1);
      }
    };

    return (
      <div
        className={`flex min-h-0 w-full ${fillContainer ? 'flex-1' : ''} ${padGapClass} px-0.5 pt-0.5`}
        style={fillContainer ? undefined : { height: `${padHeightPx}px` }}
      >
        {/* Left block: 3x3 rounded glass 1–9 grid with thin inner dividers + bottom row */}
        <div
          className={`flex min-h-0 min-w-0 flex-col ${padGapClass}`}
          style={{ flex: '3.15 1 0%' }}
        >
          <div
            style={{
              ...makeKeyStyle('letter'),
              flex: '3 1 0%',
            }}
            className={`relative grid min-h-0 grid-cols-3 grid-rows-3 overflow-hidden ${padRadiusClass}`}
          >
            {/* Subtle inset divider lines matching number_pad.pdf */}
            <div
              aria-hidden="true"
              className="pointer-events-none absolute bottom-3 left-1/3 top-3 w-[1.5px] -translate-x-1/2 rounded-full opacity-70"
              style={{ background: dividerColor }}
            />
            <div
              aria-hidden="true"
              className="pointer-events-none absolute bottom-3 left-2/3 top-3 w-[1.5px] -translate-x-1/2 rounded-full opacity-70"
              style={{ background: dividerColor }}
            />
            <div
              aria-hidden="true"
              className="pointer-events-none absolute left-3 right-3 top-1/3 h-[1.5px] -translate-y-1/2 rounded-full opacity-70"
              style={{ background: dividerColor }}
            />
            <div
              aria-hidden="true"
              className="pointer-events-none absolute left-3 right-3 top-2/3 h-[1.5px] -translate-y-1/2 rounded-full opacity-70"
              style={{ background: dividerColor }}
            />

            {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map((digit) => (
              <button
                key={digit}
                type="button"
                onPointerDown={(e) => handleNumTap(e, digit)}
                style={{
                  fontSize: `${digitFontPx}px`,
                  color: theme.glyphColor,
                }}
                className="relative z-10 flex h-full w-full select-none items-center justify-center font-light transition-colors active:bg-white/15"
              >
                {digit}
              </button>
            ))}
          </div>

          <div className={`flex min-h-0 ${padGapClass}`} style={{ flex: '1 1 0%' }}>
            {renderBottomRow()}
          </div>
        </div>

        {/* Right rail: del (hold to repeat), tall solid theme enter, ABC */}
        <div
          className={`flex min-h-0 min-w-0 flex-col ${padGapClass}`}
          style={{ flex: '1 1 0%' }}
        >
          <button
            type="button"
            aria-label="Backspace"
            style={makeKeyStyle('alt', { flex: '1 1 0%', fontSize: `${railLabelPx}px` })}
            onPointerDown={handleBackspaceDown}
            onPointerUp={handleBackspaceUp}
            onPointerLeave={handleBackspaceUp}
            onPointerCancel={handleBackspaceUp}
            className={`flex h-full min-w-0 select-none items-center justify-center font-normal transition-opacity active:opacity-70 ${padRadiusClass}`}
          >
            del
          </button>

          <button
            type="button"
            aria-label="Enter"
            aria-disabled={isFinishing}
            disabled={isFinishing}
            style={makeKeyStyle('enter', { flex: '2 1 0%', fontSize: `${railLabelPx}px` })}
            onPointerDown={handleEnterDown}
            className={`flex h-full min-w-0 select-none items-center justify-center font-medium transition-opacity ${padRadiusClass} ${
              isFinishing ? 'cursor-not-allowed' : 'active:opacity-80'
            }`}
          >
            enter
          </button>

          <button
            type="button"
            aria-label="Switch to letters"
            style={makeKeyStyle('alt', { flex: '1 1 0%', fontSize: `${railLabelPx}px` })}
            onPointerDown={(e) => {
              e.preventDefault();
              vibrate();
              setPanel('qwerty');
            }}
            className={`flex h-full min-w-0 select-none items-center justify-center font-medium transition-opacity active:opacity-70 ${padRadiusClass}`}
          >
            ABC
          </button>
        </div>
      </div>
    );
  };

  const renderPanelContent = () => {
    if (panel === 'numberpad') return renderNumberPad();
    if (panel === 'qwerty') return renderQwertyKeys();
    if (panel === 'symbols1' || panel === 'symbols2') return renderSymbolsKeys();

    if (panel === 'emoji') {
      return (
        <div className={`flex min-h-0 flex-col gap-1.5 ${fillContainer ? 'flex-1' : ''}`}>
          <div
            style={fillContainer ? undefined : { height: `${Math.round(rowHeightPx * 4 + 14)}px` }}
            className={`calm-scroll grid grid-cols-8 gap-1 overflow-y-auto pr-0.5 ${
              fillContainer ? 'min-h-0 flex-1' : ''
            }`}
          >
            {EMOJIS.map((emoji) => (
              <button
                key={emoji}
                type="button"
                onClick={() => {
                  vibrate();
                  onInsertText(emoji);
                }}
                style={makeKeyStyle('letter')}
                className={`flex h-10 items-center justify-center text-xl transition-opacity hover:opacity-85 ${keyRadiusClass}`}
              >
                {emoji}
              </button>
            ))}
          </div>
          <div className="flex shrink-0 gap-1" style={{ height: `${rowHeightPx}px` }}>
            <button
              type="button"
              onClick={() => {
                vibrate();
                setPanel('qwerty');
              }}
              style={makeKeyStyle('alt', { fontSize: `${altFontPx}px` })}
              className={`flex h-full w-14 items-center justify-center font-medium ${keyRadiusClass}`}
            >
              ABC
            </button>
            <button
              type="button"
              aria-label="Space"
              onClick={() => {
                vibrate();
                onInsertText(' ');
              }}
              style={makeKeyStyle('space')}
              className={`h-full flex-1 ${keyRadiusClass}`}
            />
            <button
              type="button"
              aria-label="Backspace"
              onPointerDown={handleBackspaceDown}
              onPointerUp={handleBackspaceUp}
              onPointerLeave={handleBackspaceUp}
              onPointerCancel={handleBackspaceUp}
              style={makeKeyStyle('alt')}
              className={`flex h-full w-14 items-center justify-center ${keyRadiusClass}`}
            >
              <Delete style={{ width: iconSizePx, height: iconSizePx }} />
            </button>
          </div>
        </div>
      );
    }

    if (panel === 'edit') {
      return (
        <div
          style={fillContainer ? undefined : { height: `${Math.round(rowHeightPx * 5 + 16)}px` }}
          className={`flex min-h-0 flex-col justify-between gap-2 px-0.5 py-0.5 ${
            fillContainer ? 'flex-1' : ''
          }`}
        >
          <div className="flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => {
                vibrate();
                setPanel(isNumericField ? 'numberpad' : 'qwerty');
              }}
              style={makeKeyStyle('alt')}
              className="flex h-9 items-center gap-1.5 rounded-lg px-3 text-xs font-medium active:opacity-75"
            >
              <ChevronLeft className="h-4 w-4" />
              <span>Back</span>
            </button>

            <button
              type="button"
              onClick={() => {
                vibrate();
                onToggleVibration();
              }}
              style={makeKeyStyle(vibrationEnabled ? 'active' : 'alt')}
              className="flex h-9 items-center gap-2 rounded-lg px-3.5 text-xs font-medium transition-opacity active:opacity-75"
            >
              <span>Vibration: {vibrationEnabled ? 'On' : 'Off'}</span>
            </button>
          </div>

          <div className="grid grid-cols-3 gap-1.5">
            <button
              type="button"
              onClick={() => {
                vibrate();
                onSelectAll();
              }}
              style={makeKeyStyle('letter')}
              className="flex h-13 flex-col items-center justify-center gap-1 rounded-xl text-xs font-medium active:opacity-75"
            >
              <span className="font-mono text-[11px] opacity-75">[A]</span>
              <span>Select all</span>
            </button>
            <button
              type="button"
              onClick={() => {
                vibrate();
                onCopy();
              }}
              style={makeKeyStyle('letter')}
              className="flex h-13 flex-col items-center justify-center gap-1 rounded-xl text-xs font-medium active:opacity-75"
            >
              <Copy className="h-4 w-4 opacity-80" />
              <span>Copy</span>
            </button>
            <button
              type="button"
              onClick={() => {
                vibrate();
                onCut();
              }}
              style={makeKeyStyle('letter')}
              className="flex h-13 flex-col items-center justify-center gap-1 rounded-xl text-xs font-medium active:opacity-75"
            >
              <Scissors className="h-4 w-4 opacity-80" />
              <span>Cut</span>
            </button>
            <button
              type="button"
              onClick={() => {
                vibrate();
                onPaste();
              }}
              style={makeKeyStyle('letter')}
              className="flex h-13 flex-col items-center justify-center gap-1 rounded-xl text-xs font-medium active:opacity-75"
            >
              <ClipboardList className="h-4 w-4 opacity-80" />
              <span>Paste</span>
            </button>
            <button
              type="button"
              onClick={() => {
                vibrate();
                onUndo();
              }}
              style={makeKeyStyle('letter')}
              className="flex h-13 flex-col items-center justify-center gap-1 rounded-xl text-xs font-medium active:opacity-75"
            >
              <Undo2 className="h-4 w-4 opacity-80" />
              <span>Undo</span>
            </button>
            <button
              type="button"
              onClick={() => {
                vibrate();
                onRedo();
              }}
              style={makeKeyStyle('letter')}
              className="flex h-13 flex-col items-center justify-center gap-1 rounded-xl text-xs font-medium active:opacity-75"
            >
              <Redo2 className="h-4 w-4 opacity-80" />
              <span>Redo</span>
            </button>
          </div>

          <button
            type="button"
            onClick={() => {
              vibrate();
              setPanel('clipboard');
            }}
            style={{ background: theme.enterBg, color: theme.enterGlyph }}
            className="flex h-10 w-full items-center justify-center gap-2 rounded-xl text-xs font-semibold active:opacity-85"
          >
            <ClipboardList className="h-4 w-4" />
            <span>Clipboard history</span>
          </button>
        </div>
      );
    }

    // Clipboard history panel
    return (
      <div
        style={fillContainer ? undefined : { height: `${Math.round(rowHeightPx * 5 + 16)}px` }}
        className={`flex min-h-0 flex-col gap-1.5 px-0.5 py-0.5 ${fillContainer ? 'flex-1' : ''}`}
      >
        <div className="flex items-center justify-between gap-2 pb-1">
          <button
            type="button"
            onClick={() => {
              vibrate();
              setActiveClipId(null);
              setPanel('edit');
            }}
            style={makeKeyStyle('alt')}
            className="flex h-8 items-center gap-1 rounded-lg px-3 text-xs font-medium active:opacity-75"
          >
            <ChevronLeft className="h-4 w-4" />
            <span>Back</span>
          </button>
          <span className="text-xs font-semibold" style={{ color: theme.glyphColor }}>
            Clipboard history
          </span>
          <span
            className="w-16 text-right font-mono text-[11px] tabular-nums"
            style={{ color: theme.glyphMuted }}
          >
            {clipboardHistory.length}/20
          </span>
        </div>

        <div className="calm-scroll flex-1 space-y-1.5 overflow-y-auto pr-0.5">
          {clipboardHistory.length === 0 ? (
            <div
              className="flex h-full items-center justify-center text-xs"
              style={{ color: theme.glyphMuted }}
            >
              No copied text yet
            </div>
          ) : (
            clipboardHistory.map((item) => {
              const isMenuOpen = activeClipId === item.id;
              return (
                <div
                  key={item.id}
                  style={makeKeyStyle(item.pinned ? 'active' : 'letter')}
                  className="rounded-lg px-3 py-2 transition-opacity"
                  onContextMenu={(e) => {
                    e.preventDefault();
                    vibrate();
                    setActiveClipId((prev) => (prev === item.id ? null : item.id));
                  }}
                >
                  <button
                    type="button"
                    onPointerDown={() => {
                      clipPressTimerRef.current = window.setTimeout(() => {
                        vibrate();
                        setActiveClipId(item.id);
                        clipPressTimerRef.current = null;
                      }, LONG_PRESS_MS);
                    }}
                    onPointerUp={() => {
                      if (clipPressTimerRef.current !== null) {
                        window.clearTimeout(clipPressTimerRef.current);
                        clipPressTimerRef.current = null;
                        if (!isMenuOpen) {
                          vibrate();
                          onPasteClipboardItem(item.text);
                          setPanel(isNumericField ? 'numberpad' : 'qwerty');
                        }
                      }
                    }}
                    onPointerLeave={() => {
                      if (clipPressTimerRef.current !== null) {
                        window.clearTimeout(clipPressTimerRef.current);
                        clipPressTimerRef.current = null;
                      }
                    }}
                    className="flex w-full items-start justify-between gap-2 text-left"
                  >
                    <span className="line-clamp-2 flex-1 text-[13px] leading-snug">
                      {item.text}
                    </span>
                    {item.pinned && (
                      <Pin
                        className="mt-0.5 h-3.5 w-3.5 shrink-0"
                        style={{ color: accentTextColor }}
                      />
                    )}
                  </button>

                  {isMenuOpen && (
                    <div
                      className="mt-2 flex items-center gap-1.5 border-t pt-2"
                      style={{ borderColor: keyBorderColor }}
                    >
                      <button
                        type="button"
                        onClick={() => {
                          vibrate();
                          onTogglePinClipboardItem(item.id);
                          setActiveClipId(null);
                        }}
                        style={makeKeyStyle('alt', { color: accentTextColor })}
                        className="flex flex-1 items-center justify-center gap-1.5 rounded-md py-1.5 text-xs font-medium"
                      >
                        <Pin className="h-3.5 w-3.5" />
                        <span>{item.pinned ? 'Unpin' : 'Pin'}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          vibrate();
                          onDeleteClipboardItem(item.id);
                          setActiveClipId(null);
                        }}
                        style={makeKeyStyle('alt')}
                        className="flex flex-1 items-center justify-center gap-1.5 rounded-md py-1.5 text-xs font-medium"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                        <span>Delete</span>
                      </button>
                    </div>
                  )}
                </div>
              );
            })
          )}
        </div>
      </div>
    );
  };

  return (
    <div
      style={{
        background: theme.bgGradient,
        borderTopColor: isLight ? 'rgba(148, 163, 184, 0.35)' : 'rgba(255, 255, 255, 0.12)',
      }}
      className={`relative w-full select-none overflow-hidden border-t px-1.5 pb-2 pt-1.5 ${
        fillContainer ? 'flex h-full flex-col' : ''
      }`}
    >
      {/* Subtle translucent ambient orbs matching PDF glass themes */}
      <div
        aria-hidden="true"
        style={{ background: theme.orbColorA }}
        className="pointer-events-none absolute -bottom-10 left-4 h-36 w-36 rounded-full blur-2xl"
      />
      <div
        aria-hidden="true"
        style={{ background: theme.orbColorB }}
        className="pointer-events-none absolute -top-8 right-6 h-32 w-32 rounded-full blur-2xl"
      />

      {/* Flowing edge light ribbons around all four outer edges during dictation */}
      <EdgeLightRibbons phase={dictationPhase} voiceLevel={voiceLevel} />

      {/* Slim Top Bar: Menu left · Suggestions / status / Copy transcript middle · Mic right */}
      <div
        style={{
          height: `${topBarHeightPx}px`,
          background: topBarBg,
          borderColor: topBarBorder,
        }}
        className="relative z-10 mb-1.5 flex shrink-0 items-center gap-1 rounded-lg border px-1 backdrop-blur-md"
      >
        <button
          type="button"
          aria-label="Editing tools"
          onClick={() => {
            vibrate();
            setActiveClipId(null);
            setPanel((prev) =>
              prev === 'edit' || prev === 'clipboard'
                ? isNumericField
                  ? 'numberpad'
                  : 'qwerty'
                : 'edit'
            );
          }}
          style={{
            color:
              panel === 'edit' || panel === 'clipboard' ? accentTextColor : topIconColor,
            background:
              panel === 'edit' || panel === 'clipboard'
                ? isLight
                  ? 'rgba(13,148,136,0.16)'
                  : 'rgba(45,212,191,0.18)'
                : 'transparent',
          }}
          className="flex h-7 w-8 shrink-0 items-center justify-center rounded-md transition-colors"
        >
          <Menu className="h-[17px] w-[17px]" />
        </button>

        <div className="flex min-w-0 flex-1 items-center justify-center gap-1 overflow-hidden">
          {isSensitive ? null : dictationPhase === 'listening' ? (
            <span
              className="text-[12.5px] font-medium"
              style={{ color: accentTextColor }}
            >
              Listening…
            </span>
          ) : dictationPhase === 'draining' ? (
            <div
              className="flex items-center gap-2 text-[12.5px] font-medium"
              style={{ color: accentTextColor }}
            >
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
              <span>Finishing...</span>
            </div>
          ) : topBarMessage ? (
            <span
              className="truncate text-[12.5px] font-medium"
              style={{ color: accentTextColor }}
            >
              {topBarMessage}
            </span>
          ) : lastTranscript ? (
            <button
              type="button"
              onClick={handleCopyTranscriptClick}
              disabled={dictationPhase !== 'idle'}
              style={{ background: theme.enterBg, color: theme.enterGlyph }}
              className="flex h-7 items-center gap-1.5 whitespace-nowrap rounded-md px-3 text-xs font-semibold transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-45"
            >
              <Copy className="h-3.5 w-3.5" />
              <span>{copiedTranscriptFlash ? 'Copied' : 'Copy transcript'}</span>
            </button>
          ) : (
            suggestions.map((word, idx) => (
              <button
                key={word}
                type="button"
                onClick={() => {
                  vibrate();
                  onApplySuggestion(word);
                }}
                style={{
                  color:
                    idx === 0 && currentWord ? accentTextColor : theme.glyphColor,
                }}
                className="h-7 flex-1 truncate rounded-md px-1.5 text-[13px] font-medium transition-opacity hover:opacity-80"
              >
                {word}
              </button>
            ))
          )}
        </div>

        {!isSensitive && (
          <button
            type="button"
            aria-label={dictationPhase === 'listening' ? 'Stop dictation' : 'Start dictation'}
            onClick={() => {
              vibrate();
              onMicToggle();
            }}
            disabled={isFinishing}
            style={{
              color: dictationPhase !== 'idle' ? accentTextColor : topIconColor,
              background:
                dictationPhase !== 'idle'
                  ? isLight
                    ? 'rgba(13,148,136,0.16)'
                    : 'rgba(45,212,191,0.18)'
                  : 'transparent',
            }}
            className="flex h-7 w-8 shrink-0 items-center justify-center rounded-md transition-colors disabled:opacity-60"
          >
            {dictationPhase === 'listening' ? (
              <Square className="h-3.5 w-3.5 fill-current" />
            ) : (
              <Mic className="h-[17px] w-[17px]" />
            )}
          </button>
        )}
      </div>

      {/* Key area — supports One-Handed flip rail alongside 82% keyboard */}
      {isOneHanded ? (
        <div
          className={`relative z-10 flex min-h-0 w-full items-stretch gap-1 ${
            fillContainer ? 'flex-1' : ''
          } ${oneHandedLeft ? 'flex-row-reverse' : 'flex-row'}`}
        >
          <button
            type="button"
            aria-label="Switch keyboard side"
            onClick={() => {
              vibrate();
              onToggleOneHandedSide?.();
            }}
            style={{ color: theme.glyphColor }}
            className="flex w-[16%] shrink-0 items-center justify-center rounded-lg transition-opacity hover:opacity-80"
          >
            {oneHandedLeft ? (
              <ChevronRight className="h-6 w-6 opacity-80" />
            ) : (
              <ChevronLeft className="h-6 w-6 opacity-80" />
            )}
          </button>
          <div className={`flex min-w-0 flex-1 flex-col ${fillContainer ? 'min-h-0' : ''}`}>
            {renderPanelContent()}
          </div>
        </div>
      ) : (
        <div className={`relative z-10 flex min-h-0 flex-col ${fillContainer ? 'flex-1' : ''}`}>
          {renderPanelContent()}
        </div>
      )}
    </div>
  );
}
