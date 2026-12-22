import JSZip from 'jszip';

export interface ProjectFile {
  path: string;
  content: string;
}

// Automatically bundles every native Android text/Kotlin/XML/Gradle file from /android-project
// Binary files (.keystore, .jar) are excluded from the ?raw text glob and added separately as bytes.
const rawModules = import.meta.glob(
  [
    '../../android-project/**/*',
    '!../../android-project/**/*.keystore',
    '!../../android-project/**/*.jar',
  ],
  {
    query: '?raw',
    import: 'default',
    eager: true,
  }
) as Record<string, string>;

const binaryModules = import.meta.glob('../../android-project/**/*.keystore', {
  query: '?url',
  import: 'default',
  eager: true,
}) as Record<string, string>;

const workflowModules = import.meta.glob('../../.github/workflows/build.yml', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

export const ANDROID_PROJECT_FILES: ProjectFile[] = Object.entries(rawModules)
  .map(([fullPath, content]) => ({
    path: fullPath.replace(/^\.\.\/\.\.\/android-project\//, ''),
    content: typeof content === 'string' ? content : '',
  }))
  .sort((a, b) => {
    // Keep key Kotlin files and README near top for easy inspection
    const priority = (p: string) => {
      if (p.endsWith('CalmKeyboardService.kt')) return 0;
      if (p.endsWith('MoonshineDictationEngine.kt')) return 1;
      if (p.endsWith('MainActivity.kt')) return 2;
      if (p.endsWith('SetupPrefs.kt')) return 3;
      if (p.endsWith('LoadingGlowView.kt')) return 4;
      if (p.endsWith('ClipboardHistoryStore.kt')) return 5;
      if (p.endsWith('UserWordLearner.kt')) return 6;
      if (p.endsWith('OfflineDictionary.kt')) return 7;
      if (p.endsWith('build.gradle.kts') && p.startsWith('app/')) return 8;
      if (p.endsWith('AndroidManifest.xml')) return 9;
      if (p === 'README.md') return 10;
      return 12;
    };
    const pa = priority(a.path);
    const pb = priority(b.path);
    if (pa !== pb) return pa - pb;
    return a.path.localeCompare(b.path);
  });

export async function downloadAndroidProjectZip(): Promise<void> {
  const zip = new JSZip();
  const root = zip.folder('CalmKeys-Android');
  if (!root) return;

  for (const file of ANDROID_PROJECT_FILES) {
    root.file(file.path, file.content, {
      unixPermissions: file.path === 'gradlew' ? '755' : '644',
    });
  }

  for (const [fullPath, url] of Object.entries(binaryModules)) {
    const relPath = fullPath.replace(/^\.\.\/\.\.\/android-project\//, '');
    const res = await fetch(url);
    if (res.ok) {
      root.file(relPath, await res.arrayBuffer());
    }
  }

  for (const [, content] of Object.entries(workflowModules)) {
    zip.file('.github/workflows/build.yml', content);
  }

  const blob = await zip.generateAsync({ type: 'blob' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = 'CalmKeys-Android-Project.zip';
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
