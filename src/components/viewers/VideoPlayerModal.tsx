import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Maximize2,
  Pause,
  Play,
  RotateCw,
  Sun,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { FileEntry } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { formatBytes, formatDuration } from '../../utils/formatters';

interface VideoPlayerModalProps {
  videos: FileEntry[];
  initialId: string;
  onClose: () => void;
}

export const VideoPlayerModal: React.FC<VideoPlayerModalProps> = ({
  videos,
  initialId,
  onClose,
}) => {
  const [index, setIndex] = useState(() => Math.max(0, videos.findIndex((v) => v.id === initialId)));
  const [srcUrl, setSrcUrl] = useState('');
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(false);
  const [volume, setVolume] = useState(1);
  const [brightness, setBrightness] = useState(1);
  const [rotated, setRotated] = useState(false);
  const [hudOverlay, setHudOverlay] = useState<{ kind: 'brightness' | 'volume'; pct: number } | null>(
    null
  );
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [rate, setRate] = useState(1);

  const videoRef = useRef<HTMLVideoElement>(null);
  const containerRef = useRef<HTMLDivElement>(null);
  const dragStateRef = useRef<{
    side: 'brightness' | 'volume';
    startY: number;
    startVal: number;
    moved: boolean;
  } | null>(null);
  const hudTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const current = videos[index];

  useEffect(() => {
    let active = true;
    let url = '';
    setPlaying(false);
    setCurrentTime(0);
    setDuration(0);

    if (current?.blobKey) {
      getBlob(current.blobKey).then((blob) => {
        if (!active || !blob) return;
        url = URL.createObjectURL(blob);
        setSrcUrl(url);
      });
    }
    return () => {
      active = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [current?.id, current?.blobKey]);

  useEffect(() => {
    if (videoRef.current) {
      videoRef.current.volume = volume;
      videoRef.current.muted = muted || volume === 0;
    }
  }, [volume, muted]);

  const showHud = (kind: 'brightness' | 'volume', pct: number) => {
    setHudOverlay({ kind, pct: Math.round(pct) });
    if (hudTimerRef.current) clearTimeout(hudTimerRef.current);
    hudTimerRef.current = setTimeout(() => setHudOverlay(null), 900);
  };

  const togglePlay = () => {
    const el = videoRef.current;
    if (!el) return;
    if (el.paused) {
      el.play().then(() => setPlaying(true)).catch(() => {});
    } else {
      el.pause();
      setPlaying(false);
    }
  };

  const cycleRate = () => {
    const rates = [0.5, 1, 1.25, 1.5, 2];
    const next = rates[(rates.indexOf(rate) + 1) % rates.length];
    setRate(next);
    if (videoRef.current) videoRef.current.playbackRate = next;
  };

  const toggleRotate = () => {
    const next = !rotated;
    setRotated(next);
    const orientation = (screen as Screen & { orientation?: { lock?: (o: string) => Promise<void> } })
      .orientation;
    if (orientation?.lock) {
      orientation.lock(next ? 'landscape' : 'portrait').catch(() => {});
    }
  };

  const toggleFullscreen = () => {
    const el = containerRef.current;
    if (!el) return;
    if (!document.fullscreenElement) {
      el.requestFullscreen?.().catch(() => {});
    } else {
      document.exitFullscreen?.().catch(() => {});
    }
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    const isLeft = e.clientX - rect.left < rect.width / 2;
    dragStateRef.current = {
      side: isLeft ? 'brightness' : 'volume',
      startY: e.clientY,
      startVal: isLeft ? brightness : volume,
      moved: false,
    };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const state = dragStateRef.current;
    if (!state) return;
    const dy = state.startY - e.clientY;
    if (Math.abs(dy) > 8) state.moved = true;
    if (!state.moved) return;

    const delta = dy / 200;
    if (state.side === 'brightness') {
      const next = Math.min(1.5, Math.max(0.35, state.startVal + delta));
      setBrightness(next);
      showHud('brightness', ((next - 0.35) / 1.15) * 100);
    } else {
      const next = Math.min(1, Math.max(0, state.startVal + delta));
      setVolume(next);
      setMuted(next === 0);
      showHud('volume', next * 100);
    }
  };

  const handlePointerUp = () => {
    const state = dragStateRef.current;
    dragStateRef.current = null;
    if (state && !state.moved) {
      togglePlay();
    }
  };

  if (!current) return null;

  return (
    <div
      ref={containerRef}
      className="fixed inset-0 z-50 bg-black text-white flex flex-col select-none"
      role="dialog"
      aria-label={`Video player: ${current.name}`}
    >
      {/* Top Bar */}
      <div className="flex items-center justify-between gap-3 px-4 py-3 bg-gradient-to-b from-black/85 to-transparent z-20">
        <div className="flex items-center gap-3 min-w-0">
          <button
            onClick={onClose}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label="Close video player"
          >
            <X className="w-5 h-5" />
          </button>
          <div className="min-w-0">
            <p className="text-sm font-medium truncate">{current.name}</p>
            <p className="text-xs text-slate-300 tabular-nums">
              {formatBytes(current.size)} · {current.extension.toUpperCase()}
            </p>
          </div>
        </div>
        <div className="flex items-center gap-1.5 shrink-0">
          <button
            onClick={toggleRotate}
            className={`min-h-[40px] px-3 rounded-xl text-xs font-medium flex items-center gap-1.5 transition-colors ${
              rotated ? 'bg-blue-600 text-white' : 'bg-white/10 hover:bg-white/20 text-white'
            }`}
            aria-label="Rotate screen orientation"
          >
            <RotateCw className="w-4 h-4" />
            <span className="hidden sm:inline">{rotated ? 'Portrait' : 'Rotate'}</span>
          </button>
          <button
            onClick={cycleRate}
            className="min-h-[40px] px-3 rounded-xl bg-white/10 hover:bg-white/20 text-xs font-mono-tabular transition-colors"
          >
            {rate}x
          </button>
          <button
            onClick={toggleFullscreen}
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-white/10 transition-colors"
            aria-label="Toggle fullscreen"
          >
            <Maximize2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Video Gesture Viewport */}
      <div
        className="relative flex-1 flex items-center justify-center overflow-hidden px-4 touch-none"
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
      >
        {srcUrl ? (
          <video
            ref={videoRef}
            src={srcUrl}
            muted={muted}
            playsInline
            onLoadedMetadata={(e) => {
              setDuration(e.currentTarget.duration || 0);
              e.currentTarget.playbackRate = rate;
              e.currentTarget.volume = volume;
            }}
            onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
            onEnded={() => setPlaying(false)}
            style={{
              filter: `brightness(${brightness})`,
              transform: rotated ? 'rotate(90deg) scale(0.88)' : 'none',
            }}
            className="max-h-full max-w-full rounded-xl transition-transform duration-300"
          />
        ) : (
          <p className="text-sm text-slate-400">Loading video...</p>
        )}

        {/* Gesture HUD Pill */}
        {hudOverlay && (
          <div className="pointer-events-none absolute inset-0 flex items-center justify-center z-20">
            <div className="px-4 py-2.5 rounded-2xl bg-black/75 backdrop-blur-md border border-white/15 flex items-center gap-2.5 shadow-xl">
              {hudOverlay.kind === 'brightness' ? (
                <Sun className="w-5 h-5 text-amber-300" />
              ) : (
                <Volume2 className="w-5 h-5 text-sky-300" />
              )}
              <div className="w-24 h-1.5 rounded-full bg-white/20 overflow-hidden">
                <div
                  className={`h-full rounded-full ${
                    hudOverlay.kind === 'brightness' ? 'bg-amber-400' : 'bg-sky-400'
                  }`}
                  style={{ width: `${hudOverlay.pct}%` }}
                />
              </div>
              <span className="text-xs font-mono-tabular font-semibold w-9 text-right">
                {hudOverlay.pct}%
              </span>
            </div>
          </div>
        )}
      </div>

      {/* Bottom Controls + Brightness & Volume Bars */}
      <div className="px-4 py-3.5 bg-gradient-to-t from-black/95 to-transparent space-y-3 z-20">
        {/* Inline Quick Brightness & Volume Sliders */}
        <div className="grid grid-cols-2 gap-4 px-1">
          <label className="flex items-center gap-2 text-xs text-slate-300">
            <Sun className="w-4 h-4 text-amber-300 shrink-0" />
            <input
              type="range"
              min={0.35}
              max={1.5}
              step={0.05}
              value={brightness}
              onChange={(e) => {
                const v = parseFloat(e.target.value);
                setBrightness(v);
                showHud('brightness', ((v - 0.35) / 1.15) * 100);
              }}
              className="flex-1 accent-amber-400 h-1 cursor-pointer"
              aria-label="Video brightness"
            />
          </label>
          <label className="flex items-center gap-2 text-xs text-slate-300">
            <Volume2 className="w-4 h-4 text-sky-300 shrink-0" />
            <input
              type="range"
              min={0}
              max={1}
              step={0.05}
              value={volume}
              onChange={(e) => {
                const v = parseFloat(e.target.value);
                setVolume(v);
                setMuted(v === 0);
                showHud('volume', v * 100);
              }}
              className="flex-1 accent-sky-400 h-1 cursor-pointer"
              aria-label="Video volume"
            />
          </label>
        </div>

        {/* Seek Bar */}
        <div className="flex items-center gap-3">
          <span className="text-xs font-mono-tabular w-11 text-right">{formatDuration(currentTime)}</span>
          <input
            type="range"
            min={0}
            max={duration || 1}
            step={0.05}
            value={currentTime}
            onChange={(e) => {
              const t = parseFloat(e.target.value);
              setCurrentTime(t);
              if (videoRef.current) videoRef.current.currentTime = t;
            }}
            className="flex-1 accent-blue-500 h-1.5 cursor-pointer"
            aria-label="Seek video"
          />
          <span className="text-xs font-mono-tabular w-11">{formatDuration(duration)}</span>
        </div>

        <div className="flex items-center justify-between">
          <button
            onClick={() => setMuted((m) => !m)}
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label={muted ? 'Unmute' : 'Mute'}
          >
            {muted || volume === 0 ? <VolumeX className="w-5 h-5" /> : <Volume2 className="w-5 h-5" />}
          </button>

          <div className="flex items-center gap-4">
            <button
              onClick={() => index > 0 && setIndex((i) => i - 1)}
              disabled={index === 0}
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 disabled:opacity-30 transition-colors"
              aria-label="Previous video"
            >
              <ChevronLeft className="w-6 h-6" />
            </button>
            <button
              onClick={togglePlay}
              className="w-12 h-12 rounded-full bg-blue-600 hover:bg-blue-500 flex items-center justify-center transition-colors"
              aria-label={playing ? 'Pause' : 'Play'}
            >
              {playing ? <Pause className="w-5 h-5" /> : <Play className="w-5 h-5 ml-0.5" />}
            </button>
            <button
              onClick={() => index < videos.length - 1 && setIndex((i) => i + 1)}
              disabled={index >= videos.length - 1}
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-full hover:bg-white/10 disabled:opacity-30 transition-colors"
              aria-label="Next video"
            >
              <ChevronRight className="w-6 h-6" />
            </button>
          </div>

          <div className="w-11 text-right text-xs font-mono-tabular text-slate-400">
            {index + 1}/{videos.length}
          </div>
        </div>
      </div>
    </div>
  );
};
