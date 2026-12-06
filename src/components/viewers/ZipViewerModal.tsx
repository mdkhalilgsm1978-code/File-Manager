import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowLeft,
  Check,
  ChevronRight,
  Eye,
  FileArchive,
  FolderOutput,
  LayoutGrid,
  List,
  Play,
  X,
} from 'lucide-react';
import { FileEntry, ZipEntryInfo } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import {
  inspectZipBlob,
  readZipEntryBlob,
  registerLazyPreviewBlobLoader,
  registerTempPreviewBlob,
} from '../../services/archiveService';
import { classifyFileKind, formatBytes, getExtension, inferMimeType } from '../../utils/formatters';
import { FileIcon } from '../FileIcon';

interface ZipViewerModalProps {
  entry: FileEntry;
  onClose: () => void;
  onExtract: (entry: FileEntry, selectedPaths?: string[]) => void;
  onPreviewEntry: (virtualEntry: FileEntry, contextList?: FileEntry[]) => void;
}

interface ZipDisplayNode {
  path: string;
  name: string;
  isFolder: boolean;
  size: number;
  kind: FileEntry['kind'];
  extension: string;
}

const MAX_CONCURRENT_THUMBS = 3;

async function createVideoThumbUrl(blob: Blob): Promise<string | null> {
  const srcUrl = URL.createObjectURL(blob);
  try {
    const video = document.createElement('video');
    video.preload = 'metadata';
    video.muted = true;
    video.playsInline = true;
    video.src = srcUrl;

    await new Promise<void>((resolve, reject) => {
      const timer = window.setTimeout(() => reject(new Error('timeout')), 3500);
      video.onloadeddata = () => {
        window.clearTimeout(timer);
        resolve();
      };
      video.onerror = () => {
        window.clearTimeout(timer);
        reject(new Error('video error'));
      };
    });

    if (video.duration && Number.isFinite(video.duration)) {
      video.currentTime = Math.min(0.8, video.duration / 3);
      await new Promise<void>((resolve) => {
        const t = window.setTimeout(resolve, 700);
        video.onseeked = () => {
          window.clearTimeout(t);
          resolve();
        };
      });
    }

    const w = video.videoWidth || 240;
    const h = video.videoHeight || 240;
    const scale = Math.min(1, 240 / Math.max(w, h));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(w * scale));
    canvas.height = Math.max(1, Math.round(h * scale));
    const ctx = canvas.getContext('2d');
    if (!ctx) return null;
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const thumbBlob = await new Promise<Blob | null>((res) => canvas.toBlob(res, 'image/jpeg', 0.78));
    return thumbBlob ? URL.createObjectURL(thumbBlob) : null;
  } catch {
    return null;
  } finally {
    URL.revokeObjectURL(srcUrl);
  }
}

export const ZipViewerModal: React.FC<ZipViewerModalProps> = ({
  entry,
  onClose,
  onExtract,
  onPreviewEntry,
}) => {
  const [items, setItems] = useState<ZipEntryInfo[]>([]);
  const [zipBlob, setZipBlob] = useState<Blob | null>(null);
  const [currentDir, setCurrentDir] = useState<string>('');
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [openingPath, setOpeningPath] = useState<string | null>(null);
  const [manualViewMode, setManualViewMode] = useState<'grid' | 'list' | null>(null);
  const [thumbUrls, setThumbUrls] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const createdUrlsRef = useRef<string[]>([]);
  const isZip = entry.extension === 'zip' || entry.mimeType.includes('zip');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    setCurrentDir('');
    setSelected(new Set());
    setManualViewMode(null);
    setThumbUrls({});

    if (!entry.blobKey) {
      setLoading(false);
      setError('Archive data is unavailable.');
      return;
    }

    if (!isZip) {
      setLoading(false);
      setError(
        `Archive format .${entry.extension.toUpperCase()} preview requires extraction. Standard ZIP archives can be browsed and previewed directly.`
      );
      return;
    }

    getBlob(entry.blobKey)
      .then(async (blob) => {
        if (!active) return;
        if (!blob) throw new Error('Archive blob not found.');
        setZipBlob(blob);
        const parsed = await inspectZipBlob(blob);
        if (active) {
          setItems(parsed);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (active) {
          setError(err instanceof Error ? err.message : 'Unable to read ZIP archive.');
          setLoading(false);
        }
      });

    return () => {
      active = false;
      createdUrlsRef.current.forEach((url) => URL.revokeObjectURL(url));
      createdUrlsRef.current = [];
    };
  }, [entry.id, entry.blobKey, entry.extension, isZip]);

  const visibleNodes = useMemo<ZipDisplayNode[]>(() => {
    const prefix = currentDir ? `${currentDir}/` : '';
    const folderSet = new Map<string, ZipDisplayNode>();
    const files: ZipDisplayNode[] = [];

    for (const item of items) {
      const clean = item.path.replace(/\/+$/, '');
      if (!clean) continue;
      if (prefix && !clean.startsWith(prefix)) continue;

      const remainder = clean.slice(prefix.length);
      if (!remainder) continue;

      const slashIdx = remainder.indexOf('/');
      if (slashIdx >= 0 || item.isFolder) {
        const folderName = slashIdx >= 0 ? remainder.slice(0, slashIdx) : remainder;
        const folderPath = prefix ? `${prefix}${folderName}` : folderName;
        if (!folderSet.has(folderPath)) {
          folderSet.set(folderPath, {
            path: folderPath,
            name: folderName,
            isFolder: true,
            size: 0,
            kind: 'folder',
            extension: '',
          });
        }
      } else {
        const ext = getExtension(remainder);
        const mime = inferMimeType(remainder, false);
        files.push({
          path: item.path,
          name: remainder,
          isFolder: false,
          size: item.size,
          kind: classifyFileKind(remainder, mime, false),
          extension: ext,
        });
      }
    }

    const dirs = Array.from(folderSet.values()).sort((a, b) => a.name.localeCompare(b.name));
    files.sort((a, b) => a.name.localeCompare(b.name));
    return [...dirs, ...files];
  }, [items, currentDir]);

  const hasMedia = useMemo(
    () => visibleNodes.some((n) => !n.isFolder && (n.kind === 'image' || n.kind === 'video')),
    [visibleNodes]
  );
  const viewMode: 'grid' | 'list' = manualViewMode ?? (hasMedia ? 'grid' : 'list');

  // Eagerly decode inline image & video thumbnails for visible archive entries (concurrency-limited)
  useEffect(() => {
    if (!zipBlob || loading) return;
    const mediaNodes = visibleNodes.filter(
      (n) => !n.isFolder && (n.kind === 'image' || n.kind === 'video') && !thumbUrls[n.path]
    );
    if (mediaNodes.length === 0) return;

    let cancelled = false;
    let cursor = 0;

    const worker = async () => {
      while (!cancelled && cursor < mediaNodes.length) {
        const node = mediaNodes[cursor++];
        try {
          const rawBlob = await readZipEntryBlob(zipBlob, node.path);
          if (cancelled) return;
          const mimeType = inferMimeType(node.name, false);
          const typedBlob = rawBlob.type ? rawBlob : new Blob([rawBlob], { type: mimeType });
          let url: string | null = null;
          if (node.kind === 'image') {
            url = URL.createObjectURL(typedBlob);
          } else if (node.kind === 'video' && typedBlob.size <= 30 * 1024 * 1024) {
            url = await createVideoThumbUrl(typedBlob);
          }
          if (url) {
            if (cancelled) {
              URL.revokeObjectURL(url);
              return;
            }
            createdUrlsRef.current.push(url);
            setThumbUrls((prev) => (prev[node.path] ? prev : { ...prev, [node.path]: url! }));
          }
        } catch {
          // ignore individual thumbnail decode errors
        }
      }
    };

    const workers = Array.from({ length: Math.min(MAX_CONCURRENT_THUMBS, mediaNodes.length) }, () => worker());
    Promise.all(workers).catch(() => {});

    return () => {
      cancelled = true;
    };
  }, [zipBlob, visibleNodes, loading]);

  const toggleSelect = (path: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(path)) next.delete(path);
      else next.add(path);
      return next;
    });
  };

  const buildVirtualEntry = (node: ZipDisplayNode, blobKey: string, actualSize?: number): FileEntry => ({
    id: `zip_preview_${node.path}`,
    name: node.name,
    parentId: null,
    volume: entry.volume,
    path: `${entry.path}/${node.path}`,
    isFolder: false,
    mimeType: inferMimeType(node.name, false),
    extension: node.extension,
    kind: node.kind,
    size: actualSize ?? node.size,
    createdAt: entry.createdAt,
    modifiedAt: entry.modifiedAt,
    isHidden: false,
    isFavorite: false,
    inTrash: false,
    inSecureFolder: false,
    blobKey,
  });

  const handleOpenZipFile = async (node: ZipDisplayNode) => {
    if (node.isFolder) {
      setManualViewMode(null);
      setCurrentDir(node.path);
      return;
    }
    if (!zipBlob) return;
    setOpeningPath(node.path);
    try {
      const rawBlob = await readZipEntryBlob(zipBlob, node.path);
      const mimeType = inferMimeType(node.name, false);
      const typedBlob = rawBlob.type ? rawBlob : new Blob([rawBlob], { type: mimeType });
      const tempKey = registerTempPreviewBlob(typedBlob);
      const clickedEntry = buildVirtualEntry(node, tempKey, typedBlob.size || node.size);

      if (node.kind === 'image' || node.kind === 'video' || node.kind === 'audio') {
        const siblings = visibleNodes.filter((n) => !n.isFolder && n.kind === node.kind);
        const contextList = siblings.map((sib) => {
          if (sib.path === node.path) return clickedEntry;
          const lazyKey = registerLazyPreviewBlobLoader(async () => {
            const sibRaw = await readZipEntryBlob(zipBlob, sib.path);
            const sibMime = inferMimeType(sib.name, false);
            return sibRaw.type ? sibRaw : new Blob([sibRaw], { type: sibMime });
          });
          return buildVirtualEntry(sib, lazyKey);
        });
        onPreviewEntry(clickedEntry, contextList);
      } else {
        onPreviewEntry(clickedEntry, [clickedEntry]);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to preview archive item.');
    } finally {
      setOpeningPath(null);
    }
  };

  const fileItems = items.filter((i) => !i.isFolder);
  const totalUncompressed = fileItems.reduce((acc, i) => acc + i.size, 0);
  const pathSegments = currentDir ? currentDir.split('/').filter(Boolean) : [];

  return (
    <div
      className="fixed inset-0 z-50 bg-black/55 backdrop-blur-sm flex items-center justify-center p-2 md:p-6"
      role="dialog"
      aria-label={`Archive viewer: ${entry.name}`}
    >
      <div className="w-full max-w-2xl max-h-[88vh] bg-white dark:bg-[#161B22] rounded-3xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-2xl">
        {/* Header */}
        <div className="flex items-center justify-between gap-3 px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-10 h-10 rounded-xl bg-amber-50 text-amber-700 dark:bg-amber-950/70 dark:text-amber-400 flex items-center justify-center shrink-0">
              <FileArchive className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <h2 className="text-base font-semibold truncate text-slate-900 dark:text-slate-100">
                {entry.name}
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                {fileItems.length} files · {formatBytes(entry.size)}
                {totalUncompressed > 0 ? ` · ${formatBytes(totalUncompressed)} uncompressed` : ''}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-1 shrink-0">
            {isZip && !loading && !error && (
              <button
                onClick={() => setManualViewMode(viewMode === 'grid' ? 'list' : 'grid')}
                className="min-h-[38px] min-w-[38px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500 dark:text-slate-300 transition-colors"
                aria-label={viewMode === 'grid' ? 'Switch to list view' : 'Switch to grid view'}
                title={viewMode === 'grid' ? 'List view' : 'Grid view'}
              >
                {viewMode === 'grid' ? <List className="w-4 h-4" /> : <LayoutGrid className="w-4 h-4" />}
              </button>
            )}
            <button
              onClick={onClose}
              className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500 transition-colors"
              aria-label="Close archive viewer"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Folder Breadcrumb Bar */}
        {isZip && !loading && !error && (
          <div className="flex items-center gap-1.5 px-5 py-2.5 bg-slate-50/80 dark:bg-[#0D1117]/80 border-b border-slate-200/80 dark:border-slate-800 overflow-x-auto">
            {currentDir && (
              <button
                onClick={() => {
                  const nextParts = pathSegments.slice(0, -1);
                  setManualViewMode(null);
                  setCurrentDir(nextParts.join('/'));
                }}
                className="p-1.5 rounded-lg hover:bg-slate-200/70 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 shrink-0"
                aria-label="Up one level inside archive"
              >
                <ArrowLeft className="w-3.5 h-3.5" />
              </button>
            )}
            <button
              onClick={() => {
                setManualViewMode(null);
                setCurrentDir('');
              }}
              className={`text-xs px-2 py-1 rounded-lg whitespace-nowrap transition-colors ${
                currentDir === ''
                  ? 'font-semibold text-slate-900 dark:text-white bg-slate-200/70 dark:bg-slate-800'
                  : 'text-blue-600 dark:text-blue-400 hover:underline'
              }`}
            >
              Archive Root
            </button>
            {pathSegments.map((seg, idx) => {
              const target = pathSegments.slice(0, idx + 1).join('/');
              const isLast = idx === pathSegments.length - 1;
              return (
                <React.Fragment key={target}>
                  <ChevronRight className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                  <button
                    onClick={() => {
                      setManualViewMode(null);
                      setCurrentDir(target);
                    }}
                    className={`text-xs px-2 py-1 rounded-lg whitespace-nowrap transition-colors ${
                      isLast
                        ? 'font-semibold text-slate-900 dark:text-white bg-slate-200/70 dark:bg-slate-800'
                        : 'text-blue-600 dark:text-blue-400 hover:underline'
                    }`}
                  >
                    {seg}
                  </button>
                </React.Fragment>
              );
            })}
            <span className="ml-auto text-[11px] text-slate-400 whitespace-nowrap pl-2">
              Instant preview
            </span>
          </div>
        )}

        {/* Entry Grid / List */}
        <div className="flex-1 overflow-y-auto">
          {loading ? (
            <div className="p-10 text-center text-sm text-slate-500">Reading archive contents...</div>
          ) : error ? (
            <div className="p-8 text-center text-sm text-slate-600 dark:text-slate-300">{error}</div>
          ) : visibleNodes.length === 0 ? (
            <div className="p-10 text-center text-sm text-slate-500">This folder inside the archive is empty.</div>
          ) : viewMode === 'grid' ? (
            <div className="p-4 grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
              {visibleNodes.map((node) => {
                const isChecked = selected.has(node.path);
                const thumbUrl = thumbUrls[node.path];
                const isOpening = openingPath === node.path;
                return (
                  <div
                    key={node.path}
                    onClick={() => handleOpenZipFile(node)}
                    className={`group relative rounded-2xl border overflow-hidden cursor-pointer transition-all bg-slate-50/70 dark:bg-[#121214] ${
                      isChecked
                        ? 'border-blue-600 ring-2 ring-blue-500/20'
                        : 'border-slate-200/80 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700'
                    }`}
                  >
                    {!node.isFolder && (
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          toggleSelect(node.path);
                        }}
                        aria-label={`Select ${node.name}`}
                        className={`absolute top-2 left-2 z-10 w-5 h-5 rounded-md border flex items-center justify-center transition-colors ${
                          isChecked
                            ? 'bg-blue-600 border-blue-600 text-white'
                            : 'bg-black/35 border-white/60 text-transparent group-hover:border-white'
                        }`}
                      >
                        <Check className="w-3.5 h-3.5" />
                      </button>
                    )}

                    <div className="aspect-square w-full bg-slate-100 dark:bg-[#1C1C22] flex items-center justify-center relative overflow-hidden">
                      {thumbUrl ? (
                        <img
                          src={thumbUrl}
                          alt={node.name}
                          className="w-full h-full object-cover"
                          loading="lazy"
                        />
                      ) : (
                        <FileIcon
                          kind={node.kind}
                          extension={node.extension}
                          folderName={node.isFolder ? node.name : undefined}
                          size="lg"
                        />
                      )}
                      {node.kind === 'video' && (
                        <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
                          <div className="w-9 h-9 rounded-full bg-black/60 text-white flex items-center justify-center backdrop-blur-xs">
                            <Play className="w-4 h-4 fill-white ml-0.5" />
                          </div>
                        </div>
                      )}
                      {isOpening && (
                        <div className="absolute inset-0 bg-black/45 flex items-center justify-center text-[11px] font-medium text-white">
                          Opening...
                        </div>
                      )}
                    </div>

                    <div className="p-2.5">
                      <p className="text-xs font-medium truncate text-slate-900 dark:text-slate-100">
                        {node.name}
                      </p>
                      <p className="text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular">
                        {node.isFolder ? 'Folder' : formatBytes(node.size)}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="divide-y divide-slate-100 dark:divide-slate-800/80">
              {visibleNodes.map((node) => {
                const isChecked = selected.has(node.path);
                const isOpening = openingPath === node.path;
                const thumbUrl = thumbUrls[node.path];
                return (
                  <div
                    key={node.path}
                    onClick={() => handleOpenZipFile(node)}
                    className="flex items-center justify-between gap-3 px-4 py-2.5 cursor-pointer hover:bg-slate-50 dark:hover:bg-slate-800/50 transition-colors"
                  >
                    <div className="flex items-center gap-3 min-w-0 flex-1">
                      {!node.isFolder ? (
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            toggleSelect(node.path);
                          }}
                          aria-label={`Select ${node.name}`}
                          className={`w-5 h-5 rounded-md border flex items-center justify-center shrink-0 transition-colors ${
                            isChecked
                              ? 'bg-blue-600 border-blue-600 text-white'
                              : 'border-slate-300 dark:border-slate-700 hover:border-blue-500'
                          }`}
                        >
                          {isChecked && <Check className="w-3.5 h-3.5" />}
                        </button>
                      ) : (
                        <div className="w-5 shrink-0" />
                      )}

                      {thumbUrl ? (
                        <div className="w-10 h-10 rounded-xl overflow-hidden bg-slate-100 dark:bg-slate-800 shrink-0 relative">
                          <img
                            src={thumbUrl}
                            alt={node.name}
                            className="w-full h-full object-cover"
                            loading="lazy"
                          />
                          {node.kind === 'video' && (
                            <div className="absolute inset-0 flex items-center justify-center bg-black/25">
                              <Play className="w-3.5 h-3.5 text-white fill-white" />
                            </div>
                          )}
                        </div>
                      ) : (
                        <FileIcon
                          kind={node.kind}
                          extension={node.extension}
                          folderName={node.isFolder ? node.name : undefined}
                          size="sm"
                        />
                      )}

                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-medium truncate text-slate-900 dark:text-slate-100">
                          {node.name}
                        </p>
                        <p className="text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular">
                          {node.isFolder ? 'Folder · Tap to open' : formatBytes(node.size)}
                        </p>
                      </div>
                    </div>

                    {node.isFolder ? (
                      <ChevronRight className="w-4 h-4 text-slate-400 shrink-0" />
                    ) : (
                      <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-blue-50 text-blue-700 dark:bg-blue-950/60 dark:text-blue-300 text-[11px] font-medium shrink-0">
                        <Eye className="w-3 h-3" />
                        {isOpening ? 'Opening...' : 'Open'}
                      </span>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>

        {isZip && !loading && !error && (
          <div className="flex items-center justify-between gap-3 px-5 py-3.5 border-t border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-[#0D1117]">
            <span className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
              {selected.size > 0 ? `${selected.size} selected` : 'Browse & preview or extract'}
            </span>
            <div className="flex items-center gap-2">
              {selected.size > 0 && (
                <button
                  onClick={() => onExtract(entry, Array.from(selected))}
                  className="px-4 py-2 rounded-xl bg-slate-200 hover:bg-slate-300 dark:bg-slate-800 dark:hover:bg-slate-700 text-xs font-medium transition-colors"
                >
                  Extract Selected
                </button>
              )}
              <button
                onClick={() => onExtract(entry)}
                className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium flex items-center gap-1.5 transition-colors"
              >
                <FolderOutput className="w-4 h-4" />
                Extract All
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
