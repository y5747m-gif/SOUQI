"""
Third independent port of the HandMotion AI engine (Python/numpy).
Mirrors the math in:
  - app/src/main/java/com/handmotion/ai/gesture/HandFeatureExtractor.kt
  - app/src/main/java/com/handmotion/ai/gesture/DtwClassifier.kt
  - app/src/main/java/com/handmotion/ai/gesture/Recognizer.kt
and reuses the synthetic hand model definition (independent re-implementation)
to check that the *design* (22-float invariant features + weighted banded DTW +
multi-template threshold) separates user-invented gesture classes.
"""
import numpy as np
import math

FINGER_TIP = [4, 8, 12, 16, 20]
FINGER_MCP = [2, 5, 9, 13, 17]
FINGER_PIP = [3, 6, 10, 14, 18]
FINGER_DIP = [4, 7, 11, 15, 19]
FEATURE_SIZE = 22

OPEN_POSE = np.array([
    [0, 0],
    [-0.42, -0.24], [-0.60, -0.44], [-0.74, -0.60], [-0.84, -0.72],
    [-0.30, -0.72], [-0.32, -0.98], [-0.33, -1.08], [-0.34, -1.16],
    [0.0, -0.80], [0.0, -1.14], [0.01, -1.26], [0.01, -1.36],
    [0.28, -0.73], [0.30, -0.98], [0.31, -1.06], [0.32, -1.13],
    [0.50, -0.60], [0.54, -0.79], [0.56, -0.86], [0.58, -0.93],
], dtype=float)
CURL = {0: [0.7, 1.6, 2.1], 1: [1.0, 1.9, 2.4], 2: [1.1, 2.0, 2.5], 3: [1.0, 1.9, 2.4], 4: [0.9, 1.7, 2.2]}
CHAINS = [[1, 2, 3, 4], [5, 6, 7, 8], [9, 10, 11, 12], [13, 14, 15, 16], [17, 18, 19, 20]]

def rotmat(theta):
    c, s = math.cos(theta), math.sin(theta)
    return np.array([[c, -s], [s, c]])

def make_frame(wrist_offset=(0, 0), curl=0.0, palm_angle=0.0, noise=0.0, rng=None):
    pose = OPEN_POSE.copy()
    for fi, chain in enumerate(CHAINS):
        mcp, pip, dip, tip = chain
        mcp_p = pose[mcp]
        s1 = OPEN_POSE[pip] - OPEN_POSE[mcp]
        s2 = OPEN_POSE[dip] - OPEN_POSE[pip]
        s3 = OPEN_POSE[tip] - OPEN_POSE[dip]
        r1 = rotmat(CURL[fi][0] * curl) @ s1
        r2 = rotmat(CURL[fi][1] * curl) @ s2
        r3 = rotmat(CURL[fi][2] * curl) @ s3
        pose[pip] = mcp_p + r1
        pose[dip] = pose[pip] + r2
        pose[tip] = pose[dip] + r3
    pose = (rotmat(palm_angle) @ pose.T).T
    SCALE = 0.11
    out = np.empty((21, 2))
    for i, p in enumerate(pose):
        out[i] = [0.5 + (p[0] + wrist_offset[0]) * SCALE, 0.55 + (p[1] + wrist_offset[1]) * SCALE]
    if noise:
        out += rng.normal(0.0, noise, out.shape)
    return out

def make_sample(kind, frames=36, noise=0.0, seed=0, t0=1000):
    rng = np.random.default_rng(seed)
    out = []
    for i in range(frames):
        u = i / (frames - 1)
        wo, curl, pa = (0.0, 0.0), 0.0, 0.0
        if kind == 'swipeRight': wo = (1.9 * u - 0.95, 0)
        elif kind == 'swipeLeft': wo = (0.95 - 1.9 * u, 0)
        elif kind == 'snap':
            curl = math.sin(u / 0.6 * math.pi * 0.5) ** 2 if u < 0.6 else math.cos((u - 0.6) / 0.4 * math.pi * 0.5) ** 2
        elif kind == 'circle':
            a = u * 2 * math.pi
            wo = (math.cos(a) * 0.85, math.sin(a) * 0.85)
        elif kind == 'spin': pa = u * 2 * math.pi
        elif kind == 'fistCircle':
            a = u * 2 * math.pi
            wo, curl = (math.cos(a) * 0.8, math.sin(a) * 0.8), 0.9
        lm = make_frame(wo, curl, pa, noise, rng)
        out.append({'t': t0 + i * 33, 'hand': 'RIGHT', 'lm': lm})
    return out

SMOOTH_ALPHA = 0.55

def angle_at(a, b, c):
    v1, v2 = a - b, c - b
    d1, d2 = np.linalg.norm(v1), np.linalg.norm(v2)
    if d1 < 1e-6 or d2 < 1e-6: return 0.0
    cosA = float(np.clip(np.dot(v1, v2) / (d1 * d2), -1, 1))
    return math.acos(cosA)

def build_sequence(frames):
    hand = frames[0]['hand']
    smoothed = None
    prev_wrist, prev_t = None, frames[0]['t']
    path, speed_sum, speed_count = 0.0, 0.0, 0
    feats = []
    for i, f in enumerate(frames):
        raw = f['lm'].astype(float)
        pts = SMOOTH_ALPHA * raw + (1 - SMOOTH_ALPHA) * smoothed if smoothed is not None else raw
        smoothed = pts
        ref = max(1e-4, np.linalg.norm(pts[9] - pts[0]))
        wrist = pts[0]
        n = (pts - wrist) / ref

        ext = [np.linalg.norm(n[FINGER_TIP[k]] - n[FINGER_MCP[k]]) for k in range(5)]
        ja = [0.0] * 10
        ja[0] = angle_at(n[0], n[2], n[3])
        ja[1] = angle_at(n[2], n[3], n[4])
        for k in range(4): ja[2 + k] = angle_at(n[FINGER_MCP[k + 1]], n[FINGER_PIP[k + 1]], n[FINGER_DIP[k + 1]])
        for k in range(4): ja[6 + k] = angle_at(n[0], n[FINGER_MCP[k + 1]], n[FINGER_PIP[k + 1]])

        mid = n[9]
        palm = math.atan2(mid[1], mid[0])
        pinch = np.linalg.norm(n[4] - n[8])
        spread = np.mean([np.linalg.norm(n[FINGER_TIP[k]] - n[FINGER_TIP[k + 1]]) for k in range(4)])

        vel_dir, speed = 0.0, 0.0
        if prev_wrist is not None and i > 0:
            dt = max(1.0, (f['t'] - prev_t)) / 1000.0
            dx, dy = (wrist[0] - prev_wrist[0]) / ref, (wrist[1] - prev_wrist[1]) / ref
            vel_dir = math.atan2(dy, dx)
            disp = math.hypot(dx, dy)
            speed = min(3.0, disp / dt)
            path += disp; speed_sum += speed; speed_count += 1
        prev_wrist, prev_t = wrist.copy(), f['t']

        feats.append([
            *ext, *ja,
            math.cos(palm), math.sin(palm),
            math.cos(vel_dir) if i else 1.0, math.sin(vel_dir) if i else 0.0,
            speed, pinch, spread,
        ])
    return {'frames': np.array(feats), 'hand': hand, 'duration_ms': frames[-1]['t'] - frames[0]['t']}

WEIGHTS = np.array([1, 1, 1, 1, 1] + [0.35] * 10 + [1, 1, 1.2, 1.2, 0.8, 1.2, 1.0])

def dtw(a, b, band_ratio=0.3):
    n, m = len(a), len(b)
    band = max(0, int(band_ratio * min(n, m)))
    INF = float('inf')
    dp = np.full((n + 1, m + 1), INF)
    dp[0, 0] = 0.0
    for i in range(1, n + 1):
        jl = max(1, i - band); jh = min(m, i + band)
        for j in range(jl, jh + 1):
            cost = np.linalg.norm((a[i - 1] - b[j - 1]) * WEIGHTS)
            dp[i, j] = cost + min(dp[i - 1, j], dp[i, j - 1], dp[i - 1, j - 1])
    return dp[n, m] / (n + m)

class Recognizer:
    def __init__(self): self.templates = {}
    def add(self, gid, name, samples, threshold=0.55):
        self.templates[gid] = (name, [build_sequence(s)['frames'] for s in samples], threshold)
    def recognize(self, seq):
        live = seq['frames']
        out = []
        for gid, (name, samples, thr) in self.templates.items():
            d = min(dtw(live, s) for s in samples)
            out.append((gid, name, d, 1 / (1 + d), thr))
        out.sort(key=lambda r: -r[3])
        best = next((r for r in out if r[3] >= r[4]), None)
        return best, out

if __name__ == '__main__':
    kinds = ['swipeRight', 'swipeLeft', 'snap', 'circle', 'spin', 'fistCircle']
    rec = Recognizer()
    for k in kinds:
        train = [make_sample(k, noise=0.004, seed=1000 + i) for i in range(4)]
        rec.add('id-' + k, k, train)
    total = correct = 0
    per = {}
    for k in kinds:
        c = 0
        for t in range(15):
            seq = build_sequence(make_sample(k, noise=0.004, seed=5000 + t))
            best, _ = rec.recognize(seq)
            if best and best[0] == 'id-' + k: c += 1
            total += 1
        correct += c
        per[k] = c
    for k in kinds:
        print(f'{k:12s} {per[k]}/15')
    print(f'TOTAL {correct}/{total} = {correct / total * 100:.1f}%')
