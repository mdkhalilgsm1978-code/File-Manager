import React from 'react';
import { Clock, Search } from 'lucide-react';
import {
  AppSettings,
  FileEntry,
  SmartCategoryId,
  StorageBreakdown,
  StorageVolume,
} from '../../types/files';
import { CategoryStat } from '../../services/storageDb';
import {
  FileIcon,
  MainStorageDriveSvg,
  ManilaFolderSvg,
  SdCardDriveSvg,
  SquircleGlyph,
  StoragePieSvg,
} from '../FileIcon';
import { formatBytes, formatDate } from '../../utils/formatters';

interface HomeViewProps {
  breakdown: StorageBreakdown | null;
  categoryStats: Record<SmartCategoryId, CategoryStat>;
  recentFiles: FileEntry[];
  settings: AppSettings;
  onOpenCategory: (category: SmartCategoryId) => void;
  onOpenVolume: (volume: StorageVolume) => void;
  onOpenAnalyzer: () => void;
  onOpenFile: (entry: FileEntry) => void;
  onOpenSearch: () => void;
}

const CATEGORY_TILES: {
  id: SmartCategoryId;
  label: string;
  variant:
    | 'images'
    | 'audio'
    | 'videos'
    | 'documents'
    | 'apk'
    | 'recent'
    | 'archives'
    | 'large'
    | 'favorites';
}[] = [
  { id: 'images', label: 'Images', variant: 'images' },
  { id: 'audio', label: 'Audio', variant: 'audio' },
  { id: 'videos', label: 'Videos', variant: 'videos' },
  { id: 'documents', label: 'Documents', variant: 'documents' },
  { id: 'apk', label: 'Apps', variant: 'apk' },
  { id: 'recent', label: 'New files', variant: 'recent' },
  { id: 'archives', label: 'Archives', variant: 'archives' },
  { id: 'large', label: 'Large files', variant: 'large' },
  { id: 'favorites', label: 'Favorites', variant: 'favorites' },
];

export const HomeView: React.FC<HomeViewProps> = ({
  breakdown,
  categoryStats,
  recentFiles,
  settings,
  onOpenCategory,
  onOpenVolume,
  onOpenAnalyzer,
  onOpenFile,
  onOpenSearch,
}) => {
  const internalPct = breakdown
    ? Math.min(100, Math.max(0.1, (breakdown.internalUsedBytes / breakdown.internalCapacityBytes) * 100))
    : 0;
  const sdPct = breakdown
    ? Math.min(100, Math.max(0, (breakdown.sdCardUsedBytes / breakdown.sdCardCapacityBytes) * 100))
    : 0;

  const dlStat = categoryStats.downloads || { count: 0, bytes: 0 };

  return (
    <div className="space-y-7">
      {/* Quick Search Trigger */}
      <button
        onClick={onOpenSearch}
        className="w-full flex items-center gap-3 px-4 py-3.5 rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/90 dark:border-slate-800 text-left text-sm text-slate-500 dark:text-slate-400 hover:border-slate-300 dark:hover:border-slate-700 transition-colors"
      >
        <Search className="w-4 h-4 text-slate-400 shrink-0" />
        <span className="truncate">Search files, extensions, or folders...</span>
      </button>

      {/* Primary Icon Tile Grid (Reference Layout: 3-column mobile, expanding cleanly on desktop) */}
      <section aria-label="Storage and categories" className="space-y-5">
        <div className="grid grid-cols-3 sm:grid-cols-4 lg:grid-cols-6 gap-x-3 gap-y-5">
          {/* Main Storage */}
          <button
            onClick={() => onOpenVolume('internal')}
            className="group flex flex-col items-center text-center p-2.5 rounded-2xl hover:bg-white dark:hover:bg-[#161B22] transition-colors active:scale-[0.98]"
          >
            <div className="w-14 h-14 flex items-center justify-center">
              <MainStorageDriveSvg className="w-13 h-13" />
            </div>
            <span className="mt-2 text-sm font-medium text-slate-900 dark:text-slate-100 truncate w-full">
              Main storage
            </span>
            <span className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate w-full">
              {breakdown
                ? `${formatBytes(breakdown.internalUsedBytes)} / ${formatBytes(
                    breakdown.internalCapacityBytes,
                    0
                  )}`
                : '--'}
            </span>
          </button>

          {/* Downloads (Manila folder with blue circular download badge) */}
          <button
            onClick={() => onOpenCategory('downloads')}
            className="group flex flex-col items-center text-center p-2.5 rounded-2xl hover:bg-white dark:hover:bg-[#161B22] transition-colors active:scale-[0.98]"
          >
            <div className="w-14 h-14 flex items-center justify-center">
              <ManilaFolderSvg badge="downloads" className="w-14 h-14" />
            </div>
            <span className="mt-2 text-sm font-medium text-slate-900 dark:text-slate-100 truncate w-full">
              Downloads
            </span>
            <span className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate w-full">
              {formatBytes(dlStat.bytes)} ({dlStat.count})
            </span>
          </button>

          {/* Storage Analysis */}
          <button
            onClick={onOpenAnalyzer}
            className="group flex flex-col items-center text-center p-2.5 rounded-2xl hover:bg-white dark:hover:bg-[#161B22] transition-colors active:scale-[0.98]"
          >
            <div className="w-14 h-14 flex items-center justify-center">
              <StoragePieSvg className="w-13 h-13" />
            </div>
            <span className="mt-2 text-sm font-medium text-slate-900 dark:text-slate-100 truncate w-full">
              Storage Analysis
            </span>
            <span className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate w-full">
              {breakdown ? `${internalPct.toFixed(1)}% used` : '--'}
            </span>
          </button>

          {/* SD Card (when enabled) */}
          {settings.sdCardEnabled && (
            <button
              onClick={() => onOpenVolume('sdcard')}
              className="group flex flex-col items-center text-center p-2.5 rounded-2xl hover:bg-white dark:hover:bg-[#161B22] transition-colors active:scale-[0.98]"
            >
              <div className="w-14 h-14 flex items-center justify-center">
                <SdCardDriveSvg className="w-13 h-13" />
              </div>
              <span className="mt-2 text-sm font-medium text-slate-900 dark:text-slate-100 truncate w-full">
                SD Card
              </span>
              <span className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate w-full">
                {breakdown
                  ? `${formatBytes(breakdown.sdCardUsedBytes)} (${sdPct.toFixed(1)}%)`
                  : '--'}
              </span>
            </button>
          )}

          {/* Smart File Type Categories */}
          {CATEGORY_TILES.map((tile) => {
            const stat = categoryStats[tile.id] || { count: 0, bytes: 0 };
            return (
              <button
                key={tile.id}
                onClick={() => onOpenCategory(tile.id)}
                className="group flex flex-col items-center text-center p-2.5 rounded-2xl hover:bg-white dark:hover:bg-[#161B22] transition-colors active:scale-[0.98]"
              >
                <SquircleGlyph variant={tile.variant} size="lg" />
                <span className="mt-2 text-sm font-medium text-slate-900 dark:text-slate-100 truncate w-full">
                  {tile.label}
                </span>
                <span className="mt-0.5 text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate w-full">
                  {formatBytes(stat.bytes)} ({stat.count})
                </span>
              </button>
            );
          })}
        </div>

        {/* Clean Storage Progress Indicator Bar */}
        {breakdown && (
          <div className="p-4 rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 space-y-2.5">
            <div className="flex items-center justify-between text-xs">
              <span className="font-medium text-slate-700 dark:text-slate-300">
                Device Storage Breakdown
              </span>
              <button
                onClick={onOpenAnalyzer}
                className="font-medium text-blue-600 dark:text-blue-400 hover:underline font-mono-tabular"
              >
                {formatBytes(breakdown.totalUsedBytes)} indexed
              </button>
            </div>
            <div className="h-2 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden flex">
              {breakdown.categories
                .filter((c) => c.bytes > 0 && c.id !== 'secure')
                .map((cat) => {
                  const pct = Math.max(
                    2,
                    (cat.bytes / Math.max(1, breakdown.totalUsedBytes)) * 100
                  );
                  return (
                    <div
                      key={cat.id}
                      className={`${cat.colorClass} h-full`}
                      style={{ width: `${pct}%` }}
                    />
                  );
                })}
            </div>
          </div>
        )}
      </section>

      {/* Recently Accessed */}
      <section aria-labelledby="recent-heading" className="space-y-3">
        <div className="flex items-center justify-between">
          <h2
            id="recent-heading"
            className="text-base font-semibold text-slate-900 dark:text-slate-100 flex items-center gap-2"
          >
            <Clock className="w-4 h-4 text-slate-400" />
            Recently Accessed
          </h2>
          <button
            onClick={() => onOpenCategory('recent')}
            className="text-xs font-medium text-blue-600 dark:text-blue-400 hover:underline"
          >
            View all
          </button>
        </div>

        {recentFiles.length === 0 ? (
          <div className="p-8 rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 text-center text-sm text-slate-500 dark:text-slate-400">
            No recently accessed files yet.
          </div>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
            {recentFiles.slice(0, 6).map((file) => (
              <button
                key={file.id}
                onClick={() => onOpenFile(file)}
                className="flex items-center gap-3 p-3.5 rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 text-left transition-colors"
              >
                <FileIcon
                  kind={file.kind}
                  extension={file.extension}
                  folderName={file.isFolder ? file.name : undefined}
                />
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                    {file.name}
                  </p>
                  <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
                    {formatBytes(file.size)} · {formatDate(file.accessedAt ?? file.modifiedAt)}
                  </p>
                </div>
              </button>
            ))}
          </div>
        )}
      </section>
    </div>
  );
};
