import fs from "node:fs";
import path from "node:path";
import { Mp3Encoder } from "@breezystack/lamejs";

// QORZ Hero web booking alert — approved Kalimba (#5) version of the
// four-note Signature Motif. Generated at build time for the website.
const sampleRate = 44100;
const seconds = 10;
const total = sampleRate * seconds;
const samples = new Float32Array(total);
const notes = [
  { frequency: 659.25, start: 0.00 },
  { frequency: 783.99, start: 0.42 },
  { frequency: 987.77, start: 0.84 },
  { frequency: 880.00, start: 1.26 }
];
const motifGap = 2.0;
const motifRepeats = 5;

for (let repeat = 0; repeat < motifRepeats; repeat++) {
  const repeatStart = repeat * motifGap;
  for (const note of notes) {
    const start = Math.floor((repeatStart + note.start) * sampleRate);
    const duration = Math.floor(0.34 * sampleRate);
    for (let j = 0; j < duration && start + j < total; j++) {
      const t = j / sampleRate;
      // Plucked Kalimba tine: fast attack, warm decaying fundamental,
      // and inharmonic metallic partials for a clear thumb-piano character.
      const attack = Math.min(1, t / 0.006);
      const decay = Math.exp(-t / 0.42);
      const f = note.frequency;
      const tine =
        Math.sin(2 * Math.PI * f * t) +
        0.42 * Math.sin(2 * Math.PI * f * 2.01 * t) +
        0.19 * Math.sin(2 * Math.PI * f * 3.93 * t) +
        0.07 * Math.sin(2 * Math.PI * f * 6.12 * t);
      samples[start + j] += tine * attack * decay * 0.19;
    }
    // Soft low bass foundation under each call note.
    const bassDuration = Math.floor(0.72 * sampleRate);
    for (let j = 0; j < bassDuration && start + j < total; j++) {
      const t = j / sampleRate;
      samples[start + j] += Math.sin(2 * Math.PI * 130.81 * t) * Math.exp(-t / 0.34) * 0.075;
    }
  }
}

// Two quiet, short echoes retain the approved spacious signature.
const dry = samples.slice();
for (const [delaySeconds, gain] of [[0.24, 0.24], [0.48, 0.12]]) {
  const delay = Math.floor(delaySeconds * sampleRate);
  for (let i = delay; i < total; i++) samples[i] += dry[i - delay] * gain;
}

let peak = 0;
for (let i = 0; i < total; i++) {
  samples[i] = Math.tanh(samples[i] * 1.35);
  peak = Math.max(peak, Math.abs(samples[i]));
}
const pcm = new Int16Array(total);
for (let i = 0; i < total; i++) {
  const value = Math.max(-1, Math.min(1, samples[i] * (0.94 / Math.max(peak, 1e-9))));
  pcm[i] = Math.round(value * 32767);
}

const encoder = new Mp3Encoder(1, sampleRate, 128);
const chunks = [];
const block = 1152;
for (let i = 0; i < total; i += block) {
  const out = encoder.encodeBuffer(pcm.subarray(i, Math.min(i + block, total)));
  if (out.length) chunks.push(Buffer.from(out));
}
const end = encoder.flush();
if (end.length) chunks.push(Buffer.from(end));
const mp3 = Buffer.concat(chunks);
const hasId3 = mp3.subarray(0, 3).toString("ascii") === "ID3";
const hasMpegFrame = mp3.length > 2 && mp3[0] === 0xff && (mp3[1] & 0xe0) === 0xe0;
if (mp3.length < 1000 || (!hasId3 && !hasMpegFrame) || mp3.subarray(0, 5).toString().toLowerCase() === "<html") {
  throw new Error("Generated Kalimba booking alert is not a valid MP3 audio stream");
}

const publicPath = path.join(process.cwd(), "public", "sounds", "qorz_booking_tone.mp3");
fs.mkdirSync(path.dirname(publicPath), { recursive: true });
fs.writeFileSync(publicPath, mp3);
console.log("Generated QORZ Hero Kalimba booking alert:", mp3.length, "bytes; 10 seconds; four-note Signature Motif.");
