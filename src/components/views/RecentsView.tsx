import React, { useEffect, useMemo, useState } from 'react';
import {
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Clock,
  Play,
  RefreshCw,
  Search,
  X,
} from 'lucide-react';
import { FileEntry, RecentBatch } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { FileIcon } from '../FileIcon';
import { formatBytes } from '../../utils/formatters';

interface RecentsViewProps {
  batches: RecentBatch[];
  onOpenFile: (entry: FileEntry, contextList: FileEntry[]) => void;
  onOpenFolderPath: (folderPath: string) => void;
  onRefresh: () => void;
}

const RecentVisualThumb: React.FC<{
  entry: FileEntry;
  overflowCount?: number;
  onClick: () => void;
}> = ({ entry, overflowCount = 0, onClick }) => {
  const [thumbUrl, setThumbUrl] = useState('');

  useEffect(() => {
    let active = true;
    let objUrl = '';
    if (entry.kind === 'image' && entry.blobKey) {
      getBlob(entry.blobKey).then((blob) => {
        if (!active || !blob) return;
        objUrl = URL.createObjectURL(blob);
        setThumbUrl(objUrl);
      });
    }
    return () => {
      active = false;
      if (objUrl) URL.revokeObjectURL(objUrl);
    };
  }, [entry.id, entry.kind, entry.blobKey]);

  return (
    <button
      onClick={onClick}
      className="relative w-24 h-24 shrink-0 rounded-xl overflow-hidden bg-slate-100 dark:bg-[#1C1C21] border border-slate-200/80 dark:border-[#26262E] group"
    >
      {thumbUrl ? (
        <img
          src={thumbUrl}
          alt={entry.name}
          className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-200"
        />
      ) : (
        <div className="w-full h-full flex items-center justify-center">
          <FileIcon kind={entry.kind} extension={entry.extension} size="md" />
        </div>
      )}
      {entry.kind === 'video' && (
        <span className="absolute inset-0 flex items-center justify-center bg-black/30">
          <span className="w-7 h-7 rounded-full bg-black/65 text-white flex items-center justify-center">
            <Play className="w-3.5 h-3.5 fill-white ml-0.5" />
          </span>
        </span>
      )}
      {overflowCount > 0 && (
        <span className="absolute inset-0 bg-black/60 text-white font-semibold text-base flex items-center justify-center font-mono-tabular">
          +{overflowCount}
        </span>
      )}
    </button>
  );
};

export const RecentsView: React.FC<RecentsViewProps> = ({
  batches,
  onOpenFile,
  onOpenFolderPath,
  onRefresh,
}) => {
  const [query, setQuery] = useState('');
  const [collapsedDays, setCollapsedDays] = useState<Record<string, boolean>>({});

  const filteredBatches = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return batches;
    return batches
      .map((b) => {
        const items = b.items.filter(
          (i) => i.name.toLowerCase().includes(q) || b.folderName.toLowerCase().includes(q)
        );
        return items.length > 0 ? { ...b, items } : null;
      })
      .filter(Boolean) as RecentBatch[];
  }, [batches, query]);

  const dayGroups = useMemo(() => {
    const groups = new Map<string, RecentBatch[]>();
    for (const batch of filteredBatches) {
      const list = groups.get(batch.dateBucket) || [];
      list.push(batch);
      groups.set(batch.dateBucket, list);
    }
    return Array.from(groups.entries());
  }, [filteredBatches]);

  return (
    <div className="space-y-4">
      {/* Pill Search */}
      <div className="relative">
        <Search className="w-4 h-4 text-slate-400 absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
        <input
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search recent photos, APKs, or documents"
          className="w-full pl-11 pr-10 py-3 rounded-full bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#222228] text-sm text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:border-blue-500"
        />
        {query && (
          <button
            onClick={() => setQuery('')}
            aria-label="Clear search"
            className="absolute right-3 top-1/2 -translate-y-1/2 w-7 h-7 rounded-full flex items-center justify-center text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
          >
            <X className="w-4 h-4" />
          </button>
        )}
      </div>

      {dayGroups.length === 0 ? (
        <div className="py-16 px-6 text-center rounded-3xl bg-white dark:bg-[#121214] border border-slate-200 dark:border-[#222228] space-y-2">
          <Clock className="w-8 h-8 text-slate-400 mx-auto" />
          <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
            {query ? `No recent files match "${query}"` : 'No recent activity yet'}
          </p>
          <p className="text-xs text-slate-500 dark:text-slate-400">
            New photos, downloads, APKs, and documents will appear here grouped by day.
          </p>
          {!query && (
            <button
              onClick={onRefresh}
              className="mt-2 inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-medium text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-blue-950/30"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              Refresh Timeline
            </button>
          )}
        </div>
      ) : (
        <div className="space-y-5">
          {dayGroups.map(([dayLabel, dayBatches]) => {
            const isCollapsed = Boolean(collapsedDays[dayLabel]);
            return (
              <section key={dayLabel} className="space-y-2.5">
                <button
                  onClick={() =>
                    setCollapsedDays((prev) => ({ ...prev, [dayLabel]: !prev[dayLabel] }))
                  }
                  className="w-full flex items-center justify-between px-1 py-1 text-left"
                >
                  <span className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                    {dayLabel}
                  </span>
                  {isCollapsed ? (
                    <ChevronDown className="w-4 h-4 text-slate-400" />
                  ) : (
                    <ChevronUp className="w-4 h-4 text-slate-400" />
                  )}
                </button>

                {!isCollapsed && (
                  <div className="space-y-3">
                    {dayBatches.map((batch) => {
                      const visuals = batch.items.filter(
                        (i) => i.kind === 'image' || i.kind === 'video'
                      );
                      const nonVisuals = batch.items.filter(
                        (i) => i.kind !== 'image' && i.kind !== 'video'
                      );
                      const slice = visuals.slice(0, 8);

                      return (
                        <div
                          key={batch.id}
                          className="p-4 rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] space-y-3"
                        >
                          <button
                            onClick={() => onOpenFolderPath(batch.folderPath)}
                            className="w-full flex items-center justify-between gap-2 text-left group"
                          >
                            <div className="flex items-center gap-2 min-w-0">
                              <span className="text-sm font-semibold text-slate-900 dark:text-slate-100 truncate">
                                {batch.folderName}
                              </span>
                              <span className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular shrink-0">
                                {batch.timeLabel}
                              </span>
                            </div>
                            <ChevronRight className="w-4 h-4 text-slate-400 group-hover:translate-x-0.5 transition-transform shrink-0" />
                          </button>

                          {slice.length > 0 && (
                            <div className="flex items-center gap-2 overflow-x-auto pb-1">
                              {slice.map((media, idx) => {
                                const overflowCount =
                                  idx === slice.length - 1 && visuals.length > slice.length
                                    ? visuals.length - slice.length + 1
                                    : 0;
                                return (
                                  <RecentVisualThumb
                                    key={media.id}
                                    entry={media}
                                    overflowCount={overflowCount}
                                    onClick={() => onOpenFile(media, batch.items)}
                                  />
                                );
                              })}
                            </div>
                          )}

                          {nonVisuals.length > 0 && (
                            <div className="space-y-2">
                              {nonVisuals.slice(0, 5).map((file) => (
                                <button
                                  key={file.id}
                                  onClick={() => onOpenFile(file, batch.items)}
                                  className="w-full flex items-center gap-3 p-1.5 -mx-1.5 rounded-xl hover:bg-slate-50 dark:hover:bg-[#1C1C22] text-left transition-colors"
                                >
                                  <FileIcon
                                    kind={file.kind}
                                    extension={file.extension}
                                    size="sm"
                                  />
                                  <div className="min-w-0 flex-1">
                                    <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                                      {file.name}
                                    </p>
                                    <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                                      {file.extension ? `${file.extension.toUpperCase()} | ` : ''}
                                      {formatBytes(file.size)}
                                    </p>
                                  </div>
                                </button>
                              ))}
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                )}
              </section>
            );
          })}
        </div>
      )}
    </div>
  );
};
