/**
 * Synthetic 21-landmark hand generator for the engine test suite.
 * Hand-made parametric model — not MediaPipe output, but structurally identical
 * (same landmark order, scale and chirality), which is all the feature
 * extractor and DTW classifier see.
 */

const OPEN_POSE = [
  /* 0 wrist      */ [0, 0],
  /* 1 thumb_cmc  */ [-0.42, -0.24],
  /* 2 thumb_mcp  */ [-0.60, -0.44],
  /* 3 thumb_ip   */ [-0.74, -0.60],
  /* 4 thumb_tip  */ [-0.84, -0.72],
  /* 5 index_mcp  */ [-0.30, -0.72],
  /* 6 index_pip  */ [-0.32, -0.98],
  /* 7 index_dip  */ [-0.33, -1.08],
  /* 8 index_tip  */ [-0.34, -1.16],
  /* 9 middle_mcp */ [0, -0.80],
  /* 10 middle_pip*/ [0, -1.14],
  /* 11 middle_dip*/ [0.01, -1.26],
  /* 12 middle_tip*/ [0.01, -1.36],
  /* 13 ring_mcp  */ [0.28, -0.73],
  /* 14 ring_pip  */ [0.30, -0.98],
  /* 15 ring_dip  */ [0.31, -1.06],
  /* 16 ring_tip  */ [0.32, -1.13],
  /* 17 pinky_mcp */ [0.50, -0.60],
  /* 18 pinky_pip */ [0.54, -0.79],
  /* 19 pinky_dip */ [0.56, -0.86],
  /* 20 pinky_tip */ [0.58, -0.93],
];

// Per-joint absolute curl rotation (radians, cumulative from straight) at c=1.
const FINGER_CURL = {
  thumb:  [0.7, 1.6, 2.1],
  index:  [1.0, 1.9, 2.4],
  middle: [1.1, 2.0, 2.5],
  ring:   [1.0, 1.9, 2.4],
  pinky:  [0.9, 1.7, 2.2],
};
const CHAINS = [
  [1, 2, 3, 4],   // thumb
  [5, 6, 7, 8],   // index
  [9, 10, 11, 12],
  [13, 14, 15, 16],
  [17, 18, 19, 20],
];
const CURL_KEYS = ['thumb', 'index', 'middle', 'ring', 'pinky'];

function rot([x, y], theta) {
  const c = Math.cos(theta), s = Math.sin(theta);
  return [x * c - y * s, x * s + y * c];
}

/**
 * Build one frame.
 * @param {object} opts
 *   wristOffset [x,y] — translation in arbitrary units (adds absolute position)
 *   curl        0..1 — finger flexion (0 open, 1 fist)
 *   palmAngle   radians — whole-hand rotation about the wrist
 *   noise       gaussian sigma per landmark (0 = deterministic)
 *   rng         function returning gaussian noise
 */
export function makeFrame({ wristOffset = [0, 0], curl = 0, palmAngle = 0, noiseSigma = 0, rng = () => 0 } = {}) {
  // 1) Start from open pose and bend fingers toward the palm by curl.
  const pose = OPEN_POSE.map(p => [p[0], p[1]]);
  CHAINS.forEach((chain, fi) => {
    const key = CURL_KEYS[fi];
    const [mcpIdx, pipIdx, dipIdx] = chain;
    const mcp = pose[mcpIdx];
    // Segment vectors from open pose.
    const s1 = [OPEN_POSE[pipIdx][0] - OPEN_POSE[mcpIdx][0], OPEN_POSE[pipIdx][1] - OPEN_POSE[mcpIdx][1]];
    const s2 = [OPEN_POSE[dipIdx][0] - OPEN_POSE[pipIdx][0], OPEN_POSE[dipIdx][1] - OPEN_POSE[pipIdx][1]];
    const s3 = [OPEN_POSE[chain[3]][0] - OPEN_POSE[dipIdx][0], OPEN_POSE[chain[3]][1] - OPEN_POSE[dipIdx][1]];
    const c1 = FINGER_CURL[key][0] * curl;
    const c2 = FINGER_CURL[key][1] * curl;
    const c3 = FINGER_CURL[key][2] * curl;
    const r1 = rot(s1, c1);
    const r2 = rot(s2, c2);
    const r3 = rot(s3, c3);
    pose[pipIdx] = [mcp[0] + r1[0], mcp[1] + r1[1]];
    pose[dipIdx] = [pose[pipIdx][0] + r2[0], pose[pipIdx][1] + r2[1]];
    pose[chain[3]] = [pose[dipIdx][0] + r3[0], pose[dipIdx][1] + r3[1]];
  });

  // 2) Whole-hand rotation about the wrist.
  const rotated = pose.map(p => rot(p, palmAngle));

  // 3) Translate, add noise, normalize coordinates to [0,1] image space.
  const SCALE = 0.11; // ref length as fraction of image width
  const cx = 0.5, cy = 0.55;
  return rotated.map((p, i) => {
    const nx = cx + (p[0] * SCALE) + wristOffset[0] * SCALE;
    const ny = cy + (p[1] * SCALE) + wristOffset[1] * SCALE;
    return { x: nx + (noiseSigma ? rng() * noiseSigma : 0), y: ny + (noiseSigma ? rng() * noiseSigma : 0) };
  });
}

/** gaussian via Box-Muller */
export function gaussRng(mean = 0, sigma = 1) {
  let spare = null;
  return () => {
    if (spare !== null) { const v = spare; spare = null; return mean + sigma * v; }
    let u = 0, v = 0;
    while (u === 0) u = Math.random();
    v = Math.random();
    const mag = Math.sqrt(-2.0 * Math.log(u));
    spare = mag * Math.sin(2.0 * Math.PI * v);
    return mean + sigma * mag * Math.cos(2.0 * Math.PI * v);
  };
}

/**
 * Generate a gesture sample (list of frames).
 * kind: 'swipeRight' | 'swipeLeft' | 'snap' | 'circle' | 'spin' | 'fistCircle'
 */
export function makeSample(kind, { frames = 36, noiseSigma = 0, rng = () => 0, t0 = 1000 } = {}) {
  const out = [];
  const dt = 33; // ~30 fps capture
  for (let i = 0; i < frames; i++) {
    const u = i / (frames - 1); // 0..1
    let wristOffset = [0, 0], curl = 0, palmAngle = 0;
    switch (kind) {
      case 'swipeRight': wristOffset = [1.9 * u - 0.95, 0]; break;
      case 'swipeLeft':  wristOffset = [0.95 - 1.9 * u, 0]; break;
      case 'snap':
        // curl: 0→1 over first 60%, back to 0 by 100%
        curl = u < 0.6 ? Math.sin((u / 0.6) * Math.PI * 0.5) ** 2 : Math.cos(((u - 0.6) / 0.4) * Math.PI * 0.5) ** 2;
        break;
      case 'circle': {
        const a = u * Math.PI * 2;
        wristOffset = [Math.cos(a) * 0.85, Math.sin(a) * 0.85];
        break;
      }
      case 'spin':
        palmAngle = u * Math.PI * 2;
        break;
      case 'fistCircle': {
        const a = u * Math.PI * 2;
        wristOffset = [Math.cos(a) * 0.8, Math.sin(a) * 0.8];
        curl = 0.9;
        break;
      }
      default: throw new Error('unknown kind: ' + kind);
    }
    const lm = makeFrame({ wristOffset, curl, palmAngle, noiseSigma, rng });
    out.push({ t: t0 + i * dt, hand: 'RIGHT', lm });
  }
  return out;
}
