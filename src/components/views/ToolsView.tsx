import React, { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Fingerprint,
  FolderOpen,
  Heart,
  Lock,
  PieChart,
  RotateCcw,
  Shield,
  Sparkles,
  Trash2,
  Unlock,
} from 'lucide-react';
import {
  AppSettings,
  FileEntry,
  StorageBreakdown,
  ToolScreen,
} from '../../types/files';
import {
  clearTemporaryCache,
  emptyTrash,
  listSecureEntries,
  listTrashEntries,
  permanentlyDelete,
  restoreFromSecureFolder,
  restoreFromTrash,
} from '../../services/storageDb';
import {
  MountedEntry,
  pickLocalDirectory,
  readMountedDirectory,
} from '../../services/localMountService';
import { FileIcon } from '../FileIcon';
import { formatBytes, formatDate, generateSalt, hashPin } from '../../utils/formatters';

interface ToolsViewProps {
  screen: ToolScreen;
  onNavigateScreen: (screen: ToolScreen) => void;
  breakdown: StorageBreakdown | null;
  favorites: FileEntry[];
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => Promise<void>;
  onOpenFile: (entry: FileEntry) => void;
  onRefreshAll: () => Promise<void>;
  onNotify: (msg: string) => void;
}

export const ToolsView: React.FC<ToolsViewProps> = ({
  screen,
  onNavigateScreen,
  breakdown,
  favorites,
  settings,
  onUpdateSettings,
  onOpenFile,
  onRefreshAll,
  onNotify,
}) => {
  const [trashItems, setTrashItems] = useState<FileEntry[]>([]);
  const [secureItems, setSecureItems] = useState<FileEntry[]>([]);
  const [vaultUnlocked, setVaultUnlocked] = useState(false);
  const [pinInput, setPinInput] = useState('');
  const [confirmPinInput, setConfirmPinInput] = useState('');
  const [pinError, setPinError] = useState('');
  const [cleaningCache, setCleaningCache] = useState(false);

  // Local directory mount state
  const [mountedRoot, setMountedRoot] = useState<FileSystemDirectoryHandle | null>(null);
  const [mountedStack, setMountedStack] = useState<FileSystemDirectoryHandle[]>([]);
  const [mountedEntries, setMountedEntries] = useState<MountedEntry[]>([]);
  const [mountError, setMountError] = useState('');

  useEffect(() => {
    if (screen !== 'secure') {
      setVaultUnlocked(false);
      setPinInput('');
      setConfirmPinInput('');
      setPinError('');
    }
    if (screen === 'trash') {
      listTrashEntries().then(setTrashItems);
    } else if (screen === 'secure' && vaultUnlocked) {
      listSecureEntries().then(setSecureItems);
    }
  }, [screen, vaultUnlocked]);

  useEffect(() => {
    const onVisibility = () => {
      if (document.hidden) {
        setVaultUnlocked(false);
        setPinInput('');
        setConfirmPinInput('');
        setPinError('');
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, []);

  const handleSetupPin = async (e: React.FormEvent) => {
    e.preventDefault();
    setPinError('');
    if (!/^\d{4,6}$/.test(pinInput)) {
      setPinError('Enter a 4 to 6 digit numeric PIN.');
      return;
    }
    if (pinInput !== confirmPinInput) {
      setPinError('PIN entries do not match.');
      return;
    }
    const enteredPin = pinInput;
    setPinInput('');
    setConfirmPinInput('');
    const salt = generateSalt();
    const hash = await hashPin(enteredPin, salt);
    await onUpdateSettings({ securePinHash: hash, securePinSalt: salt });
    setVaultUnlocked(true);
    onNotify('Secure Folder PIN configured.');
  };

  const handleVerifyPin = async (e: React.FormEvent) => {
    e.preventDefault();
    setPinError('');
    if (!settings.securePinHash || !settings.securePinSalt) return;
    const enteredPin = pinInput;
    setPinInput('');
    const candidate = await hashPin(enteredPin, settings.securePinSalt);
    if (candidate === settings.securePinHash) {
      setVaultUnlocked(true);
    } else {
      setPinError('Incorrect PIN. Please try again.');
    }
  };

  const handleBiometricUnlock = async () => {
    setPinError('');
    setPinInput('');
    if (!window.PublicKeyCredential) {
      setPinError('Biometric WebAuthn is unavailable in this browser.');
      return;
    }
    try {
      const challenge = new Uint8Array(32);
      crypto.getRandomValues(challenge);
      if (settings.biometricCredentialId) {
        await navigator.credentials.get({
          publicKey: {
            challenge,
            userVerification: 'required',
            timeout: 30000,
          },
        });
        setVaultUnlocked(true);
      } else {
        setPinError('Enable biometric unlock in Settings first.');
      }
    } catch {
      setPinError('Biometric verification cancelled or failed on this device.');
    }
  };

  const handleCleanCache = async () => {
    setCleaningCache(true);
    const bytes = await clearTemporaryCache();
    await onRefreshAll();
    setCleaningCache(false);
    onNotify(`Cleared ${formatBytes(bytes)} of temporary cache.`);
  };

  const handleMountLocalFolder = async () => {
    setMountError('');
    try {
      const handle = await pickLocalDirectory();
      setMountedRoot(handle);
      setMountedStack([handle]);
      const items = await readMountedDirectory(handle, settings.showHidden);
      setMountedEntries(items);
    } catch (err) {
      setMountError(
        err instanceof Error
          ? err.message
          : 'Could not mount local directory. Use Browse -> Import instead.'
      );
    }
  };

  const handleOpenMountedEntry = async (item: MountedEntry) => {
    if (item.isFolder) {
      const dir = item.handle as FileSystemDirectoryHandle;
      setMountedStack((s) => [...s, dir]);
      const nextItems = await readMountedDirectory(dir, settings.showHidden);
      setMountedEntries(nextItems);
    } else {
      const file = await (item.handle as FileSystemFileHandle).getFile();
      const url = URL.createObjectURL(file);
      const a = document.createElement('a');
      a.href = url;
      a.download = file.name;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 3000);
    }
  };

  const renderSubheader = (title: string, subtitle?: string) => (
    <div className="flex items-center gap-3 pb-2">
      <button
        onClick={() => {
          setVaultUnlocked(false);
          setPinInput('');
          setConfirmPinInput('');
          setPinError('');
          onNavigateScreen('hub');
        }}
        className="min-h-[40px] min-w-[40px] rounded-xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 flex items-center justify-center hover:bg-slate-50 dark:hover:bg-slate-800"
        aria-label="Back to Tools"
      >
        <ArrowLeft className="w-4 h-4" />
      </button>
      <div>
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">{title}</h2>
        {subtitle && <p className="text-xs text-slate-500 dark:text-slate-400">{subtitle}</p>}
      </div>
    </div>
  );

  if (screen === 'analyzer') {
    return (
      <div className="space-y-6">
        {renderSubheader('Storage Analyzer', 'Detailed breakdown across volumes and file types')}

        {breakdown && (
          <>
            <div className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 space-y-4">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <div>
                  <p className="text-xs text-slate-500 dark:text-slate-400">Total Indexed Storage</p>
                  <p className="text-2xl font-bold font-mono-tabular text-slate-900 dark:text-slate-100">
                    {formatBytes(breakdown.totalUsedBytes)}
                  </p>
                </div>
                <button
                  onClick={handleCleanCache}
                  disabled={cleaningCache || breakdown.cacheBytes === 0}
                  className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 disabled:opacity-40 text-white text-xs font-medium flex items-center gap-1.5"
                >
                  <Sparkles className="w-3.5 h-3.5" />
                  {breakdown.cacheBytes > 0
                    ? `Clean Cache (${formatBytes(breakdown.cacheBytes)})`
                    : 'Cache Clean'}
                </button>
              </div>

              <div className="h-3 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden flex">
                {breakdown.categories
                  .filter((c) => c.bytes > 0)
                  .map((c) => {
                    const pct = Math.max(
                      1.5,
                      (c.bytes / Math.max(1, breakdown.totalUsedBytes)) * 100
                    );
                    return (
                      <div
                        key={c.id}
                        className={`${c.colorClass} h-full`}
                        style={{ width: `${pct}%` }}
                        title={`${c.label}: ${formatBytes(c.bytes)}`}
                      />
                    );
                  })}
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 pt-2">
                {breakdown.categories.map((cat) => (
                  <div
                    key={cat.id}
                    className="flex items-center justify-between p-3 rounded-2xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200/60 dark:border-slate-800"
                  >
                    <div className="flex items-center gap-2.5">
                      <span className={`w-3 h-3 rounded-sm ${cat.colorClass}`} />
                      <div>
                        <p className="text-xs font-semibold text-slate-800 dark:text-slate-200">
                          {cat.label}
                        </p>
                        <p className="text-[11px] text-slate-500 dark:text-slate-400 font-mono-tabular">
                          {cat.count} {cat.count === 1 ? 'file' : 'files'}
                        </p>
                      </div>
                    </div>
                    <span className="text-xs font-mono-tabular font-semibold text-slate-900 dark:text-slate-100">
                      {formatBytes(cat.bytes)}
                    </span>
                  </div>
                ))}
              </div>
            </div>

            <div className="space-y-3">
              <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                Largest Files
              </h3>
              <div className="rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800">
                {breakdown.largestFiles.length === 0 ? (
                  <div className="p-6 text-center text-sm text-slate-500">No files indexed.</div>
                ) : (
                  breakdown.largestFiles.map((file) => (
                    <button
                      key={file.id}
                      onClick={() => onOpenFile(file)}
                      className="w-full flex items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50 dark:hover:bg-slate-800/40 text-left"
                    >
                      <div className="flex items-center gap-3 min-w-0">
                        <FileIcon kind={file.kind} extension={file.extension} size="sm" />
                        <div className="min-w-0">
                          <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                            {file.name}
                          </p>
                          <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                            {file.path}
                          </p>
                        </div>
                      </div>
                      <span className="text-xs font-mono-tabular font-semibold text-slate-700 dark:text-slate-300 shrink-0">
                        {formatBytes(file.size)}
                      </span>
                    </button>
                  ))
                )}
              </div>
            </div>
          </>
        )}
      </div>
    );
  }

  if (screen === 'trash') {
    return (
      <div className="space-y-4">
        <div className="flex items-center justify-between gap-3">
          {renderSubheader('Recycle Bin', 'Restore deleted files or remove them permanently')}
          {trashItems.length > 0 && (
            <button
              onClick={async () => {
                await emptyTrash();
                setTrashItems([]);
                await onRefreshAll();
                onNotify('Recycle Bin emptied.');
              }}
              className="px-3.5 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-medium whitespace-nowrap"
            >
              Empty Bin
            </button>
          )}
        </div>

        {trashItems.length === 0 ? (
          <div className="py-16 text-center rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800">
            <p className="text-sm font-semibold text-slate-800 dark:text-slate-200">
              Recycle Bin is empty
            </p>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Deleted files appear here so you can restore them anytime.
            </p>
          </div>
        ) : (
          <div className="rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800">
            {trashItems.map((item) => (
              <div
                key={item.id}
                className="flex flex-wrap items-center justify-between gap-3 px-4 py-3"
              >
                <div className="flex items-center gap-3 min-w-0 flex-1">
                  <FileIcon kind={item.kind} extension={item.extension} size="sm" />
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                      {item.name}
                    </p>
                    <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
                      {item.originalPath || item.path} · {formatBytes(item.size)}
                    </p>
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    onClick={async () => {
                      await restoreFromTrash([item.id]);
                      setTrashItems(await listTrashEntries());
                      await onRefreshAll();
                      onNotify(`Restored "${item.name}".`);
                    }}
                    className="px-3 py-1.5 rounded-xl bg-blue-50 hover:bg-blue-100 dark:bg-blue-950/60 dark:hover:bg-blue-900/60 text-blue-700 dark:text-blue-300 text-xs font-medium flex items-center gap-1"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                    Restore
                  </button>
                  <button
                    onClick={async () => {
                      await permanentlyDelete([item.id]);
                      setTrashItems(await listTrashEntries());
                      await onRefreshAll();
                      onNotify(`Permanently deleted "${item.name}".`);
                    }}
                    className="px-3 py-1.5 rounded-xl bg-rose-50 hover:bg-rose-100 dark:bg-rose-950/60 dark:hover:bg-rose-900/60 text-rose-600 dark:text-rose-400 text-xs font-medium"
                  >
                    Delete
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    );
  }

  if (screen === 'secure') {
    const hasPin = Boolean(settings.securePinHash && settings.securePinSalt);

    return (
      <div className="space-y-5">
        <div className="flex items-center justify-between gap-3">
          {renderSubheader(
            'Secure Folder',
            'Isolated private vault — hidden from normal browsing and search'
          )}
          {vaultUnlocked && (
            <button
              onClick={() => {
                setPinInput('');
                setConfirmPinInput('');
                setPinError('');
                setVaultUnlocked(false);
              }}
              className="px-3.5 py-2 rounded-xl bg-slate-900 dark:bg-slate-100 text-white dark:text-slate-900 text-xs font-medium flex items-center gap-1.5"
            >
              <Lock className="w-3.5 h-3.5" />
              Lock Vault
            </button>
          )}
        </div>

        {!hasPin ? (
          <form
            onSubmit={handleSetupPin}
            className="max-w-md mx-auto p-6 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 space-y-4"
          >
            <div className="w-12 h-12 rounded-2xl bg-violet-50 text-violet-600 dark:bg-violet-950/70 dark:text-violet-400 flex items-center justify-center">
              <Shield className="w-6 h-6" />
            </div>
            <div>
              <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                Set Secure Folder PIN
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Create a 4–6 digit PIN. Your PIN is salted and SHA-256 hashed locally on this device.
              </p>
            </div>
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              value={pinInput}
              onChange={(e) => setPinInput(e.target.value.replace(/\D/g, ''))}
              placeholder="Enter 4–6 digit PIN"
              className="w-full px-4 py-3 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-sm font-mono-tabular tracking-widest"
            />
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              value={confirmPinInput}
              onChange={(e) => setConfirmPinInput(e.target.value.replace(/\D/g, ''))}
              placeholder="Confirm PIN"
              className="w-full px-4 py-3 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-sm font-mono-tabular tracking-widest"
            />
            {pinError && <p className="text-xs text-rose-600 dark:text-rose-400">{pinError}</p>}
            <button
              type="submit"
              className="w-full py-3 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-sm font-medium"
            >
              Enable Secure Folder
            </button>
          </form>
        ) : !vaultUnlocked ? (
          <form
            onSubmit={handleVerifyPin}
            className="max-w-md mx-auto p-6 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 space-y-4"
          >
            <div className="w-12 h-12 rounded-2xl bg-violet-50 text-violet-600 dark:bg-violet-950/70 dark:text-violet-400 flex items-center justify-center">
              <Lock className="w-6 h-6" />
            </div>
            <div>
              <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                Unlock Secure Folder
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Enter your PIN to access protected files.
              </p>
            </div>
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              value={pinInput}
              onChange={(e) => setPinInput(e.target.value.replace(/\D/g, ''))}
              placeholder="Enter PIN"
              autoFocus
              className="w-full px-4 py-3 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-base font-mono-tabular tracking-widest text-center"
            />
            {pinError && <p className="text-xs text-rose-600 dark:text-rose-400">{pinError}</p>}
            <div className="flex gap-2">
              <button
                type="submit"
                className="flex-1 py-3 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-sm font-medium flex items-center justify-center gap-1.5"
              >
                <Unlock className="w-4 h-4" />
                Unlock
              </button>
              {settings.biometricEnabled && (
                <button
                  type="button"
                  onClick={handleBiometricUnlock}
                  className="px-4 py-3 rounded-xl bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-100 text-sm font-medium flex items-center gap-1.5"
                >
                  <Fingerprint className="w-4 h-4" />
                  Biometric
                </button>
              )}
            </div>
          </form>
        ) : secureItems.length === 0 ? (
          <div className="py-16 text-center rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800">
            <p className="text-sm font-semibold text-slate-800 dark:text-slate-200">
              Secure Folder is empty
            </p>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Select any file in Browse and choose &ldquo;Move to Secure Folder&rdquo; to protect it.
            </p>
          </div>
        ) : (
          <div className="rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800">
            {secureItems.map((item) => (
              <div
                key={item.id}
                className="flex flex-wrap items-center justify-between gap-3 px-4 py-3"
              >
                <button
                  onClick={() => {
                    if (item.isFolder) {
                      onNotify(`Move "${item.name}" out of Secure Folder to browse its files.`);
                    } else {
                      onOpenFile(item);
                    }
                  }}
                  className="flex items-center gap-3 min-w-0 flex-1 text-left"
                >
                  <FileIcon
                    kind={item.kind}
                    extension={item.extension}
                    folderName={item.isFolder ? item.name : undefined}
                    size="sm"
                  />
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                      {item.name}
                    </p>
                    <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                      {item.isFolder ? 'Folder' : formatBytes(item.size)} · {formatDate(item.modifiedAt)}
                    </p>
                  </div>
                </button>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    onClick={async () => {
                      await restoreFromSecureFolder([item.id], null, 'internal');
                      setSecureItems(await listSecureEntries());
                      await onRefreshAll();
                      onNotify(`Moved "${item.name}" out to Internal Storage.`);
                    }}
                    className="px-3 py-1.5 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-xs font-medium"
                  >
                    Move Out
                  </button>
                  <button
                    onClick={async () => {
                      await permanentlyDelete([item.id]);
                      setSecureItems(await listSecureEntries());
                      await onRefreshAll();
                      onNotify(`Deleted "${item.name}" from Secure Folder.`);
                    }}
                    className="px-3 py-1.5 rounded-xl bg-rose-50 hover:bg-rose-100 dark:bg-rose-950/60 text-rose-600 dark:text-rose-400 text-xs font-medium"
                  >
                    Delete
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    );
  }

  if (screen === 'favorites') {
    return (
      <div className="space-y-4">
        {renderSubheader('Favorites & Bookmarks')}
        {favorites.length === 0 ? (
          <div className="py-16 text-center rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 text-sm text-slate-500">
            No items yet.
          </div>
        ) : (
          <div className="rounded-2xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800">
            {favorites.map((item) => (
              <button
                key={item.id}
                onClick={() => onOpenFile(item)}
                className="w-full flex items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50 dark:hover:bg-slate-800/40 text-left"
              >
                <div className="flex items-center gap-3 min-w-0">
                  <FileIcon kind={item.kind} extension={item.extension} size="sm" />
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                      {item.name}
                    </p>
                    <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                      {item.path}
                    </p>
                  </div>
                </div>
                <span className="text-xs font-mono-tabular text-slate-500 shrink-0">
                  {item.isFolder ? 'Folder' : formatBytes(item.size)}
                </span>
              </button>
            ))}
          </div>
        )}
      </div>
    );
  }

  if (screen === 'mounted') {
    return (
      <div className="space-y-4">
        {renderSubheader(
          'Local Device Folder',
          'Access a real directory on your device via File System Access API'
        )}
        <div className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-xs text-slate-600 dark:text-slate-300">
              {mountedRoot
                ? `Mounted: ${mountedStack.map((d) => d.name).join(' / ')}`
                : 'Select any folder on your computer or Android device to browse its real files.'}
            </p>
            <div className="flex items-center gap-2">
              {mountedStack.length > 1 && (
                <button
                  onClick={async () => {
                    const next = mountedStack.slice(0, -1);
                    setMountedStack(next);
                    setMountedEntries(
                      await readMountedDirectory(next[next.length - 1], settings.showHidden)
                    );
                  }}
                  className="px-3 py-2 rounded-xl bg-slate-100 dark:bg-slate-800 text-xs font-medium"
                >
                  Up One Level
                </button>
              )}
              <button
                onClick={handleMountLocalFolder}
                className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium flex items-center gap-1.5"
              >
                <FolderOpen className="w-3.5 h-3.5" />
                {mountedRoot ? 'Change Folder' : 'Mount Folder'}
              </button>
            </div>
          </div>

          {mountError && (
            <div className="p-3.5 rounded-2xl bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800 text-xs text-amber-800 dark:text-amber-300">
              {mountError}
            </div>
          )}

          {mountedRoot && (
            <div className="divide-y divide-slate-100 dark:divide-slate-800 rounded-2xl border border-slate-200 dark:border-slate-800">
              {mountedEntries.length === 0 ? (
                <div className="p-6 text-center text-xs text-slate-500">Folder is empty.</div>
              ) : (
                mountedEntries.map((item) => (
                  <button
                    key={item.id}
                    onClick={() => handleOpenMountedEntry(item)}
                    className="w-full flex items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50 dark:hover:bg-slate-800/40 text-left"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <FileIcon kind={item.kind} extension={item.extension} size="sm" />
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                          {item.name}
                        </p>
                        <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                          {item.isFolder ? 'Folder' : formatBytes(item.size)} ·{' '}
                          {formatDate(item.modifiedAt)}
                        </p>
                      </div>
                    </div>
                  </button>
                ))
              )}
            </div>
          )}
        </div>
      </div>
    );
  }

  // Tools Hub
  const tools = [
    {
      id: 'analyzer' as ToolScreen,
      title: 'Storage Analyzer',
      desc: 'Visual category breakdown, largest files, and cache cleanup',
      metric: breakdown ? formatBytes(breakdown.totalUsedBytes) : '--',
      icon: <PieChart className="w-5 h-5" />,
      tint: 'bg-blue-50 text-blue-600 dark:bg-blue-950/70 dark:text-blue-400',
    },
    {
      id: 'secure' as ToolScreen,
      title: 'Secure Folder',
      desc: 'PIN & biometric protected private vault isolated from search',
      metric: settings.securePinHash ? 'Protected' : 'Not set up',
      icon: <Lock className="w-5 h-5" />,
      tint: 'bg-violet-50 text-violet-600 dark:bg-violet-950/70 dark:text-violet-400',
    },
    {
      id: 'trash' as ToolScreen,
      title: 'Recycle Bin',
      desc: 'Recover accidentally deleted files or permanently free space',
      metric:
        breakdown?.categories.find((c) => c.id === 'trash')?.count !== undefined
          ? `${breakdown.categories.find((c) => c.id === 'trash')?.count} items`
          : '0 items',
      icon: <Trash2 className="w-5 h-5" />,
      tint: 'bg-rose-50 text-rose-600 dark:bg-rose-950/70 dark:text-rose-400',
    },
    {
      id: 'favorites' as ToolScreen,
      title: 'Favorites & Bookmarks',
      desc: 'Quick access to starred folders and important documents',
      metric: `${favorites.length} items`,
      icon: <Heart className="w-5 h-5" />,
      tint: 'bg-amber-50 text-amber-600 dark:bg-amber-950/70 dark:text-amber-400',
    },
    {
      id: 'mounted' as ToolScreen,
      title: 'Mount Local Folder',
      desc: 'Browse a real local disk folder via File System Access API',
      metric: mountedRoot ? mountedRoot.name : 'Connect',
      icon: <FolderOpen className="w-5 h-5" />,
      tint: 'bg-teal-50 text-teal-600 dark:bg-teal-950/70 dark:text-teal-400',
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">
          Storage & Privacy Tools
        </h2>
        <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
          Manage storage health, deleted files, private vault, and external folders.
        </p>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
        {tools.map((tool) => (
          <button
            key={tool.id}
            onClick={() => onNavigateScreen(tool.id)}
            className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 text-left transition-all flex flex-col justify-between gap-4"
          >
            <div className="flex items-center justify-between w-full">
              <div className={`w-11 h-11 rounded-2xl ${tool.tint} flex items-center justify-center`}>
                {tool.icon}
              </div>
              <span className="text-xs font-mono-tabular text-slate-500 dark:text-slate-400">
                {tool.metric}
              </span>
            </div>
            <div>
              <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                {tool.title}
              </h3>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
                {tool.desc}
              </p>
            </div>
          </button>
        ))}
      </div>
    </div>
  );
};
