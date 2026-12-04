import React, { useEffect, useState } from 'react';
import { ChevronRight, Database, Folder, HardDrive, X } from 'lucide-react';
import { FileEntry, StorageVolume } from '../../types/files';
import { listDirectory } from '../../services/storageDb';

interface DestinationPickerModalProps {
  title: string;
  confirmLabel: string;
  sdCardEnabled: boolean;
  showHidden: boolean;
  excludedFolderIds?: Set<string>;
  onConfirm: (targetParentId: string | null, targetVolume: StorageVolume) => void;
  onClose: () => void;
}

export const DestinationPickerModal: React.FC<DestinationPickerModalProps> = ({
  title,
  confirmLabel,
  sdCardEnabled,
  showHidden,
  excludedFolderIds,
  onConfirm,
  onClose,
}) => {
  const [volume, setVolume] = useState<StorageVolume>('internal');
  const [stack, setStack] = useState<{ id: string | null; name: string }[]>([
    { id: null, name: 'Internal Storage' },
  ]);
  const [folders, setFolders] = useState<FileEntry[]>([]);

  const current = stack[stack.length - 1];

  useEffect(() => {
    listDirectory(volume, current.id, showHidden).then((items) => {
      setFolders(
        items.filter((i) => i.isFolder && !(excludedFolderIds && excludedFolderIds.has(i.id)))
      );
    });
  }, [volume, current.id, showHidden, excludedFolderIds]);

  const switchVolume = (v: StorageVolume) => {
    setVolume(v);
    setStack([{ id: null, name: v === 'internal' ? 'Internal Storage' : 'SD Card' }]);
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-black/50 backdrop-blur-sm flex items-end md:items-center justify-center p-0 md:p-4"
      role="dialog"
      aria-label={title}
    >
      <div className="w-full md:max-w-md bg-white dark:bg-[#161B22] rounded-t-3xl md:rounded-3xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-2xl flex flex-col max-h-[82vh]">
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">{title}</h2>
          <button
            onClick={onClose}
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500"
            aria-label="Close destination picker"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {sdCardEnabled && (
          <div className="px-5 pt-3 flex gap-2">
            <button
              onClick={() => switchVolume('internal')}
              className={`flex-1 py-2 px-3 rounded-xl text-xs font-medium flex items-center justify-center gap-1.5 transition-colors ${
                volume === 'internal'
                  ? 'bg-blue-600 text-white'
                  : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              <HardDrive className="w-3.5 h-3.5" />
              Internal Storage
            </button>
            <button
              onClick={() => switchVolume('sdcard')}
              className={`flex-1 py-2 px-3 rounded-xl text-xs font-medium flex items-center justify-center gap-1.5 transition-colors ${
                volume === 'sdcard'
                  ? 'bg-blue-600 text-white'
                  : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
              }`}
            >
              <Database className="w-3.5 h-3.5" />
              SD Card
            </button>
          </div>
        )}

        {/* Breadcrumbs */}
        <div className="px-5 py-2.5 flex items-center gap-1 overflow-x-auto text-xs text-slate-500 dark:text-slate-400 border-b border-slate-100 dark:border-slate-800">
          {stack.map((crumb, idx) => (
            <React.Fragment key={`${crumb.id ?? 'root'}_${idx}`}>
              {idx > 0 && <ChevronRight className="w-3.5 h-3.5 shrink-0" />}
              <button
                onClick={() => setStack(stack.slice(0, idx + 1))}
                className={`whitespace-nowrap px-1.5 py-1 rounded-md hover:bg-slate-100 dark:hover:bg-slate-800 ${
                  idx === stack.length - 1 ? 'font-semibold text-slate-900 dark:text-slate-100' : ''
                }`}
              >
                {crumb.name}
              </button>
            </React.Fragment>
          ))}
        </div>

        {/* Folder List */}
        <div className="flex-1 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800/80 min-h-[220px]">
          {folders.length === 0 ? (
            <div className="p-8 text-center text-xs text-slate-500 dark:text-slate-400">
              No subfolders here. Confirm to use this folder.
            </div>
          ) : (
            folders.map((folder) => (
              <button
                key={folder.id}
                onClick={() => setStack([...stack, { id: folder.id, name: folder.name }])}
                className="w-full flex items-center justify-between gap-3 px-5 py-3 hover:bg-slate-50 dark:hover:bg-slate-800/50 text-left transition-colors"
              >
                <div className="flex items-center gap-3 min-w-0">
                  <div className="w-9 h-9 rounded-xl bg-blue-50 text-blue-600 dark:bg-blue-950/70 dark:text-blue-400 flex items-center justify-center shrink-0">
                    <Folder className="w-4 h-4" />
                  </div>
                  <span className="text-sm font-medium truncate text-slate-800 dark:text-slate-200">
                    {folder.name}
                  </span>
                </div>
                <ChevronRight className="w-4 h-4 text-slate-400 shrink-0" />
              </button>
            ))
          )}
        </div>

        <div className="px-5 py-3.5 border-t border-slate-200 dark:border-slate-800 flex items-center justify-between gap-3 bg-slate-50 dark:bg-[#0D1117]">
          <span className="text-xs text-slate-500 dark:text-slate-400 truncate">
            Into: {current.name}
          </span>
          <div className="flex items-center gap-2 shrink-0">
            <button
              onClick={onClose}
              className="px-4 py-2 rounded-xl text-xs font-medium text-slate-600 dark:text-slate-300 hover:bg-slate-200/60 dark:hover:bg-slate-800"
            >
              Cancel
            </button>
            <button
              onClick={() => onConfirm(current.id, volume)}
              className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium"
            >
              {confirmLabel}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
