/**
 * Faithful port of HandMotion AI's on-device gesture engine to JavaScript.
 *
 * Used by run-tests.mjs to verify, with real execution, that the algorithm in
 * app/src/main/java/com/handmotion/ai/gesture actually separates different
 * user-invented hand movements. It mirrors:
 *   - HandFeatureExtractor.buildSequence (22-float invariant features)
 *   - DtwClassifier (Sakoe-Chiba banded DTW + confidence transform)
 *   - Recognizer (multi-template best match + threshold acceptance)
 *
 * It does NOT claim anything about the Android build itself — that requires the
 * Android SDK, which is not available in this environment.
 */

const WRIST = 0;
const FINGER_TIP = [4, 8, 12, 16, 20];
const FINGER_MCP = [2, 5, 9, 13, 17];
const FINGER_PIP = [3, 6, 10, 14, 18];
const FINGER_DIP = [4, 7, 11, 15, 19];
export const FEATURE_SIZE = 22;

const hypot = Math.hypot;

export function refLength(lm) {
  const w = lm[WRIST], m = lm[9];
  return Math.max(1e-4, hypot(m.x - w.x, m.y - w.y));
}

function angleAt(a, b, c) {
  const v1 = [a[0] - b[0], a[1] - b[1]];
  const v2 = [c[0] - b[0], c[1] - b[1]];
  const d1 = hypot(v1[0], v1[1]), d2 = hypot(v2[0], v2[1]);
  if (d1 < 1e-6 || d2 < 1e-6) return 0;
  let cosA = (v1[0] * v2[0] + v1[1] * v2[1]) / (d1 * d2);
  cosA = Math.max(-1, Math.min(1, cosA));
  return Math.acos(cosA);
}

const SMOOTH_ALPHA = 0.55;

/** frames: [{t, hand, lm:[{x,y}*21]}] -> SequenceFeatures-like object */
export function buildSequence(frames) {
  if (!frames.length) throw new Error('0 frames');
  const hand = frames[0].hand;
  let smoothed = null;
  let prevWrist = null, prevT = frames[0].t;
  let cumPath = 0, speedSum = 0, speedCount = 0;
  const out = [];

  frames.forEach((f, i) => {
    const rawPts = f.lm.map(p => [p.x, p.y]);
    const pts = smoothed
      ? rawPts.map((p, k) => [
          SMOOTH_ALPHA * p[0] + (1 - SMOOTH_ALPHA) * smoothed[k][0],
          SMOOTH_ALPHA * p[1] + (1 - SMOOTH_ALPHA) * smoothed[k][1]
        ])
      : rawPts;
    smoothed = pts;

    const ref = Math.max(1e-4, hypot(pts[9][0] - pts[WRIST][0], pts[9][1] - pts[WRIST][1]));
    const wrist = [pts[WRIST][0], pts[WRIST][1]];
    const n = pts.map(p => [(p[0] - wrist[0]) / ref, (p[1] - wrist[1]) / ref]);

    const fingerExt = FINGER_TIP.map((tip, k) => {
      const t = n[tip], m = n[FINGER_MCP[k]];
      return hypot(t[0] - m[0], t[1] - m[1]);
    });
    const jointAngles = new Array(10);
    jointAngles[0] = angleAt(n[WRIST], n[2], n[3]);
    jointAngles[1] = angleAt(n[2], n[3], n[4]);
    for (let k = 0; k < 4; k++) jointAngles[2 + k] = angleAt(n[FINGER_MCP[k + 1]], n[FINGER_PIP[k + 1]], n[FINGER_DIP[k + 1]]);
    for (let k = 0; k < 4; k++) jointAngles[6 + k] = angleAt(n[WRIST], n[FINGER_MCP[k + 1]], n[FINGER_PIP[k + 1]]);

    const middleMcp = n[9];
    // Wrist is the local origin after normalization.
    const palmAngle = Math.atan2(middleMcp[1], middleMcp[0]);

    const pinch = hypot(n[4][0] - n[8][0], n[4][1] - n[8][1]);
    let spread = 0;
    for (let k = 0; k < 4; k++) {
      spread += hypot(n[FINGER_TIP[k]][0] - n[FINGER_TIP[k + 1]][0], n[FINGER_TIP[k]][1] - n[FINGER_TIP[k + 1]][1]);
    }
    spread /= 4;

    let velDir = 0, speed = 0;
    if (prevWrist && i > 0) {
      const dt = Math.max(1, f.t - prevT) / 1000;
      const dx = (wrist[0] - prevWrist[0]) / ref;
      const dy = (wrist[1] - prevWrist[1]) / ref;
      velDir = Math.atan2(dy, dx);
      const disp = hypot(dx, dy);
      speed = Math.min(3, disp / dt);
      cumPath += disp; speedSum += speed; speedCount++;
    }
    prevWrist = wrist; prevT = f.t;

    out.push({
      fingerExt,
      jointAngles,
      palmDirCos: Math.cos(palmAngle),
      palmDirSin: Math.sin(palmAngle),
      velDirCos: i === 0 ? 1 : Math.cos(velDir),
      velDirSin: i === 0 ? 0 : Math.sin(velDir),
      speed,
      pinch,
      spread
    });
  });

  return {
    frames: out,
    durationMs: frames[frames.length - 1].t - frames[0].t,
    meanSpeed: speedCount ? speedSum / speedCount : 0,
    pathLength: cumPath,
    refLength: refLength(frames[0].lm),
    hand
  };
}

// Per-dimension weights mirroring DtwClassifier.kt (angles are unstable near 0/π).
const DIM_WEIGHTS = [
  1, 1, 1, 1, 1,                     // finger extensions
  0.35, 0.35, 0.35, 0.35, 0.35, 0.35, 0.35, 0.35, 0.35, 0.35,
  1, 1,                              // palm direction (cos, sin)
  1.2, 1.2,                          // wrist velocity direction
  0.8,                               // speed
  1.2,                               // pinch
  1                                  // spread
];

const l2 = (a, b) => {
  let s = 0;
  for (let i = 0; i < a.length; i++) { const w = DIM_WEIGHTS[i] ?? 1; const d = (a[i] - b[i]) * w; s += d * d; }
  return Math.sqrt(s);
};

export function frameVector(f) {
  return [
    ...f.fingerExt,
    ...f.jointAngles,
    f.palmDirCos, f.palmDirSin,
    f.velDirCos, f.velDirSin,
    f.speed, f.pinch, f.spread
  ];
}

export function sequenceVectors(seq) {
  return seq.frames.map(frameVector);
}

/** Sakoe-Chiba banded DTW, normalised by path length. */
export function dtwDistance(a, b, bandRatio = 0.25) {
  const n = a.length, m = b.length;
  if (!n || !m) return NaN;
  const band = Math.max(0, Math.floor(bandRatio * Math.min(n, m)));
  const INF = Infinity;
  const dp = Array.from({ length: n + 1 }, () => new Array(m + 1).fill(INF));
  dp[0][0] = 0;
  for (let i = 1; i <= n; i++) {
    const jLow = Math.max(1, i - band), jHigh = Math.min(m, i + band);
    for (let j = jLow; j <= jHigh; j++) {
      const cost = l2(a[i - 1], b[j - 1]);
      dp[i][j] = cost + Math.min(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1]);
    }
  }
  return dp[n][m] / (n + m);
}

export function toConfidence(d, scale = 1.0) {
  if (Number.isNaN(d) || d < 0) return 0;
  return 1 / (1 + scale * d);
}

/** Multi-template recognizer mirroring Recognizer.kt */
export class Recognizer {
  constructor() { this.templates = new Map(); }

  addOrUpdate(gestureId, name, samples, config = {}) {
    this.templates.set(gestureId, {
      name,
      samples: samples.map(s => s.frames.map(frameVector)),
      config: { confidenceThreshold: 0.7, dtwBandRatio: 0.25, distanceScale: 1.0, requiredHand: null, ...config }
    });
  }

  recognize(seq) {
    const live = sequenceVectors(seq);
    const ranked = [];
    for (const [gestureId, t] of this.templates) {
      if (t.config.requiredHand && seq.hand !== t.config.requiredHand) {
        ranked.push({ gestureId, name: t.name, distance: Infinity, confidence: 0 });
        continue;
      }
      let best = Infinity;
      for (const sample of t.samples) best = Math.min(best, dtwDistance(live, sample, t.config.dtwBandRatio));
      ranked.push({ gestureId, name: t.name, distance: best, confidence: toConfidence(best, t.config.distanceScale) });
    }
    ranked.sort((a, b) => b.confidence - a.confidence);
    const best = ranked.find(r => {
      const t = this.templates.get(r.gestureId);
      return r.confidence >= t.config.confidenceThreshold;
    }) || null;
    return { best, ranked };
  }
}
