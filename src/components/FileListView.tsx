import React, { useEffect, useState } from 'react';
import {
  Bookmark,
  Check,
  Copy,
  Edit2,
  FileArchive,
  FolderInput,
  Heart,
  Info,
  Lock,
  MoreVertical,
  Share2,
  Trash2,
} from 'lucide-react';
import { FileEntry, ViewMode } from '../types/files';
import { getBlob } from '../services/storageDb';
import { extractApkIconDataUrl } from '../services/archiveService';
import { FileIcon } from './FileIcon';
import { formatBytes, formatDate } from '../utils/formatters';

interface FileListViewProps {
  entries: FileEntry[];
  viewMode: ViewMode;
  gridColumns?: 2 | 3 | 4;
  selectedIds: Set<string>;
  selectionMode: boolean;
  onOpen: (entry: FileEntry) => void;
  onToggleSelect: (id: string) => void;
  onAction: (
    action:
      | 'rename'
      | 'copy'
      | 'move'
      | 'delete'
      | 'favorite'
      | 'tag'
      | 'share'
      | 'properties'
      | 'compress'
      | 'secure',
    entry: FileEntry
  ) => void;
  emptyTitle?: string;
  emptySubtitle?: string;
  hideSecureOption?: boolean;
}

const videoThumbCache = new Map<string, string>();

const ThumbnailLoader: React.FC<{ entry: FileEntry; size?: 'sm' | 'md' | 'lg' }> = ({
  entry,
  size = 'md',
}) => {
  const [thumbUrl, setThumbUrl] = useState<string>(() =>
    entry.kind === 'video' && entry.blobKey ? videoThumbCache.get(entry.blobKey) || '' : ''
  );

  useEffect(() => {
    let active = true;
    let objUrl = '';
    if (entry.kind === 'image' && entry.blobKey) {
      getBlob(entry.blobKey).then((blob) => {
        if (!active || !blob) return;
        objUrl = URL.createObjectURL(blob);
        setThumbUrl(objUrl);
      });
    } else if (entry.kind === 'apk' && entry.blobKey) {
      extractApkIconDataUrl(entry.blobKey, getBlob).then((url) => {
        if (active && url) setThumbUrl(url);
      });
    } else if (entry.kind === 'video' && entry.blobKey) {
      const cached = videoThumbCache.get(entry.blobKey);
      if (cached) {
        setThumbUrl(cached);
      } else {
        getBlob(entry.blobKey).then((blob) => {
          if (!active || !blob) return;
          objUrl = URL.createObjectURL(blob);
          const video = document.createElement('video');
          video.muted = true;
          video.playsInline = true;
          video.preload = 'metadata';
          const cleanup = () => {
            if (objUrl) {
              URL.revokeObjectURL(objUrl);
              objUrl = '';
            }
          };
          const capture = () => {
            if (!active || video.videoWidth === 0 || video.videoHeight === 0) return;
            const canvas = document.createElement('canvas');
            const maxDim = 240;
            const scale = Math.min(1, maxDim / Math.max(video.videoWidth, video.videoHeight));
            canvas.width = Math.max(1, Math.round(video.videoWidth * scale));
            canvas.height = Math.max(1, Math.round(video.videoHeight * scale));
            const ctx = canvas.getContext('2d');
            if (ctx) {
              ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
              const dataUrl = canvas.toDataURL('image/jpeg', 0.8);
              if (entry.blobKey) videoThumbCache.set(entry.blobKey, dataUrl);
              if (active) setThumbUrl(dataUrl);
            }
            cleanup();
          };
          video.onloadeddata = () => {
            if (video.duration && Number.isFinite(video.duration) && video.duration > 0.2) {
              video.currentTime = Math.min(0.5, video.duration / 2);
            } else {
              capture();
            }
          };
          video.onseeked = capture;
          video.onerror = cleanup;
          video.src = objUrl;
        });
      }
    } else {
      setThumbUrl('');
    }
    return () => {
      active = false;
      if (objUrl) URL.revokeObjectURL(objUrl);
    };
  }, [entry.id, entry.kind, entry.blobKey]);

  return (
    <FileIcon
      kind={entry.kind}
      extension={entry.extension}
      folderName={entry.isFolder ? entry.name : undefined}
      size={size}
      thumbnailUrl={thumbUrl || undefined}
    />
  );
};

export const FileListView: React.FC<FileListViewProps> = ({
  entries,
  viewMode,
  gridColumns = 3,
  selectedIds,
  selectionMode,
  onOpen,
  onToggleSelect,
  onAction,
  emptyTitle = 'This folder is empty',
  emptySubtitle = 'Create a folder or import files to get started.',
  hideSecureOption = false,
}) => {
  const [openMenuId, setOpenMenuId] = useState<string | null>(null);

  useEffect(() => {
    const close = () => setOpenMenuId(null);
    if (openMenuId) {
      window.addEventListener('click', close);
      return () => window.removeEventListener('click', close);
    }
  }, [openMenuId]);

  if (entries.length === 0) {
    return (
      <div className="py-16 px-6 text-center rounded-3xl border border-dashed border-slate-200 dark:border-slate-800 bg-white/50 dark:bg-[#161B22]/40">
        <p className="text-base font-semibold text-slate-800 dark:text-slate-200">{emptyTitle}</p>
        <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">{emptySubtitle}</p>
      </div>
    );
  }

  const gridClass =
    gridColumns === 2
      ? 'grid-cols-2 sm:grid-cols-2 md:grid-cols-3'
      : gridColumns === 4
      ? 'grid-cols-2 sm:grid-cols-4 md:grid-cols-5 lg:grid-cols-6'
      : 'grid-cols-2 sm:grid-cols-3 md:grid-cols-4';

  const renderContextMenu = (entry: FileEntry) => {
    if (openMenuId !== entry.id) return null;
    const menuItems: {
      key: 'rename' | 'copy' | 'move' | 'tag' | 'favorite' | 'compress' | 'secure' | 'share' | 'properties' | 'delete';
      label: string;
      icon: React.ReactNode;
      danger?: boolean;
      hidden?: boolean;
    }[] = [
      { key: 'rename', label: 'Rename', icon: <Edit2 className="w-4 h-4" /> },
      { key: 'copy', label: 'Copy to...', icon: <Copy className="w-4 h-4" /> },
      { key: 'move', label: 'Move to...', icon: <FolderInput className="w-4 h-4" /> },
      {
        key: 'tag',
        label: 'Add to Tag...',
        icon: <Bookmark className="w-4 h-4" />,
        hidden: hideSecureOption,
      },
      {
        key: 'favorite',
        label: entry.isFavorite ? 'Remove favorite' : 'Add to favorites',
        icon: <Heart className={`w-4 h-4 ${entry.isFavorite ? 'fill-rose-500 text-rose-500' : ''}`} />,
        hidden: hideSecureOption,
      },
      { key: 'compress', label: 'Compress to ZIP', icon: <FileArchive className="w-4 h-4" /> },
      {
        key: 'secure',
        label: 'Move to Secure Folder',
        icon: <Lock className="w-4 h-4" />,
        hidden: hideSecureOption,
      },
      {
        key: 'share',
        label: 'Share / Download',
        icon: <Share2 className="w-4 h-4" />,
        hidden: entry.isFolder,
      },
      { key: 'properties', label: 'Properties', icon: <Info className="w-4 h-4" /> },
      { key: 'delete', label: 'Move to Recycle Bin', icon: <Trash2 className="w-4 h-4" />, danger: true },
    ];

    return (
      <div
        onClick={(e) => e.stopPropagation()}
        className="absolute right-2 top-11 z-30 w-52 rounded-2xl bg-white dark:bg-[#1E2530] border border-slate-200 dark:border-slate-700 shadow-xl py-1.5"
      >
        {menuItems
          .filter((m) => !m.hidden)
          .map((item) => (
            <button
              key={item.key}
              onClick={() => {
                setOpenMenuId(null);
                onAction(item.key, entry);
              }}
              className={`w-full px-3.5 py-2.5 text-left text-xs font-medium flex items-center gap-2.5 transition-colors ${
                item.danger
                  ? 'text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/50'
                  : 'text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              {item.icon}
              <span>{item.label}</span>
            </button>
          ))}
      </div>
    );
  };

  if (viewMode === 'grid') {
    return (
      <div className={`grid ${gridClass} gap-3`}>
        {entries.map((entry) => {
          const isSelected = selectedIds.has(entry.id);
          return (
            <div
              key={entry.id}
              onClick={() => (selectionMode ? onToggleSelect(entry.id) : onOpen(entry))}
              className={`group relative rounded-2xl p-3 border transition-all cursor-pointer select-none ${
                isSelected
                  ? 'bg-blue-50/80 dark:bg-blue-950/40 border-blue-500'
                  : 'bg-white dark:bg-[#121214] border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700'
              }`}
            >
              <div className="flex items-start justify-between gap-2 mb-3">
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onToggleSelect(entry.id);
                  }}
                  aria-label={`Select ${entry.name}`}
                  className={`w-6 h-6 rounded-lg border flex items-center justify-center transition-colors ${
                    isSelected
                      ? 'bg-blue-600 border-blue-600 text-white'
                      : 'border-slate-300 dark:border-slate-700 bg-white/80 dark:bg-slate-900/60 opacity-80 group-hover:opacity-100'
                  }`}
                >
                  {isSelected && <Check className="w-3.5 h-3.5" />}
                </button>

                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    setOpenMenuId(openMenuId === entry.id ? null : entry.id);
                  }}
                  aria-label={`Actions for ${entry.name}`}
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                  <MoreVertical className="w-4 h-4" />
                </button>
              </div>

              <div className="flex justify-center py-2">
                <ThumbnailLoader entry={entry} size="lg" />
              </div>

              <div className="mt-2.5 min-w-0">
                <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                  {entry.name}
                </p>
                <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
                  {entry.isFolder && entry.itemCount !== undefined && entry.itemCount > 0
                    ? `${entry.itemCount} ${entry.itemCount === 1 ? 'file' : 'files'} · ${formatBytes(entry.size)}`
                    : `${entry.isFolder ? 'Folder' : formatBytes(entry.size)} · ${formatDate(entry.modifiedAt)}`}
                </p>
              </div>

              {renderContextMenu(entry)}
            </div>
          );
        })}
      </div>
    );
  }

  return (
    <div className="rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
      {entries.map((entry) => {
        const isSelected = selectedIds.has(entry.id);
        return (
          <div
            key={entry.id}
            onClick={() => (selectionMode ? onToggleSelect(entry.id) : onOpen(entry))}
            className={`relative flex items-center justify-between gap-3 px-3.5 py-2.5 min-h-[60px] cursor-pointer transition-colors ${
              isSelected
                ? 'bg-blue-50/70 dark:bg-blue-950/35'
                : 'hover:bg-slate-50 dark:hover:bg-slate-800/40'
            }`}
          >
            <div className="flex items-center gap-3 min-w-0 flex-1">
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  onToggleSelect(entry.id);
                }}
                aria-label={`Select ${entry.name}`}
                className={`w-5 h-5 rounded-md border flex items-center justify-center shrink-0 transition-colors ${
                  isSelected
                    ? 'bg-blue-600 border-blue-600 text-white'
                    : 'border-slate-300 dark:border-slate-700 hover:border-blue-500'
                }`}
              >
                {isSelected && <Check className="w-3.5 h-3.5" />}
              </button>

              <ThumbnailLoader entry={entry} size="md" />

              <div className="min-w-0 flex-1">
                <div className="flex items-center gap-1.5 min-w-0">
                  <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                    {entry.name}
                  </p>
                  {entry.isFavorite && (
                    <Heart className="w-3.5 h-3.5 fill-rose-500 text-rose-500 shrink-0" />
                  )}
                </div>
                <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
                  {entry.isFolder && entry.itemCount !== undefined && entry.itemCount > 0
                    ? `${entry.itemCount} ${entry.itemCount === 1 ? 'file' : 'files'} · ${formatBytes(entry.size)}`
                    : `${
                        entry.isFolder
                          ? 'Folder'
                          : `${formatBytes(entry.size)} · ${entry.extension ? entry.extension.toUpperCase() : 'FILE'}`
                      } · ${formatDate(entry.modifiedAt)}`}
                </p>
              </div>
            </div>

            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                setOpenMenuId(openMenuId === entry.id ? null : entry.id);
              }}
              aria-label={`More actions for ${entry.name}`}
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 shrink-0"
            >
              <MoreVertical className="w-4 h-4" />
            </button>

            {renderContextMenu(entry)}
          </div>
        );
      })}
    </div>
  );
};
