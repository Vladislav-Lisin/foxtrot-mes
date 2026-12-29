<script setup lang="ts">
const props = defineProps<{ still?: boolean }>();
const surface = ref<HTMLCanvasElement>();
const mode = useColorMode();
let dispose: (() => void) | undefined;

onMounted(() => {
  const canvas = surface.value!;
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  const motion = matchMedia("(prefers-reduced-motion: reduce)");
  let visible = false;
  let frame = 0;
  let last = 0;
  let phase = 0;
  const draw = () => {
    const dark = mode.value === "dark";
    const t = phase;
    const size = canvas.width;
    ctx.setTransform(size / 600, 0, 0, size / 600, size / 2, size / 2);
    ctx.clearRect(-300, -300, 600, 600);
    ctx.globalCompositeOperation = dark ? "lighter" : "source-over";
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    for (const sign of [-1, 1]) {
      const beat = t + sign * 1.7;
      const span = (sign < 0 ? .84 : 1.1) + .17 * Math.sin(beat * 1.17);
      const drift = .17 * Math.sin(beat * .81);
      ctx.save();
      ctx.rotate(drift);
      // Each strand has a separate travelling crest and a tapered pair of ends.
      for (let layer = -5; layer <= 5; layer++) {
        const path = new Path2D();
        const width = span + .055 * Math.abs(layer);
        const light = ctx.createConicGradient(sign * Math.PI / 2 - width, 0, 0);
        const arc = width / Math.PI;
        light.addColorStop(0, "transparent");
        light.addColorStop(arc * .22, dark ? "#8010e4" : "#8051cd");
        light.addColorStop(arc * (.5 + .13 * Math.sin(beat)), dark ? "#f611db" : "#ce148c");
        light.addColorStop(arc * .78, dark ? "#b120ef" : "#9346d5");
        light.addColorStop(arc, "transparent");
        ctx.strokeStyle = light;
        for (let i = 0; i <= 108; i++) {
          const u = (i / 54 - 1) * width;
          const radius = 188 + 6 * Math.sin(t * 1.6) + 7 * Math.sin(4 * u + beat)
            + layer * (3.4 * Math.sin(5 * u - beat * 1.3 + .32 * layer)
            + 2.5 * Math.cos(9 * u + beat + layer * .27)) + 2 * Math.cos(12 * u - t * 2);
          path.lineTo(radius * Math.sin(u), sign * radius * Math.cos(u));
        }
        const stroke = (weight: number, opacity: number) => {
          ctx.lineWidth = weight;
          ctx.globalAlpha = opacity;
          ctx.stroke(path);
        };
        if (layer === 0) {
          for (let k = 10; k > 0; k--) stroke(1 + k * k * .88, .011 + .046 * (1 - k / 10));
          stroke(4.5, .62);
        } else {
          stroke(8, .026);
          stroke(1.7, .23 - Math.abs(layer) * .022);
        }
      }
      ctx.restore();
    }
  };
  const tick = (now: number) => {
    if (now - last >= 1000 / 30) {
      phase += Math.min(60, now - last) * .001;
      last = now;
      draw();
    }
    frame = requestAnimationFrame(tick);
  };
  const update = () => {
    cancelAnimationFrame(frame);
    draw();
    if (visible && !props.still && !motion.matches && !document.hidden) frame = requestAnimationFrame(tick);
  };
  const observer = new IntersectionObserver(([entry]) => { visible = !!entry?.isIntersecting; update(); });
  observer.observe(canvas);
  const resize = new ResizeObserver(() => {
    const pixels = Math.min(1152, Math.max(1, Math.round(canvas.clientWidth * devicePixelRatio)));
    if (canvas.width !== pixels) { canvas.width = canvas.height = pixels; draw(); }
  });
  resize.observe(canvas);
  watch(() => mode.value, draw);
  motion.addEventListener("change", update);
  document.addEventListener("visibilitychange", update);
  dispose = () => {
    cancelAnimationFrame(frame);
    observer.disconnect();
    resize.disconnect();
    motion.removeEventListener("change", update);
    document.removeEventListener("visibilitychange", update);
  };
});
onBeforeUnmount(() => dispose?.());
</script>

<template>
  <canvas ref="surface" width="600" height="600" class="aspect-square pointer-events-none" aria-hidden="true" />
</template>

<style scoped>
canvas { filter:blur(.55px); }
canvas.panel-pulse { filter:blur(clamp(.7px,.115vw,1.8px)); }
</style>
