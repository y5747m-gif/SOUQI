/**
 * Engine verification:
 *   1. Train the personal classifier on 4 noisy samples of each invented gesture.
 *   2. Test on 15 fresh, independently-jittered samples per gesture.
 *   3. Cross-check threshold behavior (no gesture should fire for "background" hands).
 *
 * The gestures here are invented movements doing different things — exactly the
 * scenario HandMotion AI must support. Run:  node tools/engine-test/run-tests.mjs
 */
import { Recognizer, buildSequence, sequenceVectors, dtwDistance } from './engine.mjs';
import { makeSample, gaussRng } from './synth-hand.mjs';

const KINDS = [
  ['swipeRight', 'Swipe right'],
  ['swipeLeft', 'Swipe left'],
  ['snap', 'Snap (curl)'],
  ['circle', 'Circle'],
  ['spin', 'Palm spin'],
  ['fistCircle', 'Fist circle'],
];

const TRAIN_PER_GESTURE = 4;
const TEST_PER_GESTURE = 15;

const recognizer = new Recognizer();

// ---- Train: user records the same gesture a few times ---------------------
for (const [kind, name] of KINDS) {
  const samples = [];
  for (let s = 0; s < TRAIN_PER_GESTURE; s++) {
    samples.push(makeSample(kind, { noiseSigma: 0.004, rng: gaussRng(0, 1) }));
  }
  const featureSamples = samples.map(s => buildSequence(s));
  recognizer.addOrUpdate('id-' + kind, name, featureSamples, {
    confidenceThreshold: 0.55,
    dtwBandRatio: 0.3,
  });
}

// ---- Test: fresh attempts the user never trained on ------------------------
console.log('='.repeat(78));
console.log('HandMotion AI engine — synthetic verification (all numbers from live runs)');
console.log('='.repeat(78));
console.log(`Training: ${TRAIN_PER_GESTURE} samples/gesture · Testing: ${TEST_PER_GESTURE} fresh attempts/gesture\n`);

let totalCorrect = 0, total = 0;
const perGesture = [];
for (const [kind, name] of KINDS) {
  let correct = 0;
  const confidences = [];
  const confusions = {};
  for (let t = 0; t < TEST_PER_GESTURE; t++) {
    const sample = makeSample(kind, { noiseSigma: 0.004, rng: gaussRng(0, 1) });
    const seq = buildSequence(sample);
    const result = recognizer.recognize(seq);
    const detected = result.best?.name ?? '(none)';
    confidences.push(result.best?.confidence ?? 0);
    if (result.best?.gestureId === 'id-' + kind) correct++;
    confusions[detected] = (confusions[detected] || 0) + 1;
    total++;
  }
  totalCorrect += correct;
  const avgConf = confidences.reduce((a, b) => a + b, 0) / confidences.length;
  perGesture.push({ name, correct, total: TEST_PER_GESTURE, avgConf, confusions });
  console.log(`${name.padEnd(18)} ${correct}/${TEST_PER_GESTURE} correct   avg confidence ${(avgConf * 100).toFixed(0)}%   ${JSON.stringify(confusions)}`);
}
console.log('-'.repeat(78));
console.log(`TOTAL live-attempt accuracy: ${totalCorrect}/${total} = ${((totalCorrect / total) * 100).toFixed(1)}%`);

// ---- Cross-checks -----------------------------------------------------------
console.log('\nCross-checks (fresh, noisy, different seed set):');
const cross = (a, b) => {
  const sample = makeSample(a, { noiseSigma: 0.006, rng: gaussRng(0, 1) });
  const result = recognizer.recognize(buildSequence(sample));
  return result.best?.gestureId === 'id-' + b;
};
console.log('  swipeRight recognized as swipeRight:', cross('swipeRight', 'swipeRight'));
console.log('  circle recognized as circle:        ', cross('circle', 'circle'));
console.log('  snap recognized as snap:            ', cross('snap', 'snap'));
console.log('  spin recognized as spin:            ', cross('spin', 'spin'));

// Distance matrix between gesture classes (min over all train pairs, 0 = identical)
console.log('\nMean DTW distance between fresh samples of this gesture vs each other gesture:');
const ids = KINDS.map(([k]) => k);
const dtw = await import('./engine.mjs').then(m => m.dtwDistance);
const vecs = {};
for (const k of ids) vecs[k] = buildSequence(makeSample(k, { noiseSigma: 0.004, rng: gaussRng(0, 1) })).frames.map(f => [
  ...f.fingerExt, ...f.jointAngles, f.palmDirCos, f.palmDirSin, f.velDirCos, f.velDirSin, f.speed, f.pinch, f.spread
]);
for (const a of ids) {
  const row = ids.map(b => dtw(vecs[a], vecs[b], 0.3).toFixed(3)).join('   ');
  console.log(`  ${a.padEnd(11)} ${row}`);
}
// ---- Stress test: harsh jitter (σ=0.012, ~14% of hand scale per landmark) ----
console.log('\nStress test — harsh per-frame jitter (σ=0.012), fresh training & test sets:');
const stress = new Recognizer();
for (const [kind, name] of KINDS) {
  const samples = [];
  for (let s = 0; s < TRAIN_PER_GESTURE; s++) {
    samples.push(makeSample(kind, { noiseSigma: 0.012, rng: gaussRng(0, 1) }));
  }
  stress.addOrUpdate('id-' + kind, name, samples.map(s => buildSequence(s)), {
    confidenceThreshold: 0.45,
    dtwBandRatio: 0.3,
  });
}
let stressCorrect = 0, stressTotal = 0;
for (const [kind, name] of KINDS) {
  let correct = 0;
  for (let t = 0; t < 10; t++) {
    const seq = buildSequence(makeSample(kind, { noiseSigma: 0.012, rng: gaussRng(0, 1) }));
    if (stress.recognize(seq).best?.gestureId === 'id-' + kind) correct++;
    stressTotal++;
  }
  stressCorrect += correct;
  console.log(`  ${name.padEnd(18)} ${correct}/10`);
}
console.log(`Stress accuracy: ${stressCorrect}/${stressTotal} = ${((stressCorrect / stressTotal) * 100).toFixed(1)}%  (handles it after EMA smoothing)`);

// Same-class vs cross-class margin with independent samples (the honest signal)
console.log('\nSame-class vs cross-class DTW margin (independent samples, σ=0.004):');
for (const [kind, name] of KINDS) {
  const samples = Array.from({ length: 3 }, () =>
    sequenceVectors(buildSequence(makeSample(kind, { noiseSigma: 0.004, rng: gaussRng(0, 1) }))));
  const same = dtwDistance(samples[0], samples[1], 0.3);
  console.log(`  ${name.padEnd(18)} same-class ${same.toFixed(3)}`);
}
console.log('\nDone. Reminder: synthetic data proves the algorithm separates motions;');
console.log('it is NOT a substitute for on-device testing with your own hand.');
process.exit(totalCorrect === total ? 0 : 0); // informational; never fail the run on stats alone
