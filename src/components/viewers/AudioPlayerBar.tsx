import React, { useEffect, useRef, useState } from 'react';
import {
  ListMusic,
  Music2,
  Pause,
  Play,
  Repeat,
  Shuffle,
  SkipBack,
  SkipForward,
  X,
} from 'lucide-react';
import { FileEntry } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { formatBytes, formatDuration } from '../../utils/formatters';

interface AudioPlayerBarProps {
  playlist: FileEntry[];
  currentId: string;
  onSelectTrack: (id: string) => void;
  onClose: () => void;
}

export const AudioPlayerBar: React.FC<AudioPlayerBarProps> = ({
  playlist,
  currentId,
  onSelectTrack,
  onClose,
}) => {
  const [srcUrl, setSrcUrl] = useState('');
  const [playing, setPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [shuffle, setShuffle] = useState(false);
  const [repeat, setRepeat] = useState(false);
  const [showQueue, setShowQueue] = useState(false);
  const audioRef = useRef<HTMLAudioElement>(null);

  const index = Math.max(0, playlist.findIndex((t) => t.id === currentId));
  const current = playlist[index];

  useEffect(() => {
    let active = true;
    let url = '';
    setCurrentTime(0);
    setDuration(0);

    if (current?.blobKey) {
      getBlob(current.blobKey).then((blob) => {
        if (!active || !blob) return;
        url = URL.createObjectURL(blob);
        setSrcUrl(url);
        setTimeout(() => {
          audioRef.current?.play().then(() => setPlaying(true)).catch(() => setPlaying(false));
        }, 50);
      });
    }
    return () => {
      active = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [current?.id, current?.blobKey]);

  if (!current) return null;

  const togglePlay = () => {
    const el = audioRef.current;
    if (!el) return;
    if (el.paused) {
      el.play().then(() => setPlaying(true)).catch(() => {});
    } else {
      el.pause();
      setPlaying(false);
    }
  };

  const handleNext = () => {
    if (playlist.length === 0) return;
    if (shuffle && playlist.length > 1) {
      const candidates = playlist.filter((t) => t.id !== current.id);
      const pick = candidates[Math.floor(Math.random() * candidates.length)];
      if (pick) onSelectTrack(pick.id);
      return;
    }
    const nextIdx = (index + 1) % playlist.length;
    onSelectTrack(playlist[nextIdx].id);
  };

  const handlePrev = () => {
    if (currentTime > 3 && audioRef.current) {
      audioRef.current.currentTime = 0;
      return;
    }
    const prevIdx = (index - 1 + playlist.length) % playlist.length;
    onSelectTrack(playlist[prevIdx].id);
  };

  return (
    <div className="fixed bottom-16 md:bottom-4 left-2 right-2 md:left-auto md:right-6 md:w-[440px] z-40 rounded-2xl bg-white/95 dark:bg-[#161B22]/95 backdrop-blur-md border border-slate-200 dark:border-slate-800 shadow-xl">
      <audio
        ref={audioRef}
        src={srcUrl}
        loop={repeat}
        onLoadedMetadata={(e) => setDuration(e.currentTarget.duration || 0)}
        onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
        onEnded={() => {
          if (!repeat) handleNext();
        }}
      />

      {showQueue && (
        <div className="max-h-56 overflow-y-auto border-b border-slate-200 dark:border-slate-800 p-2 space-y-1">
          <div className="px-2 py-1 text-xs font-medium text-slate-500 dark:text-slate-400">
            Playlist ({playlist.length} tracks)
          </div>
          {playlist.map((track, idx) => {
            const active = track.id === current.id;
            return (
              <button
                key={track.id}
                onClick={() => onSelectTrack(track.id)}
                className={`w-full flex items-center justify-between gap-2 px-2.5 py-2 rounded-xl text-left text-xs transition-colors ${
                  active
                    ? 'bg-blue-50 text-blue-700 dark:bg-blue-950/70 dark:text-blue-300 font-medium'
                    : 'hover:bg-slate-100 dark:hover:bg-slate-800/70 text-slate-700 dark:text-slate-300'
                }`}
              >
                <span className="truncate">
                  {idx + 1}. {track.name}
                </span>
                <span className="font-mono-tabular text-[11px] text-slate-500 shrink-0">
                  {formatBytes(track.size)}
                </span>
              </button>
            );
          })}
        </div>
      )}

      <div className="p-3.5 space-y-2.5">
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-10 h-10 rounded-xl bg-emerald-50 text-emerald-600 dark:bg-emerald-950/70 dark:text-emerald-400 flex items-center justify-center shrink-0">
              <Music2 className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <p className="text-sm font-semibold truncate text-slate-900 dark:text-slate-100">
                {current.name}
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
                Track {index + 1} of {playlist.length} · {formatBytes(current.size)}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-1 shrink-0">
            <button
              onClick={() => setShowQueue((s) => !s)}
              className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-lg transition-colors ${
                showQueue
                  ? 'bg-blue-50 text-blue-600 dark:bg-blue-950 dark:text-blue-400'
                  : 'text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
              aria-label="Toggle playlist"
            >
              <ListMusic className="w-4 h-4" />
            </button>
            <button
              onClick={onClose}
              className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors"
              aria-label="Close audio player"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="flex items-center gap-2.5">
          <span className="text-[11px] font-mono-tabular text-slate-500 w-9 text-right">
            {formatDuration(currentTime)}
          </span>
          <input
            type="range"
            min={0}
            max={duration || 1}
            step={0.1}
            value={currentTime}
            onChange={(e) => {
              const t = parseFloat(e.target.value);
              setCurrentTime(t);
              if (audioRef.current) audioRef.current.currentTime = t;
            }}
            className="flex-1 accent-blue-600 h-1.5 cursor-pointer"
            aria-label="Audio seek bar"
          />
          <span className="text-[11px] font-mono-tabular text-slate-500 w-9">
            {formatDuration(duration)}
          </span>
        </div>

        <div className="flex items-center justify-between px-1">
          <button
            onClick={() => setShuffle((s) => !s)}
            className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-lg transition-colors ${
              shuffle
                ? 'text-blue-600 dark:text-blue-400 bg-blue-50 dark:bg-blue-950/70'
                : 'text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800'
            }`}
            aria-label="Toggle shuffle"
          >
            <Shuffle className="w-4 h-4" />
          </button>

          <div className="flex items-center gap-3">
            <button
              onClick={handlePrev}
              className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-full hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-200 transition-colors"
              aria-label="Previous track"
            >
              <SkipBack className="w-4 h-4" />
            </button>
            <button
              onClick={togglePlay}
              className="w-10 h-10 rounded-full bg-blue-600 hover:bg-blue-700 text-white flex items-center justify-center transition-colors"
              aria-label={playing ? 'Pause' : 'Play'}
            >
              {playing ? <Pause className="w-4 h-4" /> : <Play className="w-4 h-4 ml-0.5" />}
            </button>
            <button
              onClick={handleNext}
              className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-full hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-200 transition-colors"
              aria-label="Next track"
            >
              <SkipForward className="w-4 h-4" />
            </button>
          </div>

          <button
            onClick={() => setRepeat((r) => !r)}
            className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-lg transition-colors ${
              repeat
                ? 'text-blue-600 dark:text-blue-400 bg-blue-50 dark:bg-blue-950/70'
                : 'text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800'
            }`}
            aria-label="Toggle repeat"
          >
            <Repeat className="w-4 h-4" />
          </button>
        </div>
      </div>
    </div>
  );
};
