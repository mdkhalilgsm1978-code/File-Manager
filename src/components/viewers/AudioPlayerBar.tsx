import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronDown,
  ChevronUp,
  ListMusic,
  Music2,
  Pause,
  Play,
  Repeat,
  Shuffle,
  SkipBack,
  SkipForward,
  Volume2,
  X,
} from 'lucide-react';
import { FileEntry } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { formatBytes, formatDuration } from '../../utils/formatters';

interface AudioPlayerBarProps {
  playlist: FileEntry[];
  currentId: string;
  openFullKey: number;
  onSelectTrack: (id: string) => void;
  onClose: () => void;
}

const EqualizerBars: React.FC<{ active: boolean; large?: boolean }> = ({
  active,
  large = false,
}) => {
  const anims = ['animate-eq-1', 'animate-eq-2', 'animate-eq-3', 'animate-eq-4', 'animate-eq-5'];
  return (
    <div
      className={`flex items-end ${large ? 'gap-1.5 h-8' : 'gap-0.5 h-4'}`}
      aria-hidden="true"
    >
      {anims.map((cls, i) => (
        <span
          key={i}
          className={`${large ? 'w-1.5' : 'w-1'} rounded-full transition-all ${
            active
              ? `bg-emerald-400 ${cls}`
              : 'bg-slate-400/50 dark:bg-slate-600 h-1.5'
          }`}
          style={{ height: active ? '100%' : '28%' }}
        />
      ))}
    </div>
  );
};

export const AudioPlayerBar: React.FC<AudioPlayerBarProps> = ({
  playlist,
  currentId,
  openFullKey,
  onSelectTrack,
  onClose,
}) => {
  const [expanded, setExpanded] = useState(true);
  const [srcUrl, setSrcUrl] = useState('');
  const [playing, setPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [volume, setVolume] = useState(1);
  const [shuffle, setShuffle] = useState(false);
  const [repeat, setRepeat] = useState(false);
  const [showQueue, setShowQueue] = useState(false);
  const audioRef = useRef<HTMLAudioElement>(null);

  const index = Math.max(0, playlist.findIndex((t) => t.id === currentId));
  const current = playlist[index];

  useEffect(() => {
    setExpanded(true);
  }, [openFullKey]);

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
          if (audioRef.current) {
            audioRef.current.volume = volume;
            audioRef.current
              .play()
              .then(() => setPlaying(true))
              .catch(() => setPlaying(false));
          }
        }, 50);
      });
    }
    return () => {
      active = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [current?.id, current?.blobKey]);

  useEffect(() => {
    if (audioRef.current) {
      audioRef.current.volume = volume;
    }
  }, [volume]);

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

  const cleanTitle = current.name.replace(/\.[^.]+$/, '');

  return (
    <>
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

      {expanded ? (
        <div
          className="fixed inset-0 z-50 bg-slate-950/95 backdrop-blur-2xl text-white flex flex-col justify-between p-4 md:p-8"
          role="dialog"
          aria-label={`Music Player: ${current.name}`}
        >
          {/* Ambient radial glow */}
          <div className="absolute inset-0 pointer-events-none overflow-hidden">
            <div className="absolute -top-24 left-1/2 -translate-x-1/2 w-[520px] h-[520px] rounded-full bg-teal-500/15 blur-3xl" />
            <div className="absolute -bottom-24 left-1/3 w-[420px] h-[420px] rounded-full bg-blue-600/15 blur-3xl" />
          </div>

          {/* Top Bar */}
          <div className="relative z-10 flex items-center justify-between max-w-2xl w-full mx-auto">
            <button
              onClick={() => setExpanded(false)}
              className="min-h-[44px] px-3 rounded-2xl bg-white/10 hover:bg-white/15 flex items-center gap-1.5 text-xs font-medium transition-colors"
              aria-label="Minimize to background player"
            >
              <ChevronDown className="w-4 h-4" />
              <span>Minimize</span>
            </button>

            <div className="text-center">
              <p className="text-[11px] uppercase tracking-widest text-emerald-400 font-semibold">
                Now Playing
              </p>
              <p className="text-xs text-slate-400 font-mono-tabular">
                {index + 1} / {playlist.length}
              </p>
            </div>

            <div className="flex items-center gap-1.5">
              <button
                onClick={() => setShowQueue((q) => !q)}
                className={`min-h-[44px] min-w-[44px] rounded-2xl flex items-center justify-center transition-colors ${
                  showQueue ? 'bg-teal-500/25 text-teal-300' : 'bg-white/10 hover:bg-white/15 text-slate-200'
                }`}
                aria-label="Toggle queue"
              >
                <ListMusic className="w-5 h-5" />
              </button>
              <button
                onClick={onClose}
                className="min-h-[44px] min-w-[44px] rounded-2xl bg-white/10 hover:bg-white/15 flex items-center justify-center text-slate-200 transition-colors"
                aria-label="Stop and close player"
              >
                <X className="w-5 h-5" />
              </button>
            </div>
          </div>

          {/* Center Artwork or Queue */}
          <div className="relative z-10 flex-1 flex flex-col items-center justify-center max-w-2xl w-full mx-auto my-4 min-h-0">
            {showQueue ? (
              <div className="w-full max-h-[55vh] overflow-y-auto rounded-3xl bg-white/5 border border-white/10 p-3 space-y-1.5">
                <div className="px-3 py-1.5 text-xs font-semibold text-slate-400 uppercase tracking-wider">
                  Up Next ({playlist.length} tracks)
                </div>
                {playlist.map((track, idx) => {
                  const active = track.id === current.id;
                  return (
                    <button
                      key={track.id}
                      onClick={() => onSelectTrack(track.id)}
                      className={`w-full flex items-center justify-between gap-3 px-3.5 py-3 rounded-2xl text-left transition-colors ${
                        active
                          ? 'bg-teal-500/20 border border-teal-400/40 text-white'
                          : 'hover:bg-white/5 text-slate-300'
                      }`}
                    >
                      <div className="flex items-center gap-3 min-w-0">
                        <span className="text-xs font-mono-tabular text-slate-400 w-5">{idx + 1}</span>
                        <span className="text-sm font-medium truncate">{track.name}</span>
                      </div>
                      <div className="flex items-center gap-2 shrink-0">
                        {active && <EqualizerBars active={playing} />}
                        <span className="text-xs font-mono-tabular text-slate-400">
                          {formatBytes(track.size)}
                        </span>
                      </div>
                    </button>
                  );
                })}
              </div>
            ) : (
              <div className="flex flex-col items-center text-center space-y-6 w-full">
                {/* Animated Disc Cover */}
                <div className="relative w-56 h-56 sm:w-64 sm:h-64 flex items-center justify-center">
                  <div
                    className={`w-full h-full rounded-full bg-gradient-to-br from-teal-500 via-blue-600 to-indigo-700 p-1 shadow-2xl shadow-teal-900/40 ${
                      playing ? 'animate-disc-spin' : ''
                    }`}
                  >
                    <div className="w-full h-full rounded-full bg-slate-900 flex items-center justify-center relative border-4 border-white/10">
                      <div className="w-24 h-24 rounded-full bg-gradient-to-br from-teal-400/25 to-blue-500/25 border border-white/15 flex items-center justify-center">
                        <Music2 className="w-10 h-10 text-teal-300" />
                      </div>
                    </div>
                  </div>
                </div>

                {/* Live Equalizer + Title */}
                <div className="space-y-2 max-w-md px-4">
                  <div className="flex justify-center">
                    <EqualizerBars active={playing} large />
                  </div>
                  <h2 className="text-xl sm:text-2xl font-display font-bold truncate text-white">
                    {cleanTitle}
                  </h2>
                  <p className="text-xs text-slate-400 font-mono-tabular">
                    {current.extension.toUpperCase()} · {formatBytes(current.size)} · Background playback ready
                  </p>
                </div>
              </div>
            )}
          </div>

          {/* Bottom Controls */}
          <div className="relative z-10 max-w-xl w-full mx-auto space-y-5 pb-2">
            {/* Seek Bar */}
            <div className="space-y-1.5">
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
                className="w-full accent-teal-400 h-1.5 cursor-pointer"
                aria-label="Audio seek bar"
              />
              <div className="flex justify-between text-xs font-mono-tabular text-slate-400">
                <span>{formatDuration(currentTime)}</span>
                <span>{formatDuration(duration)}</span>
              </div>
            </div>

            {/* Playback Buttons */}
            <div className="flex items-center justify-between">
              <button
                onClick={() => setShuffle((s) => !s)}
                className={`min-h-[44px] min-w-[44px] rounded-2xl flex items-center justify-center transition-colors ${
                  shuffle ? 'bg-teal-500/25 text-teal-300' : 'text-slate-400 hover:bg-white/10'
                }`}
                aria-label="Toggle shuffle"
              >
                <Shuffle className="w-5 h-5" />
              </button>

              <div className="flex items-center gap-5">
                <button
                  onClick={handlePrev}
                  className="min-h-[48px] min-w-[48px] rounded-full hover:bg-white/10 flex items-center justify-center transition-colors"
                  aria-label="Previous track"
                >
                  <SkipBack className="w-6 h-6" />
                </button>
                <button
                  onClick={togglePlay}
                  className="w-16 h-16 rounded-full bg-gradient-to-br from-teal-400 to-blue-600 hover:opacity-95 text-white shadow-xl shadow-teal-900/40 flex items-center justify-center active:scale-95 transition-all"
                  aria-label={playing ? 'Pause' : 'Play'}
                >
                  {playing ? <Pause className="w-7 h-7" /> : <Play className="w-7 h-7 ml-0.5" />}
                </button>
                <button
                  onClick={handleNext}
                  className="min-h-[48px] min-w-[48px] rounded-full hover:bg-white/10 flex items-center justify-center transition-colors"
                  aria-label="Next track"
                >
                  <SkipForward className="w-6 h-6" />
                </button>
              </div>

              <button
                onClick={() => setRepeat((r) => !r)}
                className={`min-h-[44px] min-w-[44px] rounded-2xl flex items-center justify-center transition-colors ${
                  repeat ? 'bg-teal-500/25 text-teal-300' : 'text-slate-400 hover:bg-white/10'
                }`}
                aria-label="Toggle repeat"
              >
                <Repeat className="w-5 h-5" />
              </button>
            </div>

            {/* Volume slider */}
            <div className="flex items-center gap-3 px-2">
              <Volume2 className="w-4 h-4 text-slate-400 shrink-0" />
              <input
                type="range"
                min={0}
                max={1}
                step={0.02}
                value={volume}
                onChange={(e) => setVolume(parseFloat(e.target.value))}
                className="flex-1 accent-slate-300 h-1 cursor-pointer"
                aria-label="Music volume"
              />
              <span className="text-[11px] font-mono-tabular text-slate-400 w-9 text-right">
                {Math.round(volume * 100)}%
              </span>
            </div>
          </div>
        </div>
      ) : (
        /* Minimized Floating Background Mini-Player */
        <div className="fixed bottom-16 md:bottom-4 left-2 right-2 md:left-auto md:right-6 md:w-[400px] z-40 rounded-2xl bg-white/95 dark:bg-[#161B22]/95 backdrop-blur-xl border border-slate-200 dark:border-slate-800 shadow-2xl overflow-hidden">
          <div className="h-1 bg-slate-100 dark:bg-slate-800">
            <div
              className="h-full bg-gradient-to-r from-teal-500 to-blue-600 transition-all duration-150"
              style={{ width: `${duration > 0 ? Math.min(100, (currentTime / duration) * 100) : 0}%` }}
            />
          </div>
          <div className="px-3.5 py-2.5 flex items-center justify-between gap-3">
            <button
              onClick={() => setExpanded(true)}
              className="flex items-center gap-3 min-w-0 flex-1 text-left"
              aria-label="Open full music player"
            >
              <div className="w-10 h-10 rounded-xl bg-gradient-to-br from-teal-500 to-blue-600 text-white flex items-center justify-center shrink-0">
                {playing ? <EqualizerBars active /> : <Music2 className="w-5 h-5" />}
              </div>
              <div className="min-w-0">
                <p className="text-sm font-semibold truncate text-slate-900 dark:text-slate-100">
                  {cleanTitle}
                </p>
                <p className="text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate">
                  {formatDuration(currentTime)} / {formatDuration(duration)} · Tap to expand
                </p>
              </div>
            </button>

            <div className="flex items-center gap-1 shrink-0">
              <button
                onClick={togglePlay}
                className="w-9 h-9 rounded-full bg-blue-600 hover:bg-blue-700 text-white flex items-center justify-center transition-colors"
                aria-label={playing ? 'Pause' : 'Play'}
              >
                {playing ? <Pause className="w-4 h-4" /> : <Play className="w-4 h-4 ml-0.5" />}
              </button>
              <button
                onClick={() => setExpanded(true)}
                className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
                aria-label="Expand music player"
              >
                <ChevronUp className="w-4 h-4" />
              </button>
              <button
                onClick={onClose}
                className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
                aria-label="Close music player"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
