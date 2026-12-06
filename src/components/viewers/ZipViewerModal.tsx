import React, { useEffect, useMemo, useState } from 'react';
import {
  ArrowLeft,
  Check,
  ChevronRight,
  Eye,
  FileArchive,
  FolderOutput,
  X,
} from 'lucide-react';
import { FileEntry, ZipEntryInfo } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import {
  inspectZipBlob,
  readZipEntryBlob,
  registerTempPreviewBlob,
} from '../../services/archiveService';
import { classifyFileKind, formatBytes, getExtension, inferMimeType } from '../../utils/formatters';
import { FileIcon } from '../FileIcon';

interface ZipViewerModalProps {
  entry: FileEntry;
  onClose: () => void;
  onExtract: (entry: FileEntry, selectedPaths?: string[]) => void;
  onPreviewEntry: (virtualEntry: FileEntry) => void;
}

interface ZipDisplayNode {
  path: string;
  name: string;
  isFolder: boolean;
  size: number;
  kind: FileEntry['kind'];
  extension: string;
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
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const isZip = entry.extension === 'zip' || entry.mimeType.includes('zip');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    setCurrentDir('');
    setSelected(new Set());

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

  const toggleSelect = (path: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(path)) next.delete(path);
      else next.add(path);
      return next;
    });
  };

  const handleOpenZipFile = async (node: ZipDisplayNode) => {
    if (node.isFolder) {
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
      const virtualEntry: FileEntry = {
        id: `zip_preview_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
        name: node.name,
        parentId: null,
        volume: entry.volume,
        path: `${entry.path}/${node.path}`,
        isFolder: false,
        mimeType,
        extension: node.extension,
        kind: node.kind,
        size: typedBlob.size || node.size,
        createdAt: entry.createdAt,
        modifiedAt: entry.modifiedAt,
        isHidden: false,
        isFavorite: false,
        inTrash: false,
        inSecureFolder: false,
        blobKey: tempKey,
      };
      onPreviewEntry(virtualEntry);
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
        <div className="flex items-center justify-between gap-4 px-5 py-4 border-b border-slate-200 dark:border-slate-800">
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

          <button
            onClick={onClose}
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500 transition-colors"
            aria-label="Close archive viewer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Folder Breadcrumb Bar */}
        {isZip && !loading && !error && (
          <div className="flex items-center gap-1.5 px-5 py-2.5 bg-slate-50/80 dark:bg-[#0D1117]/80 border-b border-slate-200/80 dark:border-slate-800 overflow-x-auto">
            {currentDir && (
              <button
                onClick={() => {
                  const nextParts = pathSegments.slice(0, -1);
                  setCurrentDir(nextParts.join('/'));
                }}
                className="p-1.5 rounded-lg hover:bg-slate-200/70 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 shrink-0"
                aria-label="Up one level inside archive"
              >
                <ArrowLeft className="w-3.5 h-3.5" />
              </button>
            )}
            <button
              onClick={() => setCurrentDir('')}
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
                    onClick={() => setCurrentDir(target)}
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
              Tap file to preview
            </span>
          </div>
        )}

        {/* Entry List */}
        <div className="flex-1 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800/80">
          {loading ? (
            <div className="p-10 text-center text-sm text-slate-500">Reading archive contents...</div>
          ) : error ? (
            <div className="p-8 text-center text-sm text-slate-600 dark:text-slate-300">{error}</div>
          ) : visibleNodes.length === 0 ? (
            <div className="p-10 text-center text-sm text-slate-500">This folder inside the archive is empty.</div>
          ) : (
            visibleNodes.map((node) => {
              const isChecked = selected.has(node.path);
              const isOpening = openingPath === node.path;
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

                    <FileIcon
                      kind={node.kind}
                      extension={node.extension}
                      folderName={node.isFolder ? node.name : undefined}
                      size="sm"
                    />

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
                      {isOpening ? 'Opening...' : 'Preview'}
                    </span>
                  )}
                </div>
              );
            })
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
