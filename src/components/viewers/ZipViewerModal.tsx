import React, { useEffect, useState } from 'react';
import { Check, File, FileArchive, Folder, FolderOutput, X } from 'lucide-react';
import { FileEntry, ZipEntryInfo } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { inspectZipBlob } from '../../services/archiveService';
import { formatBytes } from '../../utils/formatters';

interface ZipViewerModalProps {
  entry: FileEntry;
  onClose: () => void;
  onExtract: (entry: FileEntry, selectedPaths?: string[]) => void;
}

export const ZipViewerModal: React.FC<ZipViewerModalProps> = ({
  entry,
  onClose,
  onExtract,
}) => {
  const [items, setItems] = useState<ZipEntryInfo[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const isZip = entry.extension === 'zip' || entry.mimeType.includes('zip');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');

    if (!entry.blobKey) {
      setLoading(false);
      setError('Archive data is unavailable.');
      return;
    }

    if (!isZip) {
      setLoading(false);
      setError(
        `Archive format .${entry.extension.toUpperCase()} preview requires native extraction. Standard ZIP archives can be browsed and extracted directly.`
      );
      return;
    }

    getBlob(entry.blobKey)
      .then(async (blob) => {
        if (!active) return;
        if (!blob) throw new Error('Archive blob not found.');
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

  const toggleSelect = (path: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(path)) next.delete(path);
      else next.add(path);
      return next;
    });
  };

  const fileItems = items.filter((i) => !i.isFolder);
  const totalUncompressed = fileItems.reduce((acc, i) => acc + i.size, 0);

  return (
    <div
      className="fixed inset-0 z-50 bg-black/50 backdrop-blur-sm flex items-center justify-center p-3 md:p-6"
      role="dialog"
      aria-label={`Archive viewer: ${entry.name}`}
    >
      <div className="w-full max-w-2xl max-h-[86vh] bg-white dark:bg-[#161B22] rounded-3xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between gap-4 px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-10 h-10 rounded-xl bg-cyan-50 text-cyan-700 dark:bg-cyan-950/70 dark:text-cyan-400 flex items-center justify-center shrink-0">
              <FileArchive className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <h2 className="text-base font-semibold truncate text-slate-900 dark:text-slate-100">
                {entry.name}
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                {fileItems.length} files · {formatBytes(entry.size)} compressed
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

        <div className="flex-1 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800/80">
          {loading ? (
            <div className="p-8 text-center text-sm text-slate-500">Reading archive contents...</div>
          ) : error ? (
            <div className="p-8 text-center text-sm text-slate-600 dark:text-slate-300">{error}</div>
          ) : items.length === 0 ? (
            <div className="p-8 text-center text-sm text-slate-500">This archive is empty.</div>
          ) : (
            items.map((item) => {
              const isChecked = selected.has(item.path);
              return (
                <div
                  key={item.path}
                  onClick={() => !item.isFolder && toggleSelect(item.path)}
                  className={`flex items-center justify-between gap-3 px-5 py-3 ${
                    !item.isFolder
                      ? 'cursor-pointer hover:bg-slate-50 dark:hover:bg-slate-800/50'
                      : 'bg-slate-50/60 dark:bg-slate-900/40'
                  }`}
                >
                  <div className="flex items-center gap-3 min-w-0">
                    {!item.isFolder ? (
                      <div
                        className={`w-5 h-5 rounded-md border flex items-center justify-center shrink-0 transition-colors ${
                          isChecked
                            ? 'bg-blue-600 border-blue-600 text-white'
                            : 'border-slate-300 dark:border-slate-700'
                        }`}
                      >
                        {isChecked && <Check className="w-3.5 h-3.5" />}
                      </div>
                    ) : (
                      <div className="w-5 h-5 flex items-center justify-center text-blue-600 dark:text-blue-400 shrink-0">
                        <Folder className="w-4 h-4" />
                      </div>
                    )}
                    {!item.isFolder && (
                      <File className="w-4 h-4 text-slate-400 shrink-0" />
                    )}
                    <span className="text-sm truncate text-slate-800 dark:text-slate-200 font-mono-tabular">
                      {item.path}
                    </span>
                  </div>
                  {!item.isFolder && (
                    <span className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular shrink-0">
                      {formatBytes(item.size)}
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
              {selected.size > 0 ? `${selected.size} selected` : 'Extract entire archive'}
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
