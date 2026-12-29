import { expect, it } from "vitest";
import { decryptSFrame, deriveFrameKey, encryptSFrame, header, parseHeader } from "./sframe";

it("matches RFC 9605 Appendix C AES_256_GCM_SHA512_128", async () => {
  const key = await deriveFrameKey(Uint8Array.from({ length: 16 }, (_, i) => i), 0x123n);
  const metadata = new TextEncoder().encode("IETF SFrame WG");
  const plain = new TextEncoder().encode("draft-ietf-sframe-enc");
  const encrypted = await encryptSFrame(key, 0x4567n, plain, metadata);
  expect(Array.from(encrypted, b => b.toString(16).padStart(2, "0")).join("")).toBe("990123456794f509d36e9beacb0e261d99c7d1e972f1fed787d4049f17ca21353c1cc24d56ceabced279");
  expect(await decryptSFrame(key, encrypted, metadata)).toEqual(plain);
  await expect(decryptSFrame(key, encrypted)).rejects.toThrow();
});

it("round-trips extended and inline fields", () => {
  for (const n of [0n, 7n, 8n, 255n, 256n, 0xffffffffffffffffn]) {
    const prefix = header(n, n);
    expect(parseHeader(new Uint8Array([...prefix, ...new Uint8Array(16)]))).toEqual({ kid: n, ctr: n, offset: prefix.length });
  }
});
