/**
 * ऑफलाइन फोकस साउंडस्केप इंजन (Web Audio API — शून्य बाहरी फ़ाइलें!)
 * पढ़ाई में एकाग्रता के लिए शांत बारिश, ब्राउन नॉइज़, और हल्का मेडिटेशन पैड + घंटी।
 */

let audioCtx = null;
let masterGain = null;
let activeNodes = [];
let activeMode = 'off';
let activeVolume = 0.35;

function ensureContext() {
  if (!audioCtx) {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (!Ctx) return null;
    audioCtx = new Ctx();
    masterGain = audioCtx.createGain();
    masterGain.gain.value = activeVolume;
    masterGain.connect(audioCtx.destination);
  }
  if (audioCtx.state === 'suspended') {
    audioCtx.resume().catch(() => {});
  }
  return audioCtx;
}

function stopNodes() {
  for (const n of activeNodes) {
    try {
      if (typeof n.stop === 'function') n.stop();
      n.disconnect();
    } catch {
      // Ignore already stopped
    }
  }
  activeNodes = [];
}

function createNoiseBuffer(ctx, type = 'brown') {
  const bufferSize = ctx.sampleRate * 3;
  const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate);
  const data = buffer.getChannelData(0);
  let lastOut = 0;
  for (let i = 0; i < bufferSize; i++) {
    const white = Math.random() * 2 - 1;
    if (type === 'brown') {
      data[i] = (lastOut + 0.02 * white) / 1.02;
      lastOut = data[i];
      data[i] *= 2.8;
    } else {
      // Soft pink-ish rain base
      data[i] = (lastOut + 0.14 * white) / 1.14;
      lastOut = data[i];
      data[i] *= 1.4;
    }
  }
  return buffer;
}

export function getSoundMode() {
  return activeMode;
}

export function getSoundVolume() {
  return activeVolume;
}

export function setSoundVolume(vol) {
  activeVolume = Math.max(0.05, Math.min(1, Number(vol) || 0.35));
  if (masterGain && audioCtx) {
    masterGain.gain.setTargetAtTime(activeVolume, audioCtx.currentTime, 0.08);
  }
}

export function setFocusSound(mode) {
  stopNodes();
  activeMode = mode || 'off';
  if (activeMode === 'off') return true;

  const ctx = ensureContext();
  if (!ctx || !masterGain) return false;

  if (activeMode === 'brown') {
    const src = ctx.createBufferSource();
    src.buffer = createNoiseBuffer(ctx, 'brown');
    src.loop = true;
    const filter = ctx.createBiquadFilter();
    filter.type = 'lowpass';
    filter.frequency.value = 340;
    const gain = ctx.createGain();
    gain.gain.value = 0.65;
    src.connect(filter);
    filter.connect(gain);
    gain.connect(masterGain);
    src.start();
    activeNodes = [src, filter, gain];
  } else if (activeMode === 'rain') {
    const src = ctx.createBufferSource();
    src.buffer = createNoiseBuffer(ctx, 'pink');
    src.loop = true;
    const band = ctx.createBiquadFilter();
    band.type = 'bandpass';
    band.frequency.value = 1150;
    band.Q.value = 0.45;
    const low = ctx.createBiquadFilter();
    low.type = 'lowpass';
    low.frequency.value = 2600;
    const gain = ctx.createGain();
    gain.gain.value = 0.48;
    src.connect(band);
    band.connect(low);
    low.connect(gain);
    gain.connect(masterGain);
    src.start();
    activeNodes = [src, band, low, gain];
  } else if (activeMode === 'pad') {
    // Gentle warm harmonium/meditation fifth chord drone (C3 + G3 + D4)
    const freqs = [130.81, 196.0, 293.66];
    const lp = ctx.createBiquadFilter();
    lp.type = 'lowpass';
    lp.frequency.value = 480;
    const padGain = ctx.createGain();
    padGain.gain.value = 0.14;
    lp.connect(padGain);
    padGain.connect(masterGain);

    activeNodes = [lp, padGain];
    freqs.forEach((f, idx) => {
      const osc = ctx.createOscillator();
      osc.type = idx === 2 ? 'sine' : 'triangle';
      osc.frequency.value = f;
      const og = ctx.createGain();
      og.gain.value = idx === 0 ? 0.5 : 0.28;
      osc.connect(og);
      og.connect(lp);
      osc.start();
      activeNodes.push(osc, og);
    });
  }
  return true;
}

export function playSoftBell() {
  const ctx = ensureContext();
  if (!ctx) return;
  const now = ctx.currentTime;
  const osc = ctx.createOscillator();
  const gain = ctx.createGain();
  osc.type = 'sine';
  osc.frequency.setValueAtTime(528, now);
  gain.gain.setValueAtTime(0.001, now);
  gain.gain.exponentialRampToValueAtTime(0.28, now + 0.04);
  gain.gain.exponentialRampToValueAtTime(0.0001, now + 2.1);
  osc.connect(gain);
  gain.connect(ctx.destination);
  osc.start(now);
  osc.stop(now + 2.2);
}
