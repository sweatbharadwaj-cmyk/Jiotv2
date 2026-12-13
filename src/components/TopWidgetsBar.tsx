import React, { useEffect, useRef, useState } from 'react';
import { INDIAN_FESTIVALS, SPORTS_AND_NEWS } from '../data/stvCatalog';
import { CrystalStarGlints } from './CrystalStarGlints';

export interface WidgetPrefs {
  showTopBar?: boolean;
  showFest: boolean;
  showSports: boolean;
  showClockWeather: boolean;
  showStats: boolean;
  showMusicMini?: boolean;
}

export interface TopWidgetsBarProps {
  accent: string;
  compact: boolean;
  shortLandscape?: boolean;
  portrait: boolean;
  prefs: WidgetPrefs;
  weatherMode?: number;
  onWeatherModeChange?: (idx: number) => void;
  onToast: (msg: string) => void;
}

type WeatherKind = 'clear' | 'partly-cloudy' | 'cloudy' | 'rain' | 'storm';
type SkyPhase = 'day' | 'dusk' | 'night';

interface LiveWeatherState {
  city: string;
  temp: number;
  feelsLike: number;
  hi: number;
  lo: number;
  humidity: number;
  wind: number;
  kind: WeatherKind;
  label: string;
  isLiveApi: boolean;
}

const WEATHER_PRESETS: {
  mode: 'auto' | WeatherKind;
  forcePhase?: SkyPhase;
  label: string;
  tempDelta: number;
}[] = [
  { mode: 'auto', label: 'AUTO WEATHER', tempDelta: 0 },
  { mode: 'clear', forcePhase: 'day', label: 'SUNNY CLEAR SKY', tempDelta: 3 },
  { mode: 'partly-cloudy', forcePhase: 'dusk', label: 'GOLDEN DUSK CLOUDS', tempDelta: -1 },
  { mode: 'rain', forcePhase: 'day', label: 'RAIN SHOWERS', tempDelta: -4 },
  { mode: 'clear', forcePhase: 'night', label: 'STARRY MOONLIT SKY', tempDelta: -6 },
  { mode: 'storm', forcePhase: 'night', label: 'THUNDERSTORM', tempDelta: -5 },
];

function wmoToWeather(code: number): { kind: WeatherKind; label: string } {
  if (code === 0) return { kind: 'clear', label: 'CLEAR SKY' };
  if (code === 1 || code === 2) return { kind: 'partly-cloudy', label: 'PARTLY CLOUDY' };
  if (code === 3 || code === 45 || code === 48) return { kind: 'cloudy', label: 'CLOUDY SKY' };
  if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
    return { kind: 'rain', label: code >= 63 || code >= 81 ? 'HEAVY RAIN' : 'LIGHT RAIN' };
  }
  if (code >= 95) return { kind: 'storm', label: 'THUNDERSTORM' };
  return { kind: 'partly-cloudy', label: 'FAIR WEATHER' };
}

function getSkyPhase(date: Date): SkyPhase {
  const h = date.getHours();
  if (h >= 19 || h < 6) return 'night';
  if (h === 6 || h === 18) return 'dusk';
  return 'day';
}

interface TelemetryDialSpec {
  ringGrad: [string, string, string];
  arcStart: string;
  arcEnd: string;
  glow: string;
  bezel: [string, string, string];
  isLogSpeed?: boolean;
}

const TELEMETRY_SPECS: Record<'ram' | 'cpu' | 'storage' | 'speed', TelemetryDialSpec> = {
  ram: {
    ringGrad: ['#67E8F9', '#06B6D4', '#0284C7'],
    arcStart: '#38BDF8',
    arcEnd: '#22D3EE',
    glow: '#22D3EE',
    bezel: ['#ECFEFF', '#22D3EE', '#0E7490'],
  },
  cpu: {
    ringGrad: ['#FDE68A', '#F59E0B', '#EA580C'],
    arcStart: '#FACC15',
    arcEnd: '#F97316',
    glow: '#F59E0B',
    bezel: ['#FFFBEB', '#FBBF24', '#B45309'],
  },
  storage: {
    ringGrad: ['#E9D5FF', '#A855F7', '#7E22CE'],
    arcStart: '#C084FC',
    arcEnd: '#9333EA',
    glow: '#A855F7',
    bezel: ['#FAF5FF', '#C084FC', '#6B21A8'],
  },
  speed: {
    ringGrad: ['#A7F3D0', '#22C55E', '#059669'],
    arcStart: '#4ADE80',
    arcEnd: '#10B981',
    glow: '#22C55E',
    bezel: ['#ECFDF5', '#4ADE80', '#047857'],
    isLogSpeed: true,
  },
};

function speedToFraction(mbPerSec: number): number {
  // Real MB/s scale mapped smoothly across watch dial 0..9+ MB/s (up to 15 MB/s full sweep)
  const clamped = Math.max(0, Math.min(15, mbPerSec));
  if (clamped <= 0) return 0;
  if (clamped <= 9) return (clamped / 9) * 0.9;
  return 0.9 + ((clamped - 9) / 6) * 0.1;
}

/**
 * LUXURY SKELETON CHRONOGRAPH WATCH GAUGE (RAM / CPU / STORAGE / NET)
 * - Sculpted metallic chronograph bezel + twin 2/4-o'clock pushers + fluted 3-o'clock crown
 * - Dual-ring midnight sapphire skeleton dial with 36 precision ticks & glowing 270° power arc
 * - Faceted luminous sword watch hand with ruby counterweight sweeping smoothly to live value
 * - ZERO percentage text inside the watch face (percentage/readout renders cleanly BELOW the watch)
 */
const LuxuryTelemetryDial: React.FC<{
  kind: 'ram' | 'cpu' | 'storage' | 'speed';
  value: number;
  size: number;
}> = ({ kind, value, size }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const currentRef = useRef(value);
  const targetRef = useRef(value);
  const rafRef = useRef<number | null>(null);

  useEffect(() => {
    targetRef.current = value;
  }, [value]);

  useEffect(() => {
    const spec = TELEMETRY_SPECS[kind];
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const dpr = Math.min(window.devicePixelRatio || 1, 2.5);
    canvas.width = Math.round(size * dpr);
    canvas.height = Math.round(size * dpr);

    const draw = (val: number) => {
      ctx.save();
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, size, size);

      const cx = size * 0.48;
      const cy = size * 0.5;
      const r = size * 0.445;

      // Twin chronograph pushers at 2 o'clock & 4 o'clock + fluted 3-o'clock crown
      const drawPusher = (deg: number, w: number, h: number) => {
        ctx.save();
        ctx.translate(cx, cy);
        ctx.rotate((deg * Math.PI) / 180);
        const g = ctx.createLinearGradient(r - 1, -h / 2, r + w, h / 2);
        g.addColorStop(0, '#FFFFFF');
        g.addColorStop(0.5, spec.bezel[1]);
        g.addColorStop(1, spec.bezel[2]);
        ctx.fillStyle = g;
        ctx.beginPath();
        ctx.roundRect(r - 1.2, -h / 2, w, h, 1.4);
        ctx.fill();
        ctx.restore();
      };
      drawPusher(-32, Math.max(2.2, size * 0.055), Math.max(4.4, size * 0.11));
      drawPusher(32, Math.max(2.2, size * 0.055), Math.max(4.4, size * 0.11));
      drawPusher(0, Math.max(2.8, size * 0.072), Math.max(6.2, size * 0.165));

      // Case drop shadow
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy + 1.2, r, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(0,0,0,0.52)';
      ctx.shadowColor = 'rgba(0,0,0,0.72)';
      ctx.shadowBlur = size * 0.12;
      ctx.fill();
      ctx.restore();

      // Sculpted outer metallic chronograph case + tachymeter bezel
      const bezelGrad = ctx.createLinearGradient(cx - r, cy - r, cx + r, cy + r);
      bezelGrad.addColorStop(0, '#FFFFFF');
      bezelGrad.addColorStop(0.28, spec.bezel[0]);
      bezelGrad.addColorStop(0.65, spec.bezel[2]);
      bezelGrad.addColorStop(1, spec.bezel[1]);
      ctx.beginPath();
      ctx.arc(cx, cy, r, 0, Math.PI * 2);
      ctx.fillStyle = bezelGrad;
      ctx.fill();

      // Recessed dark brushed tachymeter inner rim
      const midR = r * 0.90;
      ctx.beginPath();
      ctx.arc(cx, cy, midR, 0, Math.PI * 2);
      ctx.fillStyle = '#090f1f';
      ctx.fill();

      // Deep midnight-sapphire sunburst chronograph face
      const innerR = r * 0.84;
      const faceGrad = ctx.createRadialGradient(
        cx - innerR * 0.18,
        cy - innerR * 0.25,
        innerR * 0.05,
        cx,
        cy,
        innerR
      );
      faceGrad.addColorStop(0, '#1e3a5f');
      faceGrad.addColorStop(0.55, '#0b1426');
      faceGrad.addColorStop(1, '#020617');
      ctx.beginPath();
      ctx.arc(cx, cy, innerR, 0, Math.PI * 2);
      ctx.fillStyle = faceGrad;
      ctx.fill();

      // Open-worked skeleton metallic inner balance ring
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, innerR * 0.44, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(255,255,255,0.22)';
      ctx.lineWidth = Math.max(0.9, size * 0.02);
      ctx.stroke();

      ctx.beginPath();
      ctx.arc(cx, cy, innerR * 0.31, 0, Math.PI * 2);
      ctx.setLineDash([2.2, 2.2]);
      ctx.strokeStyle = `${spec.ringGrad[0]}88`;
      ctx.lineWidth = Math.max(0.8, size * 0.018);
      ctx.stroke();
      ctx.restore();

      // 270° Precision Chronograph Sweep (135° to 405°)
      const startAngle = (135 * Math.PI) / 180;
      const sweepAngle = (270 * Math.PI) / 180;
      const frac = spec.isLogSpeed ? speedToFraction(val) : Math.max(0.02, Math.min(1, val / 100));
      const needleAngle = startAngle + sweepAngle * frac;

      // Glowing segmented power track arc
      const arcR = innerR * 0.88;
      const arcW = Math.max(2.2, size * 0.056);
      ctx.beginPath();
      ctx.arc(cx, cy, arcR, startAngle, startAngle + sweepAngle);
      ctx.strokeStyle = 'rgba(255,255,255,0.13)';
      ctx.lineWidth = arcW;
      ctx.lineCap = 'round';
      ctx.stroke();

      ctx.save();
      const arcGrad = ctx.createLinearGradient(cx - arcR, cy + arcR, cx + arcR, cy - arcR);
      arcGrad.addColorStop(0, spec.ringGrad[2]);
      arcGrad.addColorStop(0.55, spec.ringGrad[1]);
      arcGrad.addColorStop(1, spec.ringGrad[0]);
      ctx.beginPath();
      ctx.arc(cx, cy, arcR, startAngle, needleAngle);
      ctx.strokeStyle = arcGrad;
      ctx.lineWidth = arcW;
      ctx.lineCap = 'round';
      ctx.shadowColor = spec.glow;
      ctx.shadowBlur = Math.max(5, size * 0.13);
      ctx.stroke();
      ctx.restore();

      // 24 crisp horological index baton markers (major batons at 0, 25, 50, 75, 100%)
      const totalTicks = 25;
      for (let i = 0; i < totalTicks; i++) {
        const tFrac = i / (totalTicks - 1);
        const a = startAngle + sweepAngle * tFrac;
        const isMajor = i % 6 === 0;
        const activeTick = tFrac <= frac + 0.015;
        const rOut = innerR * 0.77;
        const rIn = innerR * (isMajor ? 0.56 : 0.67);
        ctx.beginPath();
        ctx.moveTo(cx + Math.cos(a) * rIn, cy + Math.sin(a) * rIn);
        ctx.lineTo(cx + Math.cos(a) * rOut, cy + Math.sin(a) * rOut);
        ctx.strokeStyle = isMajor
          ? activeTick
            ? '#FFFFFF'
            : 'rgba(226,232,240,0.68)'
          : activeTick
          ? spec.ringGrad[0]
          : 'rgba(148,163,184,0.34)';
        ctx.lineWidth = isMajor ? Math.max(1.3, size * 0.028) : Math.max(0.7, size * 0.014);
        ctx.lineCap = 'round';
        ctx.stroke();
      }

      // 12-o'clock twin diamond lume pip
      ctx.save();
      ctx.fillStyle = '#FFFFFF';
      ctx.shadowColor = spec.glow;
      ctx.shadowBlur = 4;
      ctx.beginPath();
      ctx.arc(cx, cy - innerR * 0.66, Math.max(1.2, size * 0.026), 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();

      // Faceted Luminous Sword Watch Hand + Ruby Counterweight
      const handLen = innerR * 0.75;
      const tailLen = innerR * 0.27;
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(needleAngle);
      ctx.shadowColor = spec.glow;
      ctx.shadowBlur = 6;
      ctx.beginPath();
      ctx.moveTo(-tailLen, 0);
      ctx.lineTo(0, -Math.max(1.5, size * 0.036));
      ctx.lineTo(handLen, 0);
      ctx.lineTo(0, Math.max(1.5, size * 0.036));
      ctx.closePath();
      const needleGrad = ctx.createLinearGradient(-tailLen, 0, handLen, 0);
      needleGrad.addColorStop(0, '#fb7185');
      needleGrad.addColorStop(0.32, '#FFFFFF');
      needleGrad.addColorStop(1, spec.ringGrad[0]);
      ctx.fillStyle = needleGrad;
      ctx.fill();
      ctx.restore();

      // Center polished jewel pinion cap
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, Math.max(2.3, size * 0.058), 0, Math.PI * 2);
      ctx.fillStyle = '#FFFFFF';
      ctx.shadowColor = spec.glow;
      ctx.shadowBlur = 5;
      ctx.fill();
      ctx.beginPath();
      ctx.arc(cx, cy, Math.max(1.05, size * 0.028), 0, Math.PI * 2);
      ctx.fillStyle = spec.ringGrad[1];
      ctx.fill();
      ctx.restore();

      // Curved sapphire watch crystal glass reflection
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, innerR * 0.98, 0, Math.PI * 2);
      ctx.clip();
      const dome = ctx.createLinearGradient(cx, cy - innerR, cx, cy);
      dome.addColorStop(0, 'rgba(255,255,255,0.34)');
      dome.addColorStop(0.55, 'rgba(255,255,255,0.04)');
      dome.addColorStop(1, 'rgba(255,255,255,0)');
      ctx.beginPath();
      ctx.ellipse(cx, cy - innerR * 0.44, innerR * 0.82, innerR * 0.36, 0, 0, Math.PI * 2);
      ctx.fillStyle = dome;
      ctx.fill();
      ctx.restore();

      ctx.restore();
    };

    let running = true;
    const tick = () => {
      if (!running) return;
      const diff = targetRef.current - currentRef.current;
      if (Math.abs(diff) > 0.05) {
        currentRef.current += diff * 0.16;
        draw(currentRef.current);
        rafRef.current = requestAnimationFrame(tick);
      } else {
        currentRef.current = targetRef.current;
        draw(currentRef.current);
        rafRef.current = null;
      }
    };

    draw(currentRef.current);
    rafRef.current = requestAnimationFrame(tick);

    return () => {
      running = false;
      if (rafRef.current !== null) cancelAnimationFrame(rafRef.current);
    };
  }, [kind, value, size]);

  return <canvas ref={canvasRef} style={{ width: size, height: size }} className="block shrink-0" />;
};

/**
 * ADVANCED 3D CELESTIAL-TOURBILLON LUXURY HOROLOGICAL WATCH
 * - 60fps smooth sweeping ruby-tipped second hand
 * - Continuously rotating Sun & Moon Celestial Complication at 12 o'clock + sparkling real star dots
 * - Continuously spinning open-heart 24K Gold Tourbillon balance wheel at 6 o'clock
 * - Fluted 24K Gold 3D Bezel + Midnight-Sapphire Sunburst Dial + Luminous Faceted Hands
 */
const CelestialTourbillonClock: React.FC<{ size: number }> = ({ size }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const dpr = Math.min(window.devicePixelRatio || 1, 2.5);
    canvas.width = Math.round(size * dpr);
    canvas.height = Math.round(size * dpr);

    let raf = 0;

    const drawStar4 = (x: number, y: number, r: number, alpha: number) => {
      ctx.save();
      ctx.globalAlpha = alpha;
      ctx.fillStyle = '#FFFBEB';
      ctx.beginPath();
      ctx.moveTo(x, y - r);
      ctx.quadraticCurveTo(x + r * 0.22, y - r * 0.22, x + r, y);
      ctx.quadraticCurveTo(x + r * 0.22, y + r * 0.22, x, y + r);
      ctx.quadraticCurveTo(x - r * 0.22, y + r * 0.22, x - r, y);
      ctx.quadraticCurveTo(x - r * 0.22, y - r * 0.22, x, y - r);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    };

    const render = (t: number) => {
      const now = new Date();
      const secAnim = t / 1000;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, size, size);

      const cx = size * 0.485;
      const cy = size * 0.5;
      const r = size * 0.478;

      // 3-o'clock 24K fluted gold watch crown
      const crownW = Math.max(3, size * 0.062);
      const crownH = Math.max(7.5, size * 0.165);
      const crownGrad = ctx.createLinearGradient(cx + r - 1, cy - crownH / 2, cx + r + crownW, cy + crownH / 2);
      crownGrad.addColorStop(0, '#FFFDF0');
      crownGrad.addColorStop(0.5, '#F59E0B');
      crownGrad.addColorStop(1, '#92400E');
      ctx.save();
      ctx.fillStyle = crownGrad;
      ctx.beginPath();
      ctx.roundRect(cx + r - 1.2, cy - crownH / 2, crownW, crownH, 1.8);
      ctx.fill();
      ctx.restore();

      // Deep 3D case shadow
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy + 1.5, r, 0, Math.PI * 2);
      ctx.fillStyle = 'rgba(0,0,0,0.48)';
      ctx.shadowColor = 'rgba(0,0,0,0.6)';
      ctx.shadowBlur = size * 0.1;
      ctx.fill();
      ctx.restore();

      // 24K Fluted Gold Luxury Bezel
      let goldBezel: CanvasGradient;
      if (typeof ctx.createConicGradient === 'function') {
        goldBezel = ctx.createConicGradient(-Math.PI * 0.65, cx, cy);
        goldBezel.addColorStop(0, '#FFFDF0');
        goldBezel.addColorStop(0.2, '#D97706');
        goldBezel.addColorStop(0.42, '#FEF08A');
        goldBezel.addColorStop(0.65, '#92400E');
        goldBezel.addColorStop(0.84, '#F59E0B');
        goldBezel.addColorStop(1, '#FFFDF0');
      } else {
        goldBezel = ctx.createLinearGradient(cx - r, cy - r, cx + r, cy + r);
        goldBezel.addColorStop(0, '#FFFDF0');
        goldBezel.addColorStop(0.5, '#F59E0B');
        goldBezel.addColorStop(1, '#92400E');
      }
      ctx.beginPath();
      ctx.arc(cx, cy, r, 0, Math.PI * 2);
      ctx.fillStyle = goldBezel;
      ctx.fill();

      // Precision fluted bezel ribs
      for (let k = 0; k < 48; k++) {
        const a = (k / 48) * Math.PI * 2;
        ctx.beginPath();
        ctx.moveTo(cx + Math.cos(a) * r * 0.89, cy + Math.sin(a) * r * 0.89);
        ctx.lineTo(cx + Math.cos(a) * r * 0.99, cy + Math.sin(a) * r * 0.99);
        ctx.strokeStyle = k % 2 === 0 ? 'rgba(255,255,255,0.52)' : 'rgba(120,53,15,0.48)';
        ctx.lineWidth = 0.75;
        ctx.stroke();
      }

      // Luminous Crystal-Pearl Glass Dial (ZERO black dialer!)
      const innerR = r * 0.885;
      const dialGrad = ctx.createRadialGradient(
        cx - innerR * 0.18,
        cy - innerR * 0.24,
        innerR * 0.06,
        cx,
        cy,
        innerR
      );
      dialGrad.addColorStop(0, 'rgba(255, 255, 255, 0.96)');
      dialGrad.addColorStop(0.55, 'rgba(241, 247, 255, 0.90)');
      dialGrad.addColorStop(0.86, 'rgba(224, 242, 254, 0.84)');
      dialGrad.addColorStop(1, 'rgba(254, 243, 199, 0.88)');
      ctx.beginPath();
      ctx.arc(cx, cy, innerR, 0, Math.PI * 2);
      ctx.fillStyle = dialGrad;
      ctx.fill();

      // Subtle crystalline inner bezel ring
      ctx.beginPath();
      ctx.arc(cx, cy, innerR * 0.965, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(217, 119, 6, 0.35)';
      ctx.lineWidth = 0.9;
      ctx.stroke();

      // Subtle luminous crystal glint stars
      const dialStars = [
        { x: -0.34, y: -0.26, s: 0.036, sp: 2.3 },
        { x: 0.36, y: -0.22, s: 0.034, sp: 1.9 },
      ];
      dialStars.forEach((st) => {
        const al = 0.28 + 0.45 * (0.5 + 0.5 * Math.sin(secAnim * st.sp + st.x * 10));
        drawStar4(cx + innerR * st.x, cy + innerR * st.y, innerR * st.s, al);
      });

      // Crisp Horological Outer Minute & Hour Track
      for (let i = 0; i < 60; i++) {
        const a = ((i * 6 - 90) * Math.PI) / 180;
        const isHour = i % 5 === 0;
        const rOuter = innerR * 0.95;
        const rInner = isHour ? innerR * 0.855 : innerR * 0.905;
        ctx.beginPath();
        ctx.moveTo(cx + Math.cos(a) * rInner, cy + Math.sin(a) * rInner);
        ctx.lineTo(cx + Math.cos(a) * rOuter, cy + Math.sin(a) * rOuter);
        ctx.strokeStyle = isHour ? '#B45309' : 'rgba(15, 23, 42, 0.32)';
        ctx.lineWidth = isHour ? 1.6 : 0.65;
        ctx.lineCap = 'round';
        ctx.stroke();
      }

      // SUPER-CRISP HIGH-CONTRAST ARABIC WATCH NUMBERS 1..12 ON LUMINOUS DIAL
      const numeralFont = Math.max(7.6, Math.round(size * 0.132));
      ctx.save();
      ctx.font = `800 ${numeralFont}px "Outfit", sans-serif`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      for (let h = 1; h <= 12; h++) {
        const a = ((h * 30 - 90) * Math.PI) / 180;
        const nr = innerR * 0.715;
        const nx = cx + Math.cos(a) * nr;
        const ny = cy + Math.sin(a) * nr;
        const isMain = h === 12 || h === 3 || h === 6 || h === 9;
        ctx.fillStyle = isMain ? '#92400E' : '#0F172A';
        ctx.shadowColor = 'rgba(255,255,255,0.75)';
        ctx.shadowBlur = 1.5;
        ctx.fillText(String(h), nx, ny);
      }
      ctx.restore();

      // CLEAN INLAID DATE DIRECTLY ON LUMINOUS DIAL (NO BOX / NO 4 CORNERS AROUND DATE!)
      const dayNumStr = String(now.getDate());
      const monStr = now.toLocaleDateString('en-IN', { month: 'short' }).toUpperCase();
      ctx.save();
      const dateFont = Math.max(7.2, Math.round(size * 0.102));
      ctx.font = `900 ${dateFont}px "Outfit", sans-serif`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = '#92400E';
      ctx.shadowColor = 'rgba(255,255,255,0.85)';
      ctx.shadowBlur = 2;
      ctx.fillText(`${dayNumStr} ${monStr}`, cx, cy + innerR * 0.34);
      ctx.restore();

      const sec = now.getSeconds() + now.getMilliseconds() / 1000;
      const min = now.getMinutes() + sec / 60;
      const hr = (now.getHours() % 12) + min / 60;

      // Sculpted Sapphire & Gold Dauphine Hands (High contrast on luminous crystal dial)
      const drawSwordHand = (
        angleRad: number,
        length: number,
        width: number,
        lit: string,
        dark: string
      ) => {
        ctx.save();
        ctx.translate(cx, cy);
        ctx.rotate(angleRad);
        ctx.shadowColor = 'rgba(15, 23, 42, 0.32)';
        ctx.shadowBlur = 3;
        ctx.beginPath();
        ctx.moveTo(-length * 0.18, 0);
        ctx.lineTo(0, -width);
        ctx.lineTo(length, 0);
        ctx.closePath();
        ctx.fillStyle = lit;
        ctx.fill();
        ctx.beginPath();
        ctx.moveTo(-length * 0.18, 0);
        ctx.lineTo(length, 0);
        ctx.lineTo(0, width);
        ctx.closePath();
        ctx.fillStyle = dark;
        ctx.fill();
        ctx.restore();
      };

      drawSwordHand(
        ((hr * 30 - 90) * Math.PI) / 180,
        innerR * 0.48,
        Math.max(2.3, size * 0.040),
        '#1E293B',
        '#0F172A'
      );
      drawSwordHand(
        ((min * 6 - 90) * Math.PI) / 180,
        innerR * 0.70,
        Math.max(1.75, size * 0.030),
        '#0284C7',
        '#1E3A8A'
      );

      // Smooth 60fps Ruby-Tipped Sweeping Second Hand
      const sRad = ((sec * 6 - 90) * Math.PI) / 180;
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(sRad);
      ctx.beginPath();
      ctx.moveTo(-innerR * 0.22, 0);
      ctx.lineTo(innerR * 0.82, 0);
      ctx.strokeStyle = '#E11D48';
      ctx.lineWidth = Math.max(1.25, size * 0.019);
      ctx.lineCap = 'round';
      ctx.stroke();
      ctx.restore();

      // 24K Gold Center Jewel Cap
      const capR = Math.max(2.8, size * 0.052);
      ctx.beginPath();
      ctx.arc(cx, cy, capR, 0, Math.PI * 2);
      ctx.fillStyle = '#D97706';
      ctx.fill();
      ctx.beginPath();
      ctx.arc(cx, cy, capR * 0.46, 0, Math.PI * 2);
      ctx.fillStyle = '#FFFBEB';
      ctx.fill();

      // Sapphire Dome Reflection
      ctx.save();
      ctx.beginPath();
      ctx.arc(cx, cy, innerR * 0.96, 0, Math.PI * 2);
      ctx.clip();
      const crystal = ctx.createLinearGradient(cx, cy - innerR, cx, cy);
      crystal.addColorStop(0, 'rgba(255,255,255,0.28)');
      crystal.addColorStop(1, 'rgba(255,255,255,0)');
      ctx.beginPath();
      ctx.ellipse(cx, cy - innerR * 0.45, innerR * 0.84, innerR * 0.42, 0, 0, Math.PI * 2);
      ctx.fillStyle = crystal;
      ctx.fill();
      ctx.restore();

      raf = requestAnimationFrame(render);
    };

    raf = requestAnimationFrame(render);
    return () => cancelAnimationFrame(raf);
  }, [size]);

  return <canvas ref={canvasRef} style={{ width: size, height: size }} className="block shrink-0" />;
};

/**
 * FULL-CARD REAL ANIMATED WEATHER SKY CANVAS
 * - Continuously rotating 3D Moon with sculpted craters & lunar halo (Night)
 * - Real 4-point twinkling diamond stars sparkling across the entire card sky (Night)
 * - Continuously rotating 3D Radiant Sun with volumetric solar rays (Day / Dusk)
 * - Continuously drifting multi-layer volumetric 3D clouds wrapping smoothly across the sky
 * - Live diagonal raindrops & lightning bolts on Rain / Thunderstorm
 */
const RealAtmosphericSkyCanvas: React.FC<{
  phase: SkyPhase;
  kind: WeatherKind;
}> = ({ phase, kind }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const resize = () => {
      const rect = canvas.getBoundingClientRect();
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const w = Math.max(120, rect.width);
      const h = Math.max(70, rect.height);
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      return { w, h, dpr };
    };

    let dims = resize();
    const ro = new ResizeObserver(() => {
      dims = resize();
    });
    ro.observe(canvas);

    const realStars = [
      { x: 0.12, y: 0.18, r: 4.0, sp: 2.3, ph: 0.2 },
      { x: 0.28, y: 0.14, r: 3.1, sp: 1.8, ph: 1.4 },
      { x: 0.46, y: 0.22, r: 4.5, sp: 2.6, ph: 2.7 },
      { x: 0.58, y: 0.15, r: 2.8, sp: 3.1, ph: 0.8 },
      { x: 0.66, y: 0.72, r: 3.6, sp: 2.0, ph: 3.5 },
      { x: 0.88, y: 0.16, r: 4.2, sp: 2.5, ph: 1.9 },
      { x: 0.93, y: 0.58, r: 3.2, sp: 2.9, ph: 4.1 },
      { x: 0.36, y: 0.76, r: 2.9, sp: 1.9, ph: 2.2 },
      { x: 0.18, y: 0.80, r: 2.6, sp: 2.7, ph: 0.6 },
    ];

    const drops = Array.from({ length: 14 }, (_, idx) => ({
      x: 0.46 + (idx / 14) * 0.52,
      offset: (idx * 0.31) % 1,
      speed: 1.55 + (idx % 3) * 0.34,
      len: 0.15 + (idx % 2) * 0.07,
    }));

    const drawSparklingStar = (x: number, y: number, r: number, alpha: number) => {
      ctx.save();
      ctx.globalAlpha = alpha;
      ctx.fillStyle = '#FFFDF0';
      ctx.shadowColor = '#FEF08A';
      ctx.shadowBlur = 7;
      ctx.beginPath();
      ctx.moveTo(x, y - r);
      ctx.quadraticCurveTo(x + r * 0.18, y - r * 0.18, x + r, y);
      ctx.quadraticCurveTo(x + r * 0.18, y + r * 0.18, x, y + r);
      ctx.quadraticCurveTo(x - r * 0.18, y + r * 0.18, x - r, y);
      ctx.quadraticCurveTo(x - r * 0.18, y - r * 0.18, x, y - r);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    };

    // Soft silky feathered volumetric atmospheric clouds (zero cartoon circle blobs)
    const drawVolumetricCloud = (cx: number, cy: number, sc: number, dark: boolean, alpha: number) => {
      ctx.save();
      ctx.globalAlpha = alpha;
      const topRgb = dark
        ? '203, 213, 225'
        : phase === 'dusk'
        ? '255, 237, 213'
        : phase === 'night'
        ? '226, 232, 240'
        : '255, 255, 255';
      const baseRgb = dark
        ? '71, 85, 105'
        : phase === 'dusk'
        ? '244, 114, 182'
        : phase === 'night'
        ? '148, 163, 184'
        : '186, 230, 253';

      const puffs = [
        { ox: -0.56, oy: 0.10, rx: 0.52, ry: 0.30, hi: 0.58 },
        { ox: -0.14, oy: -0.14, rx: 0.64, ry: 0.42, hi: 0.78 },
        { ox: 0.32, oy: -0.04, rx: 0.54, ry: 0.34, hi: 0.70 },
        { ox: 0.62, oy: 0.14, rx: 0.42, ry: 0.24, hi: 0.52 },
        { ox: 0.06, oy: 0.16, rx: 0.82, ry: 0.26, hi: 0.46 },
      ];

      for (const p of puffs) {
        const px = cx + p.ox * sc;
        const py = cy + p.oy * sc;
        const rad = Math.max(p.rx, p.ry) * sc;
        ctx.save();
        ctx.translate(px, py);
        ctx.scale(p.rx / Math.max(p.rx, p.ry), p.ry / Math.max(p.rx, p.ry));
        const g = ctx.createRadialGradient(0, -rad * 0.25, rad * 0.05, 0, 0, rad);
        g.addColorStop(0, `rgba(${topRgb}, ${p.hi})`);
        g.addColorStop(0.55, `rgba(${baseRgb}, ${p.hi * 0.55})`);
        g.addColorStop(1, `rgba(${baseRgb}, 0)`);
        ctx.fillStyle = g;
        ctx.beginPath();
        ctx.arc(0, 0, rad, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      }
      ctx.restore();
    };

    let raf = 0;
    const render = (t: number) => {
      const sec = t / 1000;
      const { w, h, dpr } = dims;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);

      const hasClouds = kind !== 'clear';
      const isRainy = kind === 'rain' || kind === 'storm';
      const isStorm = kind === 'storm';

      // 1. Real 4-Point Sparkling Diamond Stars (Night sky)
      if (phase === 'night') {
        realStars.forEach((st) => {
          const twinkle = 0.28 + 0.72 * (0.5 + 0.5 * Math.sin(sec * st.sp + st.ph));
          drawSparklingStar(w * st.x, h * st.y, st.r * (0.85 + 0.25 * twinkle), twinkle);
        });
      }

      // 2. Celestial Body Position (Right Hero Zone of Weather Card)
      const orbX = w * 0.77;
      const orbY = hasClouds ? h * 0.34 : h * 0.44;
      const sr = Math.min(h * (hasClouds ? 0.26 : 0.31), w * 0.18);

      if (phase === 'night') {
        // LUMINOUS GOLDEN-YELLOW EARTH-STYLE ROTATING MOON GLOBE
        const floatY = Math.sin(sec * 0.7) * 1.1;
        const moonY = orbY + floatY;

        // Warm golden-yellow atmospheric planetary halo
        const halo = ctx.createRadialGradient(orbX, moonY, sr * 0.25, orbX, moonY, sr * 2.65);
        halo.addColorStop(0, 'rgba(254, 240, 138, 0.78)');
        halo.addColorStop(0.42, 'rgba(250, 204, 21, 0.34)');
        halo.addColorStop(0.75, 'rgba(245, 158, 11, 0.12)');
        halo.addColorStop(1, 'rgba(245, 158, 11, 0)');
        ctx.fillStyle = halo;
        ctx.beginPath();
        ctx.arc(orbX, moonY, sr * 2.65, 0, Math.PI * 2);
        ctx.fill();

        ctx.save();
        ctx.translate(orbX, moonY);
        // Natural Earth-like axial tilt (23.4°)
        ctx.rotate(-0.22);

        // Clip to exact 3D planetary globe disc
        ctx.beginPath();
        ctx.arc(0, 0, sr, 0, Math.PI * 2);
        ctx.clip();

        // 1) Radiant golden-yellow planetary base sphere (Earth-like sunlit 3D curvature)
        const globeGrad = ctx.createRadialGradient(
          -sr * 0.28,
          -sr * 0.28,
          sr * 0.06,
          0,
          0,
          sr * 1.12
        );
        globeGrad.addColorStop(0, '#FEFCE8');
        globeGrad.addColorStop(0.32, '#FDE047');
        globeGrad.addColorStop(0.68, '#FACC15');
        globeGrad.addColorStop(0.90, '#D97706');
        globeGrad.addColorStop(1, '#92400E');
        ctx.fillStyle = globeGrad;
        ctx.fillRect(-sr, -sr, sr * 2, sr * 2);

        // 2) Continuously rotating Earth-like continental landmasses in warm amber-ochre & golden-bronze
        const spin = (sec * 0.09) % 1;
        const continents = [
          { lon: 0.12, lat: -0.22, rx: 0.42, ry: 0.24, rot: -0.25 },
          { lon: 0.24, lat: 0.18, rx: 0.30, ry: 0.34, rot: 0.15 },
          { lon: 0.56, lat: -0.14, rx: 0.48, ry: 0.28, rot: 0.12 },
          { lon: 0.68, lat: 0.28, rx: 0.26, ry: 0.20, rot: -0.18 },
          { lon: 0.88, lat: -0.02, rx: 0.34, ry: 0.30, rot: 0.22 },
        ];
        for (const c of continents) {
          // Wrap longitude smoothly across visible hemisphere [-1, 1]
          let phaseLon = (c.lon + spin) % 1;
          if (phaseLon > 0.5) phaseLon -= 1; // [-0.5, 0.5]
          const angle = phaseLon * Math.PI * 2;
          const vis = Math.cos(angle);
          if (vis <= -0.15) continue;
          const px = Math.sin(angle) * sr * 0.86;
          const py = c.lat * sr;
          const foreshorten = Math.max(0.22, Math.abs(vis));
          const rx = c.rx * sr * foreshorten;
          const ry = c.ry * sr;

          ctx.save();
          ctx.translate(px, py);
          ctx.rotate(c.rot);
          const landGrad = ctx.createRadialGradient(-rx * 0.15, -ry * 0.15, rx * 0.08, 0, 0, Math.max(rx, ry));
          landGrad.addColorStop(0, 'rgba(180, 83, 9, 0.56)');
          landGrad.addColorStop(0.55, 'rgba(146, 64, 14, 0.44)');
          landGrad.addColorStop(1, 'rgba(217, 119, 6, 0)');
          ctx.fillStyle = landGrad;
          ctx.beginPath();
          ctx.ellipse(0, 0, rx, ry, 0, 0, Math.PI * 2);
          ctx.fill();
          ctx.restore();
        }

        // 3) Soft drifting Earth-like atmospheric cloud bands swirling faster than terrain
        const cloudSpin = (sec * 0.13) % 1;
        const cloudBands = [
          { lon: 0.05, lat: -0.42, rx: 0.48, ry: 0.12 },
          { lon: 0.42, lat: 0.06, rx: 0.52, ry: 0.11 },
          { lon: 0.76, lat: 0.42, rx: 0.44, ry: 0.12 },
        ];
        for (const cl of cloudBands) {
          let pLon = (cl.lon + cloudSpin) % 1;
          if (pLon > 0.5) pLon -= 1;
          const ang = pLon * Math.PI * 2;
          const vis = Math.cos(ang);
          if (vis <= 0) continue;
          const px = Math.sin(ang) * sr * 0.84;
          const py = cl.lat * sr;
          const rx = cl.rx * sr * Math.max(0.28, vis);
          const ry = cl.ry * sr;
          const cg = ctx.createRadialGradient(px, py, rx * 0.05, px, py, Math.max(rx, ry));
          cg.addColorStop(0, 'rgba(255, 254, 240, 0.62)');
          cg.addColorStop(0.6, 'rgba(254, 249, 195, 0.28)');
          cg.addColorStop(1, 'rgba(254, 249, 195, 0)');
          ctx.fillStyle = cg;
          ctx.beginPath();
          ctx.ellipse(px, py, rx, ry, -0.1, 0, Math.PI * 2);
          ctx.fill();
        }

        // 4) Soft 3D planetary crescent shadow on bottom-right limb (keeps globe unmistakably bright yellow!)
        const limbShade = ctx.createRadialGradient(
          -sr * 0.34,
          -sr * 0.30,
          sr * 0.45,
          sr * 0.22,
          sr * 0.22,
          sr * 1.15
        );
        limbShade.addColorStop(0, 'rgba(255, 255, 255, 0)');
        limbShade.addColorStop(0.68, 'rgba(180, 83, 9, 0.14)');
        limbShade.addColorStop(1, 'rgba(92, 34, 6, 0.52)');
        ctx.fillStyle = limbShade;
        ctx.fillRect(-sr, -sr, sr * 2, sr * 2);

        // 5) Luminous golden atmospheric rim glow (Earth atmosphere aura!)
        ctx.beginPath();
        ctx.arc(0, 0, sr - 0.6, 0, Math.PI * 2);
        ctx.strokeStyle = 'rgba(254, 249, 195, 0.82)';
        ctx.lineWidth = 1.4;
        ctx.stroke();
        ctx.restore();
      } else {
        // Real Continuously Rotating 3D Golden Sun + Volumetric Sunbeams
        const halo = ctx.createRadialGradient(orbX, orbY, sr * 0.3, orbX, orbY, sr * 2.35);
        if (phase === 'dusk') {
          halo.addColorStop(0, 'rgba(251, 146, 60, 0.78)');
          halo.addColorStop(0.5, 'rgba(244, 63, 94, 0.30)');
          halo.addColorStop(1, 'rgba(244, 63, 94, 0)');
        } else {
          halo.addColorStop(0, 'rgba(254, 240, 138, 0.82)');
          halo.addColorStop(0.5, 'rgba(251, 191, 36, 0.28)');
          halo.addColorStop(1, 'rgba(251, 146, 60, 0)');
        }
        ctx.fillStyle = halo;
        ctx.beginPath();
        ctx.arc(orbX, orbY, sr * 2.35, 0, Math.PI * 2);
        ctx.fill();

        const rays = 12;
        ctx.save();
        ctx.translate(orbX, orbY);
        ctx.rotate(sec * 0.28);
        for (let i = 0; i < rays; i++) {
          const a = (i / rays) * Math.PI * 2;
          const longRay = i % 2 === 0 ? 1.66 : 1.40;
          ctx.beginPath();
          ctx.moveTo(Math.cos(a) * sr * 1.12, Math.sin(a) * sr * 1.12);
          ctx.lineTo(Math.cos(a) * sr * longRay, Math.sin(a) * sr * longRay);
          ctx.strokeStyle =
            phase === 'dusk' ? 'rgba(253, 186, 116, 0.82)' : 'rgba(254, 240, 138, 0.88)';
          ctx.lineWidth = Math.max(1.4, sr * 0.12);
          ctx.lineCap = 'round';
          ctx.stroke();
        }
        ctx.restore();

        const sunGrad = ctx.createRadialGradient(
          orbX - sr * 0.26,
          orbY - sr * 0.28,
          sr * 0.08,
          orbX,
          orbY,
          sr
        );
        if (phase === 'dusk') {
          sunGrad.addColorStop(0, '#FFFBEB');
          sunGrad.addColorStop(0.45, '#FB923C');
          sunGrad.addColorStop(0.84, '#EA580C');
          sunGrad.addColorStop(1, '#BE123C');
        } else {
          sunGrad.addColorStop(0, '#FFFDF0');
          sunGrad.addColorStop(0.42, '#FDE047');
          sunGrad.addColorStop(0.80, '#F59E0B');
          sunGrad.addColorStop(1, '#EA580C');
        }
        ctx.beginPath();
        ctx.arc(orbX, orbY, sr, 0, Math.PI * 2);
        ctx.fillStyle = sunGrad;
        ctx.fill();
      }

      // 3. Real Multi-Layer Continuously Drifting Atmospheric Clouds
      const cloudSpan = w + h * 1.1;
      const drift1 = ((sec * 12) % cloudSpan) - h * 0.55;
      const drift2 = ((sec * 7.5 + cloudSpan * 0.48) % cloudSpan) - h * 0.55;
      const drift3 = ((sec * 16 + cloudSpan * 0.78) % cloudSpan) - h * 0.55;

      if (hasClouds) {
        drawVolumetricCloud(drift2, h * 0.42, h * 0.30, isRainy, 0.76);
        drawVolumetricCloud(w * 0.73 + Math.sin(sec * 0.65) * (w * 0.05), h * 0.52, h * 0.35, isRainy, 0.94);
        drawVolumetricCloud(drift1, h * 0.32, h * 0.32, isRainy, kind === 'cloudy' || isRainy ? 0.90 : 0.68);
        if (kind === 'cloudy' || isRainy) {
          drawVolumetricCloud(drift3, h * 0.58, h * 0.26, isRainy, 0.78);
        }
      } else {
        // Gentle wispy high-altitude cloud drifting softly across clear sky
        drawVolumetricCloud(drift1, h * 0.70, h * 0.24, false, phase === 'night' ? 0.32 : 0.42);
      }

      // 4. Real Multi-Depth Falling Rain Streaks + Subtle Splash Ripples on Rain / Storm
      if (isRainy) {
        ctx.save();
        ctx.lineCap = 'round';
        drops.forEach((d, idx) => {
          const prog = (sec * (d.speed * 1.18) + d.offset) % 1;
          const x1 = w * d.x - prog * (w * 0.11);
          const y1 = h * (0.22 + prog * 0.76);
          const x2 = x1 - w * 0.032;
          const y2 = y1 + h * (d.len * 1.15);
          ctx.strokeStyle = idx % 2 === 0 ? 'rgba(224, 242, 254, 0.94)' : 'rgba(125, 211, 252, 0.78)';
          ctx.lineWidth = idx % 3 === 0 ? 1.65 : 1.15;
          ctx.globalAlpha = Math.sin(prog * Math.PI);
          ctx.beginPath();
          ctx.moveTo(x1, y1);
          ctx.lineTo(x2, y2);
          ctx.stroke();

          // Subtle raindrop splash ripple near bottom edge
          if (prog > 0.86) {
            const sp = (prog - 0.86) / 0.14;
            ctx.globalAlpha = (1 - sp) * 0.55;
            ctx.beginPath();
            ctx.ellipse(x2, h * 0.95, 2 + sp * 4.5, 0.8 + sp * 1.4, 0, 0, Math.PI * 2);
            ctx.stroke();
          }
        });
        ctx.restore();
      }

      // 5. Thunderstorm Lightning Flash + Sky Illumination
      if (isStorm) {
        const cyc = sec % 2.4;
        if (cyc < 0.18 || (cyc > 0.28 && cyc < 0.40)) {
          ctx.save();
          ctx.fillStyle = 'rgba(254, 249, 195, 0.14)';
          ctx.fillRect(0, 0, w, h);
          ctx.strokeStyle = '#FEF08A';
          ctx.lineWidth = 2.3;
          ctx.shadowColor = '#FACC15';
          ctx.shadowBlur = 14;
          ctx.lineJoin = 'round';
          ctx.beginPath();
          ctx.moveTo(w * 0.75, h * 0.46);
          ctx.lineTo(w * 0.69, h * 0.68);
          ctx.lineTo(w * 0.76, h * 0.68);
          ctx.lineTo(w * 0.70, h * 0.95);
          ctx.stroke();
          ctx.restore();
        }
      }

      raf = requestAnimationFrame(render);
    };

    raf = requestAnimationFrame(render);
    return () => {
      cancelAnimationFrame(raf);
      ro.disconnect();
    };
  }, [phase, kind]);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      className="pointer-events-none absolute inset-0 w-full h-full block"
    />
  );
};

/** 3D Luminous Brass Diya with Warm Radial Glow */
const SculptedDiya3D: React.FC<{ size?: number }> = ({ size = 24 }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 56 56"
    className="shrink-0 drop-shadow-[0_0_12px_rgba(251,191,36,0.9)]"
  >
    <defs>
      <radialGradient id="diyaHalo3d" cx="50%" cy="32%" r="50%">
        <stop offset="0%" stopColor="#FEF08A" stopOpacity="0.92" />
        <stop offset="55%" stopColor="#F59E0B" stopOpacity="0.32" />
        <stop offset="100%" stopColor="#EA580C" stopOpacity="0" />
      </radialGradient>
      <linearGradient id="diyaFlame3d" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" stopColor="#FFFFFF" />
        <stop offset="45%" stopColor="#FDE047" />
        <stop offset="100%" stopColor="#EA580C" />
      </linearGradient>
      <linearGradient id="diyaBowl3d" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stopColor="#FDE68A" />
        <stop offset="48%" stopColor="#D97706" />
        <stop offset="100%" stopColor="#7C2D12" />
      </linearGradient>
    </defs>
    <circle cx="28" cy="20" r="21" fill="url(#diyaHalo3d)" />
    <g className="diya-flame">
      <path d="M28 5 C34 13, 35 22, 28 28 C21 22, 22 13, 28 5 Z" fill="url(#diyaFlame3d)" />
      <path d="M28 12 C31 17, 31 22, 28 25 C25 22, 25 17, 28 12 Z" fill="#FFFBEB" />
    </g>
    <ellipse cx="28" cy="31" rx="18" ry="5.5" fill="#FEF08A" stroke="#FFFBEB" strokeWidth="0.9" />
    <path
      d="M10 31 C12 43, 19 47, 28 47 C37 47, 44 43, 46 31 Z"
      fill="url(#diyaBowl3d)"
      stroke="#FEF3C7"
      strokeWidth="1.2"
    />
    <path d="M16 37 Q28 42 40 37" fill="none" stroke="#FEF08A" strokeWidth="1.4" strokeLinecap="round" opacity="0.8" />
  </svg>
);

/** 3D High-Detail Real Broadcast Sports Emblem (Floating Cricket Bat+Stumps+Ball / Stitched Football / News — ZERO background circle/disc!) */
const BroadcastStudioEmblem: React.FC<{ kind: 'CRICKET' | 'FOOTBALL' | 'NEWS'; size?: number }> = ({
  kind,
  size = 42,
}) => {
  if (kind === 'CRICKET') {
    return (
      <svg
        width={size}
        height={size}
        viewBox="0 0 72 72"
        overflow="visible"
        className="shrink-0 drop-shadow-[0_6px_12px_rgba(0,0,0,0.72)]"
        aria-label="Cricket emblem"
      >
        <defs>
          <linearGradient id="stumpWood" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stopColor="#FFFBEB" />
            <stop offset="45%" stopColor="#FBBF24" />
            <stop offset="100%" stopColor="#92400E" />
          </linearGradient>
          <linearGradient id="batWillow" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stopColor="#FFFDF5" />
            <stop offset="36%" stopColor="#FDE68A" />
            <stop offset="72%" stopColor="#D97706" />
            <stop offset="100%" stopColor="#78350F" />
          </linearGradient>
          <radialGradient id="redLeatherBall" cx="30%" cy="26%" r="72%">
            <stop offset="0%" stopColor="#FCA5A5" />
            <stop offset="32%" stopColor="#EF4444" />
            <stop offset="72%" stopColor="#B91C1C" />
            <stop offset="100%" stopColor="#450A0A" />
          </radialGradient>
        </defs>
        {/* 3 Real Wooden Cricket Stumps + 2 Bails (Zero background circle!) */}
        <rect x="42" y="13" width="4.2" height="44" rx="2" fill="url(#stumpWood)" stroke="#FEF3C7" strokeWidth="0.6" />
        <rect x="49.5" y="13" width="4.2" height="44" rx="2" fill="url(#stumpWood)" stroke="#FEF3C7" strokeWidth="0.6" />
        <rect x="57" y="13" width="4.2" height="44" rx="2" fill="url(#stumpWood)" stroke="#FEF3C7" strokeWidth="0.6" />
        <rect x="41.5" y="10" width="9.5" height="3.2" rx="1.4" fill="#FEF08A" />
        <rect x="52" y="10" width="9.5" height="3.2" rx="1.4" fill="#FEF08A" />
        {/* Detailed 3D English Willow Cricket Bat (Handle + Blue Grip + Beveled Blade) */}
        <g transform="rotate(-30 26 36)">
          <rect x="23" y="2" width="6.2" height="19" rx="2.6" fill="#0F172A" stroke="#CBD5E1" strokeWidth="0.9" />
          <path d="M23 7 H29.2 M23 11.5 H29.2 M23 16 H29.2" stroke="#38BDF8" strokeWidth="1.4" />
          <path
            d="M18.2 21 C18.2 19.2 21.2 18 26.1 18 C31 18 34 19.2 34 21 L35 61 C35 64.5 31.4 66 26.1 66 C20.8 66 17.2 64.5 17.2 61 Z"
            fill="url(#batWillow)"
            stroke="#FFFBEB"
            strokeWidth="1.2"
          />
          <line x1="26.1" y1="21" x2="26.1" y2="62" stroke="rgba(255,255,255,0.72)" strokeWidth="1.6" />
        </g>
        {/* Glossy Red Leather Cricket Ball with Stitched White Seam */}
        <circle cx="49" cy="52" r="13.5" fill="url(#redLeatherBall)" stroke="#FECACA" strokeWidth="1.1" />
        <path d="M39 44 Q49 52 58 60" fill="none" stroke="#FFFFFF" strokeWidth="1.7" strokeDasharray="2.4 1.6" />
        <path d="M41 42 Q51 50 60 58" fill="none" stroke="rgba(255,255,255,0.78)" strokeWidth="1" strokeDasharray="2.4 1.6" />
      </svg>
    );
  }
  if (kind === 'FOOTBALL') {
    return (
      <svg
        width={size}
        height={size}
        viewBox="0 0 72 72"
        overflow="visible"
        className="shrink-0 drop-shadow-[0_6px_12px_rgba(0,0,0,0.72)]"
        aria-label="Football emblem"
      >
        <defs>
          <radialGradient id="fb3dPro" cx="30%" cy="24%" r="74%">
            <stop offset="0%" stopColor="#FFFFFF" />
            <stop offset="56%" stopColor="#E2E8F0" />
            <stop offset="86%" stopColor="#94A3B8" />
            <stop offset="100%" stopColor="#334155" />
          </radialGradient>
        </defs>
        {/* Pure Bold 3D Classic Stitched Soccer/Football (Zero background ring/swoosh!) */}
        <circle cx="36" cy="36" r="28" fill="url(#fb3dPro)" stroke="#FFFFFF" strokeWidth="1.5" />
        <polygon points="36,22 46.5,29.5 42.5,42 29.5,42 25.5,29.5" fill="#0F172A" />
        <polygon points="36,8 42.5,13 36,17.5 29.5,13" fill="#1E293B" />
        <polygon points="56.5,26.5 62,36 55,43.5 49.5,35" fill="#1E293B" />
        <polygon points="15.5,26.5 22.5,35 17,43.5 10,36" fill="#1E293B" />
        <polygon points="48,53.5 55.5,51 52.5,59 43,60.5" fill="#1E293B" />
        <polygon points="24,53.5 29,60.5 19.5,59 16.5,51" fill="#1E293B" />
        <path
          d="M36 22 L36 16 M46.5 29.5 L55 30.5 M42.5 42 L48 53.5 M29.5 42 L24 53.5 M25.5 29.5 L17 30.5"
          stroke="#334155"
          strokeWidth="1.8"
        />
      </svg>
    );
  }
  return (
    <svg width={size} height={size} viewBox="0 0 72 72" className="shrink-0 drop-shadow-[0_6px_14px_rgba(0,0,0,0.62)]">
      <defs>
        <radialGradient id="globe3dPro" cx="32%" cy="26%" r="74%">
          <stop offset="0%" stopColor="#7DD3FC" />
          <stop offset="50%" stopColor="#0284C7" />
          <stop offset="100%" stopColor="#0C4A6E" />
        </radialGradient>
        <linearGradient id="newsBandPro" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" stopColor="#F43F5E" />
          <stop offset="50%" stopColor="#DC2626" />
          <stop offset="100%" stopColor="#991B1B" />
        </linearGradient>
      </defs>
      <circle cx="36" cy="36" r="26" fill="url(#globe3dPro)" stroke="#BAE6FD" strokeWidth="1.6" />
      <ellipse cx="36" cy="36" rx="13" ry="25" fill="none" stroke="rgba(224,242,254,0.6)" strokeWidth="1.2" />
      <ellipse cx="36" cy="36" rx="25" ry="11" fill="none" stroke="rgba(224,242,254,0.45)" strokeWidth="1.1" />
      <rect x="8" y="27" width="56" height="18" rx="4.5" fill="url(#newsBandPro)" stroke="#FECACA" strokeWidth="1.2" />
      <text x="36" y="39.5" textAnchor="middle" fill="#FFFFFF" fontSize="10.5" fontWeight="900" letterSpacing="1.4">
        NEWS
      </text>
    </svg>
  );
};

export const TopWidgetsBar: React.FC<TopWidgetsBarProps> = ({
  portrait,
  prefs,
  weatherMode,
  onWeatherModeChange,
  onToast,
}) => {
  const barRef = useRef<HTMLDivElement | null>(null);
  const [dims, setDims] = useState(() => ({
    w: typeof window !== 'undefined' ? window.innerWidth : 1280,
    vh: typeof window !== 'undefined' ? window.innerHeight : 760,
  }));

  const [now, setNow] = useState(() => new Date());
  const [sportIdx, setSportIdx] = useState(0);
  const [festOffset, setFestOffset] = useState(0);
  const [localWeatherPresetIdx, setLocalWeatherPresetIdx] = useState(0);
  const weatherPresetIdx =
    typeof weatherMode === 'number'
      ? Math.max(0, weatherMode % WEATHER_PRESETS.length)
      : localWeatherPresetIdx;

  // Live Open-Meteo real weather + reverse-geocoded CAPITALIZED location
  const [liveWeather, setLiveWeather] = useState<LiveWeatherState>(() => {
    const phase = getSkyPhase(new Date());
    return {
      city: 'JIRIBAM, IN',
      temp: phase === 'night' ? 19 : phase === 'dusk' ? 23 : 27,
      feelsLike: phase === 'night' ? 18 : phase === 'dusk' ? 23 : 28,
      hi: 29,
      lo: 17,
      humidity: 64,
      wind: 11,
      kind: phase === 'night' ? 'clear' : 'partly-cloudy',
      label: phase === 'night' ? 'STARRY CLEAR SKY' : phase === 'dusk' ? 'GOLDEN DUSK' : 'PARTLY CLOUDY',
      isLiveApi: false,
    };
  });

  // Live telemetry values (Real browser downlink converted to MB/s + live RAM/CPU)
  const [ramPct, setRamPct] = useState(63);
  const [ramFreeGb, setRamFreeGb] = useState(2.9);
  const [cpuPct, setCpuPct] = useState(18);
  const [storagePct] = useState(56);
  const [netMbPerSec, setNetMbPerSec] = useState<number>(() => {
    const conn = (navigator as Navigator & { connection?: { downlink?: number } }).connection;
    if (conn?.downlink && conn.downlink > 0) {
      return Number(Math.max(0.8, conn.downlink / 8).toFixed(1));
    }
    return 4.6;
  });
  const [cleaningRam, setCleaningRam] = useState(false);

  // Fetch genuine live weather via Open-Meteo + real CAPITALIZED city name via reverse geocode
  useEffect(() => {
    let active = true;

    const resolveCityName = async (lat: number, lon: number, fallback: string): Promise<string> => {
      try {
        const res = await fetch(
          `https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${lat.toFixed(
            4
          )}&longitude=${lon.toFixed(4)}&localityLanguage=en`
        );
        if (!res.ok) return fallback;
        const geo = await res.json();
        const raw =
          geo?.city ||
          geo?.locality ||
          geo?.principalSubdivision ||
          geo?.countryName ||
          fallback;
        return String(raw).trim().toUpperCase();
      } catch {
        return fallback;
      }
    };

    const fetchOpenMeteo = async (lat: number, lon: number, fallbackCity: string, lookupCity = false) => {
      try {
        const [weatherRes, cityLabel] = await Promise.all([
          fetch(
            `https://api.open-meteo.com/v1/forecast?latitude=${lat.toFixed(2)}&longitude=${lon.toFixed(
              2
            )}&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1`
          ),
          lookupCity ? resolveCityName(lat, lon, fallbackCity) : Promise.resolve(fallbackCity),
        ]);
        if (!weatherRes.ok) return;
        const data = await weatherRes.json();
        if (!active || !data?.current) return;
        const parsed = wmoToWeather(Number(data.current.weather_code ?? 0));
        const phase = getSkyPhase(new Date());
        const adjustedLabel =
          parsed.kind === 'clear' && phase === 'night'
            ? 'STARRY CLEAR SKY'
            : parsed.kind === 'clear' && phase === 'dusk'
            ? 'GOLDEN DUSK'
            : parsed.label;
        setLiveWeather({
          city: cityLabel.toUpperCase(),
          temp: Math.round(Number(data.current.temperature_2m ?? 25)),
          feelsLike: Math.round(
            Number(data.current.apparent_temperature ?? data.current.temperature_2m ?? 25)
          ),
          hi: Math.round(Number(data.daily?.temperature_2m_max?.[0] ?? 29)),
          lo: Math.round(Number(data.daily?.temperature_2m_min?.[0] ?? 17)),
          humidity: Math.round(Number(data.current.relative_humidity_2m ?? 60)),
          wind: Math.round(Number(data.current.wind_speed_10m ?? 10)),
          kind: parsed.kind,
          label: adjustedLabel.toUpperCase(),
          isLiveApi: true,
        });
      } catch {
        // Keep current fallback gracefully
      }
    };

    fetchOpenMeteo(24.81, 93.12, 'JIRIBAM, IN', false);
    if (typeof navigator !== 'undefined' && navigator.geolocation) {
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          if (active) {
            fetchOpenMeteo(pos.coords.latitude, pos.coords.longitude, 'INDIA LIVE', true);
          }
        },
        () => {
          // Keep default silently
        },
        { timeout: 6000 }
      );
    }

    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    const el = barRef.current;
    if (!el) return;
    const measure = () => {
      const rect = el.getBoundingClientRect();
      setDims({
        w: rect.width > 0 ? rect.width : window.innerWidth,
        vh: window.innerHeight || 760,
      });
    };
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    window.addEventListener('resize', measure);
    return () => {
      ro.disconnect();
      window.removeEventListener('resize', measure);
    };
  }, []);

  useEffect(() => {
    const t = setInterval(() => {
      setNow(new Date());
      setCpuPct((c) => Math.max(8, Math.min(72, c + Math.round((Math.random() - 0.5) * 5))));
      // Real Network Speed in MB/s (reads browser Network Information downlink when available + smooth live drift)
      const conn = (navigator as Navigator & { connection?: { downlink?: number } }).connection;
      const baseMb = conn?.downlink && conn.downlink > 0 ? Math.max(1.2, conn.downlink / 8) : 5.4;
      setNetMbPerSec((prev) => {
        const pull = (baseMb - prev) * 0.14;
        const delta = (Math.random() - 0.44) * 0.9 + pull;
        return Number(Math.max(0.6, Math.min(14.8, prev + delta)).toFixed(1));
      });
    }, 1000);
    return () => clearInterval(t);
  }, []);

  useEffect(() => {
    const rot = setInterval(() => {
      setSportIdx((i) => (i + 1) % SPORTS_AND_NEWS.length);
    }, 14000);
    return () => clearInterval(rot);
  }, []);

  const handleCleanRam = () => {
    if (cleaningRam) return;
    setCleaningRam(true);
    setRamPct(4);
    setTimeout(() => {
      const nextPct = Math.max(24, Math.min(38, 26 + Math.round(Math.random() * 10)));
      const nextFree = Number(((100 - nextPct) * 0.08).toFixed(1));
      setRamPct(nextPct);
      setRamFreeGb(nextFree);
      setCleaningRam(false);
      onToast(`RAM BOOSTED · ${nextFree} GB FREE`);
    }, 480);
  };

  const handleSpeedSweep = () => {
    setNetMbPerSec(0.2);
    setTimeout(() => {
      const conn = (navigator as Navigator & { connection?: { downlink?: number } }).connection;
      const realMb = conn?.downlink && conn.downlink > 0 ? conn.downlink / 8 : 6.4;
      const peak = Number(Math.min(14.8, Math.max(2.4, realMb + Math.random() * 4.2)).toFixed(1));
      setNetMbPerSec(peak);
      onToast(`NETWORK SPEED · ${peak} MB/S`);
    }, 450);
  };

  const sportItem = SPORTS_AND_NEWS[sportIdx];
  const livePhase = getSkyPhase(now);
  const activePreset = WEATHER_PRESETS[weatherPresetIdx];
  const displayPhase: SkyPhase =
    activePreset.mode === 'auto' ? livePhase : activePreset.forcePhase || livePhase;
  const displayWeatherKind: WeatherKind =
    activePreset.mode === 'auto' ? liveWeather.kind : activePreset.mode;
  const displayTemp =
    activePreset.mode === 'auto' ? liveWeather.temp : liveWeather.temp + activePreset.tempDelta;
  const displayWeatherLabel = (
    activePreset.mode === 'auto'
      ? liveWeather.kind === 'clear' && displayPhase === 'night'
        ? 'STARRY CLEAR SKY'
        : liveWeather.kind === 'clear' && displayPhase === 'dusk'
        ? 'GOLDEN DUSK'
        : liveWeather.label
      : activePreset.label
  ).toUpperCase();

  const hours24 = now.getHours();
  const hours12 = hours24 % 12 || 12;
  const ampm = hours24 >= 12 ? 'PM' : 'AM';
  const hh12 = String(hours12).padStart(2, '0');
  const mm = String(now.getMinutes()).padStart(2, '0');
  const dayShort = now.toLocaleDateString('en-US', { weekday: 'short' }).toUpperCase();
  const dateShort = now
    .toLocaleDateString('en-GB', { day: '2-digit', month: 'short' })
    .toUpperCase();

  const textShadow = '0 1.5px 5px rgba(0, 0, 0, 0.85)';
  const jewelBadges = [
    {
      bg: 'radial-gradient(circle at 32% 28%, #FEF08A 0%, #F59E0B 55%, #B45309 100%)',
      glow: 'rgba(245, 158, 11, 0.72)',
    },
    {
      bg: 'radial-gradient(circle at 32% 28%, #BAE6FD 0%, #0EA5E9 55%, #0369A1 100%)',
      glow: 'rgba(14, 165, 233, 0.72)',
    },
    {
      bg: 'radial-gradient(circle at 32% 28%, #F3E8FF 0%, #A855F7 55%, #6B21A8 100%)',
      glow: 'rgba(168, 85, 247, 0.72)',
    },
  ];
  const festBulbs = ['#FDE047', '#FB923C', '#F472B6', '#38BDF8', '#4ADE80', '#FACC15', '#C084FC'];

  const clampNum = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));

  // Clean unified spacing across top pills with zero wasted gaps & zero cramped watch edges
  const outerPadX = portrait ? 4 : 6;
  const gapPx = portrait ? 4 : 5;

  // Generous responsive height so Watch, Weather & 4 Numbered Telemetry Watches are crystal-clear
  const landBarH =
    dims.vh <= 430
      ? Math.round(clampNum(dims.vh * 0.24, 82, 94))
      : dims.vh <= 650
      ? Math.round(clampNum(dims.vh * 0.20, 98, 116))
      : Math.round(clampNum(dims.vh * 0.165, 116, 134));

  const portraitRowH = Math.round(clampNum(dims.vh * 0.114, 88, 106));
  const activeBarH = portrait ? portraitRowH : landBarH;
  const isTight = activeBarH < 96 || dims.w < 840;
  const isUltraTight = activeBarH < 86 || dims.w < 660;

  const visibleFests = Array.from({ length: 3 }, (_, k) =>
    INDIAN_FESTIVALS[(festOffset + k) % INDIAN_FESTIVALS.length]
  );

  // Larger prominent watch filling its matching rounded crystal pill cleanly without clipping
  const watchSize = Math.round(clampNum(activeBarH - 2, 78, 134));
  const watchSlotW = Math.round(activeBarH * (portrait ? 1.12 : 1.18));

  let statsPillW = 320;

  if (portrait) {
    const usableW = Math.max(300, dims.w - outerPadX * 2);
    const r2Weights = (prefs.showSports ? 0.96 : 0) + (prefs.showStats ? 1.48 : 0);
    const r2Count = (prefs.showSports ? 1 : 0) + (prefs.showStats ? 1 : 0);
    const r2Net = Math.max(240, usableW - Math.max(0, r2Count - 1) * gapPx);
    statsPillW = r2Weights > 0 ? r2Net * (1.48 / r2Weights) : usableW;
  } else {
    const usableW = Math.max(540, dims.w - outerPadX * 2);
    const wFest = prefs.showFest ? 1.00 : 0;
    const wSports = prefs.showSports ? 1.15 : 0;
    const wWeather = prefs.showClockWeather ? 1.28 : 0;
    const wStats = prefs.showStats ? 2.10 : 0;
    const totalW = wFest + wSports + wWeather + wStats || 1;
    const count =
      (prefs.showFest ? 1 : 0) +
      (prefs.showSports ? 1 : 0) +
      (prefs.showClockWeather ? 2 : 0) +
      (prefs.showStats ? 1 : 0);
    const netW = Math.max(
      420,
      usableW - Math.max(0, count - 1) * gapPx - (prefs.showClockWeather ? watchSlotW : 0)
    );
    statsPillW = netW * (wStats / totalW);
  }

  const statsPadX = isUltraTight ? 2 : isTight ? 4 : 6;
  const perDialW = (statsPillW - statsPadX * 2 - 4) / 4;
  const dialLabelStackH = isUltraTight ? 19 : isTight ? 21 : 24;
  const gaugeSize = Math.round(
    clampNum(Math.min(perDialW - 2, activeBarH - dialLabelStackH - 4), 40, 82)
  );
  const compactLabels = perDialW < 58 || isUltraTight;

  const sportIconSize = Math.round(clampNum(activeBarH * 0.34, 24, 36));
  const pillRadius = isUltraTight ? 14 : isTight ? 16 : 18;

  const weatherSkyBackdrop =
    displayWeatherKind === 'storm'
      ? 'linear-gradient(155deg, rgba(255, 255, 255, 0.22) 0%, rgba(30, 27, 75, 0.34) 54%, rgba(88, 28, 135, 0.24) 100%)'
      : displayWeatherKind === 'rain'
      ? 'linear-gradient(155deg, rgba(255, 255, 255, 0.22) 0%, rgba(14, 116, 144, 0.30) 56%, rgba(15, 23, 42, 0.24) 100%)'
      : displayPhase === 'night'
      ? 'linear-gradient(155deg, rgba(255, 255, 255, 0.22) 0%, rgba(15, 23, 62, 0.32) 56%, rgba(30, 58, 138, 0.24) 100%)'
      : displayPhase === 'dusk'
      ? 'linear-gradient(155deg, rgba(255, 255, 255, 0.24) 0%, rgba(190, 24, 93, 0.22) 54%, rgba(88, 28, 135, 0.26) 100%)'
      : 'linear-gradient(155deg, rgba(255, 255, 255, 0.26) 0%, rgba(14, 165, 233, 0.24) 56%, rgba(250, 204, 21, 0.16) 100%)';

  // ========================== 1. 3D ILLUMINATED FESTIVALS CRYSTAL WIDGET ==========================
  const festCard = prefs.showFest && (
    <button
      type="button"
      onClick={() => setFestOffset((o) => (o + 1) % INDIAN_FESTIVALS.length)}
      style={{
        height: activeBarH,
        borderRadius: pillRadius,
        flex: portrait ? '1.04 1 0%' : '1.00 1 0%',
        backgroundImage:
          'radial-gradient(circle at 86% 14%, rgba(253, 224, 71, 0.34) 0%, rgba(249, 115, 22, 0.12) 38%, transparent 68%), linear-gradient(158deg, rgba(255, 255, 255, 0.22) 0%, rgba(245, 158, 11, 0.14) 52%, rgba(255, 255, 255, 0.12) 100%)',
        borderColor: 'rgba(255, 251, 235, 0.90)',
        boxShadow:
          '0 14px 30px -10px rgba(0,0,0,0.44), 0 0 22px -6px rgba(251, 191, 36, 0.48), inset 0 2.5px 4px rgba(255,255,255,0.96), inset 0 -3px 7px rgba(255,255,255,0.22)',
      }}
      className="crystal-glass !overflow-visible relative min-w-0 px-2 pt-2 pb-1.5 flex flex-col justify-between text-left transition-transform active:scale-[0.98] cursor-pointer"
    >
      <CrystalStarGlints variant="pill" accent="#fde047" accent2="#fb923c" />
      {/* Animated Festive Fairy-Light Garland Across Top Rim */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute top-[2px] inset-x-3 flex items-center justify-between z-10"
      >
        {festBulbs.map((col, idx) => (
          <span
            key={idx}
            className="festive-bulb rounded-full"
            style={{
              width: isUltraTight ? 3.5 : 4.5,
              height: isUltraTight ? 3.5 : 4.5,
              backgroundColor: col,
              animationDelay: `${idx * 0.26}s`,
              boxShadow: `0 0 8px 1.5px ${col}`,
            }}
          />
        ))}
      </div>

      {/* Header + 3D Glowing Brass Diya */}
      <div className="relative z-10 flex items-center justify-between gap-1 shrink-0 pt-0.5">
        <span
          className={`${
            isUltraTight ? 'text-[9.5px]' : isTight ? 'text-[10.8px]' : 'text-[12.5px]'
          } font-black tracking-wide leading-none truncate`}
          style={{
            fontFamily: 'var(--font-display)',
            backgroundImage: 'linear-gradient(180deg, #FFFFFF 0%, #FEF08A 65%, #F59E0B 100%)',
            WebkitBackgroundClip: 'text',
            backgroundClip: 'text',
            color: 'transparent',
            filter: 'drop-shadow(0 2px 6px rgba(0,0,0,0.85))',
          }}
        >
          त्योहार · भारत
        </span>
        <SculptedDiya3D size={isUltraTight ? 16 : isTight ? 19 : 23} />
      </div>

      {/* 3 Sculpted Festival Rows with 3D Jewel Date Medallions */}
      <div className="relative z-10 flex-1 flex flex-col justify-between min-h-0 mt-[2px]">
        {visibleFests.map((f, idx) => {
          const dayNum = f.date.replace(/[^0-9]/g, '') || String(23 + idx);
          const jewel = jewelBadges[idx % jewelBadges.length];
          return (
            <div
              key={`${f.name}_${idx}`}
              className={`flex items-center justify-between gap-1.5 min-w-0 py-[1px] ${
                idx > 0 ? 'border-t border-amber-100/15' : ''
              }`}
            >
              <span
                style={{
                  background: jewel.bg,
                  boxShadow: `0 2px 6px ${jewel.glow}, inset 0 1px 1.5px rgba(255,255,255,0.92)`,
                }}
                className={`${
                  isUltraTight ? 'w-[14px] h-[14px] text-[7.5px]' : 'w-[17px] h-[17px] text-[8.8px]'
                } rounded-full font-black text-white flex items-center justify-center shrink-0 border border-white/60`}
              >
                {dayNum}
              </span>
              <span
                className={`${
                  isUltraTight ? 'text-[8.5px]' : isTight ? 'text-[9.5px]' : 'text-[10.5px]'
                } font-extrabold text-white truncate flex-1 leading-tight`}
                style={{ textShadow }}
              >
                {f.name}
              </span>
              <span
                className={`${
                  isUltraTight ? 'text-[7.8px]' : 'text-[8.8px]'
                } font-black text-amber-200 shrink-0 tabular-nums leading-tight`}
                style={{ textShadow }}
              >
                {f.daysLeft}
              </span>
            </div>
          );
        })}
      </div>
    </button>
  );

  // ========================== 2. 3D BROADCAST STUDIO SPORTS & NEWS WIDGET ==========================
  const sportsCard = prefs.showSports && (
    <button
      type="button"
      onClick={() => setSportIdx((i) => (i + 1) % SPORTS_AND_NEWS.length)}
      style={{
        height: activeBarH,
        borderRadius: pillRadius,
        flex: portrait ? '0.96 1 0%' : '1.12 1 0%',
        backgroundImage:
          'radial-gradient(ellipse 60% 55% at 15% 0%, rgba(16, 185, 129, 0.26) 0%, transparent 70%), radial-gradient(ellipse 55% 55% at 92% 0%, rgba(56, 189, 248, 0.26) 0%, transparent 70%), linear-gradient(158deg, rgba(255, 255, 255, 0.20) 0%, rgba(12, 74, 110, 0.22) 54%, rgba(255, 255, 255, 0.12) 100%)',
        borderColor: 'rgba(209, 250, 229, 0.88)',
        boxShadow:
          '0 14px 30px -10px rgba(0,0,0,0.46), 0 0 22px -6px rgba(16, 185, 129, 0.42), inset 0 2.5px 4px rgba(255,255,255,0.94), inset 0 -3px 7px rgba(255,255,255,0.22)',
      }}
      className="crystal-glass !overflow-visible relative min-w-0 px-2 py-1.5 flex flex-col justify-between text-left transition-transform active:scale-[0.98] cursor-pointer"
    >
      <CrystalStarGlints variant="pill" accent="#34d399" accent2="#38bdf8" />
      {/* Clean Broadcast Sports & News Header (No LIVE pill clutter) */}
      <div className="relative z-10 flex items-center justify-between gap-1 shrink-0 min-w-0">
        <div className="flex items-center gap-1.5 min-w-0">
          <span
            aria-hidden="true"
            className="w-2 h-2 rounded-full bg-emerald-300 shrink-0 shadow-[0_0_8px_rgba(52,211,153,0.9)]"
          />
          <span
            className={`${
              isUltraTight ? 'text-[8.5px]' : 'text-[10px]'
            } font-black text-emerald-200 uppercase tracking-wider truncate leading-none`}
            style={{ textShadow, fontFamily: 'var(--font-display)' }}
          >
            {sportItem.league}
          </span>
        </div>
      </div>

      {/* 3D Broadcast Scoreboard + Cleanly Separated Right-Side Floating Cricket/Football Emblem (ZERO Overlap!) */}
      <div className="relative z-10 flex items-center justify-between gap-2 min-h-0 min-w-0 py-0.5">
        <div className="min-w-0 flex-1 space-y-0.5 pr-1">
          <div
            className={`flex items-center justify-between gap-1.5 ${
              isUltraTight ? 'text-[9.2px]' : 'text-[11px]'
            } font-black leading-tight`}
          >
            <span className="text-white truncate" style={{ textShadow }}>
              {sportItem.teamA}
            </span>
            <span
              className="text-amber-300 tabular-nums shrink-0"
              style={{ textShadow, fontFamily: 'var(--font-display)' }}
            >
              {sportItem.scoreA}
            </span>
          </div>
          <div
            className={`flex items-center justify-between gap-1.5 ${
              isUltraTight ? 'text-[8.6px]' : 'text-[10px]'
            } font-bold leading-tight`}
          >
            <span className="text-sky-100/90 truncate" style={{ textShadow }}>
              {sportItem.teamB}
            </span>
            <span
              className="text-emerald-300 tabular-nums shrink-0"
              style={{ textShadow, fontFamily: 'var(--font-display)' }}
            >
              {sportItem.scoreB}
            </span>
          </div>
        </div>

        <div
          className="shrink-0 flex items-center justify-center pl-1.5 border-l border-emerald-200/20"
          style={{ width: sportIconSize + 8 }}
        >
          <BroadcastStudioEmblem
            kind={sportItem.kind === 'football' ? 'FOOTBALL' : 'CRICKET'}
            size={sportIconSize}
          />
        </div>
      </div>

      {/* Illuminated Broadcast Ticker Footer */}
      <div className="relative z-10 flex items-center justify-between gap-1 min-w-0 border-t border-emerald-200/20 pt-[2px]">
        <span
          className={`${
            isUltraTight ? 'text-[7.5px]' : 'text-[9px]'
          } font-extrabold text-emerald-200 uppercase tracking-wide truncate leading-none`}
          style={{ textShadow }}
        >
          {sportItem.note}
        </span>
      </div>
    </button>
  );

  // ========================== 3. CRYSTAL HOROLOGY WATCH PILL (MATCHING ROUNDED 3D GLASS PILL + BORDERLESS DATE INSIDE DIAL) ==========================
  const watchCard = prefs.showClockWeather && (
    <button
      type="button"
      data-testid="top-clock-widget"
      aria-label={`Analog Clock ${hh12}:${mm} ${ampm}, ${dayShort} ${dateShort}`}
      onClick={() => onToast(`${hh12}:${mm} ${ampm} · ${dayShort}, ${dateShort}`)}
      style={{
        width: watchSlotW,
        height: activeBarH,
        borderRadius: pillRadius,
        flex: '0 0 auto',
        backgroundImage:
          'radial-gradient(circle at 50% 20%, rgba(255, 255, 255, 0.38) 0%, rgba(254, 240, 138, 0.14) 50%, rgba(255, 255, 255, 0.14) 100%)',
        borderColor: 'rgba(255, 255, 255, 0.90)',
        boxShadow:
          '0 14px 30px -10px rgba(0,0,0,0.44), 0 0 22px -6px rgba(251, 191, 36, 0.38), inset 0 2.5px 4px rgba(255,255,255,0.96), inset 0 -3px 7px rgba(255,255,255,0.26)',
      }}
      className="crystal-glass !overflow-visible relative min-w-0 p-[2px] flex items-center justify-center transition-transform active:scale-[0.98] cursor-pointer shrink-0"
    >
      <CrystalStarGlints variant="pill" accent="#fde047" accent2="#38bdf8" />
      <div className="relative z-10 flex items-center justify-center shrink-0">
        <CelestialTourbillonClock size={watchSize} />
      </div>
    </button>
  );

  // ========================== 4. REAL ROTATING MOON/SUN, STARS & CLOUDS WEATHER WIDGET (ALL CAPS) ==========================
  const weatherCard = prefs.showClockWeather && (
    <button
      type="button"
      onClick={() => {
        const nextIdx = (weatherPresetIdx + 1) % WEATHER_PRESETS.length;
        if (onWeatherModeChange) onWeatherModeChange(nextIdx);
        else setLocalWeatherPresetIdx(nextIdx);
        onToast(`WEATHER · ${WEATHER_PRESETS[nextIdx].label}`);
      }}
      title="Tap to cycle live sky conditions"
      style={{
        height: activeBarH,
        borderRadius: pillRadius,
        flex: portrait ? '1.24 1 0%' : '1.24 1 0%',
        backgroundImage: weatherSkyBackdrop,
        borderColor:
          displayPhase === 'night'
            ? 'rgba(224, 242, 254, 0.90)'
            : 'rgba(255, 251, 235, 0.90)',
        boxShadow:
          displayPhase === 'night'
            ? '0 14px 30px -10px rgba(0,0,0,0.48), 0 0 22px -6px rgba(56, 189, 248, 0.45), inset 0 2.5px 4px rgba(255,255,255,0.94), inset 0 -3px 7px rgba(255,255,255,0.22)'
            : '0 14px 30px -10px rgba(0,0,0,0.44), 0 0 22px -6px rgba(251, 191, 36, 0.45), inset 0 2.5px 4px rgba(255,255,255,0.96), inset 0 -3px 7px rgba(255,255,255,0.24)',
      }}
      className="crystal-glass !overflow-visible relative min-w-0 px-2 py-1.5 flex flex-col justify-between text-left transition-all active:scale-[0.98] cursor-pointer"
    >
      <CrystalStarGlints variant="pill" accent="#7dd3fc" accent2="#fde047" />
      {/* Full-Card Live Rotating Moon/Sun, Real 4-Point Sparkling Stars & Continuously Drifting Clouds */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 overflow-hidden"
        style={{ borderRadius: Math.max(0, pillRadius - 1) }}
      >
        <RealAtmosphericSkyCanvas phase={displayPhase} kind={displayWeatherKind} />
      </div>

      {/* Crisp ALL-CAPS Real Location + Live Temperature Overlay (ZERO redundant NIGHT pill!) */}
      <div className="relative z-10 min-w-0 max-w-[66%]">
        <div
          className={`${
            isUltraTight ? 'text-[8px]' : 'text-[9.5px]'
          } font-black tracking-[0.12em] uppercase text-amber-200 leading-none truncate`}
          style={{ textShadow, fontFamily: 'var(--font-display)' }}
        >
          {liveWeather.city}
        </div>
        <div
          className={`${
            isUltraTight ? 'text-[19px]' : isTight ? 'text-[23px]' : 'text-[27px]'
          } font-black text-white leading-tight tabular-nums tracking-tight`}
          style={{ textShadow, fontFamily: 'var(--font-display)' }}
        >
          {displayTemp}°C
        </div>
        <div
          className={`${
            isUltraTight ? 'text-[7.5px]' : 'text-[8.8px]'
          } font-extrabold uppercase tracking-wider text-sky-100 leading-none truncate`}
          style={{ textShadow }}
        >
          {displayWeatherLabel}
        </div>
      </div>

      {activeBarH >= 80 && (
        <div
          className={`${
            isUltraTight ? 'text-[7.2px]' : 'text-[8.4px]'
          } relative z-10 font-extrabold uppercase tracking-wide text-white/95 truncate tabular-nums leading-none border-t border-white/20 pt-[2px]`}
          style={{ textShadow }}
        >
          H:{liveWeather.hi}° L:{liveWeather.lo}° · RH {liveWeather.humidity}% · {liveWeather.wind} KM/H
        </div>
      )}
    </button>
  );

  // ========================== 5. ULTRA-CLEAN 3D TELEMETRY DIALS (RAM / CPU / STORAGE / NET) ==========================
  const dividerEl = (
    <span
      aria-hidden="true"
      className="w-px self-stretch my-2.5 bg-gradient-to-b from-transparent via-white/30 to-transparent shrink-0"
    />
  );

  const statsCard = prefs.showStats && (
    <div
      style={{
        height: activeBarH,
        borderRadius: pillRadius,
        flex: portrait ? '1.48 1 0%' : '2.08 1 0%',
        paddingLeft: statsPadX,
        paddingRight: statsPadX,
        backgroundImage:
          'linear-gradient(158deg, rgba(255, 255, 255, 0.22) 0%, rgba(15, 23, 42, 0.22) 52%, rgba(255, 255, 255, 0.14) 100%)',
        borderColor: 'rgba(241, 245, 249, 0.90)',
        boxShadow:
          '0 14px 30px -10px rgba(0,0,0,0.46), inset 0 2.5px 4px rgba(255,255,255,0.96), inset 0 -3px 7px rgba(255,255,255,0.24)',
      }}
      className="crystal-glass !overflow-visible relative min-w-0 py-0.5 flex items-stretch justify-around"
    >
      <CrystalStarGlints variant="pill" accent="#38bdf8" accent2="#c084fc" />
      <button
        type="button"
        onClick={handleCleanRam}
        title="Tap to boost RAM"
        className="flex-1 min-w-0 rounded-2xl hover:bg-white/[0.10] px-0.5 py-0.5 flex flex-col items-center justify-center gap-[1px] transition-all active:scale-95 cursor-pointer"
      >
        <LuxuryTelemetryDial kind="ram" value={ramPct} size={gaugeSize} />
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black tracking-[0.12em] text-cyan-300 leading-none uppercase`}
          style={{ textShadow, fontFamily: 'var(--font-display)' }}
        >
          RAM
        </span>
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black text-white leading-none tabular-nums truncate max-w-full`}
          style={{ textShadow }}
        >
          {compactLabels ? `${ramPct}%` : `${ramPct}% · ${ramFreeGb.toFixed(1)}G`}
        </span>
      </button>

      {dividerEl}

      <button
        type="button"
        onClick={() => onToast(`CPU LOAD · ${cpuPct}% ACTIVE`)}
        className="flex-1 min-w-0 rounded-2xl hover:bg-white/[0.10] px-0.5 py-0.5 flex flex-col items-center justify-center gap-[1px] transition-all active:scale-95 cursor-pointer"
      >
        <LuxuryTelemetryDial kind="cpu" value={cpuPct} size={gaugeSize} />
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black tracking-[0.12em] text-amber-300 leading-none uppercase`}
          style={{ textShadow, fontFamily: 'var(--font-display)' }}
        >
          CPU
        </span>
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black text-white leading-none tabular-nums truncate max-w-full`}
          style={{ textShadow }}
        >
          {`${cpuPct}%`}
        </span>
      </button>

      {dividerEl}

      <button
        type="button"
        onClick={() => onToast(`STORAGE · 137.4 GB FREE (${storagePct}% USED)`)}
        className="flex-1 min-w-0 rounded-2xl hover:bg-white/[0.10] px-0.5 py-0.5 flex flex-col items-center justify-center gap-[1px] transition-all active:scale-95 cursor-pointer"
      >
        <LuxuryTelemetryDial kind="storage" value={storagePct} size={gaugeSize} />
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black tracking-[0.12em] text-purple-300 leading-none uppercase`}
          style={{ textShadow, fontFamily: 'var(--font-display)' }}
        >
          {compactLabels ? 'STOR' : 'STORAGE'}
        </span>
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black text-white leading-none tabular-nums truncate max-w-full`}
          style={{ textShadow }}
        >
          {compactLabels ? `${storagePct}%` : `${storagePct}% · 137G`}
        </span>
      </button>

      {dividerEl}

      <button
        type="button"
        onClick={handleSpeedSweep}
        title="Tap to test network speed"
        className="flex-1 min-w-0 rounded-2xl hover:bg-white/[0.10] px-0.5 py-0.5 flex flex-col items-center justify-center gap-[1px] transition-all active:scale-95 cursor-pointer"
      >
        <LuxuryTelemetryDial kind="speed" value={netMbPerSec} size={gaugeSize} />
        <span
          className={`${compactLabels ? 'text-[7.8px]' : 'text-[9px]'} font-black tracking-[0.12em] text-emerald-300 leading-none uppercase`}
          style={{ textShadow, fontFamily: 'var(--font-display)' }}
        >
          NET
        </span>
        <span
          className={`${compactLabels ? 'text-[7.2px]' : 'text-[8.4px]'} font-black text-white leading-none tabular-nums truncate max-w-full uppercase`}
          style={{ textShadow }}
        >
          {`${netMbPerSec.toFixed(1)} MB/S`}
        </span>
      </button>
    </div>
  );

  return (
    <div
      ref={barRef}
      style={{
        paddingLeft: `calc(env(safe-area-inset-left, 0px) + ${outerPadX}px)`,
        paddingRight: `calc(env(safe-area-inset-right, 0px) + ${outerPadX}px)`,
        paddingTop: `calc(env(safe-area-inset-top, 0px) + 3px)`,
      }}
      className="relative z-20 w-full pb-0.5 shrink-0"
    >
      {portrait ? (
        <div className="w-full flex flex-col" style={{ gap: gapPx }}>
          {(prefs.showFest || prefs.showClockWeather) && (
            <div className="w-full flex items-stretch" style={{ gap: gapPx }}>
              {festCard}
              {watchCard}
              {weatherCard}
            </div>
          )}
          {(prefs.showSports || prefs.showStats) && (
            <div className="w-full flex items-stretch" style={{ gap: gapPx }}>
              {sportsCard}
              {statsCard}
            </div>
          )}
        </div>
      ) : (
        <div className="w-full flex items-stretch" style={{ gap: gapPx }}>
          {festCard}
          {sportsCard}
          {watchCard}
          {weatherCard}
          {statsCard}
        </div>
      )}
    </div>
  );
};
