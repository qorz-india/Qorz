import fs from "node:fs";
import path from "node:path";
import { Mp3Encoder } from "@breezystack/lamejs";
const sampleRate = 44100, seconds = 12, total = sampleRate * seconds;
const samples = new Float32Array(total);
const frequencies = [659, 784, 1046, 1318, 1046];
const noteSeconds = 0.4, pattern = new Float32Array(sampleRate * 4);
for (let i = 0; i < frequencies.length; i++) {
  const f = frequencies[i], start = Math.floor(i * noteSeconds * sampleRate), count = Math.floor(noteSeconds * sampleRate);
  for (let j = 0; j < count; j++) {
    const t = j / sampleRate, attack = 0.22;
    const envelope = Math.min(1, t / attack) * Math.exp(-t / 0.62);
    const wave = Math.sin(2*Math.PI*f*t) + 0.34*Math.sin(2*Math.PI*f*2.72*t) + 0.12*Math.sin(2*Math.PI*f*5.4*t);
    pattern[start+j] += wave * envelope * 0.24;
  }
}
for (let repeat=0; repeat<3; repeat++) {
  const start = repeat * sampleRate * 4;
  for (let i=0; i<pattern.length; i++) samples[start+i] += pattern[i];
}
const dry = samples.slice();
for (const [echo,gain] of [[1,.30],[2,.18],[3,.10]]) {
  const delay = Math.floor(.32*echo*sampleRate);
  for (let i=delay; i<samples.length; i++) samples[i] += dry[i-delay]*gain;
}
let peak=0;
for (let i=0;i<samples.length;i++) { samples[i]=Math.tanh(samples[i]*1.25); peak=Math.max(peak,Math.abs(samples[i])); }
const left=new Int16Array(total), right=new Int16Array(total);
for(let i=0;i<total;i++){const v=Math.max(-1,Math.min(1,samples[i]*(.92/Math.max(peak,1e-9))));left[i]=right[i]=Math.round(v*32767);}
const encoder=new Mp3Encoder(2,sampleRate,192), chunks=[];
const block=1152;
for(let i=0;i<total;i+=block){const l=left.subarray(i,Math.min(i+block,total)),r=right.subarray(i,Math.min(i+block,total));const out=encoder.encodeBuffer(l,r);if(out.length)chunks.push(Buffer.from(out));}
const end=encoder.flush();if(end.length)chunks.push(Buffer.from(end));
const mp3=Buffer.concat(chunks);
const hasId3 = mp3.subarray(0,3).toString("ascii") === "ID3";
const hasMpegFrame = mp3.length > 2 && mp3[0] === 0xff && (mp3[1] & 0xe0) === 0xe0;
if(mp3.length<1000 || (!hasId3 && !hasMpegFrame) || mp3.subarray(0,5).toString().toLowerCase()==="<html") throw new Error("Generated ringtone is not a valid MP3 audio stream");

const root=process.cwd(), publicPath=path.join(root,"public","sounds","yrel_booking_tone.mp3");
fs.mkdirSync(path.dirname(publicPath),{recursive:true});fs.writeFileSync(publicPath,mp3);
const androidRaw=path.join(root,"android","app","src","main","res","raw","yrel_booking_tone.mp3");
const androidMain=path.join(root,"android","app","src","main");
if(fs.existsSync(androidMain)){fs.mkdirSync(path.dirname(androidRaw),{recursive:true});fs.writeFileSync(androidRaw,mp3);}
console.log("Generated YREL booking MP3:",mp3.length,"bytes; MPEG Layer III; 12 seconds; header:",mp3.subarray(0,4).toString("hex"));

const wav = Buffer.alloc(44 + total * 2);
wav.write("RIFF", 0); wav.writeUInt32LE(36 + total * 2, 4); wav.write("WAVE", 8);
wav.write("fmt ", 12); wav.writeUInt32LE(16, 16); wav.writeUInt16LE(1, 20);
wav.writeUInt16LE(1, 22); wav.writeUInt32LE(sampleRate, 24);
wav.writeUInt32LE(sampleRate * 2, 28); wav.writeUInt16LE(2, 32); wav.writeUInt16LE(16, 34);
wav.write("data", 36); wav.writeUInt32LE(total * 2, 40);
for (let i = 0; i < total; i++) wav.writeInt16LE(Math.max(-32768, Math.min(32767, Math.round(samples[i] * 32767))), 44 + i * 2);
const echoPublicPath = path.join(root, "public", "sounds", "yrel_alert_echo.wav");
fs.mkdirSync(path.dirname(echoPublicPath), { recursive: true });
fs.writeFileSync(echoPublicPath, wav);
const echoAndroidPath = path.join(root, "android", "app", "src", "main", "res", "raw", "yrel_alert_echo.wav");
if (fs.existsSync(androidMain)) { fs.mkdirSync(path.dirname(echoAndroidPath), { recursive: true }); fs.writeFileSync(echoAndroidPath, wav); }
console.log("Generated YREL Echo Alert WAV:", wav.length, "bytes; PCM 16-bit mono; 12 seconds.");

