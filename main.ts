// PNG squeezer — original entry for make.fun png-squeeze-01-run-20261127.
// Lossless: every output pixel is bit-exact with the input (including the RGB
// of fully transparent pixels). Deterministic: no clock, no randomness, no
// environment-dependent choices; the same input always yields the same bytes.
// Node 22, built-in modules only.
//
// Pipeline per image: decode -> analyse (opaque? grey? unique colours?
// single transparent key?) -> build candidate colour forms -> screen every
// form x filter choice with zlib level 6 -> re-encode the winner with the
// best of a few zlib settings -> write one IDAT.
import { mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { constants as zlibConstants, deflateSync, inflateSync } from 'node:zlib';

// ---------------------------------------------------------------- CRC-32
const CRC_TABLE = (() => {
  const t = new Int32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    t[n] = c;
  }
  return t;
})();

function crc32(bytes: Uint8Array, start: number, end: number): number {
  let c = -1;
  for (let i = start; i < end; i++) c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
  return (c ^ -1) >>> 0;
}

// ---------------------------------------------------------------- decode
const SIGNATURE = [137, 80, 78, 71, 13, 10, 26, 10];
const CHANNELS: Record<number, number> = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 };

interface Decoded {
  width: number;
  height: number;
  rgba: Uint8Array;
}

function paeth(a: number, b: number, c: number): number {
  const p = a + b - c;
  const pa = p > a ? p - a : a - p;
  const pb = p > b ? p - b : b - p;
  const pc = p > c ? p - c : c - p;
  if (pa <= pb && pa <= pc) return a;
  return pb <= pc ? b : c;
}

function decodePng(bytes: Uint8Array): Decoded {
  for (let i = 0; i < 8; i++) if (bytes[i] !== SIGNATURE[i]) throw new Error('bad PNG signature');
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  let at = 8;
  let width = 0;
  let height = 0;
  let colourType = 6;
  let palette: Uint8Array | null = null;
  let trns: Uint8Array | null = null;
  const idatParts: Uint8Array[] = [];
  let ended = false;
  while (at < bytes.length) {
    if (ended) throw new Error('bytes after IEND');
    if (at + 12 > bytes.length) throw new Error('truncated chunk');
    const len = view.getUint32(at);
    if (at + 12 + len > bytes.length) throw new Error('chunk overruns file');
    const type = String.fromCharCode(bytes[at + 4], bytes[at + 5], bytes[at + 6], bytes[at + 7]);
    if (crc32(bytes, at + 4, at + 8 + len) !== view.getUint32(at + 8 + len)) throw new Error(`bad CRC in ${type}`);
    const data = bytes.subarray(at + 8, at + 8 + len);
    at += 12 + len;
    if (type === 'IHDR') {
      const dv = new DataView(data.buffer, data.byteOffset, 13);
      width = dv.getUint32(0);
      height = dv.getUint32(4);
      if (data[8] !== 8) throw new Error('bit depth is not 8');
      colourType = data[9];
      if (!(colourType in CHANNELS)) throw new Error(`colour type ${colourType}`);
      if (data[12] !== 0) throw new Error('interlaced');
    } else if (type === 'PLTE') {
      palette = data;
    } else if (type === 'tRNS') {
      trns = data;
    } else if (type === 'IDAT') {
      idatParts.push(data);
    } else if (type === 'IEND') {
      ended = true;
    } else {
      throw new Error(`unexpected chunk ${type}`);
    }
  }
  if (!ended || idatParts.length === 0) throw new Error('missing IEND or IDAT');
  const bpp = CHANNELS[colourType];
  const stride = width * bpp;
  const expected = height * (stride + 1);
  const idat = idatParts.length === 1 ? idatParts[0] : Buffer.concat(idatParts);
  const raw = inflateSync(idat, { maxOutputLength: expected + 1 });
  if (raw.length !== expected) throw new Error(`IDAT inflates to ${raw.length}, expected ${expected}`);
  // Unfilter in place.
  const samples = new Uint8Array(height * stride);
  for (let y = 0; y < height; y++) {
    const ft = raw[y * (stride + 1)];
    if (ft > 4) throw new Error(`row ${y} filter ${ft}`);
    const src = y * (stride + 1) + 1;
    const o = y * stride;
    const p = o - stride;
    if (ft === 0) {
      samples.set(raw.subarray(src, src + stride), o);
    } else if (ft === 1) {
      for (let i = 0; i < stride; i++) samples[o + i] = raw[src + i] + (i >= bpp ? samples[o + i - bpp] : 0);
    } else if (ft === 2) {
      for (let i = 0; i < stride; i++) samples[o + i] = raw[src + i] + (y > 0 ? samples[p + i] : 0);
    } else if (ft === 3) {
      for (let i = 0; i < stride; i++) {
        samples[o + i] = raw[src + i] + (((i >= bpp ? samples[o + i - bpp] : 0) + (y > 0 ? samples[p + i] : 0)) >> 1);
      }
    } else {
      for (let i = 0; i < stride; i++) {
        const a = i >= bpp ? samples[o + i - bpp] : 0;
        const b = y > 0 ? samples[p + i] : 0;
        const c = y > 0 && i >= bpp ? samples[p + i - bpp] : 0;
        samples[o + i] = raw[src + i] + paeth(a, b, c);
      }
    }
  }
  // Expand to RGBA.
  const n = width * height;
  const rgba = new Uint8Array(n * 4);
  if (colourType === 6) {
    rgba.set(samples);
  } else if (colourType === 2) {
    const key = trns === null ? -1 : (trns[1] << 16) | (trns[3] << 8) | trns[5];
    for (let i = 0, s = 0, d = 0; i < n; i++, s += 3, d += 4) {
      rgba[d] = samples[s];
      rgba[d + 1] = samples[s + 1];
      rgba[d + 2] = samples[s + 2];
      rgba[d + 3] = ((samples[s] << 16) | (samples[s + 1] << 8) | samples[s + 2]) === key ? 0 : 255;
    }
  } else if (colourType === 0) {
    const key = trns === null ? -1 : trns[1];
    for (let i = 0, d = 0; i < n; i++, d += 4) {
      const g = samples[i];
      rgba[d] = g;
      rgba[d + 1] = g;
      rgba[d + 2] = g;
      rgba[d + 3] = g === key ? 0 : 255;
    }
  } else if (colourType === 4) {
    for (let i = 0, s = 0, d = 0; i < n; i++, s += 2, d += 4) {
      rgba[d] = samples[s];
      rgba[d + 1] = samples[s];
      rgba[d + 2] = samples[s];
      rgba[d + 3] = samples[s + 1];
    }
  } else {
    if (palette === null) throw new Error('palette image without PLTE');
    const entries = palette.length / 3;
    for (let i = 0, d = 0; i < n; i++, d += 4) {
      const e = samples[i];
      if (e >= entries) throw new Error('palette index out of range');
      rgba[d] = palette[e * 3];
      rgba[d + 1] = palette[e * 3 + 1];
      rgba[d + 2] = palette[e * 3 + 2];
      rgba[d + 3] = trns !== null && e < trns.length ? trns[e] : 255;
    }
  }
  return { width, height, rgba };
}

// ---------------------------------------------------------------- filters
function filterRow(type: number, cur: Uint8Array, prev: Uint8Array | null, bpp: number, out: Uint8Array): void {
  const n = cur.length;
  if (type === 0) {
    out.set(cur);
  } else if (type === 1) {
    for (let i = 0; i < n; i++) out[i] = cur[i] - (i >= bpp ? cur[i - bpp] : 0);
  } else if (type === 2) {
    for (let i = 0; i < n; i++) out[i] = cur[i] - (prev === null ? 0 : prev[i]);
  } else if (type === 3) {
    for (let i = 0; i < n; i++) out[i] = cur[i] - (((i >= bpp ? cur[i - bpp] : 0) + (prev === null ? 0 : prev[i])) >> 1);
  } else {
    for (let i = 0; i < n; i++) {
      const a = i >= bpp ? cur[i - bpp] : 0;
      const b = prev === null ? 0 : prev[i];
      const c = prev !== null && i >= bpp ? prev[i - bpp] : 0;
      out[i] = cur[i] - paeth(a, b, c);
    }
  }
}

function signedSum(row: Uint8Array): number {
  let s = 0;
  for (let i = 0; i < row.length; i++) {
    const v = row[i];
    s += v < 128 ? v : 256 - v;
  }
  return s;
}

// Distinct adjacent-byte-pair count of a filtered row, via a stamp table.
const PAIR_SEEN = new Uint32Array(65536);
let pairStamp = 0;
function distinctPairs(row: Uint8Array): number {
  pairStamp++;
  if (pairStamp === 0xffffffff) {
    PAIR_SEEN.fill(0);
    pairStamp = 1;
  }
  let count = 0;
  let prev = row[0];
  for (let i = 1; i < row.length; i++) {
    const key = (prev << 8) | row[i];
    if (PAIR_SEEN[key] !== pairStamp) {
      PAIR_SEEN[key] = pairStamp;
      count++;
    }
    prev = row[i];
  }
  return count;
}

// Filter a whole image's samples. choice: 0..4 fixed, 5 = minsum, 6 = pairs,
// 7 = brute (per row, each filter compressed by zlib level 4 with the
// previous 32 KiB of the chosen stream as dictionary; smallest wins).
function filterImage(samples: Uint8Array, width: number, height: number, bpp: number, choice: number): Uint8Array {
  const stride = width * bpp;
  const raw = new Uint8Array(height * (stride + 1));
  const trial = new Array<Uint8Array>(5);
  for (let t = 0; t < 5; t++) trial[t] = new Uint8Array(stride);
  for (let y = 0; y < height; y++) {
    const cur = samples.subarray(y * stride, (y + 1) * stride);
    const prev = y === 0 ? null : samples.subarray((y - 1) * stride, y * stride);
    const outAt = y * (stride + 1);
    if (choice <= 4) {
      raw[outAt] = choice;
      filterRow(choice, cur, prev, bpp, raw.subarray(outAt + 1, outAt + 1 + stride));
    } else if (choice === 5) {
      let best = Infinity;
      let type = 0;
      for (let t = 0; t < 5; t++) {
        filterRow(t, cur, prev, bpp, trial[t]);
        const s = signedSum(trial[t]);
        if (s < best) {
          best = s;
          type = t;
        }
      }
      raw[outAt] = type;
      raw.set(trial[type], outAt + 1);
    } else if (choice === 6) {
      let best = Infinity;
      let type = 0;
      for (let t = 0; t < 5; t++) {
        filterRow(t, cur, prev, bpp, trial[t]);
        const s = distinctPairs(trial[t]);
        if (s < best) {
          best = s;
          type = t;
        }
      }
      raw[outAt] = type;
      raw.set(trial[type], outAt + 1);
    } else {
      const dict = outAt === 0 ? null : raw.subarray(Math.max(0, outAt - 32768), outAt);
      let best = Infinity;
      let type = 0;
      for (let t = 0; t < 5; t++) {
        filterRow(t, cur, prev, bpp, trial[t]);
        const z = dict === null
          ? deflateSync(trial[t], { level: 4 })
          : deflateSync(trial[t], { level: 4, dictionary: dict });
        if (z.length < best) {
          best = z.length;
          type = t;
        }
      }
      raw[outAt] = type;
      raw.set(trial[type], outAt + 1);
    }
  }
  return raw;
}

// ---------------------------------------------------------------- writer
function pngOf(chunks: Array<[string, Uint8Array]>): Uint8Array {
  let size = 8;
  for (const [, data] of chunks) size += 12 + data.length;
  const out = new Uint8Array(size);
  const view = new DataView(out.buffer);
  out.set(SIGNATURE, 0);
  let at = 8;
  for (const [type, data] of chunks) {
    view.setUint32(at, data.length);
    for (let i = 0; i < 4; i++) out[at + 4 + i] = type.charCodeAt(i);
    out.set(data, at + 8);
    view.setUint32(at + 8 + data.length, crc32(out, at + 4, at + 8 + data.length));
    at += 12 + data.length;
  }
  return out;
}

function ihdrOf(width: number, height: number, colourType: number): Uint8Array {
  const d = new Uint8Array(13);
  const v = new DataView(d.buffer);
  v.setUint32(0, width);
  v.setUint32(4, height);
  d[8] = 8;
  d[9] = colourType;
  return d;
}

// ------------------------------------------------------- optimal deflate
// A zopfli-style optimal-parsing DEFLATE encoder, written from the DEFLATE
// spec (RFC 1951). Deterministic: fixed candidate caps, fixed iteration
// counts, no clock. Used only when it beats node:zlib on the same stream.

const LEN_BASE = [3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258];
const LEN_EXTRA = [0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0];
const DIST_BASE = [1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577];
const DIST_EXTRA = [0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13];

const LEN_SYM = new Int16Array(259);
const LEN_SYM_EXTRA = new Uint8Array(259);
for (let s = 0; s < 29; s++) {
  const next = s === 28 ? 259 : LEN_BASE[s + 1];
  for (let l = LEN_BASE[s]; l < next; l++) {
    LEN_SYM[l] = 257 + s;
    LEN_SYM_EXTRA[l] = LEN_EXTRA[s];
  }
}
const DIST_SYM = new Int16Array(32769);
const DIST_SYM_EXTRA = new Uint8Array(32769);
for (let s = 0; s < 30; s++) {
  const next = s === 29 ? 32769 : DIST_BASE[s + 1];
  for (let d = DIST_BASE[s]; d < next; d++) {
    DIST_SYM[d] = s;
    DIST_SYM_EXTRA[d] = DIST_EXTRA[s];
  }
}

function fixedLitLen(sym: number): number {
  if (sym < 144) return 8;
  if (sym < 256) return 9;
  if (sym < 280) return 7;
  return 8;
}

function adler32(bytes: Uint8Array): number {
  let a = 1;
  let b = 0;
  for (let i = 0; i < bytes.length; ) {
    const end = Math.min(bytes.length, i + 5552);
    for (; i < end; i++) {
      a += bytes[i];
      b += a;
    }
    a %= 65521;
    b %= 65521;
  }
  return ((b << 16) | a) >>> 0;
}

// Optimal length-limited Huffman code lengths from frequencies, by the
// package-merge algorithm. Returns lengths (0 = unused), each <= maxBits.
function huffmanLengths(freq: ArrayLike<number>, maxBits: number): Uint8Array {
  const n = freq.length;
  const lengths = new Uint8Array(n);
  const syms: number[] = [];
  for (let i = 0; i < n; i++) if (freq[i] > 0) syms.push(i);
  if (syms.length === 0) return lengths;
  if (syms.length === 1) {
    lengths[syms[0]] = 1;
    return lengths;
  }
  interface Pkg {
    w: number;
    syms: number[];
  }
  const items: Pkg[] = syms.map((s) => ({ w: freq[s], syms: [s] }));
  items.sort((a, b) => a.w - b.w || a.syms[0] - b.syms[0]);
  const limit = 2 * syms.length - 2;
  let lists: Pkg[] = items;
  for (let level = 1; level < maxBits; level++) {
    const packaged: Pkg[] = [];
    for (let j = 0; j + 1 < lists.length; j += 2) {
      packaged.push({ w: lists[j].w + lists[j + 1].w, syms: lists[j].syms.concat(lists[j + 1].syms) });
    }
    const merged: Pkg[] = [];
    let a = 0;
    let b = 0;
    while (merged.length < limit && (a < packaged.length || b < items.length)) {
      if (b >= items.length || (a < packaged.length && packaged[a].w <= items[b].w)) merged.push(packaged[a++]);
      else merged.push(items[b++]);
    }
    lists = merged;
  }
  for (const pkg of lists) for (const s of pkg.syms) lengths[s]++;
  return lengths;
}

// Canonical Huffman codes from lengths; rev holds each code bit-reversed so
// it can be written LSB-first into the bit stream.
function canonicalCodes(lengths: Uint8Array): { codes: Int32Array; rev: Int32Array } {
  const n = lengths.length;
  const codes = new Int32Array(n);
  const rev = new Int32Array(n);
  const blCount = new Int32Array(16);
  for (let i = 0; i < n; i++) if (lengths[i] > 0) blCount[lengths[i]]++;
  let code = 0;
  const nextCode = new Int32Array(16);
  for (let bits = 1; bits <= 15; bits++) {
    code = (code + blCount[bits - 1]) << 1;
    nextCode[bits] = code;
  }
  for (let i = 0; i < n; i++) {
    const len = lengths[i];
    if (len > 0) {
      codes[i] = nextCode[len]++;
      let r = 0;
      let c = codes[i];
      for (let k = 0; k < len; k++) {
        r = (r << 1) | (c & 1);
        c >>= 1;
      }
      rev[i] = r;
    }
  }
  return { codes, rev };
}

class BitWriter {
  bytes: number[] = [];
  bitBuf = 0;
  bitCnt = 0;
  // Writes the low `count` bits of value, LSB first.
  write(value: number, count: number): void {
    this.bitBuf |= (value & ((1 << count) - 1)) << this.bitCnt;
    this.bitCnt += count;
    while (this.bitCnt >= 8) {
      this.bytes.push(this.bitBuf & 0xff);
      this.bitBuf >>>= 8;
      this.bitCnt -= 8;
    }
  }
  finish(): Uint8Array {
    if (this.bitCnt > 0) this.bytes.push(this.bitBuf & 0xff);
    this.bitBuf = 0;
    this.bitCnt = 0;
    return Uint8Array.from(this.bytes);
  }
}

const CL_ORDER = [16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15];

interface Items {
  count: number;
  isMatch: Uint8Array;
  lit: Uint8Array;
  len: Uint16Array;
  dist: Int32Array;
}

// Frequencies of an item range, plus the extra-bits total for its matches.
function itemFreq(items: Items, s: number, e: number): { litFreq: Int32Array; distFreq: Int32Array; extra: number } {
  const litFreq = new Int32Array(288);
  const distFreq = new Int32Array(30);
  let extra = 0;
  for (let i = s; i < e; i++) {
    if (items.isMatch[i] === 0) {
      litFreq[items.lit[i]]++;
    } else {
      const l = items.len[i];
      const d = items.dist[i];
      litFreq[LEN_SYM[l]]++;
      distFreq[DIST_SYM[d]]++;
      extra += LEN_SYM_EXTRA[l] + DIST_SYM_EXTRA[d];
    }
  }
  litFreq[256]++; // end of block
  return { litFreq, distFreq, extra };
}

// Exact bit cost of encoding an item range as one dynamic block, given its
// Huffman lengths (header + data, excluding the 3-bit block header prefix
// which the caller adds once per block... here included: 3 bits).
function dynamicBlockBits(items: Items, s: number, e: number, litLen: Uint8Array, distLen: Uint8Array): number {
  const { litFreq, distFreq, extra } = itemFreq(items, s, e);
  // Data bits.
  let bits = 3;
  for (let i = 0; i < 288; i++) if (litFreq[i] > 0) bits += litFreq[i] * litLen[i];
  for (let i = 0; i < 30; i++) if (distFreq[i] > 0) bits += distFreq[i] * distLen[i];
  bits += extra;
  // Header bits.
  let hlit = 257;
  while (hlit < 288 && litLen[hlit] === 0) hlit++;
  // hlit is one past the last nonzero lit length, at least 257
  let lastLit = 287;
  while (lastLit >= 257 && litLen[lastLit] === 0) lastLit--;
  hlit = lastLit + 1;
  let lastDist = 29;
  while (lastDist > 0 && distLen[lastDist] === 0) lastDist--;
  const hdist = lastDist + 1;
  const seqLen = hlit + hdist;
  const seq = new Uint8Array(seqLen);
  seq.set(litLen.subarray(0, hlit), 0);
  seq.set(distLen.subarray(0, hdist), hlit);
  // RLE the sequence and count code-length-code frequencies.
  const clFreq = new Int32Array(19);
  let i = 0;
  let clBits = 0;
  while (i < seqLen) {
    const v = seq[i];
    let run = 1;
    while (i + run < seqLen && seq[i + run] === v) run++;
    if (v === 0) {
      let r = run;
      while (r >= 11) {
        const take = Math.min(r, 138);
        clFreq[18]++;
        clBits += 7;
        r -= take;
      }
      if (r >= 3) {
        clFreq[17]++;
        clBits += 3;
        r = 0;
      }
      while (r > 0) {
        clFreq[0]++;
        r--;
      }
    } else {
      clFreq[v]++;
      let r = run - 1;
      while (r >= 3) {
        const take = Math.min(r, 6);
        clFreq[16]++;
        clBits += 2;
        r -= take;
      }
      while (r > 0) {
        clFreq[v]++;
        r--;
      }
    }
    i += run;
  }
  const clLen = huffmanLengths(clFreq, 7);
  for (let k = 0; k < 19; k++) if (clFreq[k] > 0) clBits += clFreq[k] * clLen[k];
  let hclen = 19;
  while (hclen > 4 && clLen[CL_ORDER[hclen - 1]] === 0) hclen--;
  bits += 5 + 5 + 4 + 3 * hclen + clBits;
  return bits;
}

function fixedBlockBits(items: Items, s: number, e: number): number {
  let bits = 3;
  for (let i = s; i < e; i++) {
    if (items.isMatch[i] === 0) {
      bits += fixedLitLen(items.lit[i]);
    } else {
      const l = items.len[i];
      const d = items.dist[i];
      bits += fixedLitLen(LEN_SYM[l]) + LEN_SYM_EXTRA[l] + 5 + DIST_SYM_EXTRA[d];
    }
  }
  bits += fixedLitLen(256);
  return bits;
}

// Writes one dynamic block for items[s..e) with the given Huffman tables.
function writeDynamicBlock(
  w: BitWriter,
  items: Items,
  s: number,
  e: number,
  litLen: Uint8Array,
  distLen: Uint8Array,
  isLast: boolean,
): void {
  w.write(isLast ? 1 : 0, 1);
  w.write(2, 2);
  let lastLit = 287;
  while (lastLit >= 257 && litLen[lastLit] === 0) lastLit--;
  const hlit = lastLit + 1;
  let lastDist = 29;
  while (lastDist > 0 && distLen[lastDist] === 0) lastDist--;
  const hdist = lastDist + 1;
  const seqLen = hlit + hdist;
  const seq = new Uint8Array(seqLen);
  seq.set(litLen.subarray(0, hlit), 0);
  seq.set(distLen.subarray(0, hdist), hlit);
  const clFreq = new Int32Array(19);
  // First pass: count cl frequencies (same RLE as dynamicBlockBits).
  let i = 0;
  while (i < seqLen) {
    const v = seq[i];
    let run = 1;
    while (i + run < seqLen && seq[i + run] === v) run++;
    if (v === 0) {
      let r = run;
      while (r >= 11) {
        const take = Math.min(r, 138);
        clFreq[18]++;
        r -= take;
      }
      if (r >= 3) {
        clFreq[17]++;
        r = 0;
      }
      while (r > 0) {
        clFreq[0]++;
        r--;
      }
    } else {
      clFreq[v]++;
      let r = run - 1;
      while (r >= 3) {
        const take = Math.min(r, 6);
        clFreq[16]++;
        r -= take;
      }
      while (r > 0) {
        clFreq[v]++;
        r--;
      }
    }
    i += run;
  }
  const clLen = huffmanLengths(clFreq, 7);
  const clCode = canonicalCodes(clLen);
  let hclen = 19;
  while (hclen > 4 && clLen[CL_ORDER[hclen - 1]] === 0) hclen--;
  w.write(hlit - 257, 5);
  w.write(hdist - 1, 5);
  w.write(hclen - 4, 4);
  for (let k = 0; k < hclen; k++) w.write(clLen[CL_ORDER[k]], 3);
  // Second pass: emit the RLE symbols.
  i = 0;
  while (i < seqLen) {
    const v = seq[i];
    let run = 1;
    while (i + run < seqLen && seq[i + run] === v) run++;
    if (v === 0) {
      let r = run;
      while (r >= 11) {
        const take = Math.min(r, 138);
        w.write(clCode.rev[18], clLen[18]);
        w.write(take - 11, 7);
        r -= take;
      }
      if (r >= 3) {
        w.write(clCode.rev[17], clLen[17]);
        w.write(r - 3, 3);
        r = 0;
      }
      while (r > 0) {
        w.write(clCode.rev[0], clLen[0]);
        r--;
      }
    } else {
      w.write(clCode.rev[v], clLen[v]);
      let r = run - 1;
      while (r >= 3) {
        const take = Math.min(r, 6);
        w.write(clCode.rev[16], clLen[16]);
        w.write(take - 3, 2);
        r -= take;
      }
      while (r > 0) {
        w.write(clCode.rev[v], clLen[v]);
        r--;
      }
    }
    i += run;
  }
  const litCode = canonicalCodes(litLen);
  const distCode = canonicalCodes(distLen);
  for (let k = s; k < e; k++) {
    if (items.isMatch[k] === 0) {
      const b = items.lit[k];
      w.write(litCode.rev[b], litLen[b]);
    } else {
      const l = items.len[k];
      const d = items.dist[k];
      const ls = LEN_SYM[l];
      w.write(litCode.rev[ls], litLen[ls]);
      w.write(l - LEN_BASE[ls - 257], LEN_EXTRA[ls - 257]);
      const ds = DIST_SYM[d];
      w.write(distCode.rev[ds], distLen[ds]);
      w.write(d - DIST_BASE[ds], DIST_EXTRA[ds]);
    }
  }
  w.write(litCode.rev[256], litLen[256]);
}

function writeFixedBlock(w: BitWriter, items: Items, s: number, e: number, isLast: boolean): void {
  w.write(isLast ? 1 : 0, 1);
  w.write(1, 2);
  const litLen = new Uint8Array(288);
  for (let i = 0; i < 288; i++) litLen[i] = fixedLitLen(i);
  const distLen = new Uint8Array(30);
  distLen.fill(5);
  const litCode = canonicalCodes(litLen);
  const distCode = canonicalCodes(distLen);
  for (let k = s; k < e; k++) {
    if (items.isMatch[k] === 0) {
      const b = items.lit[k];
      w.write(litCode.rev[b], litLen[b]);
    } else {
      const l = items.len[k];
      const d = items.dist[k];
      const ls = LEN_SYM[l];
      w.write(litCode.rev[ls], litLen[ls]);
      w.write(l - LEN_BASE[ls - 257], LEN_EXTRA[ls - 257]);
      const ds = DIST_SYM[d];
      w.write(distCode.rev[ds], 5);
      w.write(d - DIST_BASE[ds], DIST_EXTRA[ds]);
    }
  }
  w.write(litCode.rev[256], litLen[256]);
}

// Module-level DP scratch for shortestPath, reused across passes/images
// (0a). Grown only, never shrunk; sizes depend only on input lengths, so
// deterministic. Per call: head is filled with -1 and dp with INF; prev
// needs no fill (chain links are only followed from head, which holds only
// positions inserted in this call, whose prev was set in this call);
// prevPos/prevLen/prevDist are only read for reached positions, which were
// set when dp was updated.
let spCap = 0;
let spHashCap = 0;
let spHead = new Int32Array(0);
let spPrev = new Int32Array(0);
let spDp = new Int32Array(0);
let spPrevPos = new Int32Array(0);
let spPrevLen = new Uint16Array(0);
let spPrevDist = new Int32Array(0);
// 4-byte multiplicative (Fibonacci) hash for match finding (#3). b3 is 0
// when i+3 is past the end, so the insert and search sites agree.
function hashPos(data: Uint8Array, i: number, n: number): number {
  const b3 = i + 3 < n ? data[i + 3] : 0;
  const w = data[i] | (data[i + 1] << 8) | (data[i + 2] << 16) | (b3 << 24);
  return (Math.imul(w, 0x9e3779b1) >>> 15) & 0x1ffff;
}

// Frontier scratch for shortestPath (length/distance pairs, ascending in
// both; at most 6 collected during the walk plus the longest match).
const spFL = new Int32Array(8);
const spFD = new Int32Array(8);

function spEnsure(n: number, hashSize: number): void {
  if (n + 1 > spCap) {
    spCap = n + 1;
    spPrev = new Int32Array(n);
    spDp = new Int32Array(n + 1);
    spPrevPos = new Int32Array(n + 1);
    spPrevLen = new Uint16Array(n + 1);
    spPrevDist = new Int32Array(n + 1);
  }
  if (hashSize > spHashCap) {
    spHashCap = hashSize;
    spHead = new Int32Array(hashSize);
  }
}

// Shortest-path optimal parsing of `data` under the given per-symbol costs.
// Returns the item sequence (literals and matches). When `frontier` is
// true the full Pareto-frontier length loop runs (all lengths to the longest
// match); otherwise the cheap two-pair loop (3..64 + full length) runs — the
// frontier loop is ~3x the DP time, so it runs only on the final pass, whose
// items are the ones actually encoded.
function shortestPath(
  data: Uint8Array,
  litCost: Int32Array,
  lenCost: Int32Array,
  distCost: Int32Array,
  frontier: boolean,
  chainCap: number,
): Items {
  const n = data.length;
  const HASH_SIZE = 1 << 17;
  spEnsure(n, HASH_SIZE);
  const head = spHead;
  const prev = spPrev;
  head.fill(-1);
  // Chains are built incrementally: position i is inserted only after its own
  // DP step, so a match search at i sees only positions < i (a match may
  // never reference the current or a future position).
  const dv = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const matchLenAt = (a: number, b: number, max: number): number => {
    max = Math.min(max, n - a, n - b);
    let l = 0;
    while (l + 4 <= max) {
      if (dv.getUint32(a + l) !== dv.getUint32(b + l)) break;
      l += 4;
    }
    while (l < max && data[a + l] === data[b + l]) l++;
    return l;
  };
  const INF = 0x3fffffff;
  const dp = spDp;
  const prevPos = spPrevPos;
  const prevLen = spPrevLen;
  const prevDist = spPrevDist;
  dp.fill(INF);
  dp[0] = 0;
  for (let i = 0; i < n; i++) {
    const base = dp[i];
    if (base !== INF) {
      const lc = base + litCost[data[i]];
      if (lc < dp[i + 1]) {
        dp[i + 1] = lc;
        prevPos[i + 1] = i;
        prevLen[i + 1] = 0;
      }
      if (i + 3 <= n) {
        const h = hashPos(data, i, n);
        let cand = head[h];
        let bestLen = 0;
        let bestDist = 0;
        let nearLen = 0;
        let nearDist = 0;
        let count = 0;
        let fCount = 0;
        const maxLen = Math.min(258, n - i);
        while (cand >= 0 && count < chainCap) {
          const dist = i - cand;
          if (dist > 32768) break;
          if (data[cand] === data[i] && data[cand + 1] === data[i + 1] && data[cand + 2] === data[i + 2]) {
            if (bestLen < maxLen && cand + bestLen < n && data[cand + bestLen] === data[i + bestLen]) {
              const l = matchLenAt(cand, i, maxLen);
              if (l > bestLen) {
                bestLen = l;
                bestDist = dist;
                if (fCount < 6) {
                  spFL[fCount] = l;
                  spFD[fCount] = dist;
                  fCount++;
                }
              }
              if (dist <= 256 && l > nearLen) {
                nearLen = l;
                nearDist = dist;
              }
            } else if (bestLen === 0) {
              // First verified candidate: its full length may still beat nothing.
              const l = matchLenAt(cand, i, maxLen);
              if (l > bestLen) {
                bestLen = l;
                bestDist = dist;
                if (fCount < 6) {
                  spFL[fCount] = l;
                  spFD[fCount] = dist;
                  fCount++;
                }
              }
              if (dist <= 256 && l > nearLen) {
                nearLen = l;
                nearDist = dist;
              }
            }
          }
          if (bestLen >= 128) break;
          cand = prev[cand];
          count++;
        }
        if (frontier) {
          // The frontier cap may have cut the longest match; make sure it is
          // represented (it is the pair the old code always considered).
          if (bestLen >= 3 && (fCount === 0 || spFL[fCount - 1] < bestLen)) {
            spFL[fCount] = bestLen;
            spFD[fCount] = bestDist;
            fCount++;
          }
          // One length loop over the frontier ranges (#1 + #2): pair k covers
          // lengths (prevL, fL[k]] at distance fD[k]. Per-length costs are
          // <= the old two-pair costs everywhere, so the DP can only improve
          // under its own cost model.
          let prevL = 2;
          for (let k = 0; k < fCount; k++) {
            const L = spFL[k];
            const dc = distCost[spFD[k]];
            const upto = Math.min(L, n - i);
            for (let l = prevL + 1; l <= upto; l++) {
              const c = base + lenCost[l] + dc;
              if (c < dp[i + l]) {
                dp[i + l] = c;
                prevPos[i + l] = i;
                prevLen[i + l] = l;
                prevDist[i + l] = spFD[k];
              }
            }
            if (L > prevL) prevL = L;
          }
        } else {
          const consider = (L: number, D: number): void => {
            if (L < 3) return;
            const dc = distCost[D];
            const upto = Math.min(L, n - i, 64);
            for (let l = 3; l <= upto; l++) {
              const c = base + lenCost[l] + dc;
              if (c < dp[i + l]) {
                dp[i + l] = c;
                prevPos[i + l] = i;
                prevLen[i + l] = l;
                prevDist[i + l] = D;
              }
            }
            const full = Math.min(L, n - i);
            if (full > 64) {
              const c = base + lenCost[full] + dc;
              if (c < dp[i + full]) {
                dp[i + full] = c;
                prevPos[i + full] = i;
                prevLen[i + full] = full;
                prevDist[i + full] = D;
              }
            }
          };
          consider(bestLen, bestDist);
          if (nearDist !== 0 && nearDist !== bestDist) consider(nearLen, nearDist);
        }
      }
    }
    if (i + 2 < n) {
      const h = hashPos(data, i, n);
      prev[i] = head[h];
      head[h] = i;
    }
  }
  // Backtrack: count items first, then allocate the output at exactly
  // that size (no reverse JS arrays, no oversized buffers).
  let count = 0;
  let pos = n;
  while (pos > 0) {
    count++;
    pos = prevPos[pos];
  }
  const isMatch = new Uint8Array(count);
  const lit = new Uint8Array(count);
  const len = new Uint16Array(count);
  const dist = new Int32Array(count);
  pos = n;
  let k = count;
  while (pos > 0) {
    const p = prevPos[pos];
    const l = prevLen[pos];
    k--;
    if (l === 0) {
      isMatch[k] = 0;
      lit[k] = data[p];
    } else {
      isMatch[k] = 1;
      len[k] = l;
      dist[k] = prevDist[pos];
    }
    pos = p;
  }
  return { count, isMatch, lit, len, dist };
}

// Exact dynamic-block bits for items[s..e) with its own Huffman tables.
function exactDynBits(items: Items, s: number, e: number): number {
  const f = itemFreq(items, s, e);
  const ll = huffmanLengths(f.litFreq, 15);
  const dl = huffmanLengths(f.distFreq, 15);
  return dynamicBlockBits(items, s, e, ll, dl);
}

// Content-aware block splitting (#4): recursive bisection. At each node,
// try split points (spaced >= 256 items apart, at most 16 per node) and keep
// the best split only if the two halves' exact dynamic costs beat the whole.
// Depth is capped at 3, so at most 8 blocks. Deterministic: fixed candidate
// grid (a function of s and e only) and strict < for keeping a split.
// (Note: a prefix-sum "cheap model" with global tables cannot rank splits —
// with one global table the data cost is split-independent, so splits only
// add header cost and the model always picks one block. Exact evaluation is
// the only correct ranker here; the layout loop below re-verifies with the
// same exact cost, so a bad split can never be chosen.)
function splitSearch(items: Items, s: number, e: number, depth: number): number[] {
  if (depth >= 4 || e - s < 1024) return [];
  const whole = exactDynBits(items, s, e);
  const span = e - s;
  const step = Math.max(256, Math.floor(span / 16));
  let bestC = -1;
  let bestCost = whole;
  for (let c = s + step; c < e; c += step) {
    const cost = exactDynBits(items, s, c) + exactDynBits(items, c, e);
    if (cost < bestCost) {
      bestCost = cost;
      bestC = c;
    }
  }
  if (bestC < 0) return [];
  return [...splitSearch(items, s, bestC, depth + 1), bestC, ...splitSearch(items, bestC, e, depth + 1)];
}

// Optimal-parsing deflate of `data`, returned as a zlib stream. Two DP
// passes: fixed-Huffman costs, then dynamic-Huffman costs from the first
// pass. With `extraPass`, a third DP pass re-parses with costs from the
// second pass's items. The winner among single / split dynamic blocks and a
// fixed block is encoded; the caller keeps whichever of this and node:zlib
// is smaller.
function optimalDeflate(data: Uint8Array, extraPass = false): Uint8Array {
  const n = data.length;
  const litCost = new Int32Array(288);
  const lenCost = new Int32Array(259);
  const distCost = new Int32Array(32769);
  const setCosts = (litLen: Uint8Array, distLen: Uint8Array): void => {
    for (let s = 0; s < 288; s++) litCost[s] = litLen[s];
    for (let l = 3; l <= 258; l++) lenCost[l] = litLen[LEN_SYM[l]] + LEN_SYM_EXTRA[l];
    for (let d = 1; d <= 32768; d++) distCost[d] = distLen[DIST_SYM[d]] + DIST_SYM_EXTRA[d];
  };
  const fixedLit = new Uint8Array(288);
  for (let s = 0; s < 288; s++) fixedLit[s] = fixedLitLen(s);
  const fixedDist = new Uint8Array(30);
  fixedDist.fill(5);
  setCosts(fixedLit, fixedDist);
  // Pass 1 only builds frequency tables for the next pass's cost model, so
  // it runs with a short chain cap (cheap); the final passes use the full cap.
  let items = shortestPath(data, litCost, lenCost, distCost, false, 32);
  {
    const { litFreq, distFreq } = itemFreq(items, 0, items.count);
    const dynLit = huffmanLengths(litFreq, 15);
    const dynDist = huffmanLengths(distFreq, 15);
    setCosts(dynLit, dynDist);
    items = shortestPath(data, litCost, lenCost, distCost, !extraPass, 160);
  }
  if (extraPass) {
    const { litFreq, distFreq } = itemFreq(items, 0, items.count);
    const dynLit = huffmanLengths(litFreq, 15);
    const dynDist = huffmanLengths(distFreq, 15);
    setCosts(dynLit, dynDist);
    items = shortestPath(data, litCost, lenCost, distCost, true, 160);
  }
  // Choose the cheapest block layout by exact bit cost.
  const m = items.count;
  const layouts: Array<{ kind: string; splits: number[] }> = [
    { kind: 'dyn', splits: [0, m] },
    { kind: 'dyn', splits: [0, (m / 2) | 0, m] },
    { kind: 'dyn', splits: [0, (m / 4) | 0, (m / 2) | 0, ((3 * m) / 4) | 0, m] },
    { kind: 'fix', splits: [0, m] },
  ];
  {
    const found = splitSearch(items, 0, m, 0);
    if (found.length > 0) layouts.push({ kind: 'dyn', splits: [0, ...found, m] });
  }
  let bestBits = Infinity;
  let bestLayout = layouts[0];
  for (const layout of layouts) {
    let bits = 0;
    if (layout.kind === 'fix') {
      bits = fixedBlockBits(items, 0, m);
    } else {
      for (let s = 0; s + 1 < layout.splits.length; s++) {
        const a = layout.splits[s];
        const b = layout.splits[s + 1];
        if (b <= a) continue;
        const f = itemFreq(items, a, b);
        const ll = huffmanLengths(f.litFreq, 15);
        const dl = huffmanLengths(f.distFreq, 15);
        bits += dynamicBlockBits(items, a, b, ll, dl);
      }
    }
    if (bits < bestBits) {
      bestBits = bits;
      bestLayout = layout;
    }
  }
  const w = new BitWriter();
  if (bestLayout.kind === 'fix') {
    writeFixedBlock(w, items, 0, m, true);
  } else {
    for (let s = 0; s + 1 < bestLayout.splits.length; s++) {
      const a = bestLayout.splits[s];
      const b = bestLayout.splits[s + 1];
      if (b <= a) continue;
      const f = itemFreq(items, a, b);
      const ll = huffmanLengths(f.litFreq, 15);
      const dl = huffmanLengths(f.distFreq, 15);
      writeDynamicBlock(w, items, a, b, ll, dl, s + 2 === bestLayout.splits.length);
    }
  }
  const deflate = w.finish();
  const out = new Uint8Array(2 + deflate.length + 4);
  out[0] = 0x78;
  out[1] = 0x9c;
  out.set(deflate, 2);
  const ad = adler32(data);
  out[2 + deflate.length] = (ad >>> 24) & 0xff;
  out[2 + deflate.length + 1] = (ad >>> 16) & 0xff;
  out[2 + deflate.length + 2] = (ad >>> 8) & 0xff;
  out[2 + deflate.length + 3] = ad & 0xff;
  return out;
}

// ---------------------------------------------------------------- analyse
interface Analysis {
  unique: number; // capped at 257: >256 means "too many for a palette"
  counts: Map<number, number> | null;
  firstSeen: Map<number, number> | null;
  allOpaque: boolean;
  allGrey: boolean;
  partialAlpha: boolean;
  transRgb: number; // single RGB value used by fully-transparent pixels, else -1
  transGrey: number; // single grey value used by fully-transparent pixels, else -1
}

function analyse(rgba: Uint8Array, width: number, height: number): Analysis {
  const n = width * height;
  const counts = new Map<number, number>();
  const firstSeen = new Map<number, number>();
  let allOpaque = true;
  let allGrey = true;
  let partialAlpha = false;
  let transRgb = -1;
  let transRgbMany = false;
  let transGrey = -1;
  let transGreyMany = false;
  for (let i = 0, d = 0; i < n; i++, d += 4) {
    const r = rgba[d];
    const g = rgba[d + 1];
    const b = rgba[d + 2];
    const a = rgba[d + 3];
    if (a !== 255) allOpaque = false;
    if (r !== g || g !== b) allGrey = false;
    if (a !== 0 && a !== 255) partialAlpha = true;
    if (a === 0) {
      const rgb = (r << 16) | (g << 8) | b;
      if (transRgb === -1) transRgb = rgb;
      else if (transRgb !== rgb) transRgbMany = true;
      if (allGrey) {
        // Grey-ness is only known at the end; record grey too and validate later.
        if (transGrey === -1) transGrey = r;
        else if (transGrey !== r) transGreyMany = true;
      }
    }
    if (counts.size <= 256) {
      const key = ((r << 24) | (g << 16) | (b << 8) | a) >>> 0;
      const c = counts.get(key);
      if (c === undefined) {
        counts.set(key, 1);
        firstSeen.set(key, i);
      } else {
        counts.set(key, c + 1);
      }
    }
  }
  return {
    unique: counts.size > 256 ? 257 : counts.size,
    counts: counts.size > 256 ? null : counts,
    firstSeen: counts.size > 256 ? null : firstSeen,
    allOpaque,
    allGrey,
    partialAlpha,
    transRgb: transRgbMany ? -1 : transRgb,
    transGrey: transGreyMany || !allGrey ? -1 : transGrey,
  };
}

// ---------------------------------------------------------------- forms
interface Form {
  colourType: number;
  bpp: number;
  samples: Uint8Array;
  plte: Uint8Array | null;
  trns: Uint8Array | null;
}

function buildPalette(rgba: Uint8Array, width: number, height: number, a: Analysis, byLuminance: boolean): Form {
  const counts = a.counts!;
  const firstSeen = a.firstSeen!;
  const keys = [...counts.keys()];
  const luma = (key: number): number => {
    const r = (key >>> 24) & 0xff;
    const g = (key >>> 16) & 0xff;
    const b = (key >>> 8) & 0xff;
    return 299 * r + 587 * g + 114 * b;
  };
  keys.sort((x, y) => {
    const ax = (x & 0xff) === 255 ? 1 : 0;
    const ay = (y & 0xff) === 255 ? 1 : 0;
    if (ax !== ay) return ax - ay;
    if (byLuminance) {
      const d = luma(x) - luma(y);
      if (d !== 0) return d;
    } else {
      const d = counts.get(y)! - counts.get(x)!;
      if (d !== 0) return d;
    }
    return firstSeen.get(x)! - firstSeen.get(y)!;
  });
  const index = new Map<number, number>();
  const plte = new Uint8Array(keys.length * 3);
  const alphas: number[] = [];
  let trnsLen = 0;
  for (let e = 0; e < keys.length; e++) {
    const key = keys[e];
    index.set(key, e);
    plte[e * 3] = (key >>> 24) & 0xff;
    plte[e * 3 + 1] = (key >>> 16) & 0xff;
    plte[e * 3 + 2] = (key >>> 8) & 0xff;
    const al = key & 0xff;
    alphas.push(al);
    if (al < 255) trnsLen = e + 1;
  }
  const trns = trnsLen > 0 ? Uint8Array.from(alphas.slice(0, trnsLen)) : null;
  const n = width * height;
  const samples = new Uint8Array(n);
  for (let i = 0, d = 0; i < n; i++, d += 4) {
    const key = ((rgba[d] << 24) | (rgba[d + 1] << 16) | (rgba[d + 2] << 8) | rgba[d + 3]) >>> 0;
    samples[i] = index.get(key)!;
  }
  return { colourType: 3, bpp: 1, samples, plte, trns };
}

function buildGrey(rgba: Uint8Array, width: number, height: number, withAlpha: boolean): Form {
  const n = width * height;
  const samples = withAlpha ? new Uint8Array(n * 2) : new Uint8Array(n);
  for (let i = 0, d = 0; i < n; i++, d += 4) {
    if (withAlpha) {
      samples[i * 2] = rgba[d];
      samples[i * 2 + 1] = rgba[d + 3];
    } else {
      samples[i] = rgba[d];
    }
  }
  return { colourType: withAlpha ? 4 : 0, bpp: withAlpha ? 2 : 1, samples, plte: null, trns: null };
}

function buildGreyKey(rgba: Uint8Array, width: number, height: number, keyGrey: number): Form {
  const n = width * height;
  const samples = new Uint8Array(n);
  for (let i = 0, d = 0; i < n; i++, d += 4) samples[i] = rgba[d];
  const trns = new Uint8Array([0, keyGrey]);
  return { colourType: 0, bpp: 1, samples, plte: null, trns };
}

function buildRgb(rgba: Uint8Array, width: number, height: number): Form {
  const n = width * height;
  const samples = new Uint8Array(n * 3);
  for (let i = 0, s = 0, d = 0; i < n; i++, s += 3, d += 4) {
    samples[s] = rgba[d];
    samples[s + 1] = rgba[d + 1];
    samples[s + 2] = rgba[d + 2];
  }
  return { colourType: 2, bpp: 3, samples, plte: null, trns: null };
}

function buildRgbKey(rgba: Uint8Array, width: number, height: number, keyRgb: number): Form {
  const form = buildRgb(rgba, width, height);
  const trns = new Uint8Array([0, (keyRgb >> 16) & 0xff, 0, (keyRgb >> 8) & 0xff, 0, keyRgb & 0xff]);
  form.trns = trns;
  return form;
}

function buildRgba(rgba: Uint8Array): Form {
  return { colourType: 6, bpp: 4, samples: rgba, plte: null, trns: null };
}

// A tRNS-key form is valid only when no opaque pixel uses the key value.
function opaqueUsesRgb(rgba: Uint8Array, keyRgb: number): boolean {
  for (let d = 0; d < rgba.length; d += 4) {
    if (rgba[d + 3] === 255 && ((rgba[d] << 16) | (rgba[d + 1] << 8) | rgba[d + 2]) === keyRgb) return true;
  }
  return false;
}

function opaqueUsesGrey(rgba: Uint8Array, keyGrey: number): boolean {
  for (let d = 0; d < rgba.length; d += 4) {
    if (rgba[d + 3] === 255 && rgba[d] === keyGrey) return true;
  }
  return false;
}

function buildForms(rgba: Uint8Array, width: number, height: number, a: Analysis): Form[] {
  const forms: Form[] = [];
  if (a.unique <= 256) {
    // Palette images: palette forms plus, when the pixels are grey, the
    // grey forms (no PLTE overhead) — the screen decides which wins.
    forms.push(buildPalette(rgba, width, height, a, false));
    forms.push(buildPalette(rgba, width, height, a, true));
    if (a.allGrey) {
      if (a.allOpaque) {
        forms.push(buildGrey(rgba, width, height, false));
      } else if (!a.partialAlpha && a.transGrey >= 0 && !opaqueUsesGrey(rgba, a.transGrey)) {
        forms.push(buildGreyKey(rgba, width, height, a.transGrey));
        forms.push(buildGrey(rgba, width, height, true));
      } else {
        forms.push(buildGrey(rgba, width, height, true));
      }
    }
    return forms;
  }
  if (a.allGrey) {
    if (a.allOpaque) {
      forms.push(buildGrey(rgba, width, height, false));
    } else if (!a.partialAlpha && a.transGrey >= 0 && !opaqueUsesGrey(rgba, a.transGrey)) {
      forms.push(buildGreyKey(rgba, width, height, a.transGrey));
      forms.push(buildGrey(rgba, width, height, true));
    } else {
      forms.push(buildGrey(rgba, width, height, true));
    }
    return forms;
  }
  if (a.allOpaque) {
    forms.push(buildRgb(rgba, width, height));
    return forms;
  }
  if (!a.partialAlpha && a.transRgb >= 0 && !opaqueUsesRgb(rgba, a.transRgb)) {
    forms.push(buildRgbKey(rgba, width, height, a.transRgb));
  }
  forms.push(buildRgba(rgba));
  return forms;
}

// ---------------------------------------------------------------- screen
const FILTER_CHOICES = [0, 1, 2, 3, 4, 5, 6, 7];

function chunkOverhead(form: Form): number {
  let overhead = 0;
  if (form.plte !== null) overhead += 12 + form.plte.length;
  if (form.trns !== null) overhead += 12 + form.trns.length;
  return overhead;
}

// Third DP pass is run only when the level-9 deflate of the winning
// filtered stream is at least this large (a fixed byte threshold per image;
// never a wall-clock decision). Large streams have the most to gain.
const THIRD_PASS_MIN_Z9 = 100000;

function encodeForm(form: Form, width: number, height: number, raw: Uint8Array): Uint8Array {
  const tries: Uint8Array[] = [];
  tries.push(deflateSync(raw, { level: 9 }));
  tries.push(deflateSync(raw, { level: 9, strategy: zlibConstants.Z_FILTERED }));
  tries.push(deflateSync(raw, { level: 6 }));
  tries.push(deflateSync(raw, { level: 9, memLevel: 9 }));
  tries.push(deflateSync(raw, { level: 9, strategy: zlibConstants.Z_RLE }));
  tries.push(deflateSync(raw, { level: 9, strategy: zlibConstants.Z_HUFFMAN_ONLY }));
  try {
    tries.push(optimalDeflate(raw, tries[0].length >= THIRD_PASS_MIN_Z9));
  } catch {
    // Never let the optimal encoder fail the entry: zlib already covers it.
  }
  let best = tries[0];
  for (const t of tries) if (t.length < best.length) best = t;
  const chunks: Array<[string, Uint8Array]> = [['IHDR', ihdrOf(width, height, form.colourType)]];
  if (form.plte !== null) chunks.push(['PLTE', form.plte]);
  if (form.trns !== null) chunks.push(['tRNS', form.trns]);
  chunks.push(['IDAT', best]);
  chunks.push(['IEND', new Uint8Array(0)]);
  return pngOf(chunks);
}

function squeeze(image: Decoded): Uint8Array {
  const { rgba, width, height } = image;
  const a = analyse(rgba, width, height);
  const forms = buildForms(rgba, width, height, a);
  let bestTotal = Infinity;
  let bestForm: Form | null = null;
  let bestRaw: Uint8Array | null = null;
  // Screen choices 0-6 for all forms first; the brute choice (7) is run
  // only on the best form afterwards (0b) — it dominates screen cost.
  for (const form of forms) {
    const overhead = chunkOverhead(form);
    for (let c = 0; c <= 6; c++) {
      const raw = filterImage(form.samples, width, height, form.bpp, c);
      const z = deflateSync(raw, { level: 6, memLevel: 8 });
      const total = z.length + overhead;
      if (total < bestTotal) {
        bestTotal = total;
        bestForm = form;
        bestRaw = raw;
      }
    }
  }
  {
    const form = bestForm!;
    const raw = filterImage(form.samples, width, height, form.bpp, 7);
    const z = deflateSync(raw, { level: 6, memLevel: 8 });
    if (z.length + chunkOverhead(form) < bestTotal) {
      bestTotal = z.length + chunkOverhead(form);
      bestRaw = raw;
    }
  }
  return encodeForm(bestForm!, width, height, bestRaw!);
}

const I = process.env.MAKEFUN_INPUT_DIR ?? '/input';
const O = process.env.MAKEFUN_OUTPUT_DIR ?? '/output';
for (const id of readdirSync(I).sort()) {
  const image = decodePng(new Uint8Array(readFileSync(join(I, id, 'image.png'))));
  mkdirSync(join(O, id), { recursive: true });
  writeFileSync(join(O, id, 'image.png'), squeeze(image));
}
