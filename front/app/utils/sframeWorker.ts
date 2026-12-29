import { decryptSFrame, deriveFrameKey, encryptSFrame, parseHeader } from "./sframe";

type Frame = { data: ArrayBuffer; type?: string };
type Options = { operation: "send" | "receive"; kind: string; peer: string };
type FrameKey = Awaited<ReturnType<typeof deriveFrameKey>>;
type WorkerScope = {
  onrtctransform: (event: { transformer: { options: Options; readable: ReadableStream<Frame>; writable: WritableStream<Frame> } }) => void;
  onmessage: (event: MessageEvent<{ sender: string; base: Uint8Array<ArrayBuffer> }>) => void;
};

const scope = self as unknown as WorkerScope;
const secrets = new Map<string, Uint8Array<ArrayBuffer>>();
const keys = new Map<string, Promise<FrameKey>>();
scope.onmessage = ({ data }) => {
  secrets.set(data.sender, data.base);
  for (const id of keys.keys()) if (id.startsWith(data.sender + ":")) keys.delete(id);
};

function keyFor(peer: string, kid: bigint) {
  const id = peer + ":" + kid;
  const base = secrets.get(peer) ?? secrets.get("conference");
  if (!base) return;
  if (!keys.has(id)) {
    if (keys.size > 256) keys.delete(keys.keys().next().value!);
    keys.set(id, deriveFrameKey(base, kid));

  }
  return keys.get(id);
}

scope.onrtctransform = ({ transformer }) => {
  const { operation, kind, peer } = transformer.options;
  const kid = new DataView(crypto.getRandomValues(new Uint8Array(8)).buffer).getBigUint64(0);
  let counter = 0n;
  const received = new Map<bigint, bigint>();
  const stream = new TransformStream<Frame, Frame>({
    async transform(frame, output) {
      const data = new Uint8Array(frame.data);
      // VP8 needs its uncompressed header for packetization. Include it in authenticated metadata.
      const offset = kind === "audio" ? 0 : data[0]! & 1 ? 3 : 10;
      const metadata = data.slice(0, offset);
      const body = data.subarray(offset);
      try {
        let processed: Uint8Array;
        if (operation === "send") {
          const key = await keyFor(peer, kid);
          if (!key) return;
          processed = await encryptSFrame(key, counter++, body, metadata);
        } else {
          const header = parseHeader(body);
          const key = await keyFor(peer, header.kid);
          if (!key || header.ctr <= (received.get(header.kid) ?? -1n)) return;
          processed = await decryptSFrame(key, body, metadata);
          received.set(header.kid, header.ctr);
          if (received.size > 32) received.delete(received.keys().next().value!);
        }
        const result = new Uint8Array(metadata.length + processed.length);
        result.set(metadata);
        result.set(processed, metadata.length);
        frame.data = result.buffer;
        output.enqueue(frame);
      } catch {
        // A missing key, invalid tag or malformed frame is never passed through as plaintext.
      }
    },
  });
  transformer.readable.pipeThrough(stream).pipeTo(transformer.writable).catch(() => {});
};
