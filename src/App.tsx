/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Check, ChevronDown, Download, Mic, Trash2 } from 'lucide-react';
import { KeyboardHeightModal } from './components/KeyboardHeightModal';
import {
  ClipboardEntry,
  DictationPhase,
  InputFieldType,
  KeyboardView,
} from './components/KeyboardView';
import { LoadingScreen } from './components/LoadingScreen';
import { SetupWalkthrough } from './components/SetupWalkthrough';
import { SourceBrowser } from './components/SourceBrowser';
import { downloadAndroidProjectZip } from './data/androidProject';
import { autocorrectWord, getSuggestions } from './data/englishDictionary';
import {
  DEFAULT_LANDSCAPE_HEIGHT_PCT,
  DEFAULT_PORTRAIT_HEIGHT_PCT,
  getStyleById,
  getThemeById,
  KEYBOARD_STYLES,
  KEYBOARD_THEMES,
  KeyboardStyleId,
  KeyboardThemeId,
  MAX_HEIGHT_PCT,
  MIN_HEIGHT_PCT,
} from './data/keyboardAppearance';

const STORAGE_CLIPBOARD = 'calmkeys_clipboard_v1';
const STORAGE_VIBRATION = 'calmkeys_vibration_v1';
const STORAGE_SELECTED_MODEL = 'calmkeys_selected_model_v1';
const STORAGE_DOWNLOADED_MODELS = 'calmkeys_downloaded_models_v1';
const STORAGE_LEARNED = 'calmkeys_learned_words_v1';
const STORAGE_STYLE = 'calmkeys_style_v1';
const STORAGE_THEME = 'calmkeys_theme_v1';
const STORAGE_ONE_HANDED_LEFT = 'calmkeys_one_handed_left_v1';
const STORAGE_HEIGHT_PORTRAIT = 'calmkeys_height_portrait_v1';
const STORAGE_HEIGHT_LANDSCAPE = 'calmkeys_height_landscape_v1';
const STORAGE_SETUP_COMPLETED = 'calmkeys_setup_completed_v1';
const STORAGE_SETUP_STEP = 'calmkeys_setup_step_v1';

type ModelId = 'fast' | 'accurate';

interface VoiceModelMeta {
  id: ModelId;
  label: string;
  size: string;
}

interface LearnedData {
  words: Record<string, number>;
  bigrams: Record<string, Record<string, number>>;
}

const VOICE_MODELS: Record<ModelId, VoiceModelMeta> = {
  fast: { id: 'fast', label: 'Fast', size: '~45 MB' },
  accurate: { id: 'accurate', label: 'Accurate', size: '~170 MB' },
};

const FIELD_TYPES: Array<{ id: InputFieldType; label: string; placeholder: string }> = [
  { id: 'text', label: 'Text', placeholder: 'Type or dictate here…' },
  { id: 'number', label: 'Number', placeholder: 'Enter a number…' },
  { id: 'decimal', label: 'Decimal', placeholder: 'Enter decimal…' },
  { id: 'signed', label: 'Signed', placeholder: 'Enter +/- integer…' },
  { id: 'phone', label: 'Phone', placeholder: 'Enter phone number…' },
  { id: 'pin', label: 'PIN', placeholder: 'Enter PIN…' },
  { id: 'otp', label: 'OTP', placeholder: 'One-time code…' },
  { id: 'date', label: 'Date', placeholder: 'DD/MM/YYYY' },
  { id: 'time', label: 'Time', placeholder: 'HH:MM' },
  { id: 'password', label: 'Password', placeholder: 'Enter password…' },
];

// Two clear sentences to demonstrate sentence-boundary commit + queue draining without overwriting partials
const DICTATION_SAMPLE_WORDS = [
  'Offline', 'voice', 'typing', 'starts', 'immediately.',
  'Every', 'queued', 'word', 'finishes', 'after', 'stopping.',
];

function loadClipboard(): ClipboardEntry[] {
  try {
    const raw = localStorage.getItem(STORAGE_CLIPBOARD);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function saveClipboard(entries: ClipboardEntry[]) {
  try {
    localStorage.setItem(STORAGE_CLIPBOARD, JSON.stringify(entries));
  } catch {
    // Ignore storage quota errors
  }
}

function loadDownloadedModels(): Record<ModelId, boolean> {
  try {
    const raw = localStorage.getItem(STORAGE_DOWNLOADED_MODELS);
    if (!raw) return { fast: false, accurate: false };
    const parsed = JSON.parse(raw);
    return {
      fast: Boolean(parsed?.fast),
      accurate: Boolean(parsed?.accurate),
    };
  } catch {
    return { fast: false, accurate: false };
  }
}

function loadLearnedData(): LearnedData {
  try {
    const raw = localStorage.getItem(STORAGE_LEARNED);
    if (!raw) return { words: {}, bigrams: {} };
    const parsed = JSON.parse(raw);
    return {
      words: parsed?.words && typeof parsed.words === 'object' ? parsed.words : {},
      bigrams: parsed?.bigrams && typeof parsed.bigrams === 'object' ? parsed.bigrams : {},
    };
  } catch {
    return { words: {}, bigrams: {} };
  }
}

function normalizeLearnedToken(raw: string): string | null {
  const cleaned = raw.trim().toLowerCase().replace(/[^a-z']/g, '');
  return cleaned.length >= 1 && cleaned.length <= 32 ? cleaned : null;
}

function matchWordCase(target: string, source: string): string {
  if (!source) return target;
  if (source.length > 1 && source === source.toUpperCase()) return target.toUpperCase();
  if (source[0] === source[0].toUpperCase()) return target[0].toUpperCase() + target.slice(1);
  return target;
}

function sortAndTrimClipboard(entries: ClipboardEntry[]): ClipboardEntry[] {
  const pinned = entries
    .filter((e) => e.pinned)
    .sort((a, b) => b.timestamp - a.timestamp);
  const unpinned = entries
    .filter((e) => !e.pinned)
    .sort((a, b) => b.timestamp - a.timestamp);
  const remaining = Math.max(0, 20 - pinned.length);
  return [...pinned.slice(0, 20), ...unpinned.slice(0, remaining)];
}

export default function App() {
  const [view, setView] = useState<'preview' | 'source'>('preview');

  // Setup screen state
  const [keyboardEnabled, setKeyboardEnabled] = useState(false);
  const [keyboardSelected, setKeyboardSelected] = useState(false);
  const [micGranted, setMicGranted] = useState(false);

  const [selectedModel, setSelectedModel] = useState<ModelId>(() => {
    try {
      const saved = localStorage.getItem(STORAGE_SELECTED_MODEL);
      return saved === 'accurate' ? 'accurate' : 'fast';
    } catch {
      return 'fast';
    }
  });
  const [downloadedModels, setDownloadedModels] = useState<Record<ModelId, boolean>>(() =>
    loadDownloadedModels()
  );
  const [modelPickerOpen, setModelPickerOpen] = useState(false);
  const [downloadingModel, setDownloadingModel] = useState<ModelId | null>(null);
  const [downloadProgress, setDownloadProgress] = useState<number>(0);
  const [setupHint, setSetupHint] = useState<string | null>(null);
  const [topBarMessage, setTopBarMessage] = useState('');

  // On-device learned words & bigrams (never learns in password fields)
  const [learned, setLearned] = useState<LearnedData>(() => loadLearnedData());

  // Editor & keyboard state
  const [text, setText] = useState('');
  const [fieldType, setFieldType] = useState<InputFieldType>('text');
  const isSensitiveField = fieldType === 'pin' || fieldType === 'password';
  const [selection, setSelection] = useState<{ start: number; end: number }>({
    start: 0,
    end: 0,
  });
  const [undoStack, setUndoStack] = useState<string[]>([]);
  const [redoStack, setRedoStack] = useState<string[]>([]);
  const [shiftMode, setShiftMode] = useState<'off' | 'shift' | 'caps'>('shift');
  const [vibrationEnabled, setVibrationEnabled] = useState(() => {
    try {
      return localStorage.getItem(STORAGE_VIBRATION) !== 'false';
    } catch {
      return true;
    }
  });
  const [clipboardHistory, setClipboardHistory] = useState<ClipboardEntry[]>(() =>
    loadClipboard()
  );

  // Appearance & height settings (matching PDF styles/themes + separate portrait/landscape heights)
  const [styleId, setStyleId] = useState<KeyboardStyleId>(() => {
    try {
      const raw = localStorage.getItem(STORAGE_STYLE);
      return KEYBOARD_STYLES.some((s) => s.id === raw)
        ? (raw as KeyboardStyleId)
        : 'frost_glass';
    } catch {
      return 'frost_glass';
    }
  });
  const [themeId, setThemeId] = useState<KeyboardThemeId>(() => {
    try {
      const raw = localStorage.getItem(STORAGE_THEME);
      return KEYBOARD_THEMES.some((t) => t.id === raw)
        ? (raw as KeyboardThemeId)
        : 'midnight_teal';
    } catch {
      return 'midnight_teal';
    }
  });
  const [oneHandedLeft, setOneHandedLeft] = useState(() => {
    try {
      return localStorage.getItem(STORAGE_ONE_HANDED_LEFT) === 'true';
    } catch {
      return false;
    }
  });
  const [portraitHeightPct, setPortraitHeightPct] = useState(() => {
    try {
      const raw = Number(localStorage.getItem(STORAGE_HEIGHT_PORTRAIT));
      if (Number.isFinite(raw) && raw >= MIN_HEIGHT_PCT && raw <= MAX_HEIGHT_PCT) return raw;
    } catch {
      // ignore
    }
    return DEFAULT_PORTRAIT_HEIGHT_PCT;
  });
  const [landscapeHeightPct, setLandscapeHeightPct] = useState(() => {
    try {
      const raw = Number(localStorage.getItem(STORAGE_HEIGHT_LANDSCAPE));
      if (Number.isFinite(raw) && raw >= MIN_HEIGHT_PCT && raw <= MAX_HEIGHT_PCT) return raw;
    } catch {
      // ignore
    }
    return DEFAULT_LANDSCAPE_HEIGHT_PCT;
  });
  const [isLandscape, setIsLandscape] = useState(() =>
    typeof window !== 'undefined' ? window.innerWidth > window.innerHeight && window.innerWidth < 1024 : false
  );
  const [stylePickerOpen, setStylePickerOpen] = useState(false);
  const [themePickerOpen, setThemePickerOpen] = useState(false);
  const [heightModalOpen, setHeightModalOpen] = useState(false);

  // Loading screen (no fake delay) & first-time setup walkthrough persistence
  const [appReady, setAppReady] = useState(false);
  const [showLoadingOverlay, setShowLoadingOverlay] = useState(true);
  const [setupCompleted, setSetupCompleted] = useState(() => {
    try {
      return localStorage.getItem(STORAGE_SETUP_COMPLETED) === 'true';
    } catch {
      return false;
    }
  });
  const [setupStep, setSetupStep] = useState(() => {
    try {
      const saved = Number(localStorage.getItem(STORAGE_SETUP_STEP));
      if (Number.isInteger(saved) && saved >= 1 && saved <= 7) return saved;
    } catch {
      // ignore
    }
    return 1;
  });

  // Dictation streaming queue state (per-sentence commit so partials never overwrite prior sentences)
  const [dictationPhase, setDictationPhase] = useState<DictationPhase>('idle');
  const [lastTranscript, setLastTranscript] = useState('');
  const [voiceLevel, setVoiceLevel] = useState(0);
  const audioQueueRef = useRef<string[]>([]);
  const producerTimerRef = useRef<number | null>(null);
  const consumerTimerRef = useRef<number | null>(null);
  const meterTimerRef = useRef<number | null>(null);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const analyserRef = useRef<AnalyserNode | null>(null);
  const mediaStreamRef = useRef<MediaStream | null>(null);
  const baseTextBeforeDictationRef = useRef('');
  const committedSentencesRef = useRef<string[]>([]);
  const activePartialRef = useRef('');

  const textareaRef = useRef<HTMLTextAreaElement | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const downloadTimerRef = useRef<number | null>(null);
  const topBarTimerRef = useRef<number | null>(null);

  useEffect(() => {
    saveClipboard(clipboardHistory);
  }, [clipboardHistory]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_VIBRATION, String(vibrationEnabled));
    } catch {
      // ignore
    }
  }, [vibrationEnabled]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_SELECTED_MODEL, selectedModel);
    } catch {
      // ignore
    }
  }, [selectedModel]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_DOWNLOADED_MODELS, JSON.stringify(downloadedModels));
    } catch {
      // ignore
    }
  }, [downloadedModels]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_LEARNED, JSON.stringify(learned));
    } catch {
      // ignore
    }
  }, [learned]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_STYLE, styleId);
    } catch {
      // ignore
    }
  }, [styleId]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_THEME, themeId);
    } catch {
      // ignore
    }
  }, [themeId]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_ONE_HANDED_LEFT, String(oneHandedLeft));
    } catch {
      // ignore
    }
  }, [oneHandedLeft]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_HEIGHT_PORTRAIT, String(portraitHeightPct));
    } catch {
      // ignore
    }
  }, [portraitHeightPct]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_HEIGHT_LANDSCAPE, String(landscapeHeightPct));
    } catch {
      // ignore
    }
  }, [landscapeHeightPct]);

  useEffect(() => {
    const onResize = () => {
      setIsLandscape(window.innerWidth > window.innerHeight && window.innerWidth < 1024);
    };
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_SETUP_COMPLETED, String(setupCompleted));
    } catch {
      // ignore
    }
  }, [setupCompleted]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_SETUP_STEP, String(setupStep));
    } catch {
      // ignore
    }
  }, [setupStep]);

  // Mark app ready immediately after initial mount/state read — zero fake delay
  useEffect(() => {
    setAppReady(true);
  }, []);

  const stopVoiceMeter = () => {
    if (meterTimerRef.current !== null) {
      window.clearInterval(meterTimerRef.current);
      meterTimerRef.current = null;
    }
    analyserRef.current = null;
    if (audioCtxRef.current) {
      void audioCtxRef.current.close().catch(() => {});
      audioCtxRef.current = null;
    }
    setVoiceLevel(0);
  };

  useEffect(() => {
    return () => {
      if (downloadTimerRef.current !== null) window.clearInterval(downloadTimerRef.current);
      if (producerTimerRef.current !== null) window.clearInterval(producerTimerRef.current);
      if (consumerTimerRef.current !== null) window.clearInterval(consumerTimerRef.current);
      if (topBarTimerRef.current !== null) window.clearTimeout(topBarTimerRef.current);
      stopVoiceMeter();
      mediaStreamRef.current?.getTracks().forEach((t) => t.stop());
    };
  }, []);

  const flashHint = (msg: string) => {
    setSetupHint(msg);
    window.setTimeout(() => {
      setSetupHint((curr) => (curr === msg ? null : curr));
    }, 2200);
  };

  const flashTopBarMessage = (msg: string) => {
    if (topBarTimerRef.current !== null) window.clearTimeout(topBarTimerRef.current);
    setTopBarMessage(msg);
    topBarTimerRef.current = window.setTimeout(() => {
      setTopBarMessage('');
      topBarTimerRef.current = null;
    }, 2600);
  };

  const syncSelection = (start: number, end = start) => {
    setSelection({ start, end });
    window.requestAnimationFrame(() => {
      const el = textareaRef.current ?? inputRef.current;
      if (el) {
        el.focus();
        el.setSelectionRange(start, end);
      }
    });
  };

  const pushUndoSnapshot = (prev: string) => {
    setUndoStack((stack) => [...stack.slice(-49), prev]);
    setRedoStack([]);
  };

  const maybeAutoCapitalize = (valueBeforeCursor: string) => {
    if (shiftMode === 'caps') return;
    const shouldCap =
      valueBeforeCursor.length === 0 ||
      valueBeforeCursor.endsWith('\n') ||
      /[.!?]\s+$/.test(valueBeforeCursor);
    setShiftMode(shouldCap ? 'shift' : 'off');
  };

  const currentWord = useMemo(() => {
    const before = text.slice(0, selection.start);
    const match = before.match(/[A-Za-z']+$/);
    return match ? match[0] : '';
  }, [text, selection.start]);

  const previousWordBeforeSpace = useMemo(() => {
    const before = text.slice(0, selection.start).trimEnd();
    const match = before.match(/([A-Za-z']+)$/);
    return match ? match[1].toLowerCase() : '';
  }, [text, selection.start]);

  // Suggestions combining learned bigram next-words / frequency completions + offline English dictionary
  const learnedSuggestions = useMemo(() => {
    const results: string[] = [];
    const seen = new Set<string>();
    const addUnique = (w: string) => {
      const key = w.toLowerCase();
      if (!seen.has(key) && results.length < 3) {
        seen.add(key);
        results.push(w);
      }
    };

    if (!currentWord) {
      if (previousWordBeforeSpace) {
        const followers = learned.bigrams[previousWordBeforeSpace];
        if (followers) {
          Object.entries(followers)
            .sort((a, b) => b[1] - a[1])
            .forEach(([w]) => addUnique(w));
        }
      }
      Object.entries(learned.words)
        .sort((a, b) => b[1] - a[1])
        .forEach(([w]) => addUnique(w));
      getSuggestions('', 3).forEach(addUnique);
    } else {
      const lower = currentWord.toLowerCase();
      Object.entries(learned.words)
        .filter(([w]) => w.startsWith(lower) && w !== lower)
        .sort((a, b) => b[1] - a[1])
        .forEach(([w]) => addUnique(matchWordCase(w, currentWord)));
      getSuggestions(currentWord, 3).forEach(addUnique);
    }

    return results.slice(0, 3);
  }, [currentWord, previousWordBeforeSpace, learned]);

  const learnCommittedWord = (textBeforeWord: string, rawWord: string) => {
    if (isSensitiveField) return;
    const word = normalizeLearnedToken(rawWord);
    if (!word) return;
    const trimmedBefore = textBeforeWord.trimEnd();
    const prevMatch = trimmedBefore.match(/([A-Za-z']+)$/);
    const prevWord = prevMatch ? normalizeLearnedToken(prevMatch[1]) : null;

    setLearned((prev) => {
      const nextWords = { ...prev.words, [word]: (prev.words[word] ?? 0) + 1 };
      const nextBigrams = { ...prev.bigrams };
      if (prevWord) {
        const inner = { ...(nextBigrams[prevWord] ?? {}) };
        inner[word] = (inner[word] ?? 0) + 1;
        nextBigrams[prevWord] = inner;
      }
      return { words: nextWords, bigrams: nextBigrams };
    });
  };

  const replaceRange = (
    start: number,
    end: number,
    replacement: string,
    recordUndo = true
  ) => {
    if (recordUndo) pushUndoSnapshot(text);
    const nextText = text.slice(0, start) + replacement + text.slice(end);
    const nextCaret = start + replacement.length;
    setText(nextText);
    syncSelection(nextCaret, nextCaret);
    return nextText;
  };

  const handleInsertText = (chunk: string) => {
    if (chunk === '.' || chunk === ',') {
      const before = text.slice(0, selection.start);
      const match = before.match(/[A-Za-z']+$/);
      if (match) {
        const word = match[0];
        const wordStart = selection.start - word.length;
        const corrected = autocorrectWord(word) ?? word;
        learnCommittedWord(text.slice(0, wordStart), corrected);
        const next = replaceRange(wordStart, selection.end, corrected + chunk);
        if (chunk === '.') maybeAutoCapitalize(next.slice(0, wordStart + corrected.length + 1));
        return;
      }
    }
    const next = replaceRange(selection.start, selection.end, chunk);
    if (chunk === '.') {
      maybeAutoCapitalize(next.slice(0, selection.start + chunk.length));
    }
  };

  const handleSpace = () => {
    const before = text.slice(0, selection.start);
    const match = before.match(/[A-Za-z']+$/);
    if (match) {
      const word = match[0];
      const wordStart = selection.start - word.length;
      const corrected = autocorrectWord(word) ?? word;
      learnCommittedWord(text.slice(0, wordStart), corrected);
      if (corrected !== word) {
        const next = replaceRange(wordStart, selection.end, `${corrected} `);
        maybeAutoCapitalize(next.slice(0, wordStart + corrected.length + 1));
        return;
      }
    }
    const next = replaceRange(selection.start, selection.end, ' ');
    maybeAutoCapitalize(next.slice(0, selection.start + 1));
  };

  const handleEnter = () => {
    if (dictationPhase === 'draining') return;
    const before = text.slice(0, selection.start);
    const match = before.match(/[A-Za-z']+$/);
    if (match) {
      const word = match[0];
      const wordStart = selection.start - word.length;
      const corrected = autocorrectWord(word) ?? word;
      learnCommittedWord(text.slice(0, wordStart), corrected);
      if (corrected !== word) {
        const next = replaceRange(wordStart, selection.end, `${corrected}\n`);
        maybeAutoCapitalize(next.slice(0, wordStart + corrected.length + 1));
        return;
      }
    }
    const next = replaceRange(selection.start, selection.end, '\n');
    maybeAutoCapitalize(next.slice(0, selection.start + 1));
  };

  const handleBackspace = () => {
    setText((prevText) => {
      const el = textareaRef.current ?? inputRef.current;
      const start = el && el.selectionStart !== null ? el.selectionStart : selection.start;
      const end = el && el.selectionEnd !== null ? el.selectionEnd : selection.end;
      if (start !== end) {
        const next = prevText.slice(0, start) + prevText.slice(end);
        syncSelection(start, start);
        maybeAutoCapitalize(next.slice(0, start));
        return next;
      }
      if (start === 0) return prevText;
      const next = prevText.slice(0, start - 1) + prevText.slice(start);
      syncSelection(start - 1, start - 1);
      maybeAutoCapitalize(next.slice(0, start - 1));
      return next;
    });
  };

  const handleCursorMove = (direction: 'left' | 'right') => {
    const nextPos =
      direction === 'left'
        ? Math.max(0, selection.start - 1)
        : Math.min(text.length, selection.end + 1);
    syncSelection(nextPos, nextPos);
  };

  const handleApplySuggestion = (suggestion: string) => {
    const start = currentWord ? selection.start - currentWord.length : selection.start;
    learnCommittedWord(text.slice(0, start), suggestion);
    const next = replaceRange(start, selection.end, `${suggestion} `);
    maybeAutoCapitalize(next.slice(0, start + suggestion.length + 1));
  };

  const addToClipboardHistory = (copied: string) => {
    if (!copied.trim()) return;
    setClipboardHistory((prev) => {
      const existing = prev.find((e) => e.text === copied);
      const rest = prev.filter((e) => e.text !== copied);
      const nextEntry: ClipboardEntry = existing
        ? { ...existing, timestamp: Date.now() }
        : {
            id: crypto.randomUUID(),
            text: copied,
            pinned: false,
            timestamp: Date.now(),
          };
      return sortAndTrimClipboard([nextEntry, ...rest]);
    });
  };

  const handleSelectAll = () => {
    syncSelection(0, text.length);
  };

  const handleCopy = () => {
    const selected = text.slice(selection.start, selection.end);
    if (!selected) return;
    addToClipboardHistory(selected);
    navigator.clipboard?.writeText(selected).catch(() => {});
  };

  const handleCut = () => {
    const selected = text.slice(selection.start, selection.end);
    if (!selected) return;
    addToClipboardHistory(selected);
    navigator.clipboard?.writeText(selected).catch(() => {});
    replaceRange(selection.start, selection.end, '');
  };

  const handlePaste = async () => {
    try {
      const fromSystem = await navigator.clipboard.readText();
      if (fromSystem) {
        replaceRange(selection.start, selection.end, fromSystem);
        return;
      }
    } catch {
      // Fallback to latest saved clipboard history entry
    }
    if (clipboardHistory[0]) {
      replaceRange(selection.start, selection.end, clipboardHistory[0].text);
    }
  };

  const handleUndo = () => {
    if (undoStack.length === 0) return;
    const previous = undoStack[undoStack.length - 1];
    setUndoStack((s) => s.slice(0, -1));
    setRedoStack((s) => [...s, text]);
    setText(previous);
    syncSelection(previous.length, previous.length);
  };

  const handleRedo = () => {
    if (redoStack.length === 0) return;
    const nextVal = redoStack[redoStack.length - 1];
    setRedoStack((s) => s.slice(0, -1));
    setUndoStack((s) => [...s, text]);
    setText(nextVal);
    syncSelection(nextVal.length, nextVal.length);
  };

  const handlePasteClipboardItem = (value: string) => {
    replaceRange(selection.start, selection.end, value);
  };

  const handleTogglePinClipboardItem = (id: string) => {
    setClipboardHistory((prev) =>
      sortAndTrimClipboard(
        prev.map((item) => (item.id === id ? { ...item, pinned: !item.pinned } : item))
      )
    );
  };

  const handleDeleteClipboardItem = (id: string) => {
    setClipboardHistory((prev) => prev.filter((item) => item.id !== id));
  };

  const handleDownloadModel = (modelId: ModelId) => {
    if (downloadedModels[modelId] || downloadingModel !== null) return;
    setDownloadingModel(modelId);
    setDownloadProgress(4);
    const step = modelId === 'fast' ? 16 : 8;
    downloadTimerRef.current = window.setInterval(() => {
      setDownloadProgress((prev) => {
        const next = Math.min(100, prev + step);
        if (next >= 100) {
          if (downloadTimerRef.current !== null) {
            window.clearInterval(downloadTimerRef.current);
            downloadTimerRef.current = null;
          }
          setDownloadedModels((d) => ({ ...d, [modelId]: true }));
          setDownloadingModel(null);
          return 0;
        }
        return next;
      });
    }, 180);
  };

  const handleDeleteModel = (modelId: ModelId) => {
    setDownloadedModels((d) => ({ ...d, [modelId]: false }));
  };

  const handleRequestMicPermission = async () => {
    if (micGranted) return;
    if (navigator.mediaDevices?.getUserMedia) {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        stream.getTracks().forEach((t) => t.stop());
        setMicGranted(true);
      } catch {
        setMicGranted(false);
        flashHint('Microphone access denied in browser');
      }
    } else {
      setMicGranted(true);
    }
  };

  const renderDictationIntoField = (addTrailingSpace = false) => {
    const prefix = baseTextBeforeDictationRef.current;
    const spacer = prefix && !prefix.endsWith(' ') && !prefix.endsWith('\n') ? ' ' : '';
    const committed = committedSentencesRef.current.join(' ');
    const active = activePartialRef.current;
    const transcript = [committed, active].filter(Boolean).join(' ').trim();
    const finalText = transcript
      ? `${prefix}${spacer}${transcript}${addTrailingSpace ? ' ' : ''}`
      : prefix;
    setText(finalText);
    setSelection({ start: finalText.length, end: finalText.length });
    return transcript;
  };

  const consumeNextQueuedToken = () => {
    const next = audioQueueRef.current.shift();
    if (!next) return false;
    activePartialRef.current = activePartialRef.current
      ? `${activePartialRef.current} ${next}`
      : next;
    // Commit finished sentences immediately so a new sentence never overwrites partial text
    if (next.endsWith('.') || next.endsWith('!') || next.endsWith('?')) {
      committedSentencesRef.current.push(activePartialRef.current);
      activePartialRef.current = '';
    }
    renderDictationIntoField(false);
    return true;
  };

  const finalizeDictation = () => {
    if (consumerTimerRef.current !== null) {
      window.clearInterval(consumerTimerRef.current);
      consumerTimerRef.current = null;
    }
    // Commit any trailing partial text that didn't end with punctuation
    if (activePartialRef.current.trim()) {
      committedSentencesRef.current.push(activePartialRef.current.trim());
      activePartialRef.current = '';
    }
    const transcript = renderDictationIntoField(true);
    setLastTranscript(transcript);
    setDictationPhase('idle');
    const prefix = baseTextBeforeDictationRef.current;
    const spacer = prefix && !prefix.endsWith(' ') && !prefix.endsWith('\n') ? ' ' : '';
    maybeAutoCapitalize(transcript ? `${prefix}${spacer}${transcript} ` : prefix);
  };

  const startDictation = async () => {
    const activeMeta = VOICE_MODELS[selectedModel];
    if (!downloadedModels[selectedModel]) {
      flashTopBarMessage(`${activeMeta.label} model not downloaded`);
      return;
    }

    if (navigator.mediaDevices?.getUserMedia) {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        mediaStreamRef.current = stream;
        setMicGranted(true);
        const AudioContextCtor =
          window.AudioContext ||
          (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
        if (AudioContextCtor) {
          const ctx = new AudioContextCtor();
          const source = ctx.createMediaStreamSource(stream);
          const analyser = ctx.createAnalyser();
          analyser.fftSize = 256;
          source.connect(analyser);
          audioCtxRef.current = ctx;
          analyserRef.current = analyser;
        }
      } catch {
        // Continue queue preview smoothly if hardware mic unavailable
      }
    }

    pushUndoSnapshot(text);
    baseTextBeforeDictationRef.current = text;
    committedSentencesRef.current = [];
    activePartialRef.current = '';
    audioQueueRef.current = [];
    setLastTranscript('');
    setTopBarMessage('');
    setDictationPhase('listening');

    // Measure live mic RMS throttled ~45ms (or gentle wave fallback if sandbox has no mic)
    const samples = new Uint8Array(128);
    let tick = 0;
    meterTimerRef.current = window.setInterval(() => {
      const analyser = analyserRef.current;
      if (analyser) {
        analyser.getByteTimeDomainData(samples);
        let sumSq = 0;
        for (let i = 0; i < samples.length; i++) {
          const v = (samples[i] - 128) / 128;
          sumSq += v * v;
        }
        const rms = Math.sqrt(sumSq / samples.length);
        setVoiceLevel(Math.max(0.18, Math.min(1, rms * 5.2)));
      } else {
        tick += 0.35;
        setVoiceLevel(0.32 + Math.abs(Math.sin(tick)) * 0.28);
      }
    }, 45);

    // Enqueue the very first word immediately so recording never misses the start
    let idx = 0;
    audioQueueRef.current.push(DICTATION_SAMPLE_WORDS[idx++]);

    producerTimerRef.current = window.setInterval(() => {
      if (idx >= DICTATION_SAMPLE_WORDS.length) {
        if (producerTimerRef.current !== null) {
          window.clearInterval(producerTimerRef.current);
          producerTimerRef.current = null;
        }
        return;
      }
      audioQueueRef.current.push(DICTATION_SAMPLE_WORDS[idx++]);
    }, 220);

    consumerTimerRef.current = window.setInterval(() => {
      consumeNextQueuedToken();
    }, 360);
  };

  const stopDictationAndDrainQueue = () => {
    if (producerTimerRef.current !== null) {
      window.clearInterval(producerTimerRef.current);
      producerTimerRef.current = null;
    }
    stopVoiceMeter();
    mediaStreamRef.current?.getTracks().forEach((t) => t.stop());
    mediaStreamRef.current = null;

    if (audioQueueRef.current.length === 0) {
      finalizeDictation();
      return;
    }

    setDictationPhase('draining');
    if (consumerTimerRef.current !== null) {
      window.clearInterval(consumerTimerRef.current);
    }
    consumerTimerRef.current = window.setInterval(() => {
      consumeNextQueuedToken();
      if (audioQueueRef.current.length === 0) {
        finalizeDictation();
      }
    }, 180);
  };

  const handleMicToggle = () => {
    if (isSensitiveField) return;
    if (dictationPhase === 'idle') {
      void startDictation();
    } else if (dictationPhase === 'listening') {
      stopDictationAndDrainQueue();
    }
  };

  const handleCopyTranscript = () => {
    if (!lastTranscript) return;
    navigator.clipboard?.writeText(lastTranscript).catch(() => {});
    setLastTranscript('');
  };

  const handleClearLearnedWords = () => {
    setLearned({ words: {}, bigrams: {} });
    flashHint('Learned words cleared');
  };

  const chosenModel = VOICE_MODELS[selectedModel];
  const isChosenDownloaded = downloadedModels[selectedModel];
  const isChosenDownloading = downloadingModel === selectedModel;
  const activeStyle = getStyleById(styleId);
  const activeTheme = getThemeById(themeId);
  const activeHeightPct = isLandscape ? landscapeHeightPct : portraitHeightPct;

  return (
    <div className="min-h-screen bg-canvas text-ink">
      <header className="sticky top-0 z-20 border-b border-line-subtle bg-canvas/95 backdrop-blur">
        <div className="mx-auto flex h-14 max-w-6xl items-center justify-between gap-8 px-6">
          <span className="shrink-0 whitespace-nowrap text-base font-semibold tracking-tight text-ink">
            CalmKeys
          </span>

          <nav className="flex items-center gap-6 text-sm font-medium">
            <button
              type="button"
              onClick={() => setView('preview')}
              className={`shrink-0 whitespace-nowrap border-b-2 py-1 transition-colors ${
                view === 'preview'
                  ? 'border-teal text-ink'
                  : 'border-transparent text-ink-muted hover:text-ink'
              }`}
            >
              Preview
            </button>
            <button
              type="button"
              onClick={() => setView('source')}
              className={`shrink-0 whitespace-nowrap border-b-2 py-1 transition-colors ${
                view === 'source'
                  ? 'border-teal text-ink'
                  : 'border-transparent text-ink-muted hover:text-ink'
              }`}
            >
              Android Source
            </button>
          </nav>

          <button
            type="button"
            onClick={() => {
              void downloadAndroidProjectZip();
            }}
            className="flex h-9 shrink-0 items-center gap-2 whitespace-nowrap rounded-lg bg-teal px-4 text-xs font-semibold text-[#082421] transition-colors hover:bg-teal-strong"
          >
            <Download className="h-3.5 w-3.5" />
            <span>Download ZIP</span>
          </button>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-8">
        {view === 'source' ? (
          <SourceBrowser />
        ) : (
          <div className="grid grid-cols-1 items-start gap-12 lg:grid-cols-[448px_1fr]">
            {/* Android Phone Preview */}
            <div className="relative mx-auto w-full max-w-[448px] overflow-hidden rounded-[28px] border border-line bg-canvas shadow-2xl shadow-black/40">
              {showLoadingOverlay && (
                <LoadingScreen
                  ready={appReady}
                  onFinished={() => setShowLoadingOverlay(false)}
                />
              )}

              {!setupCompleted ? (
                <SetupWalkthrough
                  step={setupStep}
                  totalSteps={7}
                  onStepChange={setSetupStep}
                  onFinish={() => {
                    setSetupCompleted(true);
                    setSetupStep(1);
                  }}
                  keyboardEnabled={keyboardEnabled}
                  onEnableKeyboard={() => {
                    setKeyboardEnabled(true);
                    flashHint('Opens Android keyboard settings');
                  }}
                  keyboardSelected={keyboardSelected}
                  onSelectKeyboard={() => {
                    setKeyboardSelected(true);
                    flashHint('Opens Android keyboard picker');
                  }}
                  micGranted={micGranted}
                  onRequestMic={() => {
                    void handleRequestMicPermission();
                  }}
                  selectedModel={selectedModel}
                  onChooseModel={setSelectedModel}
                  downloadedModels={downloadedModels}
                  downloadingModel={downloadingModel}
                  downloadProgress={downloadProgress}
                  onDownloadModel={handleDownloadModel}
                  styleId={styleId}
                  onStyleChange={setStyleId}
                  themeId={themeId}
                  onThemeChange={setThemeId}
                  activeHeightPct={activeHeightPct}
                  onOpenHeightModal={() => setHeightModalOpen(true)}
                  testTextareaSlot={
                    <textarea
                      ref={textareaRef}
                      value={text}
                      onChange={(e) => {
                        setText(e.target.value);
                        setSelection({
                          start: e.target.selectionStart,
                          end: e.target.selectionEnd,
                        });
                      }}
                      onSelect={(e) => {
                        const el = e.currentTarget;
                        setSelection({ start: el.selectionStart, end: el.selectionEnd });
                      }}
                      placeholder="Type or dictate here…"
                      rows={3}
                      className="calm-scroll w-full resize-none rounded-xl border border-line bg-surface p-3.5 text-[15px] leading-relaxed text-ink placeholder:text-ink-subtle focus:border-teal-strong focus:outline-none"
                    />
                  }
                  keyboardSlot={
                    <KeyboardView
                      currentWord={currentWord}
                      shiftMode={shiftMode}
                      onShiftChange={setShiftMode}
                      onInsertText={handleInsertText}
                      onSpace={handleSpace}
                      onEnter={handleEnter}
                      onBackspace={handleBackspace}
                      onCursorMove={handleCursorMove}
                      onApplySuggestion={handleApplySuggestion}
                      onSelectAll={handleSelectAll}
                      onCopy={handleCopy}
                      onCut={handleCut}
                      onPaste={() => {
                        void handlePaste();
                      }}
                      onUndo={handleUndo}
                      onRedo={handleRedo}
                      clipboardHistory={clipboardHistory}
                      onPasteClipboardItem={handlePasteClipboardItem}
                      onTogglePinClipboardItem={handleTogglePinClipboardItem}
                      onDeleteClipboardItem={handleDeleteClipboardItem}
                      vibrationEnabled={vibrationEnabled}
                      onToggleVibration={() => setVibrationEnabled((v) => !v)}
                      dictationPhase={dictationPhase}
                      onMicToggle={handleMicToggle}
                      lastTranscript={lastTranscript}
                      onCopyTranscript={handleCopyTranscript}
                      topBarMessage={topBarMessage}
                      suggestionsOverride={learnedSuggestions}
                      styleId={styleId}
                      themeId={themeId}
                      heightPercent={activeHeightPct}
                      voiceLevel={voiceLevel}
                      oneHandedLeft={oneHandedLeft}
                      onToggleOneHandedSide={() => setOneHandedLeft((left) => !left)}
                    />
                  }
                />
              ) : (
                <>
              <div className="flex flex-col px-5 pb-4 pt-6">
                <h1 className="mb-5 text-[22px] font-semibold tracking-tight text-ink">
                  CalmKeys
                </h1>

                <div className="flex flex-col gap-2.5">
                  <button
                    type="button"
                    onClick={() => {
                      setKeyboardEnabled(true);
                      flashHint('Opens Android keyboard settings');
                    }}
                    className={`flex h-11 w-full items-center justify-center gap-2 rounded-xl text-sm font-semibold transition-colors ${
                      keyboardEnabled
                        ? 'bg-teal-soft text-teal'
                        : 'bg-teal text-[#082421] hover:bg-teal-strong'
                    }`}
                  >
                    {keyboardEnabled && <Check className="h-4 w-4" />}
                    <span>1. Enable keyboard</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      setKeyboardSelected(true);
                      flashHint('Opens Android keyboard picker');
                    }}
                    className={`flex h-11 w-full items-center justify-center gap-2 rounded-xl border text-sm font-medium transition-colors ${
                      keyboardSelected
                        ? 'border-teal-strong/60 text-teal'
                        : 'border-line text-ink hover:bg-surface'
                    }`}
                  >
                    {keyboardSelected && <Check className="h-4 w-4" />}
                    <span>2. Switch to this keyboard</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      void handleRequestMicPermission();
                    }}
                    className={`flex h-11 w-full items-center justify-center gap-2 rounded-xl border text-sm font-medium transition-colors ${
                      micGranted
                        ? 'border-teal-strong/60 text-teal'
                        : 'border-line text-ink hover:bg-surface'
                    }`}
                  >
                    {micGranted ? (
                      <Check className="h-4 w-4" />
                    ) : (
                      <Mic className="h-4 w-4 text-ink-muted" />
                    )}
                    <span>Microphone permission</span>
                  </button>

                  {/* Single chosen voice model row; tap to switch between Fast and Accurate */}
                  <div className="rounded-xl border border-line bg-surface p-3">
                    <div className="flex items-center justify-between gap-3">
                      <button
                        type="button"
                        onClick={() => setModelPickerOpen((open) => !open)}
                        className="flex min-w-0 flex-1 items-center gap-2 text-left"
                      >
                        <div className="min-w-0">
                          <div className="flex items-center gap-1.5 text-sm font-semibold text-ink">
                            <span>{chosenModel.label}</span>
                            <ChevronDown
                              className={`h-4 w-4 text-ink-muted transition-transform ${
                                modelPickerOpen ? 'rotate-180' : ''
                              }`}
                            />
                          </div>
                          <div className="text-xs text-ink-muted">
                            {chosenModel.size}
                            {isChosenDownloading
                              ? ' · Downloading…'
                              : isChosenDownloaded
                                ? ' · Downloaded'
                                : ''}
                          </div>
                        </div>
                      </button>

                      {isChosenDownloaded ? (
                        <button
                          type="button"
                          onClick={() => handleDeleteModel(selectedModel)}
                          className="flex h-9 shrink-0 items-center gap-1.5 rounded-lg border border-line px-3 text-xs font-medium text-ink-muted transition-colors hover:bg-surface-key hover:text-ink"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                          <span>Delete</span>
                        </button>
                      ) : (
                        <button
                          type="button"
                          disabled={downloadingModel !== null}
                          onClick={() => handleDownloadModel(selectedModel)}
                          className="flex h-9 shrink-0 items-center rounded-lg border border-teal-strong/70 px-3.5 text-xs font-medium text-teal transition-colors hover:bg-teal-soft disabled:opacity-60"
                        >
                          {isChosenDownloading ? `${downloadProgress}%` : 'Download'}
                        </button>
                      )}
                    </div>

                    {isChosenDownloading && (
                      <div className="mt-2.5 h-1.5 w-full overflow-hidden rounded-full bg-canvas">
                        <div
                          className="h-full rounded-full bg-teal transition-[width] duration-150"
                          style={{ width: `${downloadProgress}%` }}
                        />
                      </div>
                    )}

                    {modelPickerOpen && (
                      <div className="mt-2.5 space-y-1 border-t border-line-subtle pt-2">
                        {(['fast', 'accurate'] as ModelId[]).map((id) => {
                          const m = VOICE_MODELS[id];
                          const active = selectedModel === id;
                          const dl = downloadedModels[id];
                          return (
                            <button
                              key={id}
                              type="button"
                              onClick={() => {
                                setSelectedModel(id);
                                setModelPickerOpen(false);
                              }}
                              className={`flex w-full items-center justify-between rounded-lg px-2.5 py-2 text-left text-xs transition-colors ${
                                active
                                  ? 'bg-teal-soft text-teal'
                                  : 'text-ink hover:bg-surface-key'
                              }`}
                            >
                              <span>
                                <span className="font-semibold">{m.label}</span>
                                <span className="ml-1.5 text-ink-muted">
                                  {m.size}
                                  {dl ? ' · Downloaded' : ''}
                                </span>
                              </span>
                              {active && <Check className="h-3.5 w-3.5 shrink-0" />}
                            </button>
                          );
                        })}
                      </div>
                    )}
                  </div>

                  {/* Compact Style / Theme / Keyboard height settings */}
                  <div className="rounded-xl border border-line bg-surface">
                    <button
                      type="button"
                      onClick={() => {
                        setStylePickerOpen((v) => !v);
                        setThemePickerOpen(false);
                      }}
                      className="flex w-full items-center justify-between gap-3 px-3.5 py-2.5 text-left text-sm transition-colors hover:bg-surface-key/40"
                    >
                      <span className="font-medium text-ink">Style</span>
                      <span className="flex items-center gap-1.5 text-xs text-ink-muted">
                        <span>{activeStyle.label}</span>
                        <ChevronDown
                          className={`h-3.5 w-3.5 transition-transform ${
                            stylePickerOpen ? 'rotate-180' : ''
                          }`}
                        />
                      </span>
                    </button>
                    {stylePickerOpen && (
                      <div className="grid grid-cols-2 gap-1 border-t border-line-subtle p-2">
                        {KEYBOARD_STYLES.map((s) => {
                          const active = s.id === styleId;
                          return (
                            <button
                              key={s.id}
                              type="button"
                              onClick={() => {
                                setStyleId(s.id);
                                setStylePickerOpen(false);
                              }}
                              className={`flex items-center justify-between rounded-lg px-2.5 py-1.5 text-left text-xs transition-colors ${
                                active
                                  ? 'bg-teal-soft font-semibold text-teal'
                                  : 'text-ink hover:bg-surface-key'
                              }`}
                            >
                              <span>{s.label}</span>
                              {active && <Check className="h-3.5 w-3.5 shrink-0" />}
                            </button>
                          );
                        })}
                      </div>
                    )}

                    <button
                      type="button"
                      onClick={() => {
                        setThemePickerOpen((v) => !v);
                        setStylePickerOpen(false);
                      }}
                      className="flex w-full items-center justify-between gap-3 border-t border-line-subtle px-3.5 py-2.5 text-left text-sm transition-colors hover:bg-surface-key/40"
                    >
                      <span className="font-medium text-ink">Theme</span>
                      <span className="flex items-center gap-2 text-xs text-ink-muted">
                        <span
                          aria-hidden="true"
                          style={{ background: activeTheme.bgGradient }}
                          className="h-3.5 w-3.5 rounded-full border border-white/25"
                        />
                        <span>{activeTheme.label}</span>
                        <ChevronDown
                          className={`h-3.5 w-3.5 transition-transform ${
                            themePickerOpen ? 'rotate-180' : ''
                          }`}
                        />
                      </span>
                    </button>
                    {themePickerOpen && (
                      <div className="grid grid-cols-2 gap-1 border-t border-line-subtle p-2">
                        {KEYBOARD_THEMES.map((t) => {
                          const active = t.id === themeId;
                          return (
                            <button
                              key={t.id}
                              type="button"
                              onClick={() => {
                                setThemeId(t.id);
                                setThemePickerOpen(false);
                              }}
                              className={`flex items-center gap-2 rounded-lg px-2.5 py-1.5 text-left text-xs transition-colors ${
                                active
                                  ? 'bg-teal-soft font-semibold text-teal'
                                  : 'text-ink hover:bg-surface-key'
                              }`}
                            >
                              <span
                                aria-hidden="true"
                                style={{ background: t.bgGradient }}
                                className="h-3.5 w-3.5 shrink-0 rounded-full border border-white/25"
                              />
                              <span className="truncate">{t.label}</span>
                            </button>
                          );
                        })}
                      </div>
                    )}

                    <button
                      type="button"
                      onClick={() => setHeightModalOpen(true)}
                      className="flex w-full items-center justify-between gap-3 border-t border-line-subtle px-3.5 py-2.5 text-left text-sm transition-colors hover:bg-surface-key/40"
                    >
                      <span className="font-medium text-ink">Keyboard height</span>
                      <span className="font-mono text-xs tabular-nums text-teal">
                        {activeHeightPct}%
                      </span>
                    </button>
                  </div>

                  <button
                    type="button"
                    onClick={handleClearLearnedWords}
                    className="flex h-10 w-full items-center justify-center rounded-xl border border-line text-xs font-medium text-ink-muted transition-colors hover:bg-surface hover:text-ink"
                  >
                    Clear learned words
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      setSetupStep(1);
                      setSetupCompleted(false);
                    }}
                    className="flex h-10 w-full items-center justify-center rounded-xl border border-line text-xs font-medium text-ink-muted transition-colors hover:bg-surface hover:text-ink"
                  >
                    Run setup again
                  </button>
                </div>

                {setupHint && (
                  <p className="mt-2.5 text-center text-xs text-ink-muted">{setupHint}</p>
                )}

                <div className="mt-3.5 flex flex-wrap gap-1">
                  {FIELD_TYPES.map((ft) => {
                    const active = fieldType === ft.id;
                    return (
                      <button
                        key={ft.id}
                        type="button"
                        onClick={() => {
                          setFieldType(ft.id);
                          setText('');
                          setSelection({ start: 0, end: 0 });
                          setLastTranscript('');
                          setTopBarMessage('');
                          if (ft.id === 'pin' || ft.id === 'password') {
                            if (dictationPhase !== 'idle') {
                              stopDictationAndDrainQueue();
                            }
                          }
                        }}
                        className={`rounded-md px-2 py-1 text-[11px] font-medium transition-colors ${
                          active
                            ? 'bg-teal-soft text-teal'
                            : 'border border-line text-ink-muted hover:text-ink'
                        }`}
                      >
                        {ft.label}
                      </button>
                    );
                  })}
                </div>

                {fieldType === 'text' ? (
                  <textarea
                    ref={textareaRef}
                    value={text}
                    onChange={(e) => {
                      setText(e.target.value);
                      setSelection({
                        start: e.target.selectionStart,
                        end: e.target.selectionEnd,
                      });
                    }}
                    onSelect={(e) => {
                      const el = e.currentTarget;
                      setSelection({ start: el.selectionStart, end: el.selectionEnd });
                    }}
                    placeholder="Type or dictate here…"
                    rows={4}
                    className="calm-scroll mt-2 w-full resize-none rounded-xl border border-line bg-surface p-3.5 text-[15px] leading-relaxed text-ink placeholder:text-ink-subtle focus:border-teal-strong focus:outline-none"
                  />
                ) : (
                  <input
                    ref={inputRef}
                    type={isSensitiveField ? 'password' : 'text'}
                    inputMode={
                      fieldType === 'phone'
                        ? 'tel'
                        : fieldType === 'decimal'
                          ? 'decimal'
                          : fieldType === 'password'
                            ? 'text'
                            : 'numeric'
                    }
                    value={text}
                    onChange={(e) => {
                      setText(e.target.value);
                      setSelection({
                        start: e.target.selectionStart ?? e.target.value.length,
                        end: e.target.selectionEnd ?? e.target.value.length,
                      });
                    }}
                    onSelect={(e) => {
                      const el = e.currentTarget;
                      setSelection({
                        start: el.selectionStart ?? 0,
                        end: el.selectionEnd ?? 0,
                      });
                    }}
                    placeholder={
                      FIELD_TYPES.find((ft) => ft.id === fieldType)?.placeholder ??
                      'Type here…'
                    }
                    className="mt-2 h-12 w-full rounded-xl border border-line bg-surface px-3.5 text-[16px] tracking-wide text-ink placeholder:text-ink-subtle focus:border-teal-strong focus:outline-none"
                  />
                )}
              </div>

              <KeyboardView
                currentWord={currentWord}
                shiftMode={shiftMode}
                onShiftChange={setShiftMode}
                onInsertText={handleInsertText}
                onSpace={handleSpace}
                onEnter={handleEnter}
                onBackspace={handleBackspace}
                onCursorMove={handleCursorMove}
                onApplySuggestion={handleApplySuggestion}
                onSelectAll={handleSelectAll}
                onCopy={handleCopy}
                onCut={handleCut}
                onPaste={() => {
                  void handlePaste();
                }}
                onUndo={handleUndo}
                onRedo={handleRedo}
                clipboardHistory={clipboardHistory}
                onPasteClipboardItem={handlePasteClipboardItem}
                onTogglePinClipboardItem={handleTogglePinClipboardItem}
                onDeleteClipboardItem={handleDeleteClipboardItem}
                vibrationEnabled={vibrationEnabled}
                onToggleVibration={() => setVibrationEnabled((v) => !v)}
                dictationPhase={dictationPhase}
                onMicToggle={handleMicToggle}
                lastTranscript={lastTranscript}
                onCopyTranscript={handleCopyTranscript}
                topBarMessage={topBarMessage}
                suggestionsOverride={learnedSuggestions}
                styleId={styleId}
                themeId={themeId}
                heightPercent={activeHeightPct}
                voiceLevel={voiceLevel}
                oneHandedLeft={oneHandedLeft}
                onToggleOneHandedSide={() => setOneHandedLeft((left) => !left)}
                inputFieldType={fieldType}
              />
                </>
              )}
            </div>

            {/* Quiet Companion Column */}
            <section className="max-w-lg pt-2 lg:pt-8">
              <h2 className="text-balance text-3xl font-semibold tracking-tight text-ink">
                Native Kotlin keyboard built for offline typing and voice
              </h2>
              <p className="mt-4 text-[15px] leading-relaxed text-ink-muted">
                The complete Android <code className="font-mono text-[13px] text-ink">InputMethodService</code> project is bundled and ready to open in Android Studio. Because this browser workspace runs a web preview instead of an Android Gradle compiler, download the project ZIP to build and install the APK on a device.
              </p>

              <div className="mt-8 space-y-5 border-t border-line pt-6 text-sm">
                <div>
                  <div className="font-medium text-ink">Voice typing reliability fixes</div>
                  <p className="mt-1 text-ink-muted">
                    Audio capture starts with a readiness latch before the first word, uses an 8× hardware ring buffer plus unbounded FIFO queue so no audio is skipped while decoding, commits each completed sentence independently so partials are never overwritten, and drains remaining hardware/queued audio when stopped.
                  </p>
                </div>

                <div className="border-t border-line-subtle pt-5">
                  <div className="font-medium text-ink">On-device word learning</div>
                  <p className="mt-1 text-ink-muted">
                    Suggestions learn your word frequencies and bigram word pairs locally to finish words as you type and predict the next word after a space. Learning is skipped in password fields and can be reset with Clear learned words.
                  </p>
                </div>

                <div className="border-t border-line-subtle pt-5">
                  <div className="font-medium text-ink">English-only Moonshine models</div>
                  <p className="mt-1 text-ink-muted">
                    Choose between Fast (<code className="font-mono text-xs text-ink">tiny-streaming-en</code>, ~45 MB) and Accurate (<code className="font-mono text-xs text-ink">small-streaming-en</code>, ~170 MB). Both are locked to English (<code className="font-mono text-xs text-ink">en</code>) with no language detection or picker.
                  </p>
                </div>
              </div>

              <div className="mt-8 flex items-center gap-3">
                <button
                  type="button"
                  onClick={() => {
                    void downloadAndroidProjectZip();
                  }}
                  className="flex h-10 items-center gap-2 rounded-lg bg-teal px-5 text-sm font-semibold text-[#082421] transition-colors hover:bg-teal-strong"
                >
                  <Download className="h-4 w-4" />
                  <span>Download Android project</span>
                </button>
                <button
                  type="button"
                  onClick={() => setView('source')}
                  className="flex h-10 items-center rounded-lg border border-line px-4 text-sm font-medium text-ink transition-colors hover:bg-surface"
                >
                  Browse Kotlin files
                </button>
              </div>
            </section>
          </div>
        )}
      </main>

      {heightModalOpen && (
        <KeyboardHeightModal
          open
          isLandscape={isLandscape}
          initialPercent={activeHeightPct}
          styleId={styleId}
          themeId={themeId}
          onSave={(pct) => {
            if (isLandscape) setLandscapeHeightPct(pct);
            else setPortraitHeightPct(pct);
            setHeightModalOpen(false);
          }}
          onCancel={() => setHeightModalOpen(false)}
        />
      )}
    </div>
  );
}
