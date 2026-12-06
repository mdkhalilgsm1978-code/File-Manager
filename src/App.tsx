import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  ArrowLeft,
  Bookmark,
  Clock,
  Folder,
  Loader2,
  Maximize2,
  Minimize2,
  Moon,
  Pin,
  Settings as SettingsIcon,
  SlidersHorizontal,
  Sun,
} from 'lucide-react';
import {
  AppSettings,
  CloudAccount,
  CloudFileItem,
  FileEntry,
  InstalledAppItem,
  NavTab,
  ProgressTask,
  RecentBatch,
  SmartCategoryId,
  SortDirection,
  SortField,
  SourceShortcut,
  StorageBreakdown,
  StorageVolume,
  TagItem,
  ToolScreen,
  ViewMode,
} from './types/files';
import {
  addCloudFilesFromPicker,
  assignTagToEntries,
  CategoryStat,
  copyEntries,
  createFolder,
  createOrUpdateTextFile,
  createTagItem,
  createZipArchive,
  DEFAULT_SETTINGS,
  deleteTagItem,
  ensureSeeded,
  extractZipArchive,
  getBlob,
  getCategoryStats,
  getCloudAccounts,
  getCloudFiles,
  getEntriesForTag,
  getInstalledApps,
  getRecentTimelineBatches,
  getSettings,
  getSmartCategoryEntries,
  getSmartCategoryFilesInFolder,
  getSmartCategoryFolders,
  getSourcesSummary,
  getStorageBreakdown,
  getTagLinks,
  getTags,
  importFiles,
  installApkEntry,
  listDirectory,
  markAccessed,
  moveEntries,
  moveToSecureFolder,
  moveToTrash,
  openSourceFolderById,
  removeCloudAccount,
  removeCloudFileItem,
  removeTagFromEntry,
  renameEntry,
  saveCloudAccount,
  saveSettings,
  searchEntries,
  setFavoritesBulk,
  toggleFavorite,
  uninstallInstalledApp,
} from './services/storageDb';
import type { User } from 'firebase/auth';
import {
  DriveFileEntry,
  downloadDriveFileBlob,
  initGoogleAuth,
  signInWithGoogle,
  signOutGoogle,
} from './services/googleDriveService';
import {
  registerLazyPreviewBlobLoader,
  registerTempPreviewBlob,
} from './services/archiveService';
import { shareFileBlob, triggerBlobDownload } from './services/localMountService';
import { classifyFileKind, getExtension, inferMimeType, isTextEditable, sortEntries } from './utils/formatters';
import { FolioLogoSvg } from './components/FileIcon';
import { HomeView } from './components/views/HomeView';
import { RecentsView } from './components/views/RecentsView';
import { TagsView } from './components/views/TagsView';
import { BrowseView } from './components/views/BrowseView';
import { ToolsView } from './components/views/ToolsView';
import { SettingsView } from './components/views/SettingsView';
import { ImageViewerModal } from './components/viewers/ImageViewerModal';
import { VideoPlayerModal } from './components/viewers/VideoPlayerModal';
import { AudioPlayerBar } from './components/viewers/AudioPlayerBar';
import { DocumentViewerModal } from './components/viewers/DocumentViewerModal';
import { ZipViewerModal } from './components/viewers/ZipViewerModal';
import { ApkInspectorModal } from './components/viewers/ApkInspectorModal';
import { FilePropertiesModal } from './components/modals/FilePropertiesModal';
import { DestinationPickerModal } from './components/modals/DestinationPickerModal';
import { PromptModal } from './components/modals/PromptModal';
import { OnboardingPermissionsModal } from './components/modals/OnboardingPermissionsModal';

type PromptState =
  | { kind: 'new_folder' }
  | { kind: 'new_note' }
  | { kind: 'rename'; entry: FileEntry }
  | { kind: 'compress'; ids: string[]; defaultName: string }
  | null;

type DestinationState =
  | { kind: 'copy'; ids: string[] }
  | { kind: 'move'; ids: string[] }
  | { kind: 'extract'; entry: FileEntry; selectedPaths?: string[] }
  | null;

export default function App() {
  const [ready, setReady] = useState(false);
  const [settings, setSettings] = useState<AppSettings>(DEFAULT_SETTINGS);
  const [activeTab, setActiveTab] = useState<NavTab>('home');
  const [toolScreen, setToolScreen] = useState<ToolScreen>('hub');

  // Browse state
  const [volume, setVolume] = useState<StorageVolume>('internal');
  const [breadcrumbs, setBreadcrumbs] = useState<{ id: string | null; name: string }[]>([
    { id: null, name: 'Device storage' },
  ]);
  const [activeCategory, setActiveCategory] = useState<SmartCategoryId | null>(null);
  const [activeCategoryFolder, setActiveCategoryFolder] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [rawEntries, setRawEntries] = useState<FileEntry[]>([]);
  const [loadingDir, setLoadingDir] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const browseSeqRef = useRef(0);

  // Home, Recents, Tags & Cloud state
  const [breakdown, setBreakdown] = useState<StorageBreakdown | null>(null);
  const [categoryStats, setCategoryStats] = useState<Record<SmartCategoryId, CategoryStat>>({
    images: { count: 0, bytes: 0 },
    videos: { count: 0, bytes: 0 },
    audio: { count: 0, bytes: 0 },
    documents: { count: 0, bytes: 0 },
    downloads: { count: 0, bytes: 0 },
    apk: { count: 0, bytes: 0 },
    archives: { count: 0, bytes: 0 },
    recent: { count: 0, bytes: 0 },
    large: { count: 0, bytes: 0 },
    favorites: { count: 0, bytes: 0 },
  });
  const [favoriteFiles, setFavoriteFiles] = useState<FileEntry[]>([]);
  const [sources, setSources] = useState<SourceShortcut[]>([]);
  const [recentBatches, setRecentBatches] = useState<RecentBatch[]>([]);
  const [tags, setTags] = useState<TagItem[]>([]);
  const [tagLinks, setTagLinks] = useState<Record<string, string[]>>({});
  const [selectedTag, setSelectedTag] = useState<TagItem | null>(null);
  const [selectedTagEntries, setSelectedTagEntries] = useState<FileEntry[]>([]);
  const [cloudAccounts, setCloudAccounts] = useState<CloudAccount[]>([]);
  const [cloudFiles, setCloudFiles] = useState<CloudFileItem[]>([]);
  const [googleUser, setGoogleUser] = useState<User | null>(null);
  const [hasGoogleToken, setHasGoogleToken] = useState(false);
  const [showPermissionsModal, setShowPermissionsModal] = useState(false);
  const [installedApps, setInstalledApps] = useState<InstalledAppItem[]>([]);
  const [apkTab, setApkTab] = useState<'not_installed' | 'installed'>('not_installed');
  const [tagPromptIds, setTagPromptIds] = useState<string[] | null>(null);

  // Viewers & Modals
  const [imageViewer, setImageViewer] = useState<{ list: FileEntry[]; initialId: string } | null>(null);
  const [videoViewer, setVideoViewer] = useState<{ list: FileEntry[]; initialId: string } | null>(null);
  const [audioPlayer, setAudioPlayer] = useState<{ list: FileEntry[]; currentId: string } | null>(null);
  const [audioOpenFullKey, setAudioOpenFullKey] = useState(0);
  const [docViewer, setDocViewer] = useState<FileEntry | null>(null);
  const [zipViewer, setZipViewer] = useState<FileEntry | null>(null);
  const [apkViewer, setApkViewer] = useState<FileEntry | null>(null);
  const [propertiesEntry, setPropertiesEntry] = useState<FileEntry | null>(null);
  const [promptState, setPromptState] = useState<PromptState>(null);
  const [destState, setDestState] = useState<DestinationState>(null);

  // Progress & Toast feedback
  const [task, setTask] = useState<ProgressTask | null>(null);
  const [toast, setToast] = useState<string>('');

  const notify = useCallback((msg: string) => {
    setToast(msg);
  }, []);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(''), 3200);
    return () => clearTimeout(t);
  }, [toast]);

  // Apply Light / Dark / System theme
  useEffect(() => {
    const apply = () => {
      const prefersDark =
        window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
      const isDark = settings.theme === 'dark' || (settings.theme === 'system' && prefersDark);
      document.documentElement.classList.toggle('dark', isDark);
    };
    apply();
    if (settings.theme === 'system' && window.matchMedia) {
      const mq = window.matchMedia('(prefers-color-scheme: dark)');
      mq.addEventListener('change', apply);
      return () => mq.removeEventListener('change', apply);
    }
  }, [settings.theme]);

  const currentFolderId = breadcrumbs[breadcrumbs.length - 1]?.id ?? null;

  const refreshSummaries = useCallback(
    async (cfg: AppSettings) => {
      const thresholdBytes = cfg.largeFileThresholdMB * 1024 * 1024;
      const [bd, stats, favs, srcList, recents, tagList, links, clouds, cFiles, apps] = await Promise.all([
        getStorageBreakdown(),
        getCategoryStats(cfg.showHidden, thresholdBytes),
        getSmartCategoryEntries('favorites', cfg.showHidden, thresholdBytes),
        getSourcesSummary(cfg.showHidden),
        getRecentTimelineBatches(cfg.showHidden),
        getTags(),
        getTagLinks(),
        getCloudAccounts(),
        getCloudFiles(),
        getInstalledApps(),
      ]);
      setBreakdown(bd);
      setCategoryStats(stats);
      setFavoriteFiles(favs);
      setSources(srcList);
      setRecentBatches(recents);
      setTags(tagList);
      setTagLinks(links);
      setCloudAccounts(clouds);
      setCloudFiles(cFiles);
      setInstalledApps(apps);
      if (selectedTag) {
        const tagged = await getEntriesForTag(selectedTag.id);
        setSelectedTagEntries(tagged);
      }
    },
    [selectedTag]
  );

  const refreshBrowseEntries = useCallback(
    async (cfg: AppSettings) => {
      const seq = ++browseSeqRef.current;
      setRawEntries([]);
      setLoadingDir(true);
      try {
        const thresholdBytes = cfg.largeFileThresholdMB * 1024 * 1024;
        let list: FileEntry[] = [];
        if (searchQuery.trim()) {
          list = await searchEntries(searchQuery, cfg.showHidden);
        } else if (activeCategory === 'favorites') {
          list = await getSmartCategoryEntries('favorites', cfg.showHidden, thresholdBytes);
        } else if (activeCategory && activeCategoryFolder) {
          list = await getSmartCategoryFilesInFolder(
            activeCategory,
            activeCategoryFolder,
            cfg.showHidden,
            thresholdBytes
          );
        } else if (activeCategory) {
          list = await getSmartCategoryFolders(activeCategory, cfg.showHidden, thresholdBytes);
        } else {
          list = await listDirectory(volume, currentFolderId, cfg.showHidden);
        }
        if (seq === browseSeqRef.current) {
          setRawEntries(list);
        }
      } finally {
        if (seq === browseSeqRef.current) {
          setLoadingDir(false);
        }
      }
    },
    [searchQuery, activeCategory, activeCategoryFolder, volume, currentFolderId]
  );

  const refreshAll = useCallback(async () => {
    await Promise.all([refreshSummaries(settings), refreshBrowseEntries(settings)]);
  }, [refreshSummaries, refreshBrowseEntries, settings]);

  // Google Auth session listener (in-memory token only)
  useEffect(() => {
    return initGoogleAuth((session) => {
      setGoogleUser(session.user);
      setHasGoogleToken(session.hasToken);
    });
  }, []);

  // Boot sequence
  useEffect(() => {
    (async () => {
      await ensureSeeded();
      const loaded = await getSettings();
      setSettings(loaded);
      if (!loaded.hasCompletedOnboarding) {
        setShowPermissionsModal(true);
      }
      await refreshSummaries(loaded);
      await refreshBrowseEntries(loaded);
      setReady(true);
    })();
  }, []);

  // Re-fetch browse list when directory/category/search/hidden changes
  useEffect(() => {
    if (!ready) return;
    refreshBrowseEntries(settings);
    setSelectedIds(new Set());
  }, [
    ready,
    volume,
    currentFolderId,
    activeCategory,
    activeCategoryFolder,
    searchQuery,
    settings.showHidden,
    settings.largeFileThresholdMB,
    refreshBrowseEntries,
  ]);

  const sortedEntries = useMemo(
    () => sortEntries(rawEntries, settings.sortField, settings.sortDirection),
    [rawEntries, settings.sortField, settings.sortDirection]
  );

  const updateSettings = async (patch: Partial<AppSettings>) => {
    const next = { ...settings, ...patch };
    setSettings(next);
    await saveSettings(next);
    if (patch.showHidden !== undefined || patch.largeFileThresholdMB !== undefined) {
      await refreshSummaries(next);
    }
  };

  const runProgressTask = async (
    label: string,
    work: (onProgress: (current: number, total: number, currentItem?: string) => void) => Promise<void>
  ): Promise<boolean> => {
    const id = `task_${Date.now()}`;
    setTask({ id, label, current: 0, total: 1, status: 'running', minimized: false });
    try {
      await work((current, total, currentItem) => {
        setTask((prev) => ({
          id,
          label,
          current,
          total: Math.max(1, total),
          currentItem,
          minimized: prev?.id === id ? prev.minimized : false,
          status: 'running',
        }));
      });
      setTask(null);
      await refreshAll();
      return true;
    } catch (err) {
      setTask(null);
      notify(err instanceof Error ? err.message : 'Operation failed.');
      return false;
    }
  };

  const handleOpenEntry = async (entry: FileEntry, contextList?: FileEntry[]) => {
    if (entry.isFolder) {
      setRawEntries([]);
      setLoadingDir(true);
      if (activeCategory && activeCategory !== 'favorites' && activeTab === 'browse') {
        setActiveCategoryFolder(entry.path);
        return;
      }
      setSearchQuery('');
      setActiveCategory(null);
      setActiveCategoryFolder(null);
      setVolume(entry.volume);
      setBreadcrumbs((prev) => [...prev, { id: entry.id, name: entry.name }]);
      setActiveTab('browse');
      return;
    }

    if (!entry.id.startsWith('zip_preview_')) {
      await markAccessed(entry.id);
      refreshSummaries(settings);
    }

    const pool = contextList || sortedEntries;

    if (entry.kind === 'image') {
      const imgs = pool.filter((e) => e.kind === 'image');
      setImageViewer({
        list: imgs.some((i) => i.id === entry.id) ? imgs : [entry],
        initialId: entry.id,
      });
    } else if (entry.kind === 'video') {
      const vids = pool.filter((e) => e.kind === 'video');
      setVideoViewer({
        list: vids.some((v) => v.id === entry.id) ? vids : [entry],
        initialId: entry.id,
      });
    } else if (entry.kind === 'audio') {
      const tracks = pool.filter((e) => e.kind === 'audio');
      setAudioPlayer({
        list: tracks.some((t) => t.id === entry.id) ? tracks : [entry],
        currentId: entry.id,
      });
      setAudioOpenFullKey((k) => k + 1);
    } else if (entry.kind === 'apk') {
      setApkViewer(entry);
    } else if (entry.kind === 'archive') {
      setZipViewer(entry);
    } else if (entry.kind === 'document' || isTextEditable(entry)) {
      setDocViewer(entry);
    } else {
      setPropertiesEntry(entry);
    }
  };

  const handleShareOrDownload = async (entry: FileEntry) => {
    if (!entry.blobKey) return;
    const blob = await getBlob(entry.blobKey);
    if (!blob) {
      notify('File data unavailable.');
      return;
    }
    try {
      const res = await shareFileBlob(entry, blob);
      if (res === 'downloaded') notify(`Downloaded "${entry.name}".`);
    } catch {
      triggerBlobDownload(blob, entry.name);
      notify(`Downloaded "${entry.name}".`);
    }
  };

  const handleSingleAction = async (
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
  ) => {
    switch (action) {
      case 'rename':
        setPromptState({ kind: 'rename', entry });
        break;
      case 'copy':
        setDestState({ kind: 'copy', ids: [entry.id] });
        break;
      case 'move':
        setDestState({ kind: 'move', ids: [entry.id] });
        break;
      case 'tag':
        setTagPromptIds([entry.id]);
        break;
      case 'favorite': {
        const updated = await toggleFavorite(entry.id);
        await refreshAll();
        if (updated) {
          notify(updated.isFavorite ? 'Added to Favorites.' : 'Removed from Favorites.');
        }
        break;
      }
      case 'compress':
        setPromptState({
          kind: 'compress',
          ids: [entry.id],
          defaultName: `${entry.name.replace(/\.[^.]+$/, '')}.zip`,
        });
        break;
      case 'secure': {
        if (!settings.securePinHash) {
          notify('Set up a Secure Folder PIN in Tools -> Secure Folder first.');
          setActiveTab('tools');
          setToolScreen('secure');
          return;
        }
        const ok = await runProgressTask('Moving to Secure Folder...', async (onProgress) => {
          await moveToSecureFolder([entry.id], onProgress);
        });
        if (ok) notify(`Moved "${entry.name}" to Secure Folder.`);
        break;
      }
      case 'share':
        await handleShareOrDownload(entry);
        break;
      case 'properties':
        setPropertiesEntry(entry);
        break;
      case 'delete': {
        const ok = await runProgressTask('Moving to Recycle Bin...', async (onProgress) => {
          await moveToTrash([entry.id], onProgress);
        });
        if (ok) notify(`Moved "${entry.name}" to Recycle Bin.`);
        break;
      }
    }
  };

  const handleBulkAction = async (
    action: 'copy' | 'move' | 'delete' | 'compress' | 'favorite' | 'tag' | 'secure'
  ) => {
    const ids = Array.from(selectedIds);
    if (ids.length === 0) return;

    switch (action) {
      case 'copy':
        setDestState({ kind: 'copy', ids });
        break;
      case 'move':
        setDestState({ kind: 'move', ids });
        break;
      case 'tag':
        setTagPromptIds(ids);
        break;
      case 'compress':
        setPromptState({
          kind: 'compress',
          ids,
          defaultName: `Archive_${new Date().toISOString().slice(0, 10)}.zip`,
        });
        break;
      case 'favorite':
        await setFavoritesBulk(ids, true);
        setSelectedIds(new Set());
        await refreshAll();
        notify(`Added ${ids.length} items to Favorites.`);
        break;
      case 'secure': {
        if (!settings.securePinHash) {
          notify('Set up a Secure Folder PIN in Tools -> Secure Folder first.');
          setActiveTab('tools');
          setToolScreen('secure');
          return;
        }
        let movedCount = 0;
        const ok = await runProgressTask('Securing files...', async (onProgress) => {
          movedCount = await moveToSecureFolder(ids, onProgress);
        });
        setSelectedIds(new Set());
        if (ok) notify(`Moved ${movedCount} item(s) to Secure Folder.`);
        break;
      }
      case 'delete': {
        const ok = await runProgressTask('Moving to Recycle Bin...', async (onProgress) => {
          await moveToTrash(ids, onProgress);
        });
        setSelectedIds(new Set());
        if (ok) notify(`Moved ${ids.length} items to Recycle Bin.`);
        break;
      }
    }
  };

  const handleSwitchVolume = (v: StorageVolume) => {
    setRawEntries([]);
    setLoadingDir(true);
    setVolume(v);
    setActiveCategory(null);
    setActiveCategoryFolder(null);
    setSearchQuery('');
    setBreadcrumbs([{ id: null, name: v === 'internal' ? 'Device storage' : 'SD Card' }]);
  };

  const handleBrowseBack = () => {
    if (searchQuery.trim()) {
      setRawEntries([]);
      setLoadingDir(true);
      setSearchQuery('');
      return;
    }
    if (activeCategory) {
      if (activeCategoryFolder) {
        setRawEntries([]);
        setLoadingDir(true);
        setActiveCategoryFolder(null);
        return;
      }
      setRawEntries([]);
      setActiveCategory(null);
      setActiveCategoryFolder(null);
      setActiveTab('home');
      return;
    }
    if (breadcrumbs.length > 1) {
      setRawEntries([]);
      setLoadingDir(true);
      setBreadcrumbs((b) => b.slice(0, -1));
      return;
    }
    setActiveTab('home');
  };

  const handleSelectTag = async (tag: TagItem | null) => {
    setSelectedTag(tag);
    if (tag) {
      const items = await getEntriesForTag(tag.id);
      setSelectedTagEntries(items);
    } else {
      setSelectedTagEntries([]);
    }
  };

  const browseMode: 'directory' | 'category' | 'search' = searchQuery.trim()
    ? 'search'
    : activeCategory
    ? 'category'
    : 'directory';

  const mobileNavItems: { id: NavTab; label: string; icon: React.ReactNode }[] = [
    { id: 'home', label: 'Files', icon: <Folder className="w-5 h-5" /> },
    { id: 'recents', label: 'Recents', icon: <Clock className="w-5 h-5" /> },
    { id: 'tags', label: 'Tag', icon: <Bookmark className="w-5 h-5" /> },
    { id: 'tools', label: 'Tools', icon: <SlidersHorizontal className="w-5 h-5" /> },
  ];

  const desktopNavItems: { id: NavTab; label: string; icon: React.ReactNode }[] = [
    ...mobileNavItems,
    { id: 'settings', label: 'Settings', icon: <SettingsIcon className="w-5 h-5" /> },
  ];

  const isDarkActive =
    settings.theme === 'dark' ||
    (settings.theme === 'system' &&
      typeof window !== 'undefined' &&
      window.matchMedia?.('(prefers-color-scheme: dark)').matches);

  const pageTitle =
    activeTab === 'home'
      ? 'Folio Files'
      : activeTab === 'recents'
      ? 'Recents'
      : activeTab === 'tags'
      ? selectedTag?.name || 'Tag'
      : activeTab === 'browse'
      ? 'Device storage'
      : activeTab === 'tools'
      ? 'Tools'
      : 'Settings';

  return (
    <div className="min-h-screen flex flex-col md:flex-row bg-[#F6F7F9] dark:bg-[#000000] text-slate-900 dark:text-slate-100">
      {/* Desktop Navigation Rail */}
      <aside className="hidden md:flex md:flex-col md:w-20 lg:w-60 shrink-0 border-r border-slate-200/80 dark:border-[#1E1E24] bg-white dark:bg-[#0B0B0D] p-3 lg:p-4 justify-between sticky top-0 h-screen">
        <div className="space-y-6">
          <div className="px-2 py-1.5 flex items-center gap-3">
            <FolioLogoSvg className="w-9 h-9 shrink-0" />
            <span className="hidden lg:block font-display font-bold text-base tracking-tight whitespace-nowrap">
              Folio Files
            </span>
          </div>

          <nav className="space-y-1.5" aria-label="Primary navigation">
            {desktopNavItems.map((item) => {
              const active =
                activeTab === item.id || (item.id === 'home' && activeTab === 'browse');
              return (
                <button
                  key={item.id}
                  onClick={() => {
                    setActiveTab(item.id);
                    if (item.id === 'tools') setToolScreen('hub');
                    if (item.id === 'tags') setSelectedTag(null);
                  }}
                  className={`w-full flex items-center justify-center lg:justify-start gap-3 px-3 py-3 rounded-2xl text-sm font-medium transition-colors ${
                    active
                      ? 'bg-blue-50 text-blue-700 dark:bg-[#1C1C22] dark:text-white'
                      : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-[#141418]'
                  }`}
                >
                  {item.icon}
                  <span className="hidden lg:inline whitespace-nowrap">{item.label}</span>
                </button>
              );
            })}
          </nav>
        </div>

        <button
          onClick={() => updateSettings({ theme: isDarkActive ? 'light' : 'dark' })}
          className="flex items-center justify-center lg:justify-start gap-3 px-3 py-2.5 rounded-2xl text-xs font-medium text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-[#141418] transition-colors"
        >
          {isDarkActive ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
          <span className="hidden lg:inline">{isDarkActive ? 'Light Mode' : 'Dark Mode'}</span>
        </button>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 flex flex-col min-w-0 pb-20 md:pb-8">
        {/* Top App Bar */}
        <header className="sticky top-0 z-30 h-14 px-4 md:px-8 bg-[#F6F7F9]/90 dark:bg-[#000000]/90 backdrop-blur-md border-b border-slate-200/70 dark:border-[#1E1E24] flex items-center justify-between gap-4">
          <div className="flex items-center gap-2.5 min-w-0">
            {(activeTab === 'browse' || activeTab === 'settings') && (
              <button
                onClick={() => {
                  if (activeTab === 'settings') setActiveTab('home');
                  else handleBrowseBack();
                }}
                className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl hover:bg-slate-200/70 dark:hover:bg-[#1C1C22] text-slate-700 dark:text-slate-200"
                aria-label="Back"
              >
                <ArrowLeft className="w-4 h-4" />
              </button>
            )}
            {activeTab === 'home' && <FolioLogoSvg className="w-7 h-7 md:hidden shrink-0" />}
            <span className="font-display font-bold text-xl tracking-tight text-slate-900 dark:text-white whitespace-nowrap truncate">
              {pageTitle}
            </span>
          </div>

          <div className="flex items-center gap-1">
            {activeTab !== 'settings' && (
              <button
                onClick={() => setActiveTab('settings')}
                className="min-h-[38px] min-w-[38px] flex items-center justify-center rounded-xl hover:bg-slate-200/70 dark:hover:bg-[#1C1C22] text-slate-600 dark:text-slate-300"
                aria-label="Settings"
              >
                <SettingsIcon className="w-4 h-4" />
              </button>
            )}
            <button
              onClick={() => updateSettings({ theme: isDarkActive ? 'light' : 'dark' })}
              className="md:hidden min-h-[38px] min-w-[38px] flex items-center justify-center rounded-xl hover:bg-slate-200/70 dark:hover:bg-[#1C1C22] text-slate-600 dark:text-slate-300"
              aria-label="Toggle theme"
            >
              {isDarkActive ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            </button>
          </div>
        </header>

        <main className="flex-1 w-full max-w-6xl mx-auto px-4 md:px-8 py-4 md:py-6">
          {!ready ? (
            <div className="py-20 text-center text-sm text-slate-500">Initializing storage...</div>
          ) : activeTab === 'home' ? (
            <HomeView
              breakdown={breakdown}
              categoryStats={categoryStats}
              sources={sources}
              cloudAccounts={cloudAccounts}
              cloudFilesCount={cloudFiles.length}
              googleEmail={hasGoogleToken ? googleUser?.email || googleUser?.displayName || null : null}
              settings={settings}
              onOpenCategory={(cat) => {
                setRawEntries([]);
                setLoadingDir(true);
                setSearchQuery('');
                setActiveCategory(cat);
                setActiveCategoryFolder(null);
                setActiveTab('browse');
              }}
              onOpenVolume={(vol) => {
                handleSwitchVolume(vol);
                setActiveTab('browse');
              }}
              onOpenSource={async (sourceId) => {
                const folder = await openSourceFolderById(sourceId);
                if (folder) {
                  setSearchQuery('');
                  setActiveCategory(null);
                  setActiveCategoryFolder(null);
                  setVolume(folder.volume);
                  setBreadcrumbs([
                    { id: null, name: 'Device storage' },
                    { id: folder.id, name: folder.name },
                  ]);
                  setActiveTab('browse');
                } else {
                  handleSwitchVolume('internal');
                  setActiveTab('browse');
                }
              }}
              onOpenCloudHub={() => {
                setActiveTab('tools');
                setToolScreen('cloud');
              }}
              onOpenSecureVault={() => {
                setActiveTab('tools');
                setToolScreen('secure');
              }}
              onOpenRecycleBin={() => {
                setActiveTab('tools');
                setToolScreen('trash');
              }}
              onOpenAnalyzer={() => {
                setActiveTab('tools');
                setToolScreen('analyzer');
              }}
              onOpenSearch={() => {
                handleSwitchVolume('internal');
                setActiveTab('browse');
              }}
            />
          ) : activeTab === 'recents' ? (
            <RecentsView
              batches={recentBatches}
              onOpenFile={(entry, list) => handleOpenEntry(entry, list)}
              onOpenFolderPath={(folderPath) => {
                const seg = folderPath.split('/').filter(Boolean).pop() || 'Device storage';
                handleSwitchVolume('internal');
                setSearchQuery(seg === 'Internal Storage' || seg === 'Device storage' ? '' : '');
                setActiveTab('browse');
              }}
              onRefresh={refreshAll}
            />
          ) : activeTab === 'tags' ? (
            <TagsView
              tags={tags}
              tagLinks={tagLinks}
              selectedTag={selectedTag}
              selectedTagEntries={selectedTagEntries}
              onSelectTag={handleSelectTag}
              onCreateTag={async (name, color) => {
                const updated = await createTagItem(name, color);
                setTags(updated);
                notify(`Created tag "${name}".`);
              }}
              onDeleteTag={async (tag) => {
                const updated = await deleteTagItem(tag.id);
                setTags(updated);
                setSelectedTag(null);
                setTagLinks(await getTagLinks());
                notify(`Removed tag "${tag.name}".`);
              }}
              onUntagEntry={async (tagId, entryId) => {
                const links = await removeTagFromEntry(tagId, entryId);
                setTagLinks(links);
                setSelectedTagEntries(await getEntriesForTag(tagId));
                notify('Removed from tag.');
              }}
              onOpenFile={(entry, list) => handleOpenEntry(entry, list)}
            />
          ) : activeTab === 'browse' ? (
            <BrowseView
              mode={browseMode}
              activeCategory={activeCategory}
              activeCategoryFolder={activeCategoryFolder}
              apkTab={apkTab}
              installedApps={installedApps}
              onChangeApkTab={setApkTab}
              onLaunchInstalledApp={(app) => {
                notify(`${app.appLabel} (v${app.versionName}) · ${app.packageName}`);
              }}
              onUninstallInstalledApp={async (app) => {
                const updated = await uninstallInstalledApp(app.packageName);
                setInstalledApps(updated);
                notify(`Uninstalled "${app.appLabel}".`);
              }}
              volume={volume}
              breadcrumbs={breadcrumbs}
              entries={sortedEntries}
              loading={loadingDir}
              searchQuery={searchQuery}
              settings={settings}
              selectedIds={selectedIds}
              onSearchChange={(q) => {
                setRawEntries([]);
                setLoadingDir(true);
                setSearchQuery(q);
              }}
              onSelectCategoryFolder={(folderPath) => {
                setRawEntries([]);
                setLoadingDir(true);
                setActiveCategoryFolder(folderPath);
              }}
              onSwitchVolume={handleSwitchVolume}
              onNavigateBreadcrumb={(idx) => {
                setRawEntries([]);
                setLoadingDir(true);
                setBreadcrumbs((b) => b.slice(0, idx + 1));
              }}
              onOpenEntry={(entry) => handleOpenEntry(entry, sortedEntries)}
              onToggleSelect={(id) =>
                setSelectedIds((prev) => {
                  const next = new Set(prev);
                  if (next.has(id)) next.delete(id);
                  else next.add(id);
                  return next;
                })
              }
              onSelectAll={() => setSelectedIds(new Set(sortedEntries.map((e) => e.id)))}
              onClearSelection={() => setSelectedIds(new Set())}
              onRefresh={refreshAll}
              onChangeSort={(field: SortField, dir: SortDirection) =>
                updateSettings({ sortField: field, sortDirection: dir })
              }
              onChangeViewMode={(viewMode: ViewMode) => updateSettings({ viewMode })}
              onToggleHidden={() => updateSettings({ showHidden: !settings.showHidden })}
              onNewFolder={() => setPromptState({ kind: 'new_folder' })}
              onNewTextFile={() => setPromptState({ kind: 'new_note' })}
              onImportFiles={(fileList) => {
                const files = Array.from(fileList);
                runProgressTask(`Importing ${files.length} file(s)...`, async (onProgress) => {
                  await importFiles(files, currentFolderId, volume, onProgress);
                });
                notify(`Imported ${files.length} file(s).`);
              }}
              onSingleAction={handleSingleAction}
              onBulkAction={handleBulkAction}
            />
          ) : activeTab === 'tools' ? (
            <ToolsView
              screen={toolScreen}
              onNavigateScreen={setToolScreen}
              breakdown={breakdown}
              favorites={favoriteFiles}
              cloudAccounts={cloudAccounts}
              cloudFiles={cloudFiles}
              googleUser={googleUser}
              hasGoogleToken={hasGoogleToken}
              onGoogleSignIn={async () => {
                try {
                  const res = await signInWithGoogle();
                  setGoogleUser(res.user);
                  setHasGoogleToken(true);
                  notify(`Signed in as ${res.user.email || res.user.displayName || 'Google user'}.`);
                } catch (err) {
                  notify(err instanceof Error ? err.message : 'Google sign-in cancelled.');
                }
              }}
              onGoogleSignOut={async () => {
                await signOutGoogle();
                setGoogleUser(null);
                setHasGoogleToken(false);
                notify('Signed out of Google Drive.');
              }}
              onPreviewDriveFile={async (driveFile, siblings) => {
                try {
                  const { blob, effectiveName, effectiveMimeType } = await downloadDriveFileBlob(driveFile);
                  const tempKey = registerTempPreviewBlob(blob);
                  const toVirtualEntry = (df: DriveFileEntry, key: string, nameOverride?: string, mimeOverride?: string, sizeOverride?: number): FileEntry => {
                    const finalName = nameOverride || df.name;
                    const finalMime = mimeOverride || df.mimeType || inferMimeType(finalName, false);
                    return {
                      id: `zip_preview_drive_${df.id}`,
                      name: finalName,
                      parentId: null,
                      volume: 'internal',
                      path: `/Google Drive/${finalName}`,
                      isFolder: false,
                      mimeType: finalMime,
                      extension: getExtension(finalName),
                      kind: classifyFileKind(finalName, finalMime, false),
                      size: sizeOverride ?? df.size,
                      createdAt: Date.now(),
                      modifiedAt: df.modifiedTime ? new Date(df.modifiedTime).getTime() : Date.now(),
                      isHidden: false,
                      isFavorite: false,
                      inTrash: false,
                      inSecureFolder: false,
                      blobKey: key,
                    };
                  };
                  const clickedEntry = toVirtualEntry(driveFile, tempKey, effectiveName, effectiveMimeType, blob.size);
                  let contextList: FileEntry[] = [clickedEntry];
                  if (clickedEntry.kind === 'image' && siblings && siblings.length > 1) {
                    const imgSibs = siblings.filter(
                      (s) => !s.isFolder && classifyFileKind(s.name, s.mimeType, false) === 'image'
                    );
                    contextList = imgSibs.map((sib) => {
                      if (sib.id === driveFile.id) return clickedEntry;
                      const lazyKey = registerLazyPreviewBlobLoader(async () => {
                        const res = await downloadDriveFileBlob(sib);
                        return res.blob;
                      });
                      return toVirtualEntry(sib, lazyKey);
                    });
                  }
                  await handleOpenEntry(clickedEntry, contextList);
                } catch (err) {
                  notify(err instanceof Error ? err.message : 'Unable to preview Google Drive file.');
                }
              }}
              onSaveDriveFileOffline={async (driveFile) => {
                try {
                  const { blob, effectiveName, effectiveMimeType } = await downloadDriveFileBlob(driveFile);
                  const f = new File([blob], effectiveName, { type: effectiveMimeType });
                  await importFiles([f], 'dir_downloads', 'internal');
                  await refreshAll();
                  notify(`Saved "${effectiveName}" to Downloads.`);
                } catch (err) {
                  notify(err instanceof Error ? err.message : 'Unable to save Google Drive file offline.');
                }
              }}
              settings={settings}
              onUpdateSettings={updateSettings}
              onAddCloudAccount={async (acct) => {
                const updated = await saveCloudAccount(acct);
                setCloudAccounts(updated);
                notify(`Connected ${acct.displayName}.`);
              }}
              onRemoveCloudAccount={async (id) => {
                const updated = await removeCloudAccount(id);
                setCloudAccounts(updated);
                notify('Disconnected cloud account.');
              }}
              onAddCloudFiles={async (provider, files) => {
                const updated = await addCloudFilesFromPicker(files, provider);
                setCloudFiles(updated);
                notify(`Added ${files.length} file(s) in ${provider}.`);
              }}
              onRemoveCloudFile={async (id) => {
                const updated = await removeCloudFileItem(id);
                setCloudFiles(updated);
                notify('Removed cloud file link.');
              }}
              onOpenCloudFile={(item) => {
                const virtualEntry: FileEntry = {
                  id: `zip_preview_${item.id}`,
                  name: item.name,
                  parentId: null,
                  volume: 'internal',
                  path: `/Cloud/${item.provider}/${item.name}`,
                  isFolder: item.isFolder,
                  mimeType: item.mimeType,
                  extension: getExtension(item.name),
                  kind: classifyFileKind(item.name, item.mimeType, item.isFolder),
                  size: item.size,
                  createdAt: item.addedAt,
                  modifiedAt: item.addedAt,
                  isHidden: false,
                  isFavorite: false,
                  inTrash: false,
                  inSecureFolder: false,
                  blobKey: item.blobKey,
                };
                handleOpenEntry(virtualEntry, [virtualEntry]);
              }}
              onSaveCloudFileOffline={async (item) => {
                if (!item.blobKey) return;
                const blob = await getBlob(item.blobKey);
                if (!blob) {
                  notify('Cloud file content unavailable.');
                  return;
                }
                const f = new File([blob], item.name, { type: item.mimeType });
                await importFiles([f], 'dir_downloads', 'internal');
                await refreshAll();
                notify(`Saved "${item.name}" to Downloads.`);
              }}
              onOpenFile={(entry) => handleOpenEntry(entry)}
              onRefreshAll={refreshAll}
              onNotify={notify}
            />
          ) : (
            <SettingsView
              settings={settings}
              breakdown={breakdown}
              onUpdateSettings={updateSettings}
              onOpenPermissionsSetup={() => setShowPermissionsModal(true)}
              onRefreshAll={refreshAll}
              onNotify={notify}
            />
          )}
        </main>
      </div>

      {/* Mobile Fixed Bottom Navigation */}
      <nav
        aria-label="Bottom navigation"
        className="md:hidden fixed bottom-0 left-0 right-0 z-30 h-16 pb-safe bg-white/95 dark:bg-[#000000]/95 backdrop-blur-md border-t border-slate-200 dark:border-[#1E1E24] grid grid-cols-4 items-center"
      >
        {mobileNavItems.map((item) => {
          const active = activeTab === item.id || (item.id === 'home' && activeTab === 'browse');
          return (
            <button
              key={item.id}
              onClick={() => {
                setActiveTab(item.id);
                if (item.id === 'tools') setToolScreen('hub');
                if (item.id === 'tags') setSelectedTag(null);
              }}
              className={`flex flex-col items-center justify-center h-full transition-colors ${
                active
                  ? 'text-slate-900 dark:text-white'
                  : 'text-slate-500 dark:text-slate-400'
              }`}
            >
              <div
                className={`px-4 py-1 rounded-full transition-colors ${
                  active ? 'bg-slate-200/70 dark:bg-[#1C1C22]' : ''
                }`}
              >
                {item.icon}
              </div>
              <span className="text-[11px] font-medium mt-0.5 tracking-tight">{item.label}</span>
            </button>
          );
        })}
      </nav>

      {/* Tag Picker Modal */}
      {tagPromptIds && (
        <div
          className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4"
          onClick={() => setTagPromptIds(null)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-sm p-5 rounded-3xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#26262E] space-y-3 shadow-2xl"
          >
            <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
              Add to Tag
            </h3>
            <div className="space-y-2 max-h-64 overflow-y-auto">
              {tags.map((tag) => (
                <button
                  key={tag.id}
                  onClick={async () => {
                    const updated = await assignTagToEntries(tag.id, tagPromptIds);
                    setTagLinks(updated);
                    setSelectedIds(new Set());
                    setTagPromptIds(null);
                    notify(`Tagged ${tagPromptIds.length} item(s) as "${tag.name}".`);
                  }}
                  className="w-full flex items-center justify-between px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-blue-500 text-left"
                >
                  <div className="flex items-center gap-2.5">
                    <span
                      className="w-2.5 h-2.5 rounded-full"
                      style={{ backgroundColor: tag.colorHex }}
                    />
                    <span className="text-sm font-medium text-slate-900 dark:text-slate-100">
                      {tag.name}
                    </span>
                  </div>
                  {tag.isPinned && <Pin className="w-3.5 h-3.5 text-slate-400" />}
                </button>
              ))}
            </div>
            <div className="flex justify-end pt-1">
              <button
                onClick={() => setTagPromptIds(null)}
                className="px-4 py-1.5 rounded-xl text-xs font-medium text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Media Viewers & Inspectors */}
      {zipViewer && (
        <ZipViewerModal
          entry={zipViewer}
          onClose={() => setZipViewer(null)}
          onExtract={(entry, selectedPaths) => {
            setZipViewer(null);
            setDestState({ kind: 'extract', entry, selectedPaths });
          }}
          onPreviewEntry={(virtualEntry, contextList) => {
            handleOpenEntry(virtualEntry, contextList || [virtualEntry]);
          }}
        />
      )}

      {imageViewer && (
        <ImageViewerModal
          images={imageViewer.list}
          initialId={imageViewer.initialId}
          onClose={() => setImageViewer(null)}
          onToggleFavorite={async (entry) => {
            const updated = await toggleFavorite(entry.id);
            if (updated) {
              setImageViewer((prev) =>
                prev
                  ? {
                      ...prev,
                      list: prev.list.map((i) => (i.id === updated.id ? updated : i)),
                    }
                  : null
              );
              await refreshAll();
            }
          }}
          onShare={handleShareOrDownload}
          onShowInfo={(entry) => setPropertiesEntry(entry)}
        />
      )}

      {videoViewer && (
        <VideoPlayerModal
          videos={videoViewer.list}
          initialId={videoViewer.initialId}
          onClose={() => setVideoViewer(null)}
        />
      )}

      {audioPlayer && (
        <AudioPlayerBar
          playlist={audioPlayer.list}
          currentId={audioPlayer.currentId}
          openFullKey={audioOpenFullKey}
          onSelectTrack={(id) => setAudioPlayer((p) => (p ? { ...p, currentId: id } : null))}
          onClose={() => setAudioPlayer(null)}
        />
      )}

      {docViewer && (
        <DocumentViewerModal
          entry={docViewer}
          onClose={() => setDocViewer(null)}
          onSaved={refreshAll}
        />
      )}

      {apkViewer && (
        <ApkInspectorModal
          entry={apkViewer}
          onClose={() => setApkViewer(null)}
          onDownload={handleShareOrDownload}
          onInstall={async (entry) => {
            const updated = await installApkEntry(entry);
            setInstalledApps(updated);
            setApkViewer(null);
            notify(`Installed "${entry.name.replace(/\.apk$/i, '')}".`);
          }}
        />
      )}

      {propertiesEntry && (
        <FilePropertiesModal
          entry={propertiesEntry}
          onClose={() => setPropertiesEntry(null)}
        />
      )}

      {destState && (
        <DestinationPickerModal
          title={
            destState.kind === 'copy'
              ? 'Copy To'
              : destState.kind === 'move'
              ? 'Move To'
              : 'Extract Archive To'
          }
          confirmLabel={
            destState.kind === 'copy'
              ? 'Copy Here'
              : destState.kind === 'move'
              ? 'Move Here'
              : 'Extract Here'
          }
          sdCardEnabled={settings.sdCardEnabled}
          showHidden={settings.showHidden}
          excludedFolderIds={destState.kind === 'move' ? new Set(destState.ids) : undefined}
          onClose={() => setDestState(null)}
          onConfirm={async (targetParentId, targetVolume) => {
            const action = destState;
            setDestState(null);
            if (action.kind === 'copy') {
              await runProgressTask('Copying items...', async (onProgress) => {
                await copyEntries(action.ids, targetParentId, targetVolume, onProgress);
              });
              setSelectedIds(new Set());
              notify('Copy complete.');
            } else if (action.kind === 'move') {
              await runProgressTask('Moving items...', async (onProgress) => {
                await moveEntries(action.ids, targetParentId, targetVolume, onProgress);
              });
              setSelectedIds(new Set());
              notify('Move complete.');
            } else if (action.kind === 'extract') {
              await runProgressTask(`Extracting ${action.entry.name}...`, async (onProgress) => {
                await extractZipArchive(
                  action.entry,
                  targetParentId,
                  targetVolume,
                  action.selectedPaths,
                  onProgress
                );
              });
              notify(`Extracted "${action.entry.name}".`);
            }
          }}
        />
      )}

      {promptState && (
        <PromptModal
          title={
            promptState.kind === 'new_folder'
              ? 'New Folder'
              : promptState.kind === 'new_note'
              ? 'New Text Document'
              : promptState.kind === 'rename'
              ? 'Rename Item'
              : 'Create ZIP Archive'
          }
          label={
            promptState.kind === 'new_folder'
              ? 'Folder Name'
              : promptState.kind === 'new_note'
              ? 'File Name (e.g. notes.md)'
              : promptState.kind === 'rename'
              ? 'New Name'
              : 'Archive Name'
          }
          initialValue={
            promptState.kind === 'rename'
              ? promptState.entry.name
              : promptState.kind === 'compress'
              ? promptState.defaultName
              : promptState.kind === 'new_note'
              ? 'Untitled.md'
              : ''
          }
          placeholder={promptState.kind === 'new_folder' ? 'Projects' : ''}
          confirmLabel={
            promptState.kind === 'new_folder'
              ? 'Create'
              : promptState.kind === 'new_note'
              ? 'Save File'
              : promptState.kind === 'rename'
              ? 'Rename'
              : 'Compress'
          }
          withTextarea={promptState.kind === 'new_note'}
          textareaLabel="Document Text"
          onClose={() => setPromptState(null)}
          onConfirm={async (val, extra) => {
            if (promptState.kind === 'new_folder') {
              await createFolder(currentFolderId, volume, val);
              await refreshAll();
              notify(`Created folder "${val}".`);
            } else if (promptState.kind === 'new_note') {
              await createOrUpdateTextFile({
                parentId: currentFolderId,
                volume,
                name: val,
                content: extra || '',
              });
              await refreshAll();
              notify(`Created "${val}".`);
            } else if (promptState.kind === 'rename') {
              await renameEntry(promptState.entry.id, val);
              await refreshAll();
              notify(`Renamed to "${val}".`);
            } else if (promptState.kind === 'compress') {
              await runProgressTask('Creating ZIP archive...', async (onProgress) => {
                await createZipArchive(promptState.ids, val, currentFolderId, volume, onProgress);
              });
              setSelectedIds(new Set());
              notify(`Created archive "${val}".`);
            }
          }}
        />
      )}

      {/* Non-blocking Animated Background Operation Banner */}
      <AnimatePresence>
        {task && (
          <motion.div
            key={task.id}
            initial={{ opacity: 0, y: 20, scale: 0.96 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 16, scale: 0.96 }}
            transition={{ type: 'spring', stiffness: 360, damping: 28 }}
            className={`fixed bottom-20 md:bottom-6 z-50 ${
              task.minimized
                ? 'right-4 md:right-6 w-auto'
                : 'left-4 right-4 md:left-auto md:right-6 md:w-88'
            }`}
          >
            {task.minimized ? (
              <button
                onClick={() => setTask((t) => (t ? { ...t, minimized: false } : null))}
                className="flex items-center gap-2.5 px-3.5 py-2.5 rounded-full bg-slate-900/95 dark:bg-[#1C1C22]/95 text-white border border-white/15 shadow-2xl backdrop-blur-md text-xs font-medium"
              >
                <Loader2 className="w-3.5 h-3.5 text-blue-400 animate-spin shrink-0" />
                <span className="font-mono-tabular">
                  {task.current}/{task.total} · {Math.round((task.current / task.total) * 100)}%
                </span>
                <Maximize2 className="w-3.5 h-3.5 text-slate-400" />
              </button>
            ) : (
              <div className="p-4 rounded-2xl bg-white/95 dark:bg-[#1C1C22]/95 backdrop-blur-md border border-slate-200 dark:border-[#2E2E36] shadow-2xl space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2 min-w-0">
                    <div className="w-7 h-7 rounded-xl bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
                      <Loader2 className="w-4 h-4 animate-spin" />
                    </div>
                    <div className="min-w-0">
                      <p className="text-xs font-semibold text-slate-900 dark:text-slate-100 truncate">
                        {task.label}
                      </p>
                      <p className="text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular truncate">
                        {task.currentItem
                          ? `${task.currentItem} (${task.current}/${task.total})`
                          : `${task.current} of ${task.total} items · Running in background`}
                      </p>
                    </div>
                  </div>
                  <div className="flex items-center gap-1.5 shrink-0">
                    <span className="text-xs font-mono-tabular font-semibold text-blue-600 dark:text-blue-400">
                      {Math.round((task.current / task.total) * 100)}%
                    </span>
                    <button
                      onClick={() => setTask((t) => (t ? { ...t, minimized: true } : null))}
                      className="p-1.5 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500"
                      aria-label="Minimize background task"
                    >
                      <Minimize2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
                <div className="h-2 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden relative">
                  <div
                    className="h-full bg-gradient-to-r from-blue-500 to-teal-400 transition-all duration-200 rounded-full relative overflow-hidden"
                    style={{ width: `${Math.max(4, Math.round((task.current / task.total) * 100))}%` }}
                  >
                    <div className="absolute inset-0 bg-gradient-to-r from-transparent via-white/35 to-transparent animate-shimmer" />
                  </div>
                </div>
              </div>
            )}
          </motion.div>
        )}
      </AnimatePresence>

      {/* Animated First-Launch & Settings Permissions Modal */}
      {showPermissionsModal && (
        <OnboardingPermissionsModal
          onNotify={notify}
          onComplete={async () => {
            setShowPermissionsModal(false);
            if (!settings.hasCompletedOnboarding) {
              await updateSettings({ hasCompletedOnboarding: true });
            }
          }}
        />
      )}

      {/* Toast Notification */}
      {toast && (
        <div
          role="status"
          className="fixed bottom-20 md:bottom-6 left-1/2 -translate-x-1/2 z-50 px-4 py-2.5 rounded-full bg-slate-900 dark:bg-slate-100 text-white dark:text-slate-900 text-xs font-medium shadow-lg whitespace-nowrap"
        >
          {toast}
        </div>
      )}
    </div>
  );
}
