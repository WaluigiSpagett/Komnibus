import React, { useEffect, useRef, useState } from 'react';
import type { InkStroke } from '../core/models';

interface ApplePencilCanvasProps {
  strokes: InkStroke[];
  onChange: (next: InkStroke[]) => void;
  colorHex?: string;
  strokeWidth?: number;
  readOnly?: boolean;
  height?: number;
}

/**
 * High-precision Apple Pencil canvas using PointerEvents + getCoalescedEvents().
 * - Zero-slop dot & short-stroke capture (renders a filled circle for single taps/dots).
 * - Palm rejection: once a pen event is observed, touch events are ignored while drawing.
 */
export const ApplePencilCanvas: React.FC<ApplePencilCanvasProps> = ({
  strokes,
  onChange,
  colorHex = '#101218',
  strokeWidth = 2.6,
  readOnly = false,
  height = 140,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const activeStrokeRef = useRef<InkStroke | null>(null);
  const activePointerIdRef = useRef<number | null>(null);
  const [penSeen, setPenSeen] = useState(false);

  const redraw = (extraStroke?: InkStroke | null) => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const dpr = window.devicePixelRatio || 1;
    const w = canvas.clientWidth || 240;
    const h = canvas.clientHeight || height;
    if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
    }
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);

    const list = extraStroke ? [...strokes, extraStroke] : strokes;
    for (const s of list) {
      if (s.points.length === 0) continue;
      ctx.fillStyle = s.colorHex;
      ctx.strokeStyle = s.colorHex;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.lineWidth = s.width;

      if (s.points.length === 1) {
        const p = s.points[0];
        ctx.beginPath();
        ctx.arc(p.x * w, p.y * h, Math.max(1.8, s.width * 0.65), 0, Math.PI * 2);
        ctx.fill();
        continue;
      }

      ctx.beginPath();
      ctx.moveTo(s.points[0].x * w, s.points[0].y * h);
      for (let i = 1; i < s.points.length; i++) {
        ctx.lineTo(s.points[i].x * w, s.points[i].y * h);
      }
      ctx.stroke();
    }
  };

  useEffect(() => {
    redraw(activeStrokeRef.current);
  });

  const normalizedPoint = (e: PointerEvent | React.PointerEvent<HTMLCanvasElement>) => {
    const canvas = canvasRef.current;
    if (!canvas) return { x: 0, y: 0, p: 0.5 };
    const rect = canvas.getBoundingClientRect();
    return {
      x: Math.max(0, Math.min(1, (e.clientX - rect.left) / Math.max(1, rect.width))),
      y: Math.max(0, Math.min(1, (e.clientY - rect.top) / Math.max(1, rect.height))),
      p: e.pressure || 0.5,
    };
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (readOnly) return;
    if (e.pointerType === 'pen') {
      setPenSeen(true);
    } else if (penSeen && e.pointerType === 'touch') {
      // Palm rejection when Apple Pencil is active
      return;
    }
    e.stopPropagation();
    e.currentTarget.setPointerCapture(e.pointerId);
    activePointerIdRef.current = e.pointerId;
    const stroke: InkStroke = {
      colorHex,
      width: strokeWidth,
      points: [normalizedPoint(e)],
    };
    activeStrokeRef.current = stroke;
    redraw(stroke);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (readOnly || activePointerIdRef.current !== e.pointerId || !activeStrokeRef.current) return;
    e.stopPropagation();
    const native = e.nativeEvent as PointerEvent;
    const events = typeof native.getCoalescedEvents === 'function' ? native.getCoalescedEvents() : [native];
    for (const ev of events) {
      activeStrokeRef.current.points.push(normalizedPoint(ev));
    }
    redraw(activeStrokeRef.current);
  };

  const finishStroke = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (readOnly || activePointerIdRef.current !== e.pointerId || !activeStrokeRef.current) return;
    e.stopPropagation();
    const completed = activeStrokeRef.current;
    activeStrokeRef.current = null;
    activePointerIdRef.current = null;
    onChange([...strokes, completed]);
  };

  return (
    <canvas
      ref={canvasRef}
      style={{
        width: '100%',
        height,
        display: 'block',
        touchAction: 'none',
        cursor: readOnly ? 'default' : 'crosshair',
      }}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={finishStroke}
      onPointerCancel={finishStroke}
    />
  );
};
