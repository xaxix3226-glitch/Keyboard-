import React from 'react';
import { Check, Mic } from 'lucide-react';
import {
  getThemeById,
  KEYBOARD_STYLES,
  KEYBOARD_THEMES,
  KeyboardStyleId,
  KeyboardThemeId,
} from '../data/keyboardAppearance';

export type SetupModelId = 'fast' | 'accurate';

interface SetupWalkthroughProps {
  step: number;
  totalSteps: number;
  onStepChange: (step: number) => void;
  onFinish: () => void;
  keyboardEnabled: boolean;
  onEnableKeyboard: () => void;
  keyboardSelected: boolean;
  onSelectKeyboard: () => void;
  micGranted: boolean;
  onRequestMic: () => void;
  selectedModel: SetupModelId;
  onChooseModel: (id: SetupModelId) => void;
  downloadedModels: Record<SetupModelId, boolean>;
  downloadingModel: SetupModelId | null;
  downloadProgress: number;
  onDownloadModel: (id: SetupModelId) => void;
  styleId: KeyboardStyleId;
  onStyleChange: (id: KeyboardStyleId) => void;
  themeId: KeyboardThemeId;
  onThemeChange: (id: KeyboardThemeId) => void;
  activeHeightPct: number;
  onOpenHeightModal: () => void;
  testTextareaSlot: React.ReactNode;
  keyboardSlot: React.ReactNode;
}

const MODELS: Array<{ id: SetupModelId; label: string; size: string }> = [
  { id: 'fast', label: 'Fast', size: '~45 MB' },
  { id: 'accurate', label: 'Accurate', size: '~170 MB' },
];

export function SetupWalkthrough({
  step,
  totalSteps,
  onStepChange,
  onFinish,
  keyboardEnabled,
  onEnableKeyboard,
  keyboardSelected,
  onSelectKeyboard,
  micGranted,
  onRequestMic,
  selectedModel,
  onChooseModel,
  downloadedModels,
  downloadingModel,
  downloadProgress,
  onDownloadModel,
  styleId,
  onStyleChange,
  themeId,
  onThemeChange,
  activeHeightPct,
  onOpenHeightModal,
  testTextareaSlot,
  keyboardSlot,
}: SetupWalkthroughProps) {
  const canSkip = step === 5 || step === 6;
  const anyModelDownloaded = downloadedModels.fast || downloadedModels.accurate;
  const pct = Math.round((step / totalSteps) * 100);
  const activeTheme = getThemeById(themeId);

  return (
    <div className="flex min-h-[640px] flex-col">
      {/* Progress bar + step counter */}
      <div className="px-5 pt-5">
        <div className="h-1.5 w-full overflow-hidden rounded-full bg-surface">
          <div
            className="h-full rounded-full bg-teal transition-[width] duration-200"
            style={{ width: `${pct}%` }}
          />
        </div>
        <div className="mt-2.5 text-xs text-ink-muted">
          Step {step} of {totalSteps}
        </div>
      </div>

      {/* Single step body */}
      <div className={`flex flex-1 flex-col justify-center ${step === 7 ? 'px-5 pb-3 pt-4' : 'px-5 py-6'}`}>
        {step === 1 && (
          <div>
            <div className="mb-5 flex h-20 w-20 items-center justify-center rounded-[20px] border border-white/15 bg-[#182228]/70 shadow-lg">
              <svg viewBox="0 0 24 24" className="h-10 w-10 fill-[#2dd4bf]" aria-hidden="true">
                <path d="M4,6h16a2,2 0 0,1 2,2v8a2,2 0 0,1 -2,2H4a2,2 0 0,1 -2,-2V8a2,2 0 0,1 2,-2zM5,9v2h2V9H5zM8,9v2h2V9H8zM11,9v2h2V9h-2zM14,9v2h2V9h-2zM17,9v2h2V9h-2zM7,13v2h10v-2H7z" />
              </svg>
            </div>
            <h2 className="text-2xl font-semibold tracking-tight text-ink">
              Welcome to CalmKeys
            </h2>
            <p className="mt-2.5 text-sm leading-relaxed text-ink-muted">
              A calm, private keyboard with offline English voice typing. Let&apos;s set it up in a few quick steps.
            </p>
          </div>
        )}

        {step === 2 && (
          <div>
            <h2 className="flex items-center gap-2 text-xl font-semibold text-ink">
              {keyboardEnabled && <Check className="h-5 w-5 text-teal" />}
              <span>Enable the keyboard</span>
            </h2>
            <p className="mt-2 text-sm leading-relaxed text-ink-muted">
              Turn on CalmKeys in Android keyboard settings so you can use it in any app.
            </p>
            <button
              type="button"
              onClick={onEnableKeyboard}
              className={`mt-5 flex h-12 w-full items-center justify-center gap-2 rounded-xl text-sm font-semibold transition-colors ${
                keyboardEnabled
                  ? 'bg-teal-soft text-teal'
                  : 'bg-teal text-[#082421] hover:bg-teal-strong'
              }`}
            >
              {keyboardEnabled && <Check className="h-4 w-4" />}
              <span>{keyboardEnabled ? 'Keyboard enabled' : 'Open keyboard settings'}</span>
            </button>
          </div>
        )}

        {step === 3 && (
          <div>
            <h2 className="flex items-center gap-2 text-xl font-semibold text-ink">
              {keyboardSelected && <Check className="h-5 w-5 text-teal" />}
              <span>Switch to CalmKeys</span>
            </h2>
            <p className="mt-2 text-sm leading-relaxed text-ink-muted">
              Open the keyboard picker and select CalmKeys as your active keyboard.
            </p>
            <button
              type="button"
              onClick={onSelectKeyboard}
              className={`mt-5 flex h-12 w-full items-center justify-center gap-2 rounded-xl text-sm font-semibold transition-colors ${
                keyboardSelected
                  ? 'bg-teal-soft text-teal'
                  : 'bg-teal text-[#082421] hover:bg-teal-strong'
              }`}
            >
              {keyboardSelected && <Check className="h-4 w-4" />}
              <span>{keyboardSelected ? 'CalmKeys selected' : 'Open keyboard picker'}</span>
            </button>
          </div>
        )}

        {step === 4 && (
          <div>
            <h2 className="flex items-center gap-2 text-xl font-semibold text-ink">
              {micGranted && <Check className="h-5 w-5 text-teal" />}
              <span>Allow the microphone</span>
            </h2>
            <p className="mt-2 text-sm leading-relaxed text-ink-muted">
              Used only for on-device English voice dictation. Audio never leaves your device.
            </p>
            <button
              type="button"
              onClick={onRequestMic}
              className={`mt-5 flex h-12 w-full items-center justify-center gap-2 rounded-xl text-sm font-semibold transition-colors ${
                micGranted
                  ? 'bg-teal-soft text-teal'
                  : 'bg-teal text-[#082421] hover:bg-teal-strong'
              }`}
            >
              {micGranted ? <Check className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
              <span>{micGranted ? 'Microphone allowed' : 'Allow microphone'}</span>
            </button>
          </div>
        )}

        {step === 5 && (
          <div>
            <h2 className="flex items-center gap-2 text-xl font-semibold text-ink">
              {anyModelDownloaded && <Check className="h-5 w-5 text-teal" />}
              <span>Download a voice model</span>
            </h2>
            <p className="mt-2 text-sm leading-relaxed text-ink-muted">
              Choose an offline English model. You can skip this and download later.
            </p>
            <div className="mt-4 space-y-2.5">
              {MODELS.map((m) => {
                const isSelected = selectedModel === m.id;
                const isDownloaded = downloadedModels[m.id];
                const isDownloading = downloadingModel === m.id;
                return (
                  <div
                    key={m.id}
                    onClick={() => onChooseModel(m.id)}
                    className={`cursor-pointer rounded-xl border p-3.5 transition-colors ${
                      isSelected ? 'border-teal/70 bg-surface' : 'border-line bg-surface/60'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-3">
                      <div>
                        <div className="flex items-center gap-1.5 text-sm font-semibold text-ink">
                          {isDownloaded && <Check className="h-4 w-4 text-teal" />}
                          <span>{m.label}</span>
                        </div>
                        <div className="text-xs text-ink-muted">
                          {m.size}
                          {isDownloading
                            ? ` · ${downloadProgress}%`
                            : isDownloaded
                              ? ' · Downloaded'
                              : ''}
                        </div>
                      </div>
                      <button
                        type="button"
                        disabled={downloadingModel !== null || isDownloaded}
                        onClick={(e) => {
                          e.stopPropagation();
                          onChooseModel(m.id);
                          onDownloadModel(m.id);
                        }}
                        className={`h-9 rounded-lg px-3.5 text-xs font-semibold transition-colors disabled:opacity-70 ${
                          isDownloaded
                            ? 'bg-teal-soft text-teal'
                            : 'bg-teal text-[#082421] hover:bg-teal-strong'
                        }`}
                      >
                        {isDownloading ? `${downloadProgress}%` : isDownloaded ? 'Ready' : 'Download'}
                      </button>
                    </div>
                    {isDownloading && (
                      <div className="mt-2.5 h-1.5 w-full overflow-hidden rounded-full bg-canvas">
                        <div
                          className="h-full rounded-full bg-teal transition-[width] duration-150"
                          style={{ width: `${downloadProgress}%` }}
                        />
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        )}

        {step === 6 && (
          <div className="space-y-4">
            <div>
              <h2 className="text-xl font-semibold text-ink">Style, theme and height</h2>
              <p className="mt-1.5 text-sm text-ink-muted">
                Customize how CalmKeys looks. You can skip or change this anytime.
              </p>
            </div>

            <div>
              <div className="mb-1.5 text-xs font-medium text-ink-muted">Style</div>
              <div className="grid grid-cols-2 gap-1.5">
                {KEYBOARD_STYLES.map((s) => (
                  <button
                    key={s.id}
                    type="button"
                    onClick={() => onStyleChange(s.id)}
                    className={`rounded-lg border px-2.5 py-2 text-left text-xs transition-colors ${
                      s.id === styleId
                        ? 'border-teal/60 bg-teal-soft font-semibold text-teal'
                        : 'border-line bg-surface text-ink hover:bg-surface-key'
                    }`}
                  >
                    {s.label}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <div className="mb-1.5 text-xs font-medium text-ink-muted">
                Theme · {activeTheme.label}
              </div>
              <div className="grid grid-cols-5 gap-1.5">
                {KEYBOARD_THEMES.map((t) => (
                  <button
                    key={t.id}
                    type="button"
                    title={t.label}
                    onClick={() => onThemeChange(t.id)}
                    style={{ background: t.bgGradient }}
                    className={`h-8 rounded-lg border transition-transform ${
                      t.id === themeId
                        ? 'scale-105 border-teal ring-2 ring-teal/60'
                        : 'border-white/20 hover:scale-105'
                    }`}
                  />
                ))}
              </div>
            </div>

            <button
              type="button"
              onClick={onOpenHeightModal}
              className="flex w-full items-center justify-between rounded-xl border border-line bg-surface px-4 py-3 text-sm transition-colors hover:bg-surface-key/50"
            >
              <span className="font-medium text-ink">Keyboard height</span>
              <span className="font-mono text-xs font-semibold tabular-nums text-teal">
                {activeHeightPct}%
              </span>
            </button>
          </div>
        )}

        {step === 7 && (
          <div className="flex flex-1 flex-col">
            <h2 className="text-xl font-semibold text-ink">Try typing and voice</h2>
            <p className="mt-1.5 text-sm text-ink-muted">
              Test the keys or tap the mic below, then finish setup.
            </p>
            <div className="mt-3">{testTextareaSlot}</div>
          </div>
        )}
      </div>

      {/* Live keyboard preview immediately accessible on step 7 with zero loading screen */}
      {step === 7 && <div>{keyboardSlot}</div>}

      {/* Bottom navigation: Back · Skip (steps 5-6) · Next / Finish */}
      <div className="flex items-center justify-between gap-2 border-t border-line-subtle px-5 py-3.5">
        <button
          type="button"
          onClick={() => onStepChange(step - 1)}
          className={`h-10 rounded-xl border border-line px-4 text-xs font-medium text-ink-muted transition-colors hover:bg-surface hover:text-ink ${
            step === 1 ? 'invisible' : ''
          }`}
        >
          Back
        </button>

        <div className="flex items-center gap-2">
          {canSkip && (
            <button
              type="button"
              onClick={() => onStepChange(step + 1)}
              className="h-10 rounded-xl px-3 text-xs font-medium text-ink-muted transition-colors hover:bg-surface hover:text-ink"
            >
              Skip
            </button>
          )}
          <button
            type="button"
            onClick={() => {
              if (step < totalSteps) onStepChange(step + 1);
              else onFinish();
            }}
            className="h-10 rounded-xl bg-teal px-5 text-xs font-semibold text-[#082421] transition-colors hover:bg-teal-strong"
          >
            {step === totalSteps ? 'Finish' : 'Next'}
          </button>
        </div>
      </div>
    </div>
  );
}
