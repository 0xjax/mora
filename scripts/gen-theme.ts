/**
 * 基于 OKLCH 稳色相 + 精确 CIE L*（= Material HCT Tone）生成 Mora 全套 M3E 色板，
 * 并输出 `app/src/main/java/app/mora/ui/theme/Palettes.kt`。
 *
 * 设计要点：
 * 1. 深色 `primary` 回归 M3E 标准 Tone 80 配深色 `onPrimary`（Tone 20），
 *    按钮对比度 ≥ 7.7:1，深色卡片与液态玻璃上的高亮文字/图标 ≥ 8.3:1；
 * 2. 完整输出全部 47 个色角色（含 M3E `*Fixed` 12 槽位），避免 material3 1.5 组件回落默认紫；
 * 3. 默认色「矿青（Mineral Teal，h=181°）」与 Mora 应用图标同源，彻底消除旧版荧光青
 *    `#34FDE2`；并让词条页同排的 `primaryContainer`（S1/W1、主发音）与 `tertiaryContainer`
 *    （AWL 学术词、语域/异音标签）在明暗双模式下均有清晰而不刺眼的层次区分；
 * 4. 全部五套词典色板（矿青 / 靛墨 / 书琥 / 印绯 / 研紫）共用极低噪点的中性阅读表面与
 *    严格 WCAG 对比度门禁。
 *
 * 用法（产物已入库，不参与 Gradle 构建）：
 *     bun run theme:build
 */

import fs from "node:fs";
import path from "node:path";

interface PaletteSpec {
  key: string;
  cn: string;
  en: string;
  pH: number;
  pCD: number;
  pCL: number;
  pContCD: number;
  pContCL: number;
  sH: number;
  sCD: number;
  sCL: number;
  tH: number;
  tCD: number;
  tCL: number;
  tContCD: number;
  tContCL: number;
  nH: number;
  nC: number;
  nvC: number;
}

/** 五套词典静态色板：枚举名沿用既有 `ColorSource`，确保升级后本地偏好无缝迁移。 */
const PALETTES: PaletteSpec[] = [
  {
    key: "TEAL",
    cn: "矿青（默认）",
    en: "Mineral Teal",
    pH: 181,
    pCD: 0.072,
    pCL: 0.088,
    pContCD: 0.056,
    pContCL: 0.036,
    sH: 192,
    sCD: 0.020,
    sCL: 0.015,
    tH: 248,
    tCD: 0.058,
    tCL: 0.078,
    tContCD: 0.048,
    tContCL: 0.036,
    nH: 184,
    nC: 0.0038,
    nvC: 0.009,
  },
  {
    key: "BLUE",
    cn: "靛墨",
    en: "Oxford Indigo",
    pH: 256,
    pCD: 0.076,
    pCL: 0.114,
    pContCD: 0.064,
    pContCL: 0.040,
    sH: 246,
    sCD: 0.020,
    sCL: 0.014,
    tH: 182,
    tCD: 0.056,
    tCL: 0.074,
    tContCD: 0.046,
    tContCL: 0.034,
    nH: 252,
    nC: 0.004,
    nvC: 0.0095,
  },
  {
    key: "AMBER",
    cn: "书琥",
    en: "Parchment Amber",
    pH: 58,
    pCD: 0.072,
    pCL: 0.104,
    pContCD: 0.058,
    pContCL: 0.040,
    sH: 66,
    sCD: 0.020,
    sCL: 0.015,
    tH: 188,
    tCD: 0.054,
    tCL: 0.072,
    tContCD: 0.045,
    tContCL: 0.034,
    nH: 62,
    nC: 0.0044,
    nvC: 0.0095,
  },
  {
    key: "BRAND",
    cn: "印绯",
    en: "Seal Crimson",
    pH: 18,
    pCD: 0.072,
    pCL: 0.114,
    pContCD: 0.062,
    pContCL: 0.040,
    sH: 24,
    sCD: 0.020,
    sCL: 0.014,
    tH: 228,
    tCD: 0.054,
    tCL: 0.074,
    tContCD: 0.046,
    tContCL: 0.035,
    nH: 20,
    nC: 0.0042,
    nvC: 0.0095,
  },
  {
    key: "VIOLET",
    cn: "研紫",
    en: "Scholar Iris",
    pH: 294,
    pCD: 0.074,
    pCL: 0.108,
    pContCD: 0.062,
    pContCL: 0.038,
    sH: 286,
    sCD: 0.020,
    sCL: 0.014,
    tH: 180,
    tCD: 0.054,
    tCL: 0.072,
    tContCD: 0.045,
    tContCL: 0.034,
    nH: 292,
    nC: 0.0042,
    nvC: 0.0095,
  },
];

// 错误色固定克制绯红，不随主题色相漂移。
const ERROR_HUE = 25;
const ERROR_CHROMA_LIGHT = 0.145;
const ERROR_CHROMA_DARK = 0.095;

const OUT_PATH = path.resolve(
  import.meta.dir,
  "..",
  "app",
  "src",
  "main",
  "java",
  "app",
  "mora",
  "ui",
  "theme",
  "Palettes.kt",
);

// ---- 颜色数学（OKLCH 稳色相 + 精确 CIE L* 求解） -----------------------------

function srgbToLin(c: number): number {
  return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
}

function linToSrgb(c: number): number {
  return c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(Math.max(0, c), 1 / 2.4) - 0.055;
}

function oklchToLinRgb(L: number, C: number, hDeg: number): [number, number, number] {
  const h = (hDeg * Math.PI) / 180;
  const a = C * Math.cos(h);
  const b = C * Math.sin(h);
  const l_ = L + 0.3963377774 * a + 0.2158037573 * b;
  const m_ = L - 0.1055613458 * a - 0.0638541728 * b;
  const s_ = L - 0.0894841775 * a - 1.2914855480 * b;
  const l = l_ * l_ * l_;
  const m = m_ * m_ * m_;
  const s = s_ * s_ * s_;
  return [
    +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
    -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
  ];
}

function linRgbToY(rgb: [number, number, number]): number {
  return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
}

function yToLstar(Y: number): number {
  const f = Y > 216 / 24389 ? Math.cbrt(Y) : (841 / 108) * Y + 4 / 29;
  return 116 * f - 16;
}

function inGamut(rgb: [number, number, number]): boolean {
  return (
    rgb[0] >= -1e-4 && rgb[0] <= 1 + 1e-4 &&
    rgb[1] >= -1e-4 && rgb[1] <= 1 + 1e-4 &&
    rgb[2] >= -1e-4 && rgb[2] <= 1 + 1e-4
  );
}

function rgbToHex(rgb: [number, number, number]): string {
  return (
    "#" +
    rgb
      .map((v) =>
        Math.round(Math.max(0, Math.min(1, linToSrgb(v))) * 255)
          .toString(16)
          .padStart(2, "0"),
      )
      .join("")
      .toUpperCase()
  );
}

function lumHex(hex: string): number {
  const r = srgbToLin(parseInt(hex.slice(1, 3), 16) / 255);
  const g = srgbToLin(parseInt(hex.slice(3, 5), 16) / 255);
  const b = srgbToLin(parseInt(hex.slice(5, 7), 16) / 255);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrast(a: string, b: string): number {
  const la = lumHex(a);
  const lb = lumHex(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

/** 在指定 OKLCH 色相与上限色度下，求解精确等于目标 CIE L* 的 sRGB 颜色；超色域时平滑降色度。 */
function toneOklch(hDeg: number, targetC: number, targetTone: number): string {
  if (targetTone <= 0) return "#000000";
  if (targetTone >= 100) return "#FFFFFF";
  let cHi = targetC;
  for (let step = 0; step < 40; step++) {
    let lo = 0;
    let hi = 1;
    let rgb: [number, number, number] = [0, 0, 0];
    for (let i = 0; i < 36; i++) {
      const mid = (lo + hi) / 2;
      const cand = oklchToLinRgb(mid, cHi, hDeg);
      if (yToLstar(Math.max(0, linRgbToY(cand))) < targetTone) lo = mid;
      else hi = mid;
      rgb = cand;
    }
    if (inGamut(rgb)) return rgbToHex(rgb);
    cHi *= 0.92;
  }
  let lo = 0;
  let hi = 1;
  let rgb: [number, number, number] = [0, 0, 0];
  for (let i = 0; i < 36; i++) {
    const mid = (lo + hi) / 2;
    const cand = oklchToLinRgb(mid, 0, 0);
    if (yToLstar(Math.max(0, linRgbToY(cand))) < targetTone) lo = mid;
    else hi = mid;
    rgb = cand;
  }
  return rgbToHex(rgb);
}

// ---- 角色推导（完整 47 槽位，含 M3E *Fixed） --------------------------------

type RoleMap = Record<string, string>;

function buildFixedRoles(p: PaletteSpec): RoleMap {
  return {
    primaryFixed: toneOklch(p.pH, p.pContCL, 90),
    primaryFixedDim: toneOklch(p.pH, p.pCD, 80),
    onPrimaryFixed: toneOklch(p.pH, p.pCL * 0.85, 14),
    onPrimaryFixedVariant: toneOklch(p.pH, p.pCL * 0.85, 30),
    secondaryFixed: toneOklch(p.sH, p.sCL, 92.5),
    secondaryFixedDim: toneOklch(p.sH, p.sCD * 1.45, 78),
    onSecondaryFixed: toneOklch(p.sH, p.sCL * 1.2, 16),
    onSecondaryFixedVariant: toneOklch(p.sH, p.sCL * 1.5, 32),
    tertiaryFixed: toneOklch(p.tH, p.tContCL, 90),
    tertiaryFixedDim: toneOklch(p.tH, p.tCD, 80),
    onTertiaryFixed: toneOklch(p.tH, p.tCL * 0.85, 14),
    onTertiaryFixedVariant: toneOklch(p.tH, p.tCL * 0.85, 30),
  };
}

function buildLight(p: PaletteSpec): RoleMap {
  return {
    primary: toneOklch(p.pH, p.pCL, 40),
    onPrimary: "#FFFFFF",
    primaryContainer: toneOklch(p.pH, p.pContCL, 90),
    onPrimaryContainer: toneOklch(p.pH, p.pCL * 0.85, 14),
    inversePrimary: toneOklch(p.pH, p.pCD, 80),
    secondary: toneOklch(p.sH, p.sCL * 1.6, 40),
    onSecondary: "#FFFFFF",
    secondaryContainer: toneOklch(p.sH, p.sCL, 92.5),
    onSecondaryContainer: toneOklch(p.sH, p.sCL * 1.2, 16),
    tertiary: toneOklch(p.tH, p.tCL, 40),
    onTertiary: "#FFFFFF",
    tertiaryContainer: toneOklch(p.tH, p.tContCL, 90),
    onTertiaryContainer: toneOklch(p.tH, p.tCL * 0.85, 14),
    background: toneOklch(p.nH, p.nC * 0.7, 98.5),
    onBackground: toneOklch(p.nH, p.nC * 0.9, 12),
    surface: toneOklch(p.nH, p.nC * 0.7, 98.5),
    onSurface: toneOklch(p.nH, p.nC * 0.9, 12),
    surfaceVariant: toneOklch(p.nH, p.nvC, 90),
    onSurfaceVariant: toneOklch(p.nH, p.nvC, 33),
    inverseSurface: toneOklch(p.nH, p.nC, 20),
    inverseOnSurface: toneOklch(p.nH, p.nC * 0.8, 95),
    error: toneOklch(ERROR_HUE, ERROR_CHROMA_LIGHT, 40),
    onError: "#FFFFFF",
    errorContainer: toneOklch(ERROR_HUE, 0.048, 90),
    onErrorContainer: toneOklch(ERROR_HUE, 0.12, 14),
    outline: toneOklch(p.nH, p.nvC, 52),
    outlineVariant: toneOklch(p.nH, p.nvC, 82),
    scrim: "#000000",
    surfaceBright: toneOklch(p.nH, p.nC * 0.7, 98.5),
    surfaceDim: toneOklch(p.nH, p.nC, 87),
    surfaceContainerLowest: "#FFFFFF",
    surfaceContainerLow: toneOklch(p.nH, p.nC * 0.8, 96),
    surfaceContainer: toneOklch(p.nH, p.nC * 0.9, 94),
    surfaceContainerHigh: toneOklch(p.nH, p.nC * 0.95, 91.5),
    surfaceContainerHighest: toneOklch(p.nH, p.nC, 89),
    ...buildFixedRoles(p),
  };
}

function buildDark(p: PaletteSpec): RoleMap {
  return {
    primary: toneOklch(p.pH, p.pCD, 80),
    onPrimary: toneOklch(p.pH, p.pCD * 0.72, 20),
    primaryContainer: toneOklch(p.pH, p.pContCD, 28),
    onPrimaryContainer: toneOklch(p.pH, p.pCD * 0.65, 92),
    inversePrimary: toneOklch(p.pH, p.pCL, 40),
    secondary: toneOklch(p.sH, p.sCD * 1.45, 78),
    onSecondary: toneOklch(p.sH, p.sCD * 1.1, 20),
    secondaryContainer: toneOklch(p.sH, p.sCD, 23.5),
    onSecondaryContainer: toneOklch(p.sH, p.sCD * 0.85, 90),
    tertiary: toneOklch(p.tH, p.tCD, 80),
    onTertiary: toneOklch(p.tH, p.tCD * 0.72, 20),
    tertiaryContainer: toneOklch(p.tH, p.tContCD, 27),
    onTertiaryContainer: toneOklch(p.tH, p.tCD * 0.65, 92),
    background: toneOklch(p.nH, p.nC, 6.2),
    onBackground: toneOklch(p.nH, p.nC * 0.8, 90),
    surface: toneOklch(p.nH, p.nC, 6.2),
    onSurface: toneOklch(p.nH, p.nC * 0.8, 90),
    surfaceVariant: toneOklch(p.nH, p.nvC, 28),
    onSurfaceVariant: toneOklch(p.nH, p.nvC, 76),
    inverseSurface: toneOklch(p.nH, p.nC * 0.8, 90),
    inverseOnSurface: toneOklch(p.nH, p.nC, 20),
    error: toneOklch(ERROR_HUE, ERROR_CHROMA_DARK, 80),
    onError: toneOklch(ERROR_HUE, 0.08, 20),
    errorContainer: toneOklch(ERROR_HUE, 0.09, 28),
    onErrorContainer: toneOklch(ERROR_HUE, 0.05, 92),
    outline: toneOklch(p.nH, p.nvC, 56),
    outlineVariant: toneOklch(p.nH, p.nvC, 28),
    scrim: "#000000",
    surfaceBright: toneOklch(p.nH, p.nC, 24),
    surfaceDim: toneOklch(p.nH, p.nC, 6.2),
    surfaceContainerLowest: toneOklch(p.nH, p.nC, 4.2),
    surfaceContainerLow: toneOklch(p.nH, p.nC, 10),
    surfaceContainer: toneOklch(p.nH, p.nC, 12.5),
    surfaceContainerHigh: toneOklch(p.nH, p.nC, 17),
    surfaceContainerHighest: toneOklch(p.nH, p.nC, 22),
    ...buildFixedRoles(p),
  };
}

const CONTRAST_CHECKS: Array<[string, string, number]> = [
  ["primary", "onPrimary", 6.0],
  ["primaryContainer", "onPrimaryContainer", 7.5],
  ["secondary", "onSecondary", 6.0],
  ["secondaryContainer", "onSecondaryContainer", 7.5],
  ["tertiary", "onTertiary", 6.0],
  ["tertiaryContainer", "onTertiaryContainer", 7.5],
  ["error", "onError", 6.0],
  ["errorContainer", "onErrorContainer", 7.5],
  ["surface", "onSurface", 12.0],
  ["surface", "onSurfaceVariant", 8.0],
  ["surfaceContainer", "onSurface", 11.0],
  ["surfaceContainerHigh", "onSurface", 9.0],
  ["surfaceContainerHigh", "primary", 5.0],
  ["primaryFixed", "onPrimaryFixed", 10.0],
  ["secondaryFixed", "onSecondaryFixed", 10.0],
  ["tertiaryFixed", "onTertiaryFixed", 10.0],
];

function kotlinName(key: string, mode: "Light" | "Dark"): string {
  return key[0].toUpperCase() + key.slice(1).toLowerCase() + mode;
}

function emitKotlin(
  built: Array<{ spec: PaletteSpec; light: RoleMap; dark: RoleMap }>,
): string {
  const lines: string[] = [];
  lines.push("package app.mora.ui.theme");
  lines.push("");
  lines.push("import androidx.compose.material3.ColorScheme");
  lines.push("import androidx.compose.material3.darkColorScheme");
  lines.push("import androidx.compose.material3.lightColorScheme");
  lines.push("import androidx.compose.ui.graphics.Color");
  lines.push("import app.mora.data.store.ColorSource");
  lines.push("");
  lines.push("/*");
  lines.push(" * 全部静态色板。**由 `scripts/gen-theme.ts`（`bun run theme:build`）生成，不要手改**。");
  lines.push(" *");
  lines.push(" * NOTE: 五套词典色板（矿青 / 靛墨 / 书琥 / 印绯 / 研紫）共用 OKLCH 稳色相 + 精确 CIE L*");
  lines.push(" * 音调阶梯，深色 `primary` 走 M3E 标准 Tone 80 配深色 `onPrimary`（Tone 20，对比度 ≥ 7.7:1），");
  lines.push(" * 在深色卡片与液态玻璃搜索岛上均 ≥ 8.3:1；浅色 `primary` 取 Tone 40 配白字（≥ 6.4:1）。");
  lines.push(" * `primaryContainer` / `secondaryContainer` / `tertiaryContainer` 各自独立色相并收敛彩度，");
  lines.push(" * 让词条页高频胶囊（S1/W1、主发音）与学术/语域标签（AWL、formal）同排清晰分层且不刺眼；");
  lines.push(" * 同步填满 M3E `*Fixed` 12 槽位，避免 material3 1.5 组件回落到库内置默认紫色。");
  lines.push(" *");
  lines.push(" * NOTE: 深色底取 neutral Tone 6.2，而非纯黑，以便保留容器台阶并减少 OLED 滚动拖影；");
  lines.push(" * 省电偏好由设置里的「OLED 纯黑背景」单独覆写，见 [withPureBlack]。");
  lines.push(" */");

  for (const { spec, light, dark } of built) {
    lines.push(`/** ${spec.cn} · ${spec.en}（OKLCH h=${spec.pH}°）。 */`);
    for (const [mode, fn, roles] of [
      ["Light", "lightColorScheme", light],
      ["Dark", "darkColorScheme", dark],
    ] as const) {
      lines.push(`private val ${kotlinName(spec.key, mode)} = ${fn}(`);
      for (const [role, hex] of Object.entries(roles)) {
        lines.push(`    ${role} = Color(0xFF${hex.slice(1)}),`);
      }
      lines.push(")");
      lines.push("");
    }
  }

  lines.push("/**");
  lines.push(" * 色源 → 静态色板。");
  lines.push(" *");
  lines.push(" * NOTE: 壁纸取色由系统按壁纸动态生成（见 `resolveColorScheme`）；低版本回落默认矿青色板。");
  lines.push(" */");
  lines.push("internal fun ColorSource.staticColorScheme(darkTheme: Boolean): ColorScheme = when (this) {");
  lines.push("    ColorSource.WALLPAPER -> if (darkTheme) TealDark else TealLight");
  for (const { spec } of built) {
    lines.push(
      `    ColorSource.${spec.key} -> if (darkTheme) ${kotlinName(spec.key, "Dark")} else ${kotlinName(spec.key, "Light")}`,
    );
  }
  lines.push("}");
  lines.push("");

  lines.push("/**");
  lines.push(" * 纯黑背景：只换表面那几档，强调色与容器梯度顺序不变。");
  lines.push(" *");
  lines.push(" * NOTE: 这些近黑表面采用极低噪点的中性灰阶，跨五套色板均不偏色。");
  lines.push(" */");
  lines.push("internal fun ColorScheme.withPureBlack(): ColorScheme = copy(");
  lines.push("    background = Color(0xFF000000),");
  lines.push("    surface = Color(0xFF000000),");
  lines.push("    surfaceDim = Color(0xFF0A0B0B),");
  lines.push("    surfaceContainerLowest = Color(0xFF0A0B0B),");
  lines.push("    surfaceContainerLow = Color(0xFF131616),");
  lines.push("    surfaceContainer = Color(0xFF1A1D1D),");
  lines.push("    surfaceContainerHigh = Color(0xFF242828),");
  lines.push("    surfaceContainerHighest = Color(0xFF2F3333),");
  lines.push(")");
  lines.push("");
  return lines.join("\n");
}

function main() {
  const built = PALETTES.map((spec) => ({
    spec,
    light: buildLight(spec),
    dark: buildDark(spec),
  }));

  let failed = false;
  for (const { spec, light, dark } of built) {
    console.log(`\n=== ${spec.key} (${spec.cn} · ${spec.en})`);
    for (const [mode, roles] of [
      ["LIGHT", light],
      ["DARK ", dark],
    ] as const) {
      let worstVal = Infinity;
      let worstPair = "";
      for (const [a, b, minReq] of CONTRAST_CHECKS) {
        const val = contrast(roles[a], roles[b]);
        if (val < worstVal) {
          worstVal = val;
          worstPair = `${a}/${b}`;
        }
        if (val < minReq) {
          console.error(
            `!! ${spec.key}.${mode.trim()} ${a}(${roles[a]}) vs ${b}(${roles[b]}) = ${val.toFixed(2)}:1 < ${minReq}`,
          );
          failed = true;
        }
      }
      console.log(
        `  ${mode}  primary=${roles.primary}/${roles.onPrimary} (${contrast(roles.primary, roles.onPrimary).toFixed(2)}:1)` +
          `  pC=${roles.primaryContainer}  sC=${roles.secondaryContainer}  tC=${roles.tertiaryContainer}` +
          `  bg=${roles.background}  worst=${worstVal.toFixed(2)}:1 (${worstPair})`,
      );
    }
  }

  if (failed) {
    process.exit(1);
  }

  const kotlin = emitKotlin(built);
  fs.writeFileSync(OUT_PATH, kotlin, "utf8");
  console.log(`\n已写入 ${OUT_PATH}`);
}

main();
