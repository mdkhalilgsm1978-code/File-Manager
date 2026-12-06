import React, { useRef, useState } from 'react';
import {
  ArrowDownUp,
  Bookmark,
  ChevronRight,
  Copy,
  Eye,
  EyeOff,
  FileArchive,
  FilePlus,
  FolderInput,
  FolderPlus,
  HardDrive,
  Heart,
  LayoutGrid,
  List,
  Lock,
  RefreshCw,
  Database,
  Search,
  Trash2,
  Upload,
  X,
  Package,
  Play,
} from 'lucide-react';
import {
  AppSettings,
  FileEntry,
  InstalledAppItem,
  SmartCategoryId,
  SortDirection,
  SortField,
  StorageVolume,
  ViewMode,
} from '../../types/files';
import { FileListView } from '../FileListView';
import { formatBytes, formatDate } from '../../utils/formatters';

interface BrowseViewProps {
  mode: 'directory' | 'category' | 'search';
  activeCategory: SmartCategoryId | null;
  activeCategoryFolder: string | null;
  apkTab: 'not_installed' | 'installed';
  installedApps: InstalledAppItem[];
  onChangeApkTab: (tab: 'not_installed' | 'installed') => void;
  onLaunchInstalledApp: (app: InstalledAppItem) => void;
  onUninstallInstalledApp: (app: InstalledAppItem) => void;
  volume: StorageVolume;
  breadcrumbs: { id: string | null; name: string }[];
  entries: FileEntry[];
  loading: boolean;
  searchQuery: string;
  settings: AppSettings;
  selectedIds: Set<string>;
  onSearchChange: (q: string) => void;
  onSelectCategoryFolder: (folderPath: string | null) => void;
  onSwitchVolume: (v: StorageVolume) => void;
  onNavigateBreadcrumb: (idx: number) => void;
  onOpenEntry: (entry: FileEntry) => void;
  onToggleSelect: (id: string) => void;
  onSelectAll: () => void;
  onClearSelection: () => void;
  onRefresh: () => void;
  onChangeSort: (field: SortField, dir: SortDirection) => void;
  onChangeViewMode: (mode: ViewMode) => void;
  onToggleHidden: () => void;
  onNewFolder: () => void;
  onNewTextFile: () => void;
  onImportFiles: (files: FileList) => void;
  onSingleAction: (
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
  onBulkAction: (
    action: 'copy' | 'move' | 'delete' | 'compress' | 'favorite' | 'tag' | 'secure'
  ) => void;
}

const CATEGORY_TITLES: Record<SmartCategoryId, string> = {
  images: 'Images',
  videos: 'Videos',
  audio: 'Audio & Music',
  documents: 'Documents',
  downloads: 'Downloads',
  apk: 'APK Files',
  archives: 'ZIP & Archives',
  recent: 'Recently Added',
  large: 'Large Files',
  favorites: 'Favorites',
};

export const BrowseView: React.FC<BrowseViewProps> = ({
  mode,
  activeCategory,
  activeCategoryFolder,
  apkTab,
  installedApps,
  onChangeApkTab,
  onLaunchInstalledApp,
  onUninstallInstalledApp,
  volume,
  breadcrumbs,
  entries,
  loading,
  searchQuery,
  settings,
  selectedIds,
  onSearchChange,
  onSelectCategoryFolder,
  onSwitchVolume,
  onNavigateBreadcrumb,
  onOpenEntry,
  onToggleSelect,
  onSelectAll,
  onClearSelection,
  onRefresh,
  onChangeSort,
  onChangeViewMode,
  onToggleHidden,
  onNewFolder,
  onNewTextFile,
  onImportFiles,
  onSingleAction,
  onBulkAction,
}) => {
  const [showSortMenu, setShowSortMenu] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const selectionMode = selectedIds.size > 0;
  const allSelected = entries.length > 0 && selectedIds.size === entries.length;

  return (
    <div className="space-y-4">
      <input
        ref={fileInputRef}
        type="file"
        multiple
        className="hidden"
        onChange={(e) => {
          if (e.target.files && e.target.files.length > 0) {
            onImportFiles(e.target.files);
            e.target.value = '';
          }
        }}
      />

      {/* Search Bar */}
      <div className="relative">
        <Search className="w-4 h-4 text-slate-400 absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
        <input
          type="search"
          value={searchQuery}
          onChange={(e) => onSearchChange(e.target.value)}
          placeholder="Search files by name or extension..."
          className="w-full pl-11 pr-10 py-3 rounded-full bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#222228] text-sm text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:border-blue-500"
        />
        {searchQuery && (
          <button
            onClick={() => onSearchChange('')}
            aria-label="Clear search"
            className="absolute right-3 top-1/2 -translate-y-1/2 w-8 h-8 rounded-full flex items-center justify-center text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
          >
            <X className="w-4 h-4" />
          </button>
        )}
      </div>

      {/* Mode Header: Volume Switcher / Category Folder Breadcrumb */}
      {mode === 'category' && activeCategory ? (
        <div className="space-y-3">
          <div className="flex items-center justify-between gap-2 px-4 py-3 rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 overflow-x-auto">
            <div className="flex items-center gap-1.5 min-w-0">
              <button
                onClick={() => onSelectCategoryFolder(null)}
                className={`text-sm whitespace-nowrap transition-colors ${
                  !activeCategoryFolder
                    ? 'font-semibold text-slate-900 dark:text-slate-100'
                    : 'font-medium text-blue-600 dark:text-blue-400 hover:underline'
                }`}
              >
                {CATEGORY_TITLES[activeCategory]}
              </button>
              {activeCategoryFolder && apkTab !== 'installed' && (
                <>
                  <ChevronRight className="w-4 h-4 text-slate-400 shrink-0" />
                  <span className="text-sm font-semibold text-slate-900 dark:text-slate-100 whitespace-nowrap">
                    {activeCategoryFolder.split('/').pop() || activeCategoryFolder}
                  </span>
                </>
              )}
            </div>
          </div>

          {activeCategory === 'apk' && (
            <div className="inline-flex p-1 rounded-2xl bg-slate-200/80 dark:bg-[#161B22] border border-slate-200 dark:border-slate-800">
              <button
                onClick={() => onChangeApkTab('not_installed')}
                className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all ${
                  apkTab === 'not_installed'
                    ? 'bg-white dark:bg-[#232B38] text-slate-900 dark:text-white shadow-sm'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
                }`}
              >
                Not Installed APKs
              </button>
              <button
                onClick={() => onChangeApkTab('installed')}
                className={`px-4 py-2 rounded-xl text-xs font-semibold transition-all flex items-center gap-1.5 ${
                  apkTab === 'installed'
                    ? 'bg-white dark:bg-[#232B38] text-slate-900 dark:text-white shadow-sm'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
                }`}
              >
                <span>Installed Apps</span>
                <span className="px-1.5 py-0.5 rounded-full bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 text-[10px] font-mono-tabular">
                  {installedApps.length}
                </span>
              </button>
            </div>
          )}
        </div>
      ) : mode === 'search' ? (
        <div className="flex items-center justify-between px-1 text-xs text-slate-500 dark:text-slate-400">
          <span className="tabular-nums">
            {entries.length} {entries.length === 1 ? 'result' : 'results'} for &ldquo;{searchQuery}&rdquo;
          </span>
        </div>
      ) : (
        <div className="flex flex-wrap items-center justify-between gap-3">
          {/* Volume tabs */}
          <div className="flex items-center gap-1 p-1 rounded-xl bg-slate-200/70 dark:bg-[#161B22] border border-slate-200/70 dark:border-slate-800">
            <button
              onClick={() => onSwitchVolume('internal')}
              className={`px-3 py-1.5 rounded-lg text-xs font-medium flex items-center gap-1.5 transition-colors whitespace-nowrap ${
                volume === 'internal'
                  ? 'bg-white dark:bg-[#232B38] text-slate-900 dark:text-white shadow-sm'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
              }`}
            >
              <HardDrive className="w-3.5 h-3.5" />
              Internal Storage
            </button>
            {settings.sdCardEnabled && (
              <button
                onClick={() => onSwitchVolume('sdcard')}
                className={`px-3 py-1.5 rounded-lg text-xs font-medium flex items-center gap-1.5 transition-colors whitespace-nowrap ${
                  volume === 'sdcard'
                    ? 'bg-white dark:bg-[#232B38] text-slate-900 dark:text-white shadow-sm'
                    : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-200'
                }`}
              >
                <Database className="w-3.5 h-3.5" />
                SD Card
              </button>
            )}
          </div>

          {/* Directory Action Buttons */}
          <div className="flex items-center gap-2">
            <button
              onClick={onNewFolder}
              className="px-3 py-2 rounded-xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 text-xs font-medium flex items-center gap-1.5 whitespace-nowrap"
            >
              <FolderPlus className="w-3.5 h-3.5 text-blue-600 dark:text-blue-400" />
              New Folder
            </button>
            <button
              onClick={onNewTextFile}
              className="px-3 py-2 rounded-xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 text-xs font-medium flex items-center gap-1.5 whitespace-nowrap"
            >
              <FilePlus className="w-3.5 h-3.5 text-amber-600 dark:text-amber-400" />
              New Note
            </button>
            <button
              onClick={() => fileInputRef.current?.click()}
              className="px-3 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium flex items-center gap-1.5 whitespace-nowrap"
            >
              <Upload className="w-3.5 h-3.5" />
              Import
            </button>
          </div>
        </div>
      )}

      {/* Breadcrumbs & Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
        {mode === 'directory' ? (
          <nav aria-label="Breadcrumb" className="flex items-center gap-1 overflow-x-auto py-1">
            {breadcrumbs.map((crumb, idx) => (
              <React.Fragment key={`${crumb.id ?? 'root'}_${idx}`}>
                {idx > 0 && <ChevronRight className="w-4 h-4 text-slate-400 shrink-0" />}
                <button
                  onClick={() => onNavigateBreadcrumb(idx)}
                  className={`px-2 py-1 rounded-lg text-xs whitespace-nowrap transition-colors ${
                    idx === breadcrumbs.length - 1
                      ? 'font-semibold text-slate-900 dark:text-slate-100 bg-slate-200/60 dark:bg-slate-800'
                      : 'text-slate-500 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800/60'
                  }`}
                >
                  {crumb.name}
                </button>
              </React.Fragment>
            ))}
          </nav>
        ) : (
          <div className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
            {entries.length} {entries.length === 1 ? 'item' : 'items'} in total
          </div>
        )}

        {/* View / Sort / Hidden / Refresh Controls */}
        <div className="flex items-center gap-1.5 relative">
          <button
            onClick={onRefresh}
            className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-800"
            aria-label="Refresh directory"
            title="Refresh"
          >
            <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
          </button>

          <button
            onClick={onToggleHidden}
            className={`min-h-[36px] px-2.5 flex items-center gap-1.5 rounded-xl border text-xs font-medium transition-colors ${
              settings.showHidden
                ? 'bg-blue-50 border-blue-200 text-blue-700 dark:bg-blue-950/60 dark:border-blue-800 dark:text-blue-300'
                : 'bg-white dark:bg-[#161B22] border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-300'
            }`}
            title={settings.showHidden ? 'Showing hidden files' : 'Hidden files hidden'}
          >
            {settings.showHidden ? <Eye className="w-3.5 h-3.5" /> : <EyeOff className="w-3.5 h-3.5" />}
            <span className="hidden sm:inline">Hidden</span>
          </button>

          <div className="relative">
            <button
              onClick={() => setShowSortMenu((s) => !s)}
              className="min-h-[36px] px-2.5 flex items-center gap-1.5 rounded-xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 text-xs font-medium text-slate-700 dark:text-slate-200"
            >
              <ArrowDownUp className="w-3.5 h-3.5" />
              <span className="capitalize">{settings.sortField}</span>
            </button>

            {showSortMenu && (
              <div className="absolute right-0 top-10 z-30 w-44 rounded-2xl bg-white dark:bg-[#1E2530] border border-slate-200 dark:border-slate-700 shadow-xl py-1.5">
                {(['name', 'date', 'size', 'type'] as SortField[]).map((field) => {
                  const active = settings.sortField === field;
                  return (
                    <button
                      key={field}
                      onClick={() => {
                        const nextDir: SortDirection =
                          active && settings.sortDirection === 'asc' ? 'desc' : 'asc';
                        onChangeSort(field, nextDir);
                        setShowSortMenu(false);
                      }}
                      className={`w-full px-3.5 py-2 text-left text-xs flex items-center justify-between ${
                        active
                          ? 'text-blue-600 dark:text-blue-400 font-semibold bg-blue-50/50 dark:bg-blue-950/30'
                          : 'text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800'
                      }`}
                    >
                      <span className="capitalize">{field}</span>
                      {active && (
                        <span className="font-mono-tabular uppercase">
                          {settings.sortDirection}
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          <div className="flex items-center p-0.5 rounded-xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800">
            <button
              onClick={() => onChangeViewMode('list')}
              aria-label="List view"
              className={`min-h-[32px] min-w-[32px] flex items-center justify-center rounded-lg transition-colors ${
                settings.viewMode === 'list'
                  ? 'bg-slate-900 text-white dark:bg-slate-100 dark:text-slate-900'
                  : 'text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
              }`}
            >
              <List className="w-4 h-4" />
            </button>
            <button
              onClick={() => onChangeViewMode('grid')}
              aria-label="Grid view"
              className={`min-h-[32px] min-w-[32px] flex items-center justify-center rounded-lg transition-colors ${
                settings.viewMode === 'grid'
                  ? 'bg-slate-900 text-white dark:bg-slate-100 dark:text-slate-900'
                  : 'text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
              }`}
            >
              <LayoutGrid className="w-4 h-4" />
            </button>
          </div>
        </div>
      </div>

      {/* Multi-select Bulk Toolbar */}
      {selectionMode && (
        <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-2.5 rounded-2xl bg-blue-600 text-white shadow-md">
          <div className="flex items-center gap-3">
            <span className="text-xs font-semibold tabular-nums">
              {selectedIds.size} selected
            </span>
            <button
              onClick={allSelected ? onClearSelection : onSelectAll}
              className="text-xs underline underline-offset-2 hover:opacity-90"
            >
              {allSelected ? 'Deselect all' : 'Select all'}
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-1.5">
            <button
              onClick={() => onBulkAction('copy')}
              className="px-2.5 py-1.5 rounded-lg bg-white/15 hover:bg-white/25 text-xs font-medium flex items-center gap-1"
            >
              <Copy className="w-3.5 h-3.5" />
              Copy
            </button>
            <button
              onClick={() => onBulkAction('move')}
              className="px-2.5 py-1.5 rounded-lg bg-white/15 hover:bg-white/25 text-xs font-medium flex items-center gap-1"
            >
              <FolderInput className="w-3.5 h-3.5" />
              Move
            </button>
            <button
              onClick={() => onBulkAction('compress')}
              className="px-2.5 py-1.5 rounded-lg bg-white/15 hover:bg-white/25 text-xs font-medium flex items-center gap-1"
            >
              <FileArchive className="w-3.5 h-3.5" />
              ZIP
            </button>
            <button
              onClick={() => onBulkAction('tag')}
              className="px-2.5 py-1.5 rounded-lg bg-white/15 hover:bg-white/25 text-xs font-medium flex items-center gap-1"
            >
              <Bookmark className="w-3.5 h-3.5" />
              Tag
            </button>
            <button
              onClick={() => onBulkAction('favorite')}
              className="px-2.5 py-1.5 rounded-lg bg-white/15 hover:bg-white/25 text-xs font-medium flex items-center gap-1"
            >
              <Heart className="w-3.5 h-3.5" />
              Favorite
            </button>
            <button
              onClick={() => onBulkAction('secure')}
              className="px-2.5 py-1.5 rounded-lg bg-white/15 hover:bg-white/25 text-xs font-medium flex items-center gap-1"
            >
              <Lock className="w-3.5 h-3.5" />
              Secure
            </button>
            <button
              onClick={() => onBulkAction('delete')}
              className="px-2.5 py-1.5 rounded-lg bg-rose-500 hover:bg-rose-400 text-xs font-medium flex items-center gap-1"
            >
              <Trash2 className="w-3.5 h-3.5" />
              Delete
            </button>
          </div>
        </div>
      )}

      {/* File List / Grid OR Installed Apps */}
      {mode === 'category' && activeCategory === 'apk' && apkTab === 'installed' ? (
        installedApps.length === 0 ? (
          <div className="py-16 px-6 text-center rounded-3xl border border-dashed border-slate-200 dark:border-slate-800 bg-white/50 dark:bg-[#161B22]/40">
            <p className="text-base font-semibold text-slate-800 dark:text-slate-200">
              No installed apps tracked
            </p>
            <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
              Install an APK package from the Not Installed tab to manage it here.
            </p>
          </div>
        ) : (
          <div className="rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
            {installedApps.map((app) => (
              <div
                key={app.packageName}
                className="flex flex-wrap items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50 dark:hover:bg-slate-800/30 transition-colors"
              >
                <div className="flex items-center gap-3.5 min-w-0 flex-1">
                  {app.iconDataUrl ? (
                    <img
                      src={app.iconDataUrl}
                      alt={app.appLabel}
                      className="w-11 h-11 rounded-2xl object-cover border border-slate-200/80 dark:border-slate-700 shadow-sm shrink-0"
                    />
                  ) : (
                    <div className="w-11 h-11 rounded-2xl bg-emerald-50 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400 flex items-center justify-center shrink-0">
                      <Package className="w-5 h-5" />
                    </div>
                  )}
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <p className="text-sm font-semibold text-slate-900 dark:text-slate-100 truncate">
                        {app.appLabel}
                      </p>
                      <span className="px-1.5 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-[10px] font-mono-tabular text-slate-600 dark:text-slate-300">
                        v{app.versionName}
                      </span>
                    </div>
                    <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular truncate">
                      {app.packageName} · {formatBytes(app.sizeBytes)} · {formatDate(app.installedAt)}
                    </p>
                  </div>
                </div>

                <div className="flex items-center gap-2 shrink-0">
                  <button
                    onClick={() => onLaunchInstalledApp(app)}
                    className="px-3 py-1.5 rounded-xl bg-blue-50 hover:bg-blue-100 dark:bg-blue-950/60 dark:hover:bg-blue-900/60 text-blue-700 dark:text-blue-300 text-xs font-medium inline-flex items-center gap-1"
                  >
                    <Play className="w-3.5 h-3.5" />
                    Open
                  </button>
                  <button
                    onClick={() => onUninstallInstalledApp(app)}
                    className="px-3 py-1.5 rounded-xl bg-rose-50 hover:bg-rose-100 dark:bg-rose-950/60 dark:hover:bg-rose-900/60 text-rose-600 dark:text-rose-400 text-xs font-medium"
                  >
                    Uninstall
                  </button>
                </div>
              </div>
            ))}
          </div>
        )
      ) : loading && entries.length === 0 ? (
        <div className="py-16 text-center text-sm text-slate-500">Loading directory...</div>
      ) : (
        <FileListView
          entries={entries}
          viewMode={settings.viewMode}
          gridColumns={settings.gridColumns}
          selectedIds={selectedIds}
          selectionMode={selectionMode}
          onOpen={onOpenEntry}
          onToggleSelect={onToggleSelect}
          onAction={onSingleAction}
          emptyTitle={
            mode === 'search'
              ? 'No matching files found'
              : mode === 'category'
              ? 'No files in this category'
              : 'This folder is empty'
          }
          emptySubtitle={
            mode === 'search'
              ? 'Try another filename or file extension.'
              : mode === 'category'
              ? 'Files matching this category will appear here automatically.'
              : 'Create a folder, write a note, or import files from your device.'
          }
        />
      )}
    </div>
  );
};
