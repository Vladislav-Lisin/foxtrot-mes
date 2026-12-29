// RFC 9605 sections 4.3–4.5, AES_256_GCM_SHA512_128 (0x0005).
const uint = (value: bigint, size: number) => {
  const full = new Uint8Array(8);
  new DataView(full.buffer).setBigUint64(0, value);
  return full.slice(8 - size);
};
const length = (value: bigint) => Math.max(1, Math.ceil(value.toString(2).length / 8));

export function header(kid: bigint, ctr: bigint) {
  const k = length(kid);
  const c = length(ctr);
  return new Uint8Array([
    (kid < 8n ? Number(kid) << 4 : 0x80 | (k - 1) << 4) | (ctr < 8n ? Number(ctr) : 0x08 | c - 1),
    ...kid < 8n ? [] : uint(kid, k), ...ctr < 8n ? [] : uint(ctr, c),
  ]);
}

export function parseHeader(frame: Uint8Array) {
  const config = frame[0]!;
  let offset = 1;
  function read(field: number) {
    if (field < 8) return BigInt(field);
    let value = 0n;
    for (let i = 0; i <= (field & 7); i++) value = (value << 8n) | BigInt(frame[offset++]!);
    return value;
  }
  const kid = read(config >> 4);
  const ctr = read(config & 15);
  if (frame.length < offset + 16) throw new Error("Truncated SFrame");
  return { kid, ctr, offset };
}

export async function deriveFrameKey(base: Uint8Array<ArrayBuffer>, kid: bigint) {
  const secret = await crypto.subtle.importKey("raw", base, "HKDF", false, ["deriveBits"]);
  async function expand(label: string, size: number) {
    const info = new Uint8Array([...new TextEncoder().encode("SFrame 1.0 Secret " + label + " "), ...uint(kid, 8), 0, 5]);
    return crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-512", salt: new Uint8Array(), info }, secret, size);
  }
  const key = await crypto.subtle.importKey("raw", await expand("key", 256), "AES-GCM", false, ["encrypt", "decrypt"]);
  return { key, salt: new Uint8Array(await expand("salt", 96)), kid };
}

type FrameKey = Awaited<ReturnType<typeof deriveFrameKey>>;
function parameters(key: FrameKey, ctr: bigint, prefix: Uint8Array, metadata: Uint8Array) {
  const iv = key.salt.slice();
  const counter = uint(ctr, 8);
  for (let i = 0; i < 8; i++) iv[4 + i] = iv[4 + i]! ^ counter[i]!;
  return { name: "AES-GCM", iv, additionalData: new Uint8Array([...prefix, ...metadata]) };
}

export async function encryptSFrame(key: FrameKey, ctr: bigint, plain: Uint8Array<ArrayBuffer>, metadata = new Uint8Array()) {
  const prefix = header(key.kid, ctr);
  const cipher = await crypto.subtle.encrypt(parameters(key, ctr, prefix, metadata), key.key, plain);
  const result = new Uint8Array(prefix.length + cipher.byteLength);
  result.set(prefix);
  result.set(new Uint8Array(cipher), prefix.length);
  return result;
}

export async function decryptSFrame(key: FrameKey, data: Uint8Array<ArrayBuffer>, metadata = new Uint8Array()) {
  const { kid, ctr, offset } = parseHeader(data);
  if (kid !== key.kid) throw new Error("Unknown key");
  return new Uint8Array(await crypto.subtle.decrypt(parameters(key, ctr, data.subarray(0, offset), metadata), key.key, data.subarray(offset)));
}
