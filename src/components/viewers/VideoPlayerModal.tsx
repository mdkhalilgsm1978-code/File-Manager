import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Maximize2,
  Pause,
  Play,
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
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [rate, setRate] = useState(1);
  const videoRef = useRef<HTMLVideoElement>(null);
  const containerRef = useRef<HTMLDivElement>(null);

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

  const toggleFullscreen = () => {
    const el = containerRef.current;
    if (!el) return;
    if (!document.fullscreenElement) {
      el.requestFullscreen?.().catch(() => {});
    } else {
      document.exitFullscreen?.().catch(() => {});
    }
  };

  if (!current) return null;

  return (
    <div
      ref={containerRef}
      className="fixed inset-0 z-50 bg-black text-white flex flex-col"
      role="dialog"
      aria-label={`Video player: ${current.name}`}
    >
      <div className="flex items-center justify-between gap-4 px-4 py-3 bg-gradient-to-b from-black/80 to-transparent">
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
        <div className="flex items-center gap-2">
          <button
            onClick={cycleRate}
            className="min-h-[40px] px-3 rounded-lg bg-white/10 hover:bg-white/20 text-xs font-mono-tabular transition-colors"
          >
            {rate}x
          </button>
          <button
            onClick={toggleFullscreen}
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-full hover:bg-white/10 transition-colors"
            aria-label="Toggle fullscreen"
          >
            <Maximize2 className="w-4 h-4" />
          </button>
        </div>
      </div>

      <div className="flex-1 flex items-center justify-center overflow-hidden px-4" onClick={togglePlay}>
        {srcUrl ? (
          <video
            ref={videoRef}
            src={srcUrl}
            muted={muted}
            playsInline
            onLoadedMetadata={(e) => {
              setDuration(e.currentTarget.duration || 0);
              e.currentTarget.playbackRate = rate;
            }}
            onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
            onEnded={() => setPlaying(false)}
            className="max-h-full max-w-full rounded-xl"
          />
        ) : (
          <p className="text-sm text-slate-400">Loading video...</p>
        )}
      </div>

      <div className="px-4 py-4 bg-gradient-to-t from-black/90 to-transparent space-y-3">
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
            {muted ? <VolumeX className="w-5 h-5" /> : <Volume2 className="w-5 h-5" />}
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
