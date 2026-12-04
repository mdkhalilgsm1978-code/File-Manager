import React, { useEffect, useState } from 'react';
import { X } from 'lucide-react';
import { FileEntry } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { FileIcon } from '../FileIcon';
import { formatBytes, formatFullTimestamp } from '../../utils/formatters';

interface FilePropertiesModalProps {
  entry: FileEntry;
  onClose: () => void;
}

export const FilePropertiesModal: React.FC<FilePropertiesModalProps> = ({ entry, onClose }) => {
  const [resolution, setResolution] = useState<{ w: number; h: number } | null>(null);

  useEffect(() => {
    let active = true;
    let objUrl = '';
    setResolution(null);
    if (entry.kind === 'image' && entry.blobKey) {
      getBlob(entry.blobKey).then((blob) => {
        if (!active || !blob) return;
        objUrl = URL.createObjectURL(blob);
        const img = new Image();
        img.onload = () => {
          if (active && img.naturalWidth > 0 && img.naturalHeight > 0) {
            setResolution({ w: img.naturalWidth, h: img.naturalHeight });
          }
          if (objUrl) URL.revokeObjectURL(objUrl);
        };
        img.onerror = () => {
          if (objUrl) URL.revokeObjectURL(objUrl);
        };
        img.src = objUrl;
      });
    }
    return () => {
      active = false;
      if (objUrl) URL.revokeObjectURL(objUrl);
    };
  }, [entry.id, entry.kind, entry.blobKey]);

  const mpText =
    resolution && resolution.w > 0 && resolution.h > 0
      ? `${resolution.w} × ${resolution.h} px (${((resolution.w * resolution.h) / 1_000_000).toFixed(1)} MP)`
      : null;

  const rows = [
    { label: 'Name', value: entry.name },
    { label: 'Type', value: entry.isFolder ? 'Directory' : `${entry.extension.toUpperCase() || 'File'} (${entry.mimeType})` },
    ...(mpText ? [{ label: 'Resolution', value: mpText }] : []),
    { label: 'Location', value: entry.path },
    { label: 'Volume', value: entry.volume === 'internal' ? 'Internal Storage' : 'External SD Card' },
    { label: 'Size', value: entry.isFolder ? 'Directory container' : `${formatBytes(entry.size)} (${entry.size.toLocaleString()} bytes)` },
    { label: 'Modified', value: formatFullTimestamp(entry.modifiedAt) },
    { label: 'Created', value: formatFullTimestamp(entry.createdAt) },
    { label: 'Attributes', value: `${entry.isHidden ? 'Hidden' : 'Visible'} · ${entry.isFavorite ? 'Favorite' : 'Standard'}` },
  ];

  return (
    <div
      className="fixed inset-0 z-50 bg-black/50 backdrop-blur-sm flex items-end md:items-center justify-center p-0 md:p-4"
      role="dialog"
      aria-label={`Properties for ${entry.name}`}
    >
      <div className="w-full md:max-w-lg bg-white dark:bg-[#161B22] rounded-t-3xl md:rounded-3xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between gap-3 px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center gap-3 min-w-0">
            <FileIcon kind={entry.kind} extension={entry.extension} />
            <div className="min-w-0">
              <h2 className="text-base font-semibold truncate text-slate-900 dark:text-slate-100">
                Properties
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 truncate">{entry.name}</p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500"
            aria-label="Close properties"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-5 space-y-3.5 max-h-[70vh] overflow-y-auto">
          {rows.map((r) => (
            <div key={r.label} className="grid grid-cols-3 gap-3 text-sm">
              <span className="text-slate-500 dark:text-slate-400">{r.label}</span>
              <span className="col-span-2 text-slate-900 dark:text-slate-100 font-mono-tabular text-xs break-all leading-relaxed">
                {r.value}
              </span>
            </div>
          ))}
        </div>

        <div className="px-5 py-3.5 border-t border-slate-200 dark:border-slate-800 flex justify-end">
          <button
            onClick={onClose}
            className="px-4 py-2 rounded-xl bg-slate-900 dark:bg-slate-100 text-white dark:text-slate-900 text-xs font-medium"
          >
            Done
          </button>
        </div>
      </div>
    </div>
  );
};
