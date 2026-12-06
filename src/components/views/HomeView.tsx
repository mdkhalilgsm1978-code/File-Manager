import React from 'react';
import {
  Bluetooth,
  Camera,
  ChevronRight,
  Cloud,
  Download,
  FileArchive,
  FileText,
  HardDrive,
  Heart,
  Image as ImageIcon,
  Lock,
  MessageCircle,
  Music,
  Package,
  Plus,
  Search,
  Send,
  Trash2,
  Video,
} from 'lucide-react';
import {
  AppSettings,
  CloudAccount,
  SmartCategoryId,
  SourceShortcut,
  StorageBreakdown,
  StorageVolume,
} from '../../types/files';
import { CategoryStat } from '../../services/storageDb';
import { SdCardDriveSvg } from '../FileIcon';
import { formatBytes } from '../../utils/formatters';

interface HomeViewProps {
  breakdown: StorageBreakdown | null;
  categoryStats: Record<SmartCategoryId, CategoryStat>;
  sources: SourceShortcut[];
  cloudAccounts: CloudAccount[];
  settings: AppSettings;
  onOpenCategory: (category: SmartCategoryId) => void;
  onOpenVolume: (volume: StorageVolume) => void;
  onOpenSource: (sourceId: string) => void;
  onOpenCloudHub: () => void;
  onOpenSecureVault: () => void;
  onOpenRecycleBin: () => void;
  onOpenAnalyzer: () => void;
  onOpenSearch: () => void;
}

const PRIMARY_TILES: {
  id: SmartCategoryId;
  label: string;
  bg: string;
  icon: React.ReactNode;
}[] = [
  { id: 'images', label: 'Photos', bg: 'bg-blue-600', icon: <ImageIcon className="w-5 h-5 text-white" /> },
  { id: 'videos', label: 'Videos', bg: 'bg-violet-600', icon: <Video className="w-5 h-5 text-white" /> },
  { id: 'audio', label: 'Audio', bg: 'bg-orange-600', icon: <Music className="w-5 h-5 text-white" /> },
  { id: 'documents', label: 'Documents', bg: 'bg-sky-600', icon: <FileText className="w-5 h-5 text-white" /> },
  { id: 'apk', label: 'APKs', bg: 'bg-emerald-600', icon: <Package className="w-5 h-5 text-white" /> },
  { id: 'archives', label: 'Archives', bg: 'bg-[#8D7155]', icon: <FileArchive className="w-5 h-5 text-white" /> },
];

export const HomeView: React.FC<HomeViewProps> = ({
  breakdown,
  categoryStats,
  sources,
  cloudAccounts,
  settings,
  onOpenCategory,
  onOpenVolume,
  onOpenSource,
  onOpenCloudHub,
  onOpenSecureVault,
  onOpenRecycleBin,
  onOpenAnalyzer,
  onOpenSearch,
}) => {
  const internalPct = breakdown
    ? Math.min(100, Math.max(0.5, (breakdown.internalUsedBytes / breakdown.internalCapacityBytes) * 100))
    : 0;
  const sdPct = breakdown
    ? Math.min(100, Math.max(0, (breakdown.sdCardUsedBytes / breakdown.sdCardCapacityBytes) * 100))
    : 0;

  const trashCount = breakdown?.categories.find((c) => c.id === 'trash')?.count ?? 0;
  const secureCount = breakdown?.categories.find((c) => c.id === 'secure')?.count ?? 0;
  const largeStat = categoryStats.large || { count: 0, bytes: 0 };
  const favStat = categoryStats.favorites || { count: 0, bytes: 0 };

  const sourceMeta = (id: string) => {
    switch (id) {
      case 'messenger':
        return { bg: 'bg-[#0084FF]', icon: <Send className="w-4 h-4 text-white" /> };
      case 'whatsapp':
        return { bg: 'bg-[#22C55E]', icon: <MessageCircle className="w-4 h-4 text-white" /> };
      case 'downloads':
        return { bg: 'bg-[#16A34A]', icon: <Download className="w-4 h-4 text-white" /> };
      case 'bluetooth':
        return { bg: 'bg-[#2563EB]', icon: <Bluetooth className="w-4 h-4 text-white" /> };
      default:
        return { bg: 'bg-[#7C3AED]', icon: <Camera className="w-4 h-4 text-white" /> };
    }
  };

  return (
    <div className="space-y-5">
      {/* Pill Search Trigger */}
      <button
        onClick={onOpenSearch}
        className="w-full flex items-center gap-3 px-4 py-3 rounded-full bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#222228] text-left text-sm text-slate-500 dark:text-slate-400 hover:border-slate-300 dark:hover:border-slate-700 transition-colors"
      >
        <Search className="w-4 h-4 text-slate-400 shrink-0" />
        <span className="truncate">Search files, folders, or extensions</span>
      </button>

      {/* Device Storage Hero Card */}
      <div
        onClick={() => onOpenVolume('internal')}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            onOpenVolume('internal');
          }
        }}
        className="p-5 rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 cursor-pointer transition-colors space-y-3.5"
      >
        <div className="flex items-center justify-between gap-2">
          <span className="text-sm font-medium text-slate-900 dark:text-slate-100">
            Device storage
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                onOpenAnalyzer();
              }}
              className="px-2 py-1 rounded-lg text-xs font-semibold text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-blue-950/40"
            >
              Analyze
            </button>
            <ChevronRight className="w-4 h-4 text-slate-400" />
          </div>
        </div>

        <div className="flex items-baseline justify-between gap-3">
          <div className="font-mono-tabular">
            <span className="text-2xl font-bold text-slate-900 dark:text-white">
              {breakdown ? formatBytes(breakdown.internalUsedBytes) : '--'}
            </span>
            <span className="text-sm text-slate-500 dark:text-slate-400 ml-2">
              {breakdown ? `| ${formatBytes(breakdown.internalCapacityBytes, 0)}` : ''}
            </span>
          </div>
          <span className="text-xs font-mono-tabular text-slate-500 dark:text-slate-400">
            {breakdown ? `${internalPct.toFixed(1)}% used` : '--'}
          </span>
        </div>

        <div className="h-2 rounded-full bg-slate-100 dark:bg-[#1C1C22] overflow-hidden">
          <div
            className="h-full bg-blue-600 dark:bg-blue-500 rounded-full transition-all duration-300"
            style={{ width: `${internalPct}%` }}
          />
        </div>
      </div>

      {/* SD Card Volume */}
      {settings.sdCardEnabled && (
        <button
          onClick={() => onOpenVolume('sdcard')}
          className="w-full flex items-center justify-between p-4 rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 text-left transition-colors"
        >
          <div className="flex items-center gap-3">
            <SdCardDriveSvg className="w-10 h-10 shrink-0" />
            <div>
              <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">SD Card</p>
              <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                {breakdown
                  ? `${formatBytes(breakdown.sdCardUsedBytes)} | ${formatBytes(
                      breakdown.sdCardCapacityBytes,
                      0
                    )} (${sdPct.toFixed(1)}%)`
                  : '--'}
              </p>
            </div>
          </div>
          <ChevronRight className="w-4 h-4 text-slate-400" />
        </button>
      )}

      {/* 3x2 Primary Smart Categories Grid */}
      <section aria-label="Categories" className="space-y-3">
        <div className="grid grid-cols-3 sm:grid-cols-6 gap-2.5">
          {PRIMARY_TILES.map((tile) => {
            const stat = categoryStats[tile.id] || { count: 0, bytes: 0 };
            return (
              <button
                key={tile.id}
                onClick={() => onOpenCategory(tile.id)}
                className="flex flex-col items-center justify-center text-center py-3.5 px-2 rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 transition-colors active:scale-[0.98]"
              >
                <div className={`w-10 h-10 rounded-xl ${tile.bg} flex items-center justify-center`}>
                  {tile.icon}
                </div>
                <span className="mt-2 text-xs font-medium text-slate-900 dark:text-slate-100 truncate w-full">
                  {tile.label}
                </span>
                <span className="text-[11px] font-mono-tabular text-slate-500 dark:text-slate-400">
                  {stat.count}
                </span>
              </button>
            );
          })}
        </div>

        {/* Time-saving Quick Access Row: Large Files & Favorites */}
        <div className="grid grid-cols-2 gap-2.5">
          <button
            onClick={() => onOpenCategory('large')}
            className="flex items-center gap-3 px-4 py-3 rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 text-left transition-colors"
          >
            <div className="w-8 h-8 rounded-full bg-orange-500/15 text-orange-500 flex items-center justify-center shrink-0">
              <HardDrive className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <p className="text-xs font-semibold text-slate-900 dark:text-slate-100 truncate">
                Large files
              </p>
              <p className="text-[11px] font-mono-tabular text-slate-500 dark:text-slate-400">
                {largeStat.count} files
              </p>
            </div>
          </button>

          <button
            onClick={() => onOpenCategory('favorites')}
            className="flex items-center gap-3 px-4 py-3 rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 text-left transition-colors"
          >
            <div className="w-8 h-8 rounded-full bg-rose-500/15 text-rose-500 flex items-center justify-center shrink-0">
              <Heart className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <p className="text-xs font-semibold text-slate-900 dark:text-slate-100 truncate">
                Favorites
              </p>
              <p className="text-[11px] font-mono-tabular text-slate-500 dark:text-slate-400">
                {favStat.count} items
              </p>
            </div>
          </button>
        </div>
      </section>

      {/* Sources Section (Messenger, WhatsApp, Downloads, Bluetooth, Screenshots) */}
      <section className="space-y-2">
        <h2 className="px-1 text-xs font-semibold text-slate-500 dark:text-slate-400">Sources</h2>
        <div className="rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
          {sources.map((src) => {
            const meta = sourceMeta(src.id);
            return (
              <button
                key={src.id}
                onClick={() => onOpenSource(src.id)}
                className="w-full flex items-center justify-between px-4 py-3.5 hover:bg-slate-50 dark:hover:bg-[#16161A] first:rounded-t-3xl last:rounded-b-3xl transition-colors text-left"
              >
                <div className="flex items-center gap-3.5">
                  <div className={`w-9 h-9 rounded-xl ${meta.bg} flex items-center justify-center`}>
                    {meta.icon}
                  </div>
                  <span className="text-sm font-medium text-slate-900 dark:text-slate-100">
                    {src.label}
                  </span>
                </div>
                <div className="flex items-center gap-2 text-slate-400">
                  {src.itemCount > 0 && (
                    <span className="text-xs font-mono-tabular">{src.itemCount}</span>
                  )}
                  <ChevronRight className="w-4 h-4" />
                </div>
              </button>
            );
          })}
        </div>
      </section>

      {/* Cloud Drives Section */}
      <section className="space-y-2">
        <div className="flex items-center justify-between px-1">
          <h2 className="text-xs font-semibold text-slate-500 dark:text-slate-400">Cloud Drives</h2>
          <button
            onClick={onOpenCloudHub}
            className="text-xs font-semibold text-blue-600 dark:text-blue-400 hover:underline"
          >
            Manage
          </button>
        </div>
        <button
          onClick={onOpenCloudHub}
          className="w-full flex items-center justify-between p-4 rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 text-left transition-colors"
        >
          <div className="flex items-center gap-3.5 min-w-0">
            <div className="w-9 h-9 rounded-xl bg-blue-600/15 text-blue-500 flex items-center justify-center shrink-0">
              {cloudAccounts.length > 0 ? <Cloud className="w-4 h-4" /> : <Plus className="w-4 h-4" />}
            </div>
            <div className="min-w-0">
              <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                {cloudAccounts.length > 0
                  ? `Connected Cloud Drives (${cloudAccounts.length})`
                  : 'Add Cloud Drive'}
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                {cloudAccounts.length > 0
                  ? cloudAccounts.map((a) => a.displayName).join(', ')
                  : 'Google Drive, OneDrive, Dropbox & WebDAV'}
              </p>
            </div>
          </div>
          <ChevronRight className="w-4 h-4 text-slate-400 shrink-0" />
        </button>
      </section>

      {/* Secure Folder & Recently Deleted Card */}
      <div className="rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
        <button
          onClick={onOpenSecureVault}
          className="w-full flex items-center justify-between px-4 py-3.5 hover:bg-slate-50 dark:hover:bg-[#16161A] rounded-t-3xl text-left transition-colors"
        >
          <div className="flex items-center gap-3.5">
            <div className="w-9 h-9 rounded-xl bg-violet-500/15 text-violet-500 flex items-center justify-center">
              <Lock className="w-4 h-4" />
            </div>
            <div>
              <p className="text-sm font-medium text-slate-900 dark:text-slate-100">
                Secure Folder
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                {secureCount} protected {secureCount === 1 ? 'item' : 'items'}
              </p>
            </div>
          </div>
          <ChevronRight className="w-4 h-4 text-slate-400" />
        </button>

        <button
          onClick={onOpenRecycleBin}
          className="w-full flex items-center justify-between px-4 py-3.5 hover:bg-slate-50 dark:hover:bg-[#16161A] rounded-b-3xl text-left transition-colors"
        >
          <div className="flex items-center gap-3.5">
            <div className="w-9 h-9 rounded-xl bg-slate-100 dark:bg-[#1C1C22] text-slate-500 dark:text-slate-300 flex items-center justify-center">
              <Trash2 className="w-4 h-4" />
            </div>
            <div>
              <p className="text-sm font-medium text-slate-900 dark:text-slate-100">
                Recently deleted
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                {trashCount} {trashCount === 1 ? 'item' : 'items'}
              </p>
            </div>
          </div>
          <ChevronRight className="w-4 h-4 text-slate-400" />
        </button>
      </div>
    </div>
  );
};
