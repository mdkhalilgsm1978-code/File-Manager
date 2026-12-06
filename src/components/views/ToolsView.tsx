import React, { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Cloud,
  ExternalLink,
  Fingerprint,
  FolderOpen,
  Heart,
  Lock,
  PieChart,
  Plus,
  RotateCcw,
  Shield,
  Sparkles,
  Trash2,
  Unlock,
  Upload,
} from 'lucide-react';
import {
  AppSettings,
  CloudAccount,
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
  cloudAccounts: CloudAccount[];
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => Promise<void>;
  onAddCloudAccount: (acct: Omit<CloudAccount, 'id' | 'connectedAt'>) => Promise<void>;
  onRemoveCloudAccount: (id: string) => Promise<void>;
  onImportCloudFiles: (files: FileList) => void;
  onOpenFile: (entry: FileEntry) => void;
  onRefreshAll: () => Promise<void>;
  onNotify: (msg: string) => void;
}

const CLOUD_PRESETS = [
  {
    id: 'Google Drive',
    title: 'Google Drive',
    desc: 'Open Google Drive portal or import cloud documents',
    url: 'https://drive.google.com',
  },
  {
    id: 'OneDrive',
    title: 'Microsoft OneDrive',
    desc: 'Access personal vault, documents & photos',
    url: 'https://onedrive.live.com',
  },
  {
    id: 'Dropbox',
    title: 'Dropbox',
    desc: 'Sync & access shared folders and workspaces',
    url: 'https://www.dropbox.com',
  },
];

export const ToolsView: React.FC<ToolsViewProps> = ({
  screen,
  onNavigateScreen,
  breakdown,
  favorites,
  cloudAccounts,
  settings,
  onUpdateSettings,
  onAddCloudAccount,
  onRemoveCloudAccount,
  onImportCloudFiles,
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

  // Cloud connect modal state
  const [showCloudModal, setShowCloudModal] = useState(false);
  const [cloudProvider, setCloudProvider] = useState('WebDAV / Custom');
  const [cloudDisplayName, setCloudDisplayName] = useState('');
  const [cloudAccountLabel, setCloudAccountLabel] = useState('');
  const [cloudEndpointUrl, setCloudEndpointUrl] = useState('https://');
  const cloudFileInputRef = React.useRef<HTMLInputElement>(null);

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

  if (screen === 'cloud') {
    return (
      <div className="space-y-5">
        <input
          ref={cloudFileInputRef}
          type="file"
          multiple
          className="hidden"
          onChange={(e) => {
            if (e.target.files && e.target.files.length > 0) {
              onImportCloudFiles(e.target.files);
              e.target.value = '';
            }
          }}
        />
        {renderSubheader(
          'Cloud Drives',
          'Import cloud files or link Google Drive, OneDrive, Dropbox & WebDAV'
        )}

        <div className="p-5 rounded-3xl bg-blue-50/80 dark:bg-blue-950/30 border border-blue-200/80 dark:border-blue-900/50 space-y-3">
          <div className="flex items-center gap-2.5 text-blue-700 dark:text-blue-300">
            <Cloud className="w-5 h-5" />
            <h3 className="text-sm font-semibold">Import from Cloud or Device Picker</h3>
          </div>
          <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
            Pick documents, media, or archives synced via Google Drive, OneDrive, or Dropbox into Folio Files.
          </p>
          <button
            onClick={() => cloudFileInputRef.current?.click()}
            className="px-4 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold inline-flex items-center gap-2"
          >
            <Upload className="w-4 h-4" />
            Browse File Picker
          </button>
        </div>

        <section className="space-y-2">
          <h3 className="text-xs font-semibold text-slate-500 dark:text-slate-400 px-1">
            Cloud Providers
          </h3>
          <div className="rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
            {CLOUD_PRESETS.map((preset) => {
              const linked = cloudAccounts.some((a) => a.provider === preset.id);
              return (
                <div
                  key={preset.id}
                  className="flex items-center justify-between gap-3 px-4 py-3.5"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="w-10 h-10 rounded-xl bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
                      <Cloud className="w-5 h-5" />
                    </div>
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-slate-900 dark:text-slate-100">
                        {preset.title}
                      </p>
                      <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                        {preset.desc}
                      </p>
                    </div>
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    <a
                      href={preset.url}
                      target="_blank"
                      rel="noreferrer"
                      className="px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-[#1C1C22] hover:bg-slate-200 dark:hover:bg-slate-800 text-xs font-medium text-slate-700 dark:text-slate-200 inline-flex items-center gap-1"
                    >
                      <span>Open</span>
                      <ExternalLink className="w-3 h-3" />
                    </a>
                    {!linked && (
                      <button
                        onClick={() => {
                          setCloudProvider(preset.id);
                          setCloudDisplayName(preset.title);
                          setCloudAccountLabel('');
                          setCloudEndpointUrl(preset.url);
                          setShowCloudModal(true);
                        }}
                        className="px-3 py-1.5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium"
                      >
                        Link
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </section>

        <section className="space-y-2">
          <div className="flex items-center justify-between px-1">
            <h3 className="text-xs font-semibold text-slate-500 dark:text-slate-400">
              Linked Cloud & WebDAV Accounts
            </h3>
            <button
              onClick={() => {
                setCloudProvider('WebDAV / Custom');
                setCloudDisplayName('');
                setCloudAccountLabel('');
                setCloudEndpointUrl('https://');
                setShowCloudModal(true);
              }}
              className="text-xs font-semibold text-blue-600 dark:text-blue-400 inline-flex items-center gap-1"
            >
              <Plus className="w-3.5 h-3.5" />
              Add Account
            </button>
          </div>

          {cloudAccounts.length === 0 ? (
            <div className="py-10 px-6 text-center rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228]">
              <p className="text-xs text-slate-500 dark:text-slate-400">
                No custom cloud links added yet. Link Google Drive, OneDrive, Dropbox, or WebDAV URLs.
              </p>
            </div>
          ) : (
            <div className="rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
              {cloudAccounts.map((acct) => (
                <div key={acct.id} className="flex items-center justify-between gap-3 px-4 py-3.5">
                  <a
                    href={acct.endpointUrl || '#'}
                    target="_blank"
                    rel="noreferrer"
                    className="flex items-center gap-3 min-w-0 flex-1"
                  >
                    <div className="w-10 h-10 rounded-xl bg-blue-50 dark:bg-blue-950/50 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
                      <Cloud className="w-5 h-5" />
                    </div>
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                        {acct.displayName}
                      </p>
                      <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                        {acct.provider} · {acct.accountLabel}
                      </p>
                    </div>
                  </a>
                  <button
                    onClick={() => onRemoveCloudAccount(acct.id)}
                    className="p-2 rounded-xl text-slate-400 hover:text-rose-500"
                    aria-label={`Disconnect ${acct.displayName}`}
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        {showCloudModal && (
          <div
            className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4"
            onClick={() => setShowCloudModal(false)}
          >
            <form
              onClick={(e) => e.stopPropagation()}
              onSubmit={async (e) => {
                e.preventDefault();
                if (!cloudDisplayName.trim()) return;
                await onAddCloudAccount({
                  provider: cloudProvider,
                  displayName: cloudDisplayName.trim(),
                  accountLabel: cloudAccountLabel.trim() || 'Primary',
                  endpointUrl: cloudEndpointUrl.trim(),
                });
                setShowCloudModal(false);
              }}
              className="w-full max-w-sm p-5 rounded-3xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#26262E] space-y-3.5 shadow-2xl"
            >
              <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                Connect {cloudProvider}
              </h3>
              <input
                type="text"
                required
                value={cloudDisplayName}
                onChange={(e) => setCloudDisplayName(e.target.value)}
                placeholder="Display Name (e.g. Work Drive)"
                className="w-full px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-[#0D0D10] border border-slate-200 dark:border-[#26262E] text-sm"
              />
              <input
                type="text"
                value={cloudAccountLabel}
                onChange={(e) => setCloudAccountLabel(e.target.value)}
                placeholder="Account Email / Username"
                className="w-full px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-[#0D0D10] border border-slate-200 dark:border-[#26262E] text-sm"
              />
              <input
                type="url"
                value={cloudEndpointUrl}
                onChange={(e) => setCloudEndpointUrl(e.target.value)}
                placeholder="https://..."
                className="w-full px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-[#0D0D10] border border-slate-200 dark:border-[#26262E] text-sm"
              />
              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setShowCloudModal(false)}
                  className="px-4 py-2 rounded-xl text-xs font-medium text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold"
                >
                  Save Link
                </button>
              </div>
            </form>
          </div>
        )}
      </div>
    );
  }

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
      id: 'cloud' as ToolScreen,
      title: 'Cloud Drives',
      desc: 'Import cloud files or link Google Drive, OneDrive, Dropbox & WebDAV',
      metric: cloudAccounts.length > 0 ? `${cloudAccounts.length} linked` : 'Ready',
      icon: <Cloud className="w-5 h-5 text-white drop-shadow-sm" />,
      tint: 'bg-gradient-to-br from-sky-400 to-blue-600 shadow-md shadow-sky-500/20',
    },
    {
      id: 'analyzer' as ToolScreen,
      title: 'Storage Analyzer',
      desc: 'Visual category breakdown, largest files, and cache cleanup',
      metric: breakdown ? formatBytes(breakdown.totalUsedBytes) : '--',
      icon: <PieChart className="w-5 h-5 text-white drop-shadow-sm" />,
      tint: 'bg-gradient-to-br from-blue-500 to-indigo-700 shadow-md shadow-blue-500/20',
    },
    {
      id: 'secure' as ToolScreen,
      title: 'Secure Folder',
      desc: 'PIN & biometric protected private vault isolated from search',
      metric: settings.securePinHash ? 'Protected' : 'Not set up',
      icon: <Lock className="w-5 h-5 text-white drop-shadow-sm" />,
      tint: 'bg-gradient-to-br from-violet-500 to-purple-700 shadow-md shadow-violet-500/20',
    },
    {
      id: 'trash' as ToolScreen,
      title: 'Recycle Bin',
      desc: 'Recover accidentally deleted files or permanently free space',
      metric:
        breakdown?.categories.find((c) => c.id === 'trash')?.count !== undefined
          ? `${breakdown.categories.find((c) => c.id === 'trash')?.count} items`
          : '0 items',
      icon: <Trash2 className="w-5 h-5 text-white drop-shadow-sm" />,
      tint: 'bg-gradient-to-br from-rose-500 to-red-600 shadow-md shadow-rose-500/20',
    },
    {
      id: 'favorites' as ToolScreen,
      title: 'Favorites & Bookmarks',
      desc: 'Quick access to starred folders and important documents',
      metric: `${favorites.length} items`,
      icon: <Heart className="w-5 h-5 text-white drop-shadow-sm" />,
      tint: 'bg-gradient-to-br from-amber-400 to-orange-600 shadow-md shadow-amber-500/20',
    },
    {
      id: 'mounted' as ToolScreen,
      title: 'Mount Local Folder',
      desc: 'Browse a real local disk folder via File System Access API',
      metric: mountedRoot ? mountedRoot.name : 'Connect',
      icon: <FolderOpen className="w-5 h-5 text-white drop-shadow-sm" />,
      tint: 'bg-gradient-to-br from-teal-400 to-emerald-600 shadow-md shadow-teal-500/20',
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
            className="group p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 hover:-translate-y-0.5 text-left transition-all active:scale-[0.98] flex flex-col justify-between gap-4"
          >
            <div className="flex items-center justify-between w-full">
              <div className={`relative w-12 h-12 rounded-2xl ${tool.tint} flex items-center justify-center overflow-hidden group-hover:scale-105 transition-transform`}>
                <div className="absolute inset-x-0 top-0 h-1/2 bg-gradient-to-b from-white/30 to-transparent pointer-events-none" />
                <div className="relative z-10">{tool.icon}</div>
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
