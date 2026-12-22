export type KeyboardStyleId =
  | 'frost_glass'
  | 'crystal_edge'
  | 'pill'
  | 'bubble'
  | 'one_pane'
  | 'floating'
  | 'split'
  | 'one_handed';

export interface KeyboardStyleDef {
  id: KeyboardStyleId;
  label: string;
}

export const KEYBOARD_STYLES: KeyboardStyleDef[] = [
  { id: 'frost_glass', label: 'Frost Glass' },
  { id: 'crystal_edge', label: 'Crystal Edge' },
  { id: 'pill', label: 'Pill' },
  { id: 'bubble', label: 'Bubble' },
  { id: 'one_pane', label: 'One Pane' },
  { id: 'floating', label: 'Floating' },
  { id: 'split', label: 'Split' },
  { id: 'one_handed', label: 'One-Handed' },
];

export type KeyboardThemeId =
  | 'rose_gold'
  | 'midnight_teal'
  | 'deep_ocean'
  | 'aurora'
  | 'lavender_mist'
  | 'emerald'
  | 'ruby'
  | 'pearl'
  | 'graphite'
  | 'berry_dusk';

export interface KeyboardThemeDef {
  id: KeyboardThemeId;
  label: string;
  bgGradient: string;
  orbColorA: string;
  orbColorB: string;
  letterBg: string;
  altBg: string;
  keyBorder: string;
  crystalBorder: string;
  glyphColor: string;
  glyphMuted: string;
  enterBg: string;
  enterGlyph: string;
  spaceBg: string;
  isLight?: boolean;
}

export const KEYBOARD_THEMES: KeyboardThemeDef[] = [
  {
    id: 'rose_gold',
    label: 'Rose Gold',
    bgGradient: 'linear-gradient(135deg, #8e5f5a 0%, #c48d75 55%, #d8a684 100%)',
    orbColorA: 'rgba(245, 201, 123, 0.28)',
    orbColorB: 'rgba(255, 190, 170, 0.22)',
    letterBg: 'rgba(255, 255, 255, 0.28)',
    altBg: 'rgba(255, 255, 255, 0.14)',
    keyBorder: 'rgba(255, 255, 255, 0.22)',
    crystalBorder: 'rgba(255, 224, 200, 0.58)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.72)',
    enterBg: '#f5c97b',
    enterGlyph: '#2d1e10',
    spaceBg: 'rgba(255, 255, 255, 0.16)',
  },
  {
    id: 'midnight_teal',
    label: 'Midnight Teal',
    bgGradient: 'linear-gradient(145deg, #0b1f23 0%, #12363b 55%, #18484e 100%)',
    orbColorA: 'rgba(45, 212, 191, 0.20)',
    orbColorB: 'rgba(56, 189, 248, 0.14)',
    letterBg: 'rgba(255, 255, 255, 0.24)',
    altBg: 'rgba(255, 255, 255, 0.10)',
    keyBorder: 'rgba(255, 255, 255, 0.16)',
    crystalBorder: 'rgba(45, 212, 191, 0.52)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.60)',
    enterBg: '#2563eb',
    enterGlyph: '#ffffff',
    spaceBg: 'rgba(255, 255, 255, 0.12)',
  },
  {
    id: 'deep_ocean',
    label: 'Deep Ocean',
    bgGradient: 'linear-gradient(145deg, #0b2147 0%, #143a74 55%, #1b4f9a 100%)',
    orbColorA: 'rgba(96, 165, 250, 0.24)',
    orbColorB: 'rgba(56, 189, 248, 0.16)',
    letterBg: 'rgba(255, 255, 255, 0.24)',
    altBg: 'rgba(255, 255, 255, 0.11)',
    keyBorder: 'rgba(255, 255, 255, 0.16)',
    crystalBorder: 'rgba(96, 165, 250, 0.58)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.64)',
    enterBg: '#3b82f6',
    enterGlyph: '#ffffff',
    spaceBg: 'rgba(255, 255, 255, 0.12)',
  },
  {
    id: 'aurora',
    label: 'Aurora',
    bgGradient: 'linear-gradient(135deg, #0f2d36 0%, #1d4e52 55%, #276e67 100%)',
    orbColorA: 'rgba(167, 139, 250, 0.25)',
    orbColorB: 'rgba(45, 212, 191, 0.20)',
    letterBg: 'rgba(255, 255, 255, 0.24)',
    altBg: 'rgba(255, 255, 255, 0.11)',
    keyBorder: 'rgba(255, 255, 255, 0.16)',
    crystalBorder: 'rgba(167, 139, 250, 0.52)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.64)',
    enterBg: '#a78bfa',
    enterGlyph: '#1a1333',
    spaceBg: 'rgba(255, 255, 255, 0.12)',
  },
  {
    id: 'lavender_mist',
    label: 'Lavender Mist',
    bgGradient: 'linear-gradient(135deg, #4b3f72 0%, #655897 55%, #7e73b5 100%)',
    orbColorA: 'rgba(237, 233, 254, 0.26)',
    orbColorB: 'rgba(196, 181, 253, 0.22)',
    letterBg: 'rgba(255, 255, 255, 0.26)',
    altBg: 'rgba(255, 255, 255, 0.13)',
    keyBorder: 'rgba(255, 255, 255, 0.20)',
    crystalBorder: 'rgba(237, 233, 254, 0.58)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.72)',
    enterBg: '#ddd6fe',
    enterGlyph: '#241942',
    spaceBg: 'rgba(255, 255, 255, 0.15)',
  },
  {
    id: 'emerald',
    label: 'Emerald',
    bgGradient: 'linear-gradient(135deg, #0a3327 0%, #11523c 55%, #166b4e 100%)',
    orbColorA: 'rgba(52, 211, 153, 0.22)',
    orbColorB: 'rgba(110, 231, 183, 0.16)',
    letterBg: 'rgba(255, 255, 255, 0.23)',
    altBg: 'rgba(255, 255, 255, 0.10)',
    keyBorder: 'rgba(255, 255, 255, 0.16)',
    crystalBorder: 'rgba(52, 211, 153, 0.55)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.64)',
    enterBg: '#6ee7b7',
    enterGlyph: '#052e1c',
    spaceBg: 'rgba(255, 255, 255, 0.12)',
  },
  {
    id: 'ruby',
    label: 'Ruby',
    bgGradient: 'linear-gradient(135deg, #420d1a 0%, #631628 55%, #7d1f34 100%)',
    orbColorA: 'rgba(251, 113, 133, 0.22)',
    orbColorB: 'rgba(244, 63, 94, 0.16)',
    letterBg: 'rgba(255, 255, 255, 0.23)',
    altBg: 'rgba(255, 255, 255, 0.11)',
    keyBorder: 'rgba(255, 255, 255, 0.16)',
    crystalBorder: 'rgba(251, 113, 133, 0.55)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.64)',
    enterBg: '#fb7185',
    enterGlyph: '#3b0a14',
    spaceBg: 'rgba(255, 255, 255, 0.12)',
  },
  {
    id: 'pearl',
    label: 'Pearl (light)',
    bgGradient: 'linear-gradient(145deg, #e4ebf3 0%, #eef2f8 55%, #f6f8fc 100%)',
    orbColorA: 'rgba(59, 130, 246, 0.12)',
    orbColorB: 'rgba(148, 163, 184, 0.16)',
    letterBg: 'rgba(255, 255, 255, 0.80)',
    altBg: 'rgba(203, 213, 225, 0.45)',
    keyBorder: 'rgba(148, 163, 184, 0.36)',
    crystalBorder: 'rgba(59, 130, 246, 0.45)',
    glyphColor: '#1e293b',
    glyphMuted: 'rgba(30, 41, 59, 0.52)',
    enterBg: '#3b82f6',
    enterGlyph: '#ffffff',
    spaceBg: 'rgba(255, 255, 255, 0.55)',
    isLight: true,
  },
  {
    id: 'graphite',
    label: 'Graphite',
    bgGradient: 'linear-gradient(145deg, #181b20 0%, #232830 55%, #2c323b 100%)',
    orbColorA: 'rgba(203, 213, 225, 0.12)',
    orbColorB: 'rgba(148, 163, 184, 0.10)',
    letterBg: 'rgba(255, 255, 255, 0.22)',
    altBg: 'rgba(255, 255, 255, 0.10)',
    keyBorder: 'rgba(255, 255, 255, 0.14)',
    crystalBorder: 'rgba(203, 213, 225, 0.45)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.58)',
    enterBg: '#cbd5e1',
    enterGlyph: '#111827',
    spaceBg: 'rgba(255, 255, 255, 0.11)',
  },
  {
    id: 'berry_dusk',
    label: 'Berry Dusk',
    bgGradient: 'linear-gradient(135deg, #2f1636 0%, #4e224e 55%, #6e2d62 100%)',
    orbColorA: 'rgba(244, 114, 182, 0.24)',
    orbColorB: 'rgba(192, 132, 252, 0.18)',
    letterBg: 'rgba(255, 255, 255, 0.24)',
    altBg: 'rgba(255, 255, 255, 0.11)',
    keyBorder: 'rgba(255, 255, 255, 0.16)',
    crystalBorder: 'rgba(244, 114, 182, 0.55)',
    glyphColor: '#ffffff',
    glyphMuted: 'rgba(255, 255, 255, 0.64)',
    enterBg: '#f472b6',
    enterGlyph: '#380c24',
    spaceBg: 'rgba(255, 255, 255, 0.12)',
  },
];

export const MIN_HEIGHT_PCT = 25;
export const MAX_HEIGHT_PCT = 55;
export const DEFAULT_PORTRAIT_HEIGHT_PCT = 38;
export const DEFAULT_LANDSCAPE_HEIGHT_PCT = 45;

export function getThemeById(id: KeyboardThemeId): KeyboardThemeDef {
  return KEYBOARD_THEMES.find((t) => t.id === id) ?? KEYBOARD_THEMES[1];
}

export function getStyleById(id: KeyboardStyleId): KeyboardStyleDef {
  return KEYBOARD_STYLES.find((s) => s.id === id) ?? KEYBOARD_STYLES[0];
}
