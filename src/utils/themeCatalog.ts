export type CrystalThemeFamily =
  | 'Violet & Rose'
  | 'Berry & Magenta'
  | 'Orchid & Lavender'
  | 'Ruby & Coral'
  | 'Peacock & Aqua'
  | 'Emerald & Mint'
  | 'Sapphire & Sky'
  | 'Sunset & Amber'
  | 'Rose Gold & Blush'
  | 'Aurora & Opal';

export interface CrystalTheme500 {
  id: string;
  index: number; // 1..500
  name: string;
  family: CrystalThemeFamily;
  swatch: string;
  accent: string;
  accentSoft: string;
  background: string;
  orbIdle: string;
  orbActive: string;
  panelBg: string;
  panelBorder: string;
  homeWash: [string, string, string];
}

export const CRYSTAL_THEME_FAMILIES: readonly CrystalThemeFamily[] = [
  'Violet & Rose',
  'Berry & Magenta',
  'Orchid & Lavender',
  'Ruby & Coral',
  'Peacock & Aqua',
  'Emerald & Mint',
  'Sapphire & Sky',
  'Sunset & Amber',
  'Rose Gold & Blush',
  'Aurora & Opal',
] as const;

interface FamilySpec {
  family: CrystalThemeFamily;
  /** Hue center & sweep for top/mid/deep crystal layers (never black!) */
  h1Start: number;
  h1Span: number;
  h2Offset: number;
  accentOffset: number;
  satBase: number;
  lTop: number;
  lMid: number;
  lDeep: number;
  adjectives: readonly string[];
  nouns: readonly string[];
}

const FAMILY_SPECS: readonly FamilySpec[] = [
  {
    family: 'Violet & Rose',
    h1Start: 274,
    h1Span: 56,
    h2Offset: 42,
    accentOffset: 54,
    satBase: 72,
    lTop: 48,
    lMid: 34,
    lDeep: 23,
    adjectives: ['Crystal', 'Royal', 'Velvet', 'Luminous', 'Prism', 'Imperial', 'Silk', 'Radiant', 'Mystic', 'Diamond'],
    nouns: ['Violet Rose', 'Amethyst Pink', 'Plum Blossom', 'Orchid Mist', 'Berry Silk'],
  },
  {
    family: 'Berry & Magenta',
    h1Start: 312,
    h1Span: 44,
    h2Offset: -36,
    accentOffset: 24,
    satBase: 76,
    lTop: 49,
    lMid: 35,
    lDeep: 24,
    adjectives: ['Berry', 'Fuchsia', 'Neon', 'Crystal', 'Plush', 'Jewel', 'Satin', 'Sparkling', 'Vibrant', 'Luxe'],
    nouns: ['Magenta Glow', 'Raspberry Glass', 'Hibiscus Crush', 'Pink Sapphire', 'Ruby Rose'],
  },
  {
    family: 'Orchid & Lavender',
    h1Start: 256,
    h1Span: 42,
    h2Offset: 38,
    accentOffset: 62,
    satBase: 68,
    lTop: 52,
    lMid: 38,
    lDeep: 26,
    adjectives: ['Orchid', 'Lavender', 'Lilac', 'Iris', 'Wisteria', 'Celestial', 'Dreamy', 'Silken', 'Frost', 'Starlight'],
    nouns: ['Crystal Mist', 'Petal Prism', 'Mauve Quartz', 'Violet Bloom', 'Amethyst Veil'],
  },
  {
    family: 'Ruby & Coral',
    h1Start: 340,
    h1Span: 36,
    h2Offset: 24,
    accentOffset: 36,
    satBase: 74,
    lTop: 49,
    lMid: 35,
    lDeep: 24,
    adjectives: ['Ruby', 'Coral', 'Crimson', 'Garnet', 'Scarlet', 'Cherry', 'Flamingo', 'Carnation', 'Carmine', 'Flame'],
    nouns: ['Velvet Rose', 'Crystal Coral', 'Hibiscus Red', 'Sunset Blush', 'Gemstone Glow'],
  },
  {
    family: 'Peacock & Aqua',
    h1Start: 176,
    h1Span: 42,
    h2Offset: 28,
    accentOffset: -18,
    satBase: 70,
    lTop: 45,
    lMid: 32,
    lDeep: 22,
    adjectives: ['Peacock', 'Aqua', 'Turquoise', 'Lagoon', 'Teal', 'Caribbean', 'Glacier', 'Marine', 'Cyan', 'Mermaid'],
    nouns: ['Crystal Wave', 'Prism Tide', 'Azure Mist', 'Ocean Glass', 'Coral Reef'],
  },
  {
    family: 'Emerald & Mint',
    h1Start: 136,
    h1Span: 42,
    h2Offset: 32,
    accentOffset: 26,
    satBase: 68,
    lTop: 44,
    lMid: 32,
    lDeep: 21,
    adjectives: ['Emerald', 'Jade', 'Mint', 'Malachite', 'Viridian', 'Spring', 'Beryl', 'Botanical', 'Verdant', 'Crystal'],
    nouns: ['Jewel Glow', 'Lagoon Leaf', 'Prism Mint', 'Forest Glass', 'Lotus Silk'],
  },
  {
    family: 'Sapphire & Sky',
    h1Start: 208,
    h1Span: 44,
    h2Offset: 36,
    accentOffset: -24,
    satBase: 74,
    lTop: 48,
    lMid: 34,
    lDeep: 23,
    adjectives: ['Sapphire', 'Cobalt', 'Azure', 'Cerulean', 'Indigo', 'Periwinkle', 'Skyline', 'Royal', 'Horizon', 'Starlit'],
    nouns: ['Blue Crystal', 'Sky Prism', 'Cobalt Mist', 'Ocean Silk', 'Twilight Glass'],
  },
  {
    family: 'Sunset & Amber',
    h1Start: 14,
    h1Span: 40,
    h2Offset: -28,
    accentOffset: 22,
    satBase: 76,
    lTop: 49,
    lMid: 36,
    lDeep: 24,
    adjectives: ['Sunset', 'Amber', 'Tangerine', 'Peach', 'Marigold', 'Saffron', 'Golden', 'Apricot', 'Topaz', 'Sunburst'],
    nouns: ['Rose Horizon', 'Crystal Amber', 'Coral Dawn', 'Honey Glass', 'Mango Glow'],
  },
  {
    family: 'Rose Gold & Blush',
    h1Start: 328,
    h1Span: 46,
    h2Offset: 32,
    accentOffset: 44,
    satBase: 66,
    lTop: 52,
    lMid: 38,
    lDeep: 26,
    adjectives: ['Rose Gold', 'Champagne', 'Blush', 'Pearl', 'Peony', 'Sakura', 'Dusty Rose', 'Silk', 'Gilded', 'Velvet'],
    nouns: ['Crystal Sheen', 'Petal Glow', 'Champagne Pink', 'Quartz Rose', 'Lotus Mist'],
  },
  {
    family: 'Aurora & Opal',
    h1Start: 192,
    h1Span: 155,
    h2Offset: 98,
    accentOffset: 142,
    satBase: 76,
    lTop: 49,
    lMid: 35,
    lDeep: 24,
    adjectives: ['Aurora', 'Opal', 'Prismatic', 'Iridescent', 'Nebula', 'Hologram', 'Rainbow', 'Spectra', 'Cosmic', 'Mirage'],
    nouns: ['Violet Dawn', 'Pink Borealis', 'Crystal Opal', 'Prism Halo', 'Starlight Glass'],
  },
];

function wrapHue(h: number): number {
  return ((Math.round(h) % 360) + 360) % 360;
}

function hsl(h: number, s: number, l: number): string {
  return `hsl(${wrapHue(h)}, ${Math.round(s)}%, ${Math.round(l)}%)`;
}

function hsla(h: number, s: number, l: number, a: number): string {
  return `hsla(${wrapHue(h)}, ${Math.round(s)}%, ${Math.round(l)}%, ${a})`;
}

function buildAll500CrystalThemes(): CrystalTheme500[] {
  const list: CrystalTheme500[] = [];

  // #001 Signature Flagship Default: Crystal Violet Rose (बैंगनी-गुलाबी क्रिस्टल — ZERO black!)
  list.push({
    id: 'theme-001',
    index: 1,
    name: 'Crystal Violet Rose',
    family: 'Violet & Rose',
    swatch: 'linear-gradient(135deg, #c026d3 0%, #ec4899 50%, #7c3aed 100%)',
    accent: '#f472b6',
    accentSoft: '#fbcfe8',
    background:
      'radial-gradient(ellipse 82% 64% at 18% 12%, rgba(236,72,153,0.58) 0%, transparent 56%), radial-gradient(ellipse 76% 62% at 84% 18%, rgba(168,85,247,0.62) 0%, transparent 58%), linear-gradient(155deg, #6d28d9 0%, #9d174d 48%, #581c87 100%)',
    orbIdle:
      'radial-gradient(circle at 30% 24%, rgba(255,235,250,0.44) 0%, rgba(217,70,239,0.42) 48%, rgba(126,34,206,0.66) 100%)',
    orbActive:
      'radial-gradient(circle at 30% 24%, rgba(255,248,252,0.72) 0%, rgba(244,114,182,0.92) 44%, rgba(168,85,247,0.95) 100%)',
    panelBg:
      'linear-gradient(155deg, rgba(112,26,117,0.88) 0%, rgba(131,24,67,0.86) 52%, rgba(88,28,135,0.9) 100%)',
    panelBorder: 'rgba(251,207,232,0.56)',
    homeWash: ['#8b2fc9', '#a21caf', '#5b187a'],
  });

  // Generate #002 .. #500 (50 themes per family across 10 vibrant non-black crystal families)
  let seq = 2;
  for (let fIdx = 0; fIdx < FAMILY_SPECS.length; fIdx++) {
    const spec = FAMILY_SPECS[fIdx];
    const countForFamily = fIdx === 0 ? 49 : 50;

    for (let i = 0; i < countForFamily; i++) {
      const idx = seq++;
      const t = i / Math.max(1, countForFamily - 1);
      const wave = ((i * 7) % 10) / 10;

      const h1 = wrapHue(spec.h1Start + t * spec.h1Span);
      const h2 = wrapHue(h1 + spec.h2Offset + (wave - 0.5) * 18);
      const h3 = wrapHue(h1 - 20 + wave * 34);
      const hAccent = wrapHue(h1 + spec.accentOffset);

      const s1 = Math.min(88, Math.max(54, spec.satBase + (wave - 0.4) * 14));
      const s2 = Math.min(90, Math.max(56, spec.satBase + 6));
      const lTop = Math.min(58, Math.max(40, spec.lTop + (wave - 0.5) * 9));
      const lMid = Math.min(44, Math.max(28, spec.lMid + (wave - 0.5) * 7));
      const lDeep = Math.min(31, Math.max(20, spec.lDeep + (wave - 0.5) * 5));

      const adj = spec.adjectives[i % spec.adjectives.length];
      const noun = spec.nouns[Math.floor(i / spec.adjectives.length) % spec.nouns.length];
      const variantNum = Math.floor(i / (spec.adjectives.length * spec.nouns.length));
      const baseName = `${adj} ${noun}`;
      const name = variantNum > 0 ? `${baseName} ${variantNum + 1}` : baseName;

      const cTop = hsl(h1, s1, lTop);
      const cMid = hsl(h2, s2, lMid);
      const cDeep = hsl(h3, Math.max(50, s1 - 6), lDeep);
      const accent = hsl(hAccent, 88, 72);
      const accentSoft = hsl(hAccent, 92, 88);

      list.push({
        id: `theme-${String(idx).padStart(3, '0')}`,
        index: idx,
        name,
        family: spec.family,
        swatch: `linear-gradient(135deg, ${hsl(h1, s2, lTop + 10)} 0%, ${hsl(h2, s2, lTop + 4)} 52%, ${hsl(h3, s1, lMid)} 100%)`,
        accent,
        accentSoft,
        background: `radial-gradient(ellipse 80% 62% at 18% 14%, ${hsla(h2, s2, lTop + 10, 0.56)} 0%, transparent 56%), radial-gradient(ellipse 74% 60% at 84% 18%, ${hsla(hAccent, s2, lTop + 6, 0.52)} 0%, transparent 58%), linear-gradient(155deg, ${cTop} 0%, ${cMid} 50%, ${cDeep} 100%)`,
        orbIdle: `radial-gradient(circle at 30% 24%, rgba(255,255,255,0.42) 0%, ${hsla(h2, s2, lTop + 8, 0.48)} 50%, ${hsla(h3, s1, lMid, 0.72)} 100%)`,
        orbActive: `radial-gradient(circle at 30% 24%, rgba(255,255,255,0.72) 0%, ${hsla(hAccent, 90, 66, 0.92)} 45%, ${hsla(h1, s2, lTop + 4, 0.95)} 100%)`,
        panelBg: `linear-gradient(155deg, ${hsla(h1, s1, lMid + 4, 0.9)} 0%, ${hsla(h2, s2, lMid, 0.88)} 52%, ${hsla(h3, s1, lDeep + 4, 0.92)} 100%)`,
        panelBorder: hsla(hAccent, 92, 86, 0.54),
        homeWash: [cTop, cMid, cDeep],
      });
    }
  }

  return list;
}

export const CRYSTAL_THEMES_500: readonly CrystalTheme500[] = buildAll500CrystalThemes();

export const DEFAULT_CRYSTAL_THEME_500: CrystalTheme500 = CRYSTAL_THEMES_500[0];

export const APP_THEME_500_STORAGE_KEY = 'stv_app_theme_500_v1';

export function getCrystalTheme500ById(id?: string | null): CrystalTheme500 {
  if (!id) return DEFAULT_CRYSTAL_THEME_500;
  return CRYSTAL_THEMES_500.find((t) => t.id === id) || DEFAULT_CRYSTAL_THEME_500;
}

export function filterCrystalThemes500(params: {
  family?: CrystalThemeFamily | 'ALL';
  query?: string;
}): CrystalTheme500[] {
  const fam = params.family && params.family !== 'ALL' ? params.family : null;
  const q = (params.query || '').trim().toLowerCase();
  return CRYSTAL_THEMES_500.filter((t) => {
    if (fam && t.family !== fam) return false;
    if (!q) return true;
    return (
      t.name.toLowerCase().includes(q) ||
      t.family.toLowerCase().includes(q) ||
      String(t.index).includes(q) ||
      t.id.includes(q)
    );
  });
}
