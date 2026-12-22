import { useState } from 'react';
import { Check, Copy, Download, FileCode2 } from 'lucide-react';
import { ANDROID_PROJECT_FILES, downloadAndroidProjectZip } from '../data/androidProject';

export function SourceBrowser() {
  const [selectedPath, setSelectedPath] = useState<string>(
    ANDROID_PROJECT_FILES[0]?.path ?? ''
  );
  const [copied, setCopied] = useState(false);

  const selectedFile = ANDROID_PROJECT_FILES.find((f) => f.path === selectedPath) ?? ANDROID_PROJECT_FILES[0];

  const handleCopyFile = async () => {
    if (!selectedFile) return;
    await navigator.clipboard.writeText(selectedFile.content);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1400);
  };

  return (
    <div className="mx-auto grid w-full max-w-6xl grid-cols-1 overflow-hidden rounded-2xl border border-line bg-surface lg:h-[680px] lg:grid-cols-[300px_1fr]">
      {/* File Tree */}
      <aside className="calm-scroll flex max-h-60 flex-col border-b border-line bg-[#12181b] lg:max-h-none lg:border-b-0 lg:border-r">
        <div className="flex items-center justify-between border-b border-line px-4 py-3">
          <span className="text-xs font-semibold text-ink">Android Project</span>
          <span className="font-mono text-[11px] tabular-nums text-ink-subtle">
            {ANDROID_PROJECT_FILES.length} files
          </span>
        </div>
        <div className="calm-scroll flex-1 overflow-y-auto p-2">
          {ANDROID_PROJECT_FILES.map((file) => {
            const active = file.path === selectedFile?.path;
            const fileName = file.path.split('/').pop() ?? file.path;
            const folder = file.path.includes('/')
              ? file.path.slice(0, file.path.lastIndexOf('/'))
              : '';
            return (
              <button
                key={file.path}
                type="button"
                onClick={() => setSelectedPath(file.path)}
                className={`mb-0.5 flex w-full items-start gap-2 rounded-lg px-2.5 py-2 text-left transition-colors ${
                  active
                    ? 'bg-teal-soft text-teal'
                    : 'text-ink-muted hover:bg-surface-key hover:text-ink'
                }`}
              >
                <FileCode2 className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                <div className="min-w-0 flex-1">
                  <div className="truncate font-mono text-xs font-medium">{fileName}</div>
                  {folder && (
                    <div className="truncate font-mono text-[10px] text-ink-subtle">
                      {folder}
                    </div>
                  )}
                </div>
              </button>
            );
          })}
        </div>
      </aside>

      {/* Code Viewer */}
      <div className="flex min-w-0 flex-1 flex-col bg-canvas">
        <div className="flex items-center justify-between gap-4 border-b border-line bg-surface px-4 py-2.5">
          <span className="truncate font-mono text-xs text-ink-muted">
            {selectedFile?.path}
          </span>
          <div className="flex shrink-0 items-center gap-2">
            <button
              type="button"
              onClick={handleCopyFile}
              className="flex h-8 items-center gap-1.5 whitespace-nowrap rounded-lg border border-line bg-surface-key px-3 text-xs font-medium text-ink transition-colors hover:bg-surface-pressed"
            >
              {copied ? (
                <>
                  <Check className="h-3.5 w-3.5 text-teal" />
                  <span>Copied</span>
                </>
              ) : (
                <>
                  <Copy className="h-3.5 w-3.5" />
                  <span>Copy</span>
                </>
              )}
            </button>
            <button
              type="button"
              onClick={() => {
                void downloadAndroidProjectZip();
              }}
              className="flex h-8 items-center gap-1.5 whitespace-nowrap rounded-lg bg-teal px-3 text-xs font-semibold text-[#082421] transition-colors hover:bg-teal-strong"
            >
              <Download className="h-3.5 w-3.5" />
              <span>Download ZIP</span>
            </button>
          </div>
        </div>

        <pre className="calm-scroll flex-1 overflow-auto p-4 font-mono text-[12.5px] leading-relaxed text-[#d4e1e5]">
          <code>{selectedFile?.content}</code>
        </pre>
      </div>
    </div>
  );
}
