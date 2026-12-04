import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Download,
  Heart,
  Info,
  RotateCcw,
  Share2,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { FileEntry } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { formatBytes, formatDate } from '../../utils/formatters';

interface ImageViewerModalProps {
  images: FileEntry[];
  initialId: string;
  onClose: () => void;
  onToggleFavorite: (entry: FileEntry) => void;
  onShare: (entry: FileEntry) => void;
  onShowInfo: (entry: FileEntry) => void;
}

export const ImageViewerModal: React.FC<ImageViewerModalProps> = ({
  images,
  initialId,
  onClose,
  onToggleFavorite,
  onShare,
  onShowInfo,
}) => {
  const [index, setIndex] = useState(() => Math.max(0, images.findIndex((i) => i.id === initialId)));
  const [srcUrl, setSrcUrl] = useState<string>('');
  const [dimensions, setDimensions] = useState<{ w: number; h: number } | null>(null);
  const [zoom, setZoom] = useState(1);
  const [offset, setOffset] = useState({ x: 0, y: 0 });
  const [dragging, setDragging] = useState(false);
  const dragStartRef = useRef({ x: 0, y: 0, ox: 0, oy: 0 });
  const touchStartX = useRef<number | null>(null);

  const current = images[index];

  useEffect(() => {
    let active = true;
    let objUrl = '';
    setZoom(1);
    setOffset({ x: 0, y: 0 });
    setDimensions(null);

    if (current?.blobKey) {
      getBlob(current.blobKey).then((blob) => {
        if (!active || !blob) return;
        objUrl = URL.createObjectURL(blob);
        setSrcUrl(objUrl);
      });
    } else {
      setSrcUrl('');
    }

    return () => {
      active = false;
      if (objUrl) URL.revokeObjectURL(objUrl);
    };
  }, [current?.id, current?.blobKey]);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
      else if (e.key === 'ArrowRight' && index < images.length - 1) setIndex((i) => i + 1);
      else if (e.key === 'ArrowLeft' && index > 0) setIndex((i) => i - 1);
      else if (e.key === '+' || e.key === '=') setZoom((z) => Math.min(4, +(z + 0.5).toFixed(2)));
      else if (e.key === '-') setZoom((z) => Math.max(1, +(z - 0.5).toFixed(2)));
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [index, images.length, onClose]);

  if (!current) return null;

  const handleWheel = (e: React.WheelEvent) => {
    e.preventDefault();
    const delta = e.deltaY < 0 ? 0.25 : -0.25;
    setZoom((z) => {
      const next = Math.max(1, Math.min(4, +(z + delta).toFixed(2)));
      if (next === 1) setOffset({ x: 0, y: 0 });
      return next;
    });
  };

  const handlePointerDown = (e: React.PointerEvent) => {
    if (zoom <= 1) return;
    setDragging(true);
    dragStartRef.current = { x: e.clientX, y: e.clientY, ox: offset.x, oy: offset.y };
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!dragging || zoom <= 1) return;
    setOffset({
      x: dragStartRef.current.ox + (e.clientX - dragStartRef.current.x),
      y: dragStartRef.current.oy + (e.clientY - dragStartRef.current.y),
    });
  };

  const handlePointerUp = () => setDragging(false);

  const handleTouchStart = (e: React.TouchEvent) => {
    if (zoom > 1 || e.touches.length !== 1) return;
    touchStartX.current = e.touches[0].clientX;
  };

  const handleTouchEnd = (e: React.TouchEvent) => {
    if (zoom > 1 || touchStartX.current === null) return;
    const dx = e.changedTouches[0].clientX - touchStartX.current;
    touchStartX.current = null;
    if (dx < -55 && index < images.length - 1) setIndex((i) => i + 1);
    else if (dx > 55 && index > 0) setIndex((i) => i - 1);
  };

  const handleDownload = async () => {
    if (!srcUrl) return;
    const a = document.createElement('a');
    a.href = srcUrl;
    a.download = current.name;
    a.click();
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-black/95 text-white flex flex-col select-none"
      role="dialog"
      aria-label={`Image viewer: ${current.name}`}
    >
      {/* Top Toolbar */}
      <div className="flex items-center justify-between gap-4 px-4 py-3 bg-gradient-to-b from-black/80 to-transparent">
        <div className="flex items-center gap-3 min-w-0">
          <button
            onClick={onClose}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label="Close image viewer"
          >
            <X className="w-5 h-5" />
          </button>
          <div className="min-w-0">
            <p className="text-sm font-medium truncate">{current.name}</p>
            <p className="text-xs text-slate-300 tabular-nums truncate">
              {index + 1} / {images.length} · {formatBytes(current.size)}
              {dimensions ? ` · ${dimensions.w}×${dimensions.h}` : ''} · {formatDate(current.modifiedAt)}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-1 shrink-0">
          <button
            onClick={() => onToggleFavorite(current)}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label={current.isFavorite ? 'Remove from favorites' : 'Add to favorites'}
          >
            <Heart
              className={`w-5 h-5 ${current.isFavorite ? 'fill-rose-500 text-rose-500' : 'text-white'}`}
            />
          </button>
          <button
            onClick={() => onShare(current)}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label="Share image"
          >
            <Share2 className="w-5 h-5" />
          </button>
          <button
            onClick={handleDownload}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label="Download image"
          >
            <Download className="w-5 h-5" />
          </button>
          <button
            onClick={() => onShowInfo(current)}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label="Image properties"
          >
            <Info className="w-5 h-5" />
          </button>
        </div>
      </div>

      {/* Main Viewport */}
      <div
        className="relative flex-1 flex items-center justify-center overflow-hidden touch-none"
        onWheel={handleWheel}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerUp}
        onTouchStart={handleTouchStart}
        onTouchEnd={handleTouchEnd}
        onDoubleClick={() => {
          if (zoom > 1) {
            setZoom(1);
            setOffset({ x: 0, y: 0 });
          } else {
            setZoom(2.2);
          }
        }}
      >
        {srcUrl ? (
          <img
            src={srcUrl}
            alt={current.name}
            referrerPolicy="no-referrer"
            draggable={false}
            onLoad={(e) =>
              setDimensions({
                w: e.currentTarget.naturalWidth,
                h: e.currentTarget.naturalHeight,
              })
            }
            style={{
              transform: `translate3d(${offset.x}px, ${offset.y}px, 0) scale(${zoom})`,
              cursor: zoom > 1 ? (dragging ? 'grabbing' : 'grab') : 'zoom-in',
            }}
            className="max-h-full max-w-full object-contain transition-transform duration-150 ease-out"
          />
        ) : (
          <div className="text-sm text-slate-400">Loading image...</div>
        )}

        {index > 0 && (
          <button
            onClick={() => setIndex((i) => i - 1)}
            className="absolute left-3 top-1/2 -translate-y-1/2 min-h-[44px] min-w-[44px] rounded-full bg-black/50 hover:bg-black/75 flex items-center justify-center transition-colors"
            aria-label="Previous image"
          >
            <ChevronLeft className="w-6 h-6" />
          </button>
        )}
        {index < images.length - 1 && (
          <button
            onClick={() => setIndex((i) => i + 1)}
            className="absolute right-3 top-1/2 -translate-y-1/2 min-h-[44px] min-w-[44px] rounded-full bg-black/50 hover:bg-black/75 flex items-center justify-center transition-colors"
            aria-label="Next image"
          >
            <ChevronRight className="w-6 h-6" />
          </button>
        )}
      </div>

      {/* Bottom Zoom Controls */}
      <div className="flex items-center justify-center gap-2 px-4 py-3 bg-gradient-to-t from-black/80 to-transparent">
        <button
          onClick={() => {
            const next = Math.max(1, +(zoom - 0.5).toFixed(2));
            setZoom(next);
            if (next === 1) setOffset({ x: 0, y: 0 });
          }}
          disabled={zoom <= 1}
          className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-full bg-white/10 hover:bg-white/20 disabled:opacity-40 transition-colors"
          aria-label="Zoom out"
        >
          <ZoomOut className="w-4 h-4" />
        </button>
        <span className="text-xs font-mono-tabular w-14 text-center">{Math.round(zoom * 100)}%</span>
        <button
          onClick={() => setZoom((z) => Math.min(4, +(z + 0.5).toFixed(2)))}
          disabled={zoom >= 4}
          className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-full bg-white/10 hover:bg-white/20 disabled:opacity-40 transition-colors"
          aria-label="Zoom in"
        >
          <ZoomIn className="w-4 h-4" />
        </button>
        {zoom > 1 && (
          <button
            onClick={() => {
              setZoom(1);
              setOffset({ x: 0, y: 0 });
            }}
            className="min-h-[40px] px-3 flex items-center gap-1.5 rounded-full bg-white/10 hover:bg-white/20 text-xs transition-colors"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            Reset
          </button>
        )}
      </div>
    </div>
  );
};
