import React, { useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';
import { X } from 'lucide-react';
import type { KomnibusPaletteSpec } from '../core/models';

interface QrScannerModalProps {
  palette: KomnibusPaletteSpec;
  onScan: (payload: string) => void;
  onClose: () => void;
}

export const QrScannerModal: React.FC<QrScannerModalProps> = ({ palette, onScan, onClose }) => {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [manual, setManual] = useState('');

  useEffect(() => {
    let active = true;
    let stream: MediaStream | null = null;
    let rafId = 0;

    const tick = () => {
      if (!active) return;
      const video = videoRef.current;
      const canvas = canvasRef.current;
      if (video && canvas && video.readyState === video.HAVE_ENOUGH_DATA) {
        canvas.width = video.videoWidth;
        canvas.height = video.videoHeight;
        const ctx = canvas.getContext('2d');
        if (ctx) {
          ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
          const imgData = ctx.getImageData(0, 0, canvas.width, canvas.height);
          const code = jsQR(imgData.data, imgData.width, imgData.height);
          if (code?.data) {
            onScan(code.data);
            return;
          }
        }
      }
      rafId = requestAnimationFrame(tick);
    };

    if (navigator.mediaDevices?.getUserMedia) {
      navigator.mediaDevices
        .getUserMedia({ video: { facingMode: 'environment' } })
        .then((s) => {
          if (!active) {
            s.getTracks().forEach((t) => t.stop());
            return;
          }
          stream = s;
          if (videoRef.current) {
            videoRef.current.srcObject = s;
            void videoRef.current.play();
            rafId = requestAnimationFrame(tick);
          }
        })
        .catch((err) => setError(`Camera unavailable: ${err.message}`));
    } else {
      setError('Camera access requires HTTPS or a supported browser.');
    }

    return () => {
      active = false;
      cancelAnimationFrame(rafId);
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, [onScan]);

  return (
    <div className="komnibus-modal-backdrop" onClick={onClose}>
      <div
        className="komnibus-modal"
        style={{ backgroundColor: palette.surface, color: palette.onBackground }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="komnibus-modal-header">
          <span style={{ fontWeight: 900, fontSize: 16 }}>Scan Sync QR Code</span>
          <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={onClose}>
            <X size={18} />
          </button>
        </div>
        <div className="komnibus-modal-body">
          {error ? (
            <div style={{ fontSize: 13, color: palette.onSurfaceVariant }}>{error}</div>
          ) : (
            <video
              ref={videoRef}
              playsInline
              muted
              style={{ width: '100%', borderRadius: 12, background: '#000', aspectRatio: '4 / 3', objectFit: 'cover' }}
            />
          )}
          <canvas ref={canvasRef} style={{ display: 'none' }} />
          <div className="komnibus-field">
            <label style={{ color: palette.onSurfaceVariant }}>Or Paste QR Payload JSON</label>
            <input
              className="komnibus-input"
              placeholder='{"repo":"owner/repo","token":"github_pat_..."}'
              value={manual}
              onChange={(e) => setManual(e.target.value)}
              style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
            />
          </div>
          <button
            type="button"
            className="komnibus-primary-btn"
            style={{ backgroundColor: palette.primary, color: palette.onPrimary }}
            onClick={() => manual.trim() && onScan(manual.trim())}
          >
            Apply Sync Payload
          </button>
        </div>
      </div>
    </div>
  );
};
