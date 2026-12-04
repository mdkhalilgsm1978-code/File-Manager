import React from 'react';
import {
  Clock,
  Download,
  FileArchive,
  FileText,
  Film,
  Flame,
  HardDrive,
  Heart,
  Image as ImageIcon,
  Music,
  Package,
  Database,
  PieChart,
  Search,
  Sparkles,
} from 'lucide-react';
import {
  AppSettings,
  FileEntry,
  SmartCategoryId,
  StorageBreakdown,
  StorageVolume,
} from '../../types/files';
import { FileIcon } from '../FileIcon';
import { formatBytes, formatDate } from '../../utils/formatters';

interface HomeViewProps {
  breakdown: StorageBreakdown | null;
  categoryCounts: Record<SmartCategoryId, number>;
  recentFiles: FileEntry[];
  settings: AppSettings;
  onOpenCategory: (category: SmartCategoryId) => void;
  onOpenVolume: (volume: StorageVolume) => void;
  onOpenAnalyzer: () => void;
  onOpenFile: (entry: FileEntry) => void;
  onOpenSearch: () => void;
}

const CATEGORIES: {
  id: SmartCategoryId;
  label: string;
  icon: React.ReactNode;
  tint: string;
}[] = [
  {
    id: 'images',
    label: 'Images',
    icon: <ImageIcon className="w-5 h-5" />,
    tint: 'bg-sky-50 text-sky-600 dark:bg-sky-950/70 dark:text-sky-400',
  },
  {
    id: 'videos',
    label: 'Videos',
    icon: <Film className="w-5 h-5" />,
    tint: 'bg-indigo-50 text-indigo-600 dark:bg-indigo-950/70 dark:text-indigo-400',
  },
  {
    id: 'audio',
    label: 'Audio & Music',
    icon: <Music className="w-5 h-5" />,
    tint: 'bg-emerald-50 text-emerald-600 dark:bg-emerald-950/70 dark:text-emerald-400',
  },
  {
    id: 'documents',
    label: 'Documents',
    icon: <FileText className="w-5 h-5" />,
    tint: 'bg-amber-50 text-amber-600 dark:bg-amber-950/70 dark:text-amber-400',
  },
  {
    id: 'downloads',
    label: 'Downloads',
    icon: <Download className="w-5 h-5" />,
    tint: 'bg-blue-50 text-blue-600 dark:bg-blue-950/70 dark:text-blue-400',
  },
  {
    id: 'apk',
    label: 'APK Files',
    icon: <Package className="w-5 h-5" />,
    tint: 'bg-teal-50 text-teal-600 dark:bg-teal-950/70 dark:text-teal-400',
  },
  {
    id: 'archives',
    label: 'ZIP & Archives',
    icon: <FileArchive className="w-5 h-5" />,
    tint: 'bg-cyan-50 text-cyan-700 dark:bg-cyan-950/70 dark:text-cyan-400',
  },
  {
    id: 'recent',
    label: 'Recently Added',
    icon: <Sparkles className="w-5 h-5" />,
    tint: 'bg-violet-50 text-violet-600 dark:bg-violet-950/70 dark:text-violet-400',
  },
  {
    id: 'large',
    label: 'Large Files',
    icon: <Flame className="w-5 h-5" />,
    tint: 'bg-orange-50 text-orange-600 dark:bg-orange-950/70 dark:text-orange-400',
  },
  {
    id: 'favorites',
    label: 'Favorites',
    icon: <Heart className="w-5 h-5" />,
    tint: 'bg-rose-50 text-rose-600 dark:bg-rose-950/70 dark:text-rose-400',
  },
];

export const HomeView: React.FC<HomeViewProps> = ({
  breakdown,
  categoryCounts,
  recentFiles,
  settings,
  onOpenCategory,
  onOpenVolume,
  onOpenAnalyzer,
  onOpenFile,
  onOpenSearch,
}) => {
  const internalPct = breakdown
    ? Math.min(100, Math.max(2, (breakdown.internalUsedBytes / breakdown.internalCapacityBytes) * 100))
    : 0;
  const sdPct = breakdown
    ? Math.min(100, Math.max(1, (breakdown.sdCardUsedBytes / breakdown.sdCardCapacityBytes) * 100))
    : 0;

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

      {/* Storage Usage Cards */}
      <section aria-labelledby="storage-heading" className="space-y-3">
        <div className="flex items-center justify-between">
          <h2
            id="storage-heading"
            className="text-base font-semibold text-slate-900 dark:text-slate-100"
          >
            Storage Volumes
          </h2>
          <button
            onClick={onOpenAnalyzer}
            className="text-xs font-medium text-blue-600 dark:text-blue-400 hover:underline flex items-center gap-1.5"
          >
            <PieChart className="w-3.5 h-3.5" />
            Analyze Storage
          </button>
        </div>

        <div className={`grid grid-cols-1 ${settings.sdCardEnabled ? 'lg:grid-cols-2' : ''} gap-4`}>
          {/* Internal Storage */}
          <div
            onClick={() => onOpenVolume('internal')}
            role="button"
            tabIndex={0}
            onKeyDown={(e) => e.key === 'Enter' && onOpenVolume('internal')}
            className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 hover:border-blue-400/60 dark:hover:border-blue-500/50 transition-colors cursor-pointer space-y-4"
          >
            <div className="flex items-center justify-between gap-3">
              <div className="flex items-center gap-3">
                <div className="w-11 h-11 rounded-2xl bg-blue-50 text-blue-600 dark:bg-blue-950/70 dark:text-blue-400 flex items-center justify-center">
                  <HardDrive className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                    Internal Storage
                  </h3>
                  <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                    {breakdown
                      ? `${formatBytes(breakdown.internalUsedBytes)} used of ${formatBytes(
                          breakdown.internalCapacityBytes
                        )}`
                      : 'Calculating...'}
                  </p>
                </div>
              </div>
              <span className="text-xs font-mono-tabular font-medium text-blue-600 dark:text-blue-400">
                {breakdown ? `${internalPct.toFixed(1)}%` : '--'}
              </span>
            </div>

            <div className="h-2 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden flex">
              {breakdown ? (
                breakdown.categories
                  .filter((c) => c.bytes > 0 && c.id !== 'secure')
                  .map((cat) => {
                    const widthPct = Math.max(
                      1.5,
                      (cat.bytes / Math.max(1, breakdown.internalUsedBytes)) * internalPct
                    );
                    return (
                      <div
                        key={cat.id}
                        className={`${cat.colorClass} h-full`}
                        style={{ width: `${widthPct}%` }}
                      />
                    );
                  })
              ) : (
                <div className="h-full bg-blue-600 w-1/4" />
              )}
            </div>
          </div>

          {/* SD Card */}
          {settings.sdCardEnabled && (
            <div
              onClick={() => onOpenVolume('sdcard')}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => e.key === 'Enter' && onOpenVolume('sdcard')}
              className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 hover:border-teal-400/60 dark:hover:border-teal-500/50 transition-colors cursor-pointer space-y-4"
            >
              <div className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                  <div className="w-11 h-11 rounded-2xl bg-teal-50 text-teal-600 dark:bg-teal-950/70 dark:text-teal-400 flex items-center justify-center">
                    <Database className="w-5 h-5" />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                      External SD Card
                    </h3>
                    <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                      {breakdown
                        ? `${formatBytes(breakdown.sdCardUsedBytes)} used of ${formatBytes(
                            breakdown.sdCardCapacityBytes
                          )}`
                        : 'Calculating...'}
                    </p>
                  </div>
                </div>
                <span className="text-xs font-mono-tabular font-medium text-teal-600 dark:text-teal-400">
                  {breakdown ? `${sdPct.toFixed(1)}%` : '--'}
                </span>
              </div>

              <div className="h-2 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
                <div
                  className="h-full bg-teal-600 rounded-full transition-all"
                  style={{ width: `${sdPct}%` }}
                />
              </div>
            </div>
          )}
        </div>
      </section>

      {/* Smart Categories */}
      <section aria-labelledby="categories-heading" className="space-y-3">
        <div className="flex items-baseline justify-between">
          <h2
            id="categories-heading"
            className="text-base font-semibold text-slate-900 dark:text-slate-100"
          >
            Categories
          </h2>
          <span className="text-xs text-slate-500 dark:text-slate-400">
            Large files &ge; {settings.largeFileThresholdMB} MB
          </span>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3">
          {CATEGORIES.map((cat) => (
            <button
              key={cat.id}
              onClick={() => onOpenCategory(cat.id)}
              className="p-4 rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 text-left transition-all active:scale-[0.98] flex flex-col justify-between gap-3 min-h-[104px]"
            >
              <div className={`w-10 h-10 rounded-xl ${cat.tint} flex items-center justify-center`}>
                {cat.icon}
              </div>
              <div>
                <p className="text-sm font-semibold text-slate-900 dark:text-slate-100 truncate">
                  {cat.label}
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular mt-0.5">
                  {categoryCounts[cat.id] ?? 0} {categoryCounts[cat.id] === 1 ? 'item' : 'items'}
                </p>
              </div>
            </button>
          ))}
        </div>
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
                <FileIcon kind={file.kind} extension={file.extension} />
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
