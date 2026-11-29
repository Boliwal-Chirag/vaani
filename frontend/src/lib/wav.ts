// Browsers record WebM/Opus (Chrome, Android) or MP4/AAC (iOS). The backend sends audio to Gemini, which
// does not accept those, so every recording is converted to 16 kHz mono 16-bit PCM WAV before upload.

export const WAV_SAMPLE_RATE = 16_000;

/** Pure encoder: mono float samples (-1..1) to a 16-bit PCM WAV file. Exported so it can be unit tested. */
export function encodeWavBytes(samples: Float32Array, sampleRate: number = WAV_SAMPLE_RATE): ArrayBuffer {
  const bytesPerSample = 2;
  const dataSize = samples.length * bytesPerSample;
  const buf = new ArrayBuffer(44 + dataSize);
  const v = new DataView(buf);
  const str = (off: number, s: string) => { for (let i = 0; i < s.length; i++) v.setUint8(off + i, s.charCodeAt(i)); };

  str(0, "RIFF");
  v.setUint32(4, 36 + dataSize, true);
  str(8, "WAVE");
  str(12, "fmt ");
  v.setUint32(16, 16, true);               // fmt chunk size
  v.setUint16(20, 1, true);                // PCM
  v.setUint16(22, 1, true);                // mono
  v.setUint32(24, sampleRate, true);
  v.setUint32(28, sampleRate * bytesPerSample, true); // byte rate
  v.setUint16(32, bytesPerSample, true);   // block align
  v.setUint16(34, 16, true);               // bits per sample
  str(36, "data");
  v.setUint32(40, dataSize, true);

  let off = 44;
  for (let i = 0; i < samples.length; i++, off += 2) {
    const s = Math.max(-1, Math.min(1, samples[i]));
    v.setInt16(off, s < 0 ? s * 0x8000 : s * 0x7fff, true);
  }
  return buf;
}

/** Decode any browser-recorded blob, resample to 16 kHz mono and return an `audio/wav` blob. */
export async function blobToWav(blob: Blob): Promise<Blob> {
  const AC: typeof AudioContext | undefined =
    window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!AC || typeof OfflineAudioContext === "undefined") throw new Error("Web Audio is not supported");

  const ctx = new AC();
  try {
    const decoded = await ctx.decodeAudioData(await blob.arrayBuffer());
    // An OfflineAudioContext with 1 channel at 16 kHz resamples and down-mixes in one go.
    const length = Math.max(1, Math.ceil(decoded.duration * WAV_SAMPLE_RATE));
    const offline = new OfflineAudioContext(1, length, WAV_SAMPLE_RATE);
    const src = offline.createBufferSource();
    src.buffer = decoded;
    src.connect(offline.destination);
    src.start();
    const rendered = await offline.startRendering();
    return new Blob([encodeWavBytes(rendered.getChannelData(0), WAV_SAMPLE_RATE)], { type: "audio/wav" });
  } finally {
    void ctx.close();
  }
}
