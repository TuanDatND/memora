import { useEffect, useRef } from "react";
import { SAMPLE_DOCS } from "../data/sampleDocs";
import { DocumentCardContent } from "./DocumentCard";

const COLORS = [
  "#FF4A12",
  "#FF5A1F",
  "#FF6B2C",
  "#FF8A3D",
  "#FFB06A",
  "#FFD9B5",
  "#FFF3E6",
];

function hash(a: number, b: number, c: number): number {
  let h = (a * 374761393 + b * 668265263 + c * 2147483647) | 0;
  h = (h ^ (h >>> 13)) * 1274126177 | 0;
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
}

interface Spark {
  x: number;
  y: number;
  vx: number;
  vy: number;
  s: number;
  life: number;
  c: string;
}

export function ScannerBelt() {
  const stageMeasureRef = useRef<HTMLDivElement | null>(null);
  const beltRef = useRef<HTMLDivElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const numRef = useRef<HTMLSpanElement | null>(null);
  const pctRef = useRef<HTMLSpanElement | null>(null);
  const cardRefs = useRef<(HTMLDivElement | null)[]>([]);
  const codeRefs = useRef<(HTMLDivElement | null)[]>([]);

  useEffect(() => {
    const belt = beltRef.current;
    const cv = canvasRef.current;
    const numEl = numRef.current;
    const pctEl = pctRef.current;
    if (!belt || !cv || !numEl || !pctEl) return;

    const ctx = cv.getContext("2d");
    if (!ctx) return;

    const reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const count = SAMPLE_DOCS.length;

    let W = window.innerWidth;
    let cw = 0;
    let ch = 0;
    let gap = 0;
    const cardTop = 70;
    let Lx = W / 2;
    let dpr = Math.min(2, window.devicePixelRatio || 1);

    const measure = () => {
      const firstCard = cardRefs.current[0];
      if (!firstCard) return;
      W = window.innerWidth;
      dpr = Math.min(2, window.devicePixelRatio || 1);
      const r = firstCard.getBoundingClientRect();
      const b = belt.getBoundingClientRect();
      const stageEl = belt.parentElement;
      const gapVw = stageEl
        ? parseFloat(getComputedStyle(stageEl).getPropertyValue("--gap")) || 4.75
        : 4.75;
      cw = r.width;
      ch = r.height;
      gap = (gapVw * W) / 100;
      Lx = W / 2;

      cv.width = Math.max(1, Math.floor(W * dpr));
      cv.height = Math.max(1, Math.floor(b.height * dpr));
      cv.style.width = `${W}px`;
      cv.style.height = `${b.height}px`;
    };

    measure();
    window.addEventListener("resize", measure);

    let off = W * 0.5 - cw * 0.62;
    let vel = 0;
    let hover = 0;
    let hoverT = 0;
    let dragging = false;
    let lastX = 0;
    let lastT = 0;

    const autoSpeed = () => (reduce ? 0 : -W * 0.075);

    const onEnter = () => {
      hoverT = 1;
    };
    const onLeave = () => {
      hoverT = 0;
    };
    const onDown = (e: PointerEvent) => {
      dragging = true;
      belt.classList.add("drag");
      belt.setPointerCapture(e.pointerId);
      lastX = e.clientX;
      lastT = performance.now();
      vel = 0;
    };
    const onMove = (e: PointerEvent) => {
      if (!dragging) return;
      const now = performance.now();
      const dx = e.clientX - lastX;
      off += dx;
      vel = (dx / Math.max(8, now - lastT)) * 1000 * 0.8 + vel * 0.2;
      lastX = e.clientX;
      lastT = now;
    };
    const onEnd = () => {
      if (!dragging) return;
      dragging = false;
      belt.classList.remove("drag");
    };
    const onWheel = (e: WheelEvent) => {
      if (Math.abs(e.deltaX) > Math.abs(e.deltaY)) {
        vel -= e.deltaX * 6;
      }
    };

    belt.addEventListener("pointerenter", onEnter);
    belt.addEventListener("pointerleave", onLeave);
    belt.addEventListener("pointerdown", onDown);
    belt.addEventListener("pointermove", onMove);
    belt.addEventListener("pointerup", onEnd);
    belt.addEventListener("pointercancel", onEnd);
    window.addEventListener("wheel", onWheel, { passive: true });

    const free: Spark[] = [];
    let last = performance.now();
    let shownChunks = 0;
    let curIdx = -1;
    let rafId = 0;

    const drawFx = (ci: number, x: number, cut: number, t: number) => {
      const top = cardTop;
      const R = cw * 0.3;

      const g = ctx.createLinearGradient(Lx, 0, Lx + 150, 0);
      g.addColorStop(0, "rgba(255,96,40,.42)");
      g.addColorStop(1, "rgba(255,96,40,0)");
      ctx.fillStyle = g;
      ctx.fillRect(Lx, top, Math.min(150, x + cw - Lx), ch);

      const cell = 3;
      const g0 = Math.floor(cut / cell);
      const cols = Math.ceil(R / cell) + 1;
      const rows = Math.ceil(ch / cell);
      const step = reduce ? 0 : Math.floor(t * 9);

      for (let j = 0; j < cols; j++) {
        const gx = g0 + j;
        const sx = x + gx * cell;
        const d = sx - Lx;
        if (d < -1 || sx > x + cw) continue;
        const p = Math.pow(Math.max(0, 1 - d / R), 1.7);

        for (let r = -5; r < rows + 5; r++) {
          const out = r < 0 || r >= rows;
          const pr = out
            ? p * 0.16 * (1 - Math.min(5, r < 0 ? -r : r - rows + 1) / 6)
            : p * 0.92;
          const h = hash(gx, r, ci);
          if (h > pr) continue;
          if (!reduce && hash(gx, r, step + 97) < 0.22) continue;
          const h2 = hash(r, gx, ci + 31);
          ctx.fillStyle =
            COLORS[
              d < 10
                ? 4 + Math.floor(h2 * 3)
                : Math.floor(h2 * h2 * COLORS.length)
            ];
          const sz = 1.1 + h2 * 1.7;
          ctx.fillRect(
            sx + ((h - pr / 2) / pr) * 1.6,
            top + r * cell + (h2 - 0.5) * 1.6,
            sz,
            sz
          );
        }
      }

      if (!reduce && x + cw > Lx) {
        for (let s = 0; s < 3; s++) {
          if (Math.random() < 0.7) {
            free.push({
              x: Lx + Math.random() * 30,
              y: top - 10 + Math.random() * (ch + 20),
              vx: -30 + Math.random() * 70,
              vy: -25 + Math.random() * 50,
              s: 0.8 + Math.random() * 1.8,
              life: 0.3 + Math.random() * 0.8,
              c: COLORS[Math.floor(Math.random() * COLORS.length)],
            });
          }
        }
      }
    };

    const frame = (now: number) => {
      const dt = Math.min(0.05, (now - last) / 1000);
      last = now;
      const t = now / 1000;

      hover += (hoverT - hover) * (1 - Math.exp(-dt * 4));
      if (!dragging) {
        const target = autoSpeed() * (1 - 0.65 * hover);
        vel += (target - vel) * (1 - Math.exp(-dt * 2.2));
        off += vel * dt;
      }

      const span = cw + gap;
      const period = span * count;

      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, W, cv.height / dpr);

      let activeIdx = -1;
      let activeProg = 0;

      for (let i = 0; i < count; i++) {
        const card = cardRefs.current[i];
        const code = codeRefs.current[i];
        if (!card || !code || period <= 0) continue;

        let x = off + i * span;
        x = (((x + span) % period) + period) % period - span;

        const cut = Math.max(0, Math.min(cw, Lx - x));
        const tx = `translate3d(${x}px,0,0)`;
        card.style.transform = tx;
        code.style.transform = tx;

        card.style.clipPath =
          cut > 0 ? `inset(0 0 0 ${cut}px round 0 1.6vw 1.6vw 0)` : "";
        const mask =
          cut > 0
            ? `linear-gradient(90deg,transparent ${cut}px,#000 ${cut + 26}px)`
            : "none";
        card.style.webkitMaskImage = mask;
        card.style.maskImage = mask;

        code.style.clipPath = `inset(0 ${cw - cut}px 0 0)`;
        code.style.visibility = cut > 0 ? "visible" : "hidden";

        if (cut > 0 && cut < cw) {
          activeIdx = i;
          activeProg = cut / cw;
        }
        if (cut > 0 && x + cw > Lx) {
          drawFx(i, x, cut, t);
        }
      }

      for (let k = free.length - 1; k >= 0; k--) {
        const f = free[k];
        f.life -= dt;
        if (f.life <= 0) {
          free.splice(k, 1);
          continue;
        }
        f.x += (f.vx + vel * 0.6) * dt;
        f.y += f.vy * dt;
        ctx.globalAlpha = Math.min(1, f.life * 2.2);
        ctx.fillStyle = f.c;
        ctx.fillRect(f.x, f.y, f.s, f.s);
      }
      ctx.globalAlpha = 1;

      if (activeIdx !== -1) {
        const doc = SAMPLE_DOCS[activeIdx];
        const target = Math.max(1, Math.round(doc.totalPages * activeProg));
        shownChunks += (target - shownChunks) * Math.min(1, dt * 14);
        if (activeIdx !== curIdx) {
          curIdx = activeIdx;
          pctEl.textContent = `${doc.citationCount} citations`;
          shownChunks = target;
        }
        numEl.textContent = `p. ${Math.round(shownChunks)} / ${doc.totalPages}`;
      }

      rafId = requestAnimationFrame(frame);
    };

    rafId = requestAnimationFrame(frame);

    return () => {
      cancelAnimationFrame(rafId);
      window.removeEventListener("resize", measure);
      window.removeEventListener("wheel", onWheel);
      belt.removeEventListener("pointerenter", onEnter);
      belt.removeEventListener("pointerleave", onLeave);
      belt.removeEventListener("pointerdown", onDown);
      belt.removeEventListener("pointermove", onMove);
      belt.removeEventListener("pointerup", onEnd);
      belt.removeEventListener("pointercancel", onEnd);
    };
  }, []);

  return (
    <div ref={stageMeasureRef}>
      <div
        ref={beltRef}
        className="memora-belt"
        aria-label="Documents as you upload them, and as Memora indexes them into vector chunks"
      >
        <div className="memora-codes">
          {SAMPLE_DOCS.map((doc, i) => (
            <div
              key={doc.id}
              ref={(el) => {
                codeRefs.current[i] = el;
              }}
              className="memora-code"
            >
              <div className="m-meta">{doc.metaOutput}</div>
              <div className="m-html">{doc.qaOutput}</div>
            </div>
          ))}
        </div>

        <div className="memora-cards">
          {SAMPLE_DOCS.map((doc, i) => (
            <div
              key={doc.id}
              ref={(el) => {
                cardRefs.current[i] = el;
              }}
              className={`memora-card c-${doc.id}`}
            >
              <DocumentCardContent doc={doc} />
            </div>
          ))}
        </div>

        <canvas ref={canvasRef} className="memora-fx" />
      </div>

      <div className="memora-scan" aria-hidden="true">
        <b />
        <i />
      </div>

      <div className="memora-badge" aria-live="off">
        <small>Grounded knowledge</small>
        <div className="p">
          <span ref={numRef} className="n">
            p. 1 / 142
          </span>
          <span ref={pctRef} className="q">
            2 citations
          </span>
        </div>
      </div>
    </div>
  );
}
