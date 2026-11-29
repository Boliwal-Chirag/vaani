import assert from "node:assert/strict";
import { test } from "node:test";
import { encodeWavBytes } from "./wav.ts";

test("encodes a valid 16 kHz mono 16-bit PCM WAV header and samples", () => {
  const samples = new Float32Array([0, 1, -1, 0.5, 2, -2]); // last two exceed range and must clip
  const v = new DataView(encodeWavBytes(samples, 16000));
  const tag = (o: number) => String.fromCharCode(v.getUint8(o), v.getUint8(o + 1), v.getUint8(o + 2), v.getUint8(o + 3));
  assert.equal(tag(0), "RIFF");
  assert.equal(tag(8), "WAVE");
  assert.equal(tag(12), "fmt ");
  assert.equal(v.getUint16(20, true), 1);        // PCM
  assert.equal(v.getUint16(22, true), 1);        // mono
  assert.equal(v.getUint32(24, true), 16000);    // sample rate
  assert.equal(v.getUint16(34, true), 16);       // bits
  assert.equal(tag(36), "data");
  assert.equal(v.getUint32(40, true), samples.length * 2);
  assert.equal(v.getUint32(4, true), v.byteLength - 8);
  assert.equal(v.getInt16(44, true), 0);
  assert.equal(v.getInt16(46, true), 32767);
  assert.equal(v.getInt16(48, true), -32768);
  assert.equal(v.getInt16(52, true), 32767);     // clipped
  assert.equal(v.getInt16(54, true), -32768);    // clipped
});
