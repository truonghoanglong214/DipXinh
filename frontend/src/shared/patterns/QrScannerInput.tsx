import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Camera, CameraOff, CornerDownLeft, QrCode } from 'lucide-react';
import { Button, Input } from '@/shared/ui';
import { cn } from '@/shared/utils';

export interface QrScannerInputProps {
  onScan: (code: string) => void;
  placeholder?: string;
  submitLabel?: string;
  autoFocus?: boolean;
  isLoading?: boolean;
  allowCamera?: boolean;
  className?: string;
}

interface NativeBarcodeDetector {
  detect: (source: ImageBitmapSource) => Promise<Array<{ rawValue?: string }>>;
}

interface WindowWithBarcodeDetector extends Window {
  BarcodeDetector?: new (options?: { formats?: string[] }) => NativeBarcodeDetector;
}

/**
 * Dual-mode QR / Serial lookup input:
 * 1. Always-ready text/USB-scanner input (submits on Enter and clears for rapid sequential scans).
 * 2. Optional live camera scanning via browser-native `BarcodeDetector` (zero extra dependencies),
 *    with a graceful message when unsupported.
 */
export const QrScannerInput: React.FC<QrScannerInputProps> = ({
  onScan,
  placeholder = 'Quét hoặc nhập mã QR (VD: DX-EM-01) rồi bấm Enter...',
  submitLabel = 'Tra cứu',
  autoFocus = false,
  isLoading = false,
  allowCamera = true,
  className,
}) => {
  const [value, setValue] = useState('');
  const [cameraOpen, setCameraOpen] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const rafRef = useRef<number | null>(null);

  const stopCamera = useCallback(() => {
    if (rafRef.current !== null) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    setCameraOpen(false);
  }, []);

  useEffect(() => {
    return () => stopCamera();
  }, [stopCamera]);

  const emitScan = useCallback(
    (raw: string) => {
      const normalized = raw.trim().toUpperCase();
      if (!normalized) return;
      onScan(normalized);
      setValue('');
      inputRef.current?.focus();
    },
    [onScan]
  );

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    emitScan(value);
  };

  const handleToggleCamera = async () => {
    if (cameraOpen) {
      stopCamera();
      return;
    }

    setCameraError(null);
    const BarcodeDetectorCtor = (window as WindowWithBarcodeDetector).BarcodeDetector;
    if (!BarcodeDetectorCtor || !navigator.mediaDevices?.getUserMedia) {
      setCameraError(
        'Trình duyệt này chưa hỗ trợ quét camera trực tiếp. Bạn vẫn có thể gõ mã QR hoặc dùng súng bắn mã vạch USB vào ô bên trên.'
      );
      inputRef.current?.focus();
      return;
    }

    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' } },
      });
      streamRef.current = stream;
      setCameraOpen(true);

      const detector = new BarcodeDetectorCtor({ formats: ['qr_code', 'code_128'] });

      window.requestAnimationFrame(async () => {
        const video = videoRef.current;
        if (!video) return;
        video.srcObject = stream;
        await video.play();

        const scanFrame = async () => {
          if (!streamRef.current || !videoRef.current) return;
          try {
            const barcodes = await detector.detect(videoRef.current);
            const match = barcodes.find((b) => b.rawValue)?.rawValue;
            if (match) {
              stopCamera();
              emitScan(match);
              return;
            }
          } catch {
            // Continue scanning next frame
          }
          rafRef.current = window.requestAnimationFrame(scanFrame);
        };
        rafRef.current = window.requestAnimationFrame(scanFrame);
      });
    } catch {
      stopCamera();
      setCameraError('Không thể truy cập camera. Vui lòng cấp quyền camera hoặc nhập mã QR thủ công.');
    }
  };

  return (
    <div className={cn('space-y-2.5', className)}>
      <form onSubmit={handleSubmit} className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2">
        <div className="flex-1 min-w-0">
          <Input
            ref={inputRef}
            autoFocus={autoFocus}
            value={value}
            disabled={isLoading}
            onChange={(e) => setValue(e.target.value)}
            placeholder={placeholder}
            leftIcon={<QrCode className="w-4 h-4 text-primary" />}
            className="font-mono uppercase placeholder:normal-case placeholder:font-sans"
          />
        </div>
        <div className="flex items-center gap-2 shrink-0">
          <Button
            type="submit"
            variant="primary"
            isLoading={isLoading}
            disabled={!value.trim()}
            rightIcon={<CornerDownLeft className="w-3.5 h-3.5" />}
            className="flex-1 sm:flex-initial"
          >
            {submitLabel}
          </Button>
          {allowCamera && (
            <Button
              type="button"
              variant={cameraOpen ? 'secondary' : 'outline'}
              onClick={handleToggleCamera}
              leftIcon={cameraOpen ? <CameraOff className="w-4 h-4" /> : <Camera className="w-4 h-4" />}
              aria-label={cameraOpen ? 'Tắt camera quét QR' : 'Mở camera quét QR'}
            >
              <span className="hidden sm:inline">{cameraOpen ? 'Tắt cam' : 'Quét cam'}</span>
            </Button>
          )}
        </div>
      </form>

      {cameraError && (
        <p role="status" className="text-xs text-status-warning-text bg-status-warning-soft border border-status-warning-border rounded-lg px-3 py-2">
          {cameraError}
        </p>
      )}

      {cameraOpen && (
        <div className="relative rounded-xl overflow-hidden border border-border-default bg-ink max-w-sm">
          <video ref={videoRef} playsInline muted className="w-full aspect-video object-cover" />
          <div className="absolute inset-0 pointer-events-none flex items-center justify-center">
            <div className="w-36 h-36 rounded-xl border-2 border-primary-foreground/80 shadow-card" />
          </div>
          <div className="px-3 py-2 bg-surface text-[11px] text-ink-muted flex items-center justify-between">
            <span>Đưa mã QR vào khung giữa màn hình...</span>
            <button
              type="button"
              onClick={stopCamera}
              className="font-semibold text-primary hover:underline cursor-pointer"
            >
              Đóng
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
