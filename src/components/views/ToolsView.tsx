import React, { useEffect, useState } from 'react';
import { motion } from 'motion/react';
import {
  ArrowLeft,
  CheckCircle2,
  Cloud,
  Delete,
  Download,
  Fingerprint,
  FolderOpen,
  Heart,
  Loader2,
  Lock,
  LogOut,
  PieChart,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  Shield,
  ShieldCheck,
  Sparkles,
  Trash2,
  Unlock,
  Upload,
} from 'lucide-react';
import type { User } from 'firebase/auth';
import {
  AppSettings,
  CloudAccount,
  CloudFileItem,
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
  isDirectoryPickerAvailable,
  pickLocalDirectory,
  readMountedDirectory,
} from '../../services/localMountService';
import { DriveFileEntry, listDriveFiles } from '../../services/googleDriveService';
import { FileIcon } from '../FileIcon';
import { classifyFileKind, formatBytes, formatDate, generateSalt, getExtension, hashPin } from '../../utils/formatters';

interface ToolsViewProps {
  screen: ToolScreen;
  onNavigateScreen: (screen: ToolScreen) => void;
  breakdown: StorageBreakdown | null;
  favorites: FileEntry[];
  cloudAccounts: CloudAccount[];
  cloudFiles: CloudFileItem[];
  googleUser: User | null;
  hasGoogleToken: boolean;
  onGoogleSignIn: () => Promise<void>;
  onGoogleSignOut: () => Promise<void>;
  onPreviewDriveFile: (file: DriveFileEntry, siblings?: DriveFileEntry[]) => Promise<void>;
  onSaveDriveFileOffline: (file: DriveFileEntry) => Promise<void>;
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => Promise<void>;
  onAddCloudAccount: (acct: Omit<CloudAccount, 'id' | 'connectedAt'>) => Promise<void>;
  onRemoveCloudAccount: (id: string) => Promise<void>;
  onAddCloudFiles: (provider: string, files: File[]) => Promise<void>;
  onRemoveCloudFile: (id: string) => Promise<void>;
  onOpenCloudFile: (item: CloudFileItem) => void;
  onSaveCloudFileOffline: (item: CloudFileItem) => Promise<void>;
  onOpenFile: (entry: FileEntry) => void;
  onRefreshAll: () => Promise<void>;
  onNotify: (msg: string) => void;
}

const CLOUD_PRESETS = [
  {
    id: 'Google Drive',
    title: 'Google Drive',
    desc: 'Grant in-app permission to browse Drive folders & files',
    url: 'https://drive.google.com',
  },
  {
    id: 'OneDrive',
    title: 'Microsoft OneDrive',
    desc: 'Grant in-app permission to access OneDrive files',
    url: 'https://onedrive.live.com',
  },
  {
    id: 'Dropbox',
    title: 'Dropbox',
    desc: 'Grant in-app permission to open Dropbox folders',
    url: 'https://www.dropbox.com',
  },
];

const GoogleGLogo: React.FC<{ className?: string }> = ({ className = 'w-4 h-4' }) => (
  <svg viewBox="0 0 48 48" className={className} aria-hidden="true">
    <path
      fill="#EA4335"
      d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"
    />
    <path
      fill="#4285F4"
      d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"
    />
    <path
      fill="#FBBC05"
      d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"
    />
    <path
      fill="#34A853"
      d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"
    />
  </svg>
);

export const ToolsView: React.FC<ToolsViewProps> = ({
  screen,
  onNavigateScreen,
  breakdown,
  favorites,
  cloudAccounts,
  cloudFiles,
  googleUser,
  hasGoogleToken,
  onGoogleSignIn,
  onGoogleSignOut,
  onPreviewDriveFile,
  onSaveDriveFileOffline,
  settings,
  onUpdateSettings,
  onAddCloudAccount,
  onRemoveCloudAccount,
  onAddCloudFiles,
  onRemoveCloudFile,
  onOpenCloudFile,
  onSaveCloudFileOffline,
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
  const [pinShakeTick, setPinShakeTick] = useState(0);
  const [cleaningCache, setCleaningCache] = useState(false);

  // Google Drive API browser state
  const [driveStack, setDriveStack] = useState<{ id: string; name: string }[]>([
    { id: 'root', name: 'My Drive' },
  ]);
  const [driveFiles, setDriveFiles] = useState<DriveFileEntry[]>([]);
  const [driveLoading, setDriveLoading] = useState(false);
  const [driveError, setDriveError] = useState('');
  const [driveSearch, setDriveSearch] = useState('');
  const [googleSigningIn, setGoogleSigningIn] = useState(false);
  const [busyDriveFileId, setBusyDriveFileId] = useState<string | null>(null);

  // Cloud connect & in-app permission modal state
  const [showCloudModal, setShowCloudModal] = useState(false);
  const [cloudProvider, setCloudProvider] = useState('WebDAV / Custom');
  const [cloudDisplayName, setCloudDisplayName] = useState('');
  const [cloudAccountLabel, setCloudAccountLabel] = useState('');
  const [cloudEndpointUrl, setCloudEndpointUrl] = useState('https://');
  const [cloudPermissionProvider, setCloudPermissionProvider] = useState<string | null>(null);
  const [cloudPendingProvider, setCloudPendingProvider] = useState('Google Drive');
  const [cloudMountedStack, setCloudMountedStack] = useState<FileSystemDirectoryHandle[]>([]);
  const [cloudMountedEntries, setCloudMountedEntries] = useState<MountedEntry[]>([]);
  const cloudFileInputRef = React.useRef<HTMLInputElement>(null);

  // Local directory mount state
  const [mountedRoot, setMountedRoot] = useState<FileSystemDirectoryHandle | null>(null);
  const [mountedStack, setMountedStack] = useState<FileSystemDirectoryHandle[]>([]);
  const [mountedEntries, setMountedEntries] = useState<MountedEntry[]>([]);
  const [mountError, setMountError] = useState('');

  const activeDriveFolder = driveStack[driveStack.length - 1] || { id: 'root', name: 'My Drive' };

  const loadDriveDirectory = async (folderId = activeDriveFolder.id, search = driveSearch) => {
    if (!hasGoogleToken) return;
    setDriveLoading(true);
    setDriveError('');
    try {
      const files = await listDriveFiles(folderId, search);
      setDriveFiles(files);
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Failed to load Google Drive';
      if (msg === 'AUTH_REQUIRED') {
        setDriveFiles([]);
        setDriveError('Session expired. Continue with Google to browse your Drive files.');
      } else {
        setDriveError(msg);
      }
    } finally {
      setDriveLoading(false);
    }
  };

  useEffect(() => {
    if (screen === 'cloud' && hasGoogleToken) {
      loadDriveDirectory(activeDriveFolder.id, driveSearch);
    } else if (!hasGoogleToken) {
      setDriveFiles([]);
      setDriveStack([{ id: 'root', name: 'My Drive' }]);
    }
  }, [screen, hasGoogleToken, activeDriveFolder.id]);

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

  const handleVerifyPinValue = async (candidatePin: string) => {
    setPinError('');
    if (!settings.securePinHash || !settings.securePinSalt || candidatePin.length < 4) return;
    const candidate = await hashPin(candidatePin, settings.securePinSalt);
    if (candidate === settings.securePinHash) {
      setPinInput('');
      setVaultUnlocked(true);
    } else {
      setPinInput('');
      setPinShakeTick((t) => t + 1);
      setPinError('Incorrect PIN. Please try again.');
    }
  };

  const handleVerifyPin = async (e: React.FormEvent) => {
    e.preventDefault();
    const enteredPin = pinInput;
    await handleVerifyPinValue(enteredPin);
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
    const handleAllowCloudFolder = async (providerName: string) => {
      const supported = await isDirectoryPickerAvailable();
      if (!supported) {
        setCloudPendingProvider(providerName);
        setCloudPermissionProvider(null);
        cloudFileInputRef.current?.click();
        return;
      }
      try {
        const dirHandle = await pickLocalDirectory();
        setCloudPermissionProvider(null);
        setCloudMountedStack([dirHandle]);
        const items = await readMountedDirectory(dirHandle, settings.showHidden);
        setCloudMountedEntries(items);
        onNotify(`Connected "${dirHandle.name}" inside ${providerName}.`);
      } catch {
        // dismissed
      }
    };

    const handleAllowCloudFiles = (providerName: string) => {
      setCloudPendingProvider(providerName);
      setCloudPermissionProvider(null);
      cloudFileInputRef.current?.click();
    };

    const handleOpenCloudMountedEntry = async (item: MountedEntry) => {
      if (item.isFolder) {
        const dir = item.handle as FileSystemDirectoryHandle;
        setCloudMountedStack((s) => [...s, dir]);
        setCloudMountedEntries(await readMountedDirectory(dir, settings.showHidden));
      } else {
        const file = await (item.handle as FileSystemFileHandle).getFile();
        await onAddCloudFiles(cloudPendingProvider, [file]);
        onNotify(`Added "${file.name}" to In-App Cloud Browser.`);
      }
    };

    return (
      <div className="space-y-5">
        <input
          ref={cloudFileInputRef}
          type="file"
          multiple
          className="hidden"
          onChange={async (e) => {
            if (e.target.files && e.target.files.length > 0) {
              const files = Array.from(e.target.files);
              e.target.value = '';
              await onAddCloudFiles(cloudPendingProvider, files);
            }
          }}
        />
        {renderSubheader(
          'Cloud Drives',
          'In-app Google Drive, OneDrive & Dropbox folder and file access'
        )}

        {/* Google Account & Live Drive Card */}
        <div className="p-5 rounded-3xl bg-gradient-to-br from-blue-50/90 to-indigo-50/80 dark:from-[#121826] dark:to-[#10141F] border border-blue-200/80 dark:border-blue-900/50 space-y-3.5">
          {hasGoogleToken && googleUser ? (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-3 min-w-0">
                {googleUser.photoURL ? (
                  <img
                    src={googleUser.photoURL}
                    alt={googleUser.displayName || 'Google account'}
                    className="w-11 h-11 rounded-full object-cover border border-white/70 shadow-xs shrink-0"
                  />
                ) : (
                  <div className="w-11 h-11 rounded-full bg-white dark:bg-[#1C1C22] flex items-center justify-center shrink-0 border border-slate-200 dark:border-slate-700">
                    <GoogleGLogo className="w-5 h-5" />
                  </div>
                )}
                <div className="min-w-0">
                  <p className="text-sm font-semibold text-slate-900 dark:text-slate-100 truncate">
                    {googleUser.displayName || 'Google Drive Account'}
                  </p>
                  <p className="text-xs text-slate-600 dark:text-slate-400 truncate">
                    {googleUser.email || 'Connected to Google Drive'}
                  </p>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <button
                  onClick={async () => {
                    setGoogleSigningIn(true);
                    try {
                      await onGoogleSignIn();
                      setDriveStack([{ id: 'root', name: 'My Drive' }]);
                    } finally {
                      setGoogleSigningIn(false);
                    }
                  }}
                  disabled={googleSigningIn}
                  className="px-3 py-1.5 rounded-xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-slate-700 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800"
                >
                  Switch
                </button>
                <button
                  onClick={onGoogleSignOut}
                  className="px-3 py-1.5 rounded-xl bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-300 text-xs font-medium inline-flex items-center gap-1.5"
                >
                  <LogOut className="w-3.5 h-3.5" />
                  Sign out
                </button>
              </div>
            </div>
          ) : (
            <>
              <div className="flex items-center gap-2.5 text-blue-700 dark:text-blue-300">
                <Cloud className="w-5 h-5" />
                <h3 className="text-sm font-semibold">Google Drive</h3>
              </div>
              <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                {googleUser
                  ? `Signed in as ${googleUser.email}. Reconnect your session to browse My Drive files inside Folio Files.`
                  : 'Sign in with your Google account to browse, preview, and save Google Drive files directly inside Folio Files.'}
              </p>
              <div className="flex flex-wrap items-center gap-2.5">
                <button
                  onClick={async () => {
                    setGoogleSigningIn(true);
                    try {
                      await onGoogleSignIn();
                    } finally {
                      setGoogleSigningIn(false);
                    }
                  }}
                  disabled={googleSigningIn}
                  className="px-5 py-2.5 rounded-full bg-white hover:bg-slate-50 text-[#1F1F1F] border border-[#747775]/40 text-xs font-semibold inline-flex items-center gap-2.5 shadow-xs transition-colors disabled:opacity-60"
                >
                  {googleSigningIn ? (
                    <Loader2 className="w-4 h-4 animate-spin text-blue-600" />
                  ) : (
                    <GoogleGLogo className="w-4 h-4" />
                  )}
                  <span>{googleSigningIn ? 'Connecting...' : 'Continue with Google'}</span>
                </button>
                <button
                  onClick={() => setCloudPermissionProvider('Google Drive')}
                  className="px-4 py-2.5 rounded-full bg-white/70 dark:bg-[#16161A] border border-blue-200 dark:border-blue-800/60 hover:bg-white dark:hover:bg-[#1C1C22] text-blue-700 dark:text-blue-300 text-xs font-semibold inline-flex items-center gap-2"
                >
                  <FolderOpen className="w-4 h-4" />
                  Local Cloud Folder
                </button>
              </div>
            </>
          )}
        </div>

        {/* Live Google Drive Explorer */}
        {hasGoogleToken && (
          <section className="p-4 rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-1.5 min-w-0 overflow-x-auto">
                {driveStack.length > 1 && (
                  <button
                    onClick={() => setDriveStack((prev) => prev.slice(0, -1))}
                    className="p-1.5 rounded-lg hover:bg-slate-100 dark:hover:bg-[#1C1C22] text-slate-600 dark:text-slate-300 shrink-0"
                    aria-label="Up one Drive folder"
                  >
                    <ArrowLeft className="w-4 h-4" />
                  </button>
                )}
                {driveStack.map((crumb, idx) => (
                  <React.Fragment key={crumb.id}>
                    {idx > 0 && <span className="text-slate-400 text-xs">/</span>}
                    <button
                      onClick={() => setDriveStack((prev) => prev.slice(0, idx + 1))}
                      className={`text-xs px-2 py-1 rounded-lg whitespace-nowrap ${
                        idx === driveStack.length - 1
                          ? 'font-semibold text-slate-900 dark:text-white bg-slate-100 dark:bg-[#1C1C22]'
                          : 'text-blue-600 dark:text-blue-400 hover:underline'
                      }`}
                    >
                      {crumb.name}
                    </button>
                  </React.Fragment>
                ))}
              </div>
              <button
                onClick={() => loadDriveDirectory(activeDriveFolder.id, driveSearch)}
                disabled={driveLoading}
                className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-[#1C1C22] text-slate-500"
                aria-label="Refresh Google Drive"
              >
                <RefreshCw className={`w-4 h-4 ${driveLoading ? 'animate-spin' : ''}`} />
              </button>
            </div>

            <form
              onSubmit={(e) => {
                e.preventDefault();
                loadDriveDirectory(activeDriveFolder.id, driveSearch);
              }}
              className="flex items-center gap-2"
            >
              <div className="relative flex-1">
                <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={driveSearch}
                  onChange={(e) => setDriveSearch(e.target.value)}
                  placeholder="Search Google Drive files..."
                  className="w-full pl-9 pr-3 py-2 rounded-xl bg-slate-50 dark:bg-[#0D0D10] border border-slate-200 dark:border-[#26262E] text-xs"
                />
              </div>
              <button
                type="submit"
                className="px-3.5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium"
              >
                Search
              </button>
            </form>

            {driveError ? (
              <div className="p-4 rounded-2xl bg-rose-50 dark:bg-rose-950/30 border border-rose-200 dark:border-rose-900/50 text-xs text-rose-700 dark:text-rose-300 flex items-center justify-between gap-2">
                <span>{driveError}</span>
                <button
                  onClick={onGoogleSignIn}
                  className="px-3 py-1.5 rounded-lg bg-rose-600 text-white font-medium shrink-0"
                >
                  Reconnect
                </button>
              </div>
            ) : driveLoading ? (
              <div className="py-10 flex flex-col items-center justify-center gap-2 text-xs text-slate-500">
                <Loader2 className="w-5 h-5 animate-spin text-blue-600" />
                <span>Loading Google Drive...</span>
              </div>
            ) : driveFiles.length === 0 ? (
              <div className="py-8 text-center text-xs text-slate-500">
                No files found in {activeDriveFolder.name}.
              </div>
            ) : (
              <div className="rounded-2xl border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228] max-h-96 overflow-y-auto">
                {driveFiles.map((df) => {
                  const ext = getExtension(df.name);
                  const kind = df.isFolder ? 'folder' : classifyFileKind(df.name, df.mimeType, false);
                  const isBusy = busyDriveFileId === df.id;
                  return (
                    <div
                      key={df.id}
                      className="flex items-center justify-between gap-3 px-3.5 py-2.5 hover:bg-slate-50 dark:hover:bg-[#16161A]"
                    >
                      <button
                        onClick={async () => {
                          if (df.isFolder) {
                            setDriveSearch('');
                            setDriveStack((prev) => [...prev, { id: df.id, name: df.name }]);
                          } else {
                            setBusyDriveFileId(df.id);
                            try {
                              await onPreviewDriveFile(df, driveFiles);
                            } finally {
                              setBusyDriveFileId(null);
                            }
                          }
                        }}
                        className="flex items-center gap-3 min-w-0 flex-1 text-left"
                      >
                        <FileIcon kind={kind} extension={ext} size="sm" />
                        <div className="min-w-0">
                          <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                            {df.name}
                          </p>
                          <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                            {df.isFolder
                              ? 'Google Drive Folder'
                              : `${df.size > 0 ? formatBytes(df.size) : 'Google Workspace'} · ${
                                  isBusy ? 'Opening...' : 'Tap to preview'
                                }`}
                          </p>
                        </div>
                      </button>
                      {!df.isFolder && (
                        <button
                          onClick={async () => {
                            setBusyDriveFileId(df.id);
                            try {
                              await onSaveDriveFileOffline(df);
                            } finally {
                              setBusyDriveFileId(null);
                            }
                          }}
                          disabled={isBusy}
                          className="p-2 rounded-xl text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-blue-950/40 shrink-0"
                          title="Save offline to Downloads"
                          aria-label={`Save ${df.name} offline`}
                        >
                          {isBusy ? <Loader2 className="w-4 h-4 animate-spin" /> : <Download className="w-4 h-4" />}
                        </button>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
          </section>
        )}

        {/* Mounted Cloud Folder Browser */}
        {cloudMountedStack.length > 0 && (
          <section className="p-4 rounded-3xl bg-white dark:bg-[#121214] border border-blue-200/80 dark:border-blue-900/50 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 min-w-0">
                <FolderOpen className="w-4 h-4 text-blue-600 dark:text-blue-400 shrink-0" />
                <p className="text-xs font-semibold text-slate-800 dark:text-slate-200 truncate">
                  {cloudMountedStack.map((d) => d.name).join(' / ')}
                </p>
              </div>
              <div className="flex items-center gap-2">
                {cloudMountedStack.length > 1 && (
                  <button
                    onClick={async () => {
                      const next = cloudMountedStack.slice(0, -1);
                      setCloudMountedStack(next);
                      setCloudMountedEntries(
                        await readMountedDirectory(next[next.length - 1], settings.showHidden)
                      );
                    }}
                    className="px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-[#1C1C22] text-xs font-medium"
                  >
                    Up One Level
                  </button>
                )}
                <button
                  onClick={() => {
                    setCloudMountedStack([]);
                    setCloudMountedEntries([]);
                  }}
                  className="px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-[#1C1C22] text-xs font-medium text-slate-500"
                >
                  Close Folder
                </button>
              </div>
            </div>
            <div className="divide-y divide-slate-100 dark:divide-[#222228] rounded-2xl border border-slate-200/80 dark:border-[#222228]">
              {cloudMountedEntries.length === 0 ? (
                <div className="p-5 text-center text-xs text-slate-500">Folder is empty.</div>
              ) : (
                cloudMountedEntries.map((item) => (
                  <button
                    key={item.id}
                    onClick={() => handleOpenCloudMountedEntry(item)}
                    className="w-full flex items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50 dark:hover:bg-[#16161A] text-left"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <FileIcon kind={item.kind} extension={item.extension} size="sm" />
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                          {item.name}
                        </p>
                        <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                          {item.isFolder ? 'Folder' : formatBytes(item.size)} · {formatDate(item.modifiedAt)}
                        </p>
                      </div>
                    </div>
                  </button>
                ))
              )}
            </div>
          </section>
        )}

        {/* Synced In-App Cloud Files */}
        <section className="space-y-2">
          <div className="flex items-center justify-between px-1">
            <h3 className="text-xs font-semibold text-slate-500 dark:text-slate-400">
              In-App Cloud Files ({cloudFiles.length})
            </h3>
          </div>
          {cloudFiles.length === 0 ? (
            <div className="py-8 px-6 text-center rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228]">
              <p className="text-xs text-slate-500 dark:text-slate-400">
                No cloud files added yet. Tap Allow Access on any provider below to browse files inside Folio Files.
              </p>
            </div>
          ) : (
            <div className="rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
              {cloudFiles.map((item) => {
                const ext = getExtension(item.name);
                const kind = classifyFileKind(item.name, item.mimeType, item.isFolder);
                return (
                  <div key={item.id} className="flex items-center justify-between gap-3 px-4 py-3">
                    <button
                      onClick={() => onOpenCloudFile(item)}
                      className="flex items-center gap-3 min-w-0 flex-1 text-left"
                    >
                      <FileIcon kind={kind} extension={ext} size="sm" />
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                          {item.name}
                        </p>
                        <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                          {item.provider} · {formatBytes(item.size)}
                        </p>
                      </div>
                    </button>
                    <div className="flex items-center gap-1 shrink-0">
                      <button
                        onClick={() => onSaveCloudFileOffline(item)}
                        className="p-2 rounded-xl text-blue-600 dark:text-blue-400 hover:bg-blue-50 dark:hover:bg-blue-950/40"
                        title="Save to Downloads offline"
                        aria-label={`Save ${item.name} offline`}
                      >
                        <Download className="w-4 h-4" />
                      </button>
                      <button
                        onClick={() => onRemoveCloudFile(item.id)}
                        className="p-2 rounded-xl text-slate-400 hover:text-rose-500"
                        aria-label={`Remove ${item.name}`}
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </section>

        <section className="space-y-2">
          <h3 className="text-xs font-semibold text-slate-500 dark:text-slate-400 px-1">
            Cloud Providers (In-App Access)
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
                    <button
                      onClick={() => setCloudPermissionProvider(preset.id)}
                      className="px-3 py-1.5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium inline-flex items-center gap-1"
                    >
                      <span>Allow Access</span>
                    </button>
                    {!linked && (
                      <button
                        onClick={() => {
                          setCloudProvider(preset.id);
                          setCloudDisplayName(preset.title);
                          setCloudAccountLabel('');
                          setCloudEndpointUrl(preset.url);
                          setShowCloudModal(true);
                        }}
                        className="px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-[#1C1C22] hover:bg-slate-200 dark:hover:bg-slate-800 text-xs font-medium text-slate-700 dark:text-slate-200"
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
              Linked Cloud & WebDAV Endpoints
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
              Add Endpoint
            </button>
          </div>

          {cloudAccounts.length === 0 ? (
            <div className="py-6 px-6 text-center rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228]">
              <p className="text-xs text-slate-500 dark:text-slate-400">
                No custom WebDAV or cloud bookmarks added yet.
              </p>
            </div>
          ) : (
            <div className="rounded-3xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
              {cloudAccounts.map((acct) => (
                <div key={acct.id} className="flex items-center justify-between gap-3 px-4 py-3.5">
                  <button
                    onClick={() => setCloudPermissionProvider(acct.displayName)}
                    className="flex items-center gap-3 min-w-0 flex-1 text-left"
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
                  </button>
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

        {/* In-App Cloud Permission Prompt Dialog */}
        {cloudPermissionProvider && (
          <div
            className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4"
            onClick={() => setCloudPermissionProvider(null)}
          >
            <motion.div
              initial={{ opacity: 0, scale: 0.94, y: 12 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              onClick={(e) => e.stopPropagation()}
              className="w-full max-w-sm p-6 rounded-3xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#26262E] space-y-4 shadow-2xl"
            >
              <div className="w-12 h-12 rounded-2xl bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center">
                <ShieldCheck className="w-6 h-6" />
              </div>
              <div>
                <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                  Allow {cloudPermissionProvider} Access?
                </h3>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
                  Select a synced folder or pick files from {cloudPermissionProvider} to display and open directly inside Folio Files.
                </p>
              </div>
              <div className="space-y-2">
                <button
                  onClick={() => handleAllowCloudFolder(cloudPermissionProvider)}
                  className="w-full py-2.5 px-4 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold flex items-center justify-center gap-2"
                >
                  <FolderOpen className="w-4 h-4" />
                  Allow Folder Access
                </button>
                <button
                  onClick={() => handleAllowCloudFiles(cloudPermissionProvider)}
                  className="w-full py-2.5 px-4 rounded-xl bg-slate-100 dark:bg-[#1C1C22] hover:bg-slate-200 dark:hover:bg-slate-800 text-slate-900 dark:text-slate-100 text-xs font-semibold flex items-center justify-center gap-2"
                >
                  <Upload className="w-4 h-4" />
                  Allow Files Access
                </button>
              </div>
              <button
                onClick={() => setCloudPermissionProvider(null)}
                className="w-full py-1.5 text-xs font-medium text-slate-500 hover:text-slate-700 dark:hover:text-slate-300"
              >
                Cancel
              </button>
            </motion.div>
          </div>
        )}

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
            className="max-w-md mx-auto p-6 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 space-y-5 text-center shadow-lg"
          >
            <div className="relative w-20 h-20 mx-auto flex items-center justify-center">
              <motion.div
                animate={{ scale: [1, 1.28, 1], opacity: [0.35, 0.08, 0.35] }}
                transition={{ duration: 2.2, repeat: Infinity, ease: 'easeInOut' }}
                className="absolute inset-0 rounded-3xl bg-violet-500/35"
              />
              <div className="relative w-16 h-16 rounded-2xl bg-gradient-to-br from-violet-500 to-purple-700 text-white flex items-center justify-center shadow-lg shadow-violet-500/30">
                <Shield className="w-8 h-8" />
              </div>
            </div>
            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                Create Secure Vault PIN
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Set a 4–6 digit PIN. Hashed locally with salt inside your private vault.
              </p>
            </div>
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              value={pinInput}
              onChange={(e) => setPinInput(e.target.value.replace(/\D/g, ''))}
              placeholder="Enter 4–6 digit PIN"
              className="w-full px-4 py-3 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-sm font-mono-tabular tracking-widest text-center"
            />
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              value={confirmPinInput}
              onChange={(e) => setConfirmPinInput(e.target.value.replace(/\D/g, ''))}
              placeholder="Confirm PIN"
              className="w-full px-4 py-3 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-sm font-mono-tabular tracking-widest text-center"
            />
            {pinError && <p className="text-xs text-rose-600 dark:text-rose-400">{pinError}</p>}
            <button
              type="submit"
              className="w-full py-3 rounded-2xl bg-violet-600 hover:bg-violet-700 text-white text-sm font-semibold shadow-md shadow-violet-600/20"
            >
              Lock &amp; Enable Vault
            </button>
          </form>
        ) : !vaultUnlocked ? (
          <motion.form
            key={pinShakeTick}
            initial={pinShakeTick > 0 ? { x: -12 } : false}
            animate={{ x: pinShakeTick > 0 ? [0, -10, 10, -8, 8, -4, 4, 0] : 0 }}
            transition={{ duration: 0.36 }}
            onSubmit={handleVerifyPin}
            className="max-w-sm mx-auto p-6 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800 space-y-5 text-center shadow-lg"
          >
            {/* Animated Vault Lock Box Emblem */}
            <div className="relative w-20 h-20 mx-auto flex items-center justify-center">
              <motion.div
                animate={{ scale: [1, 1.28, 1], opacity: [0.35, 0.08, 0.35] }}
                transition={{ duration: 2.1, repeat: Infinity, ease: 'easeInOut' }}
                className="absolute inset-0 rounded-3xl bg-violet-500/35"
              />
              <div className="relative w-16 h-16 rounded-2xl bg-gradient-to-br from-violet-500 to-purple-700 text-white flex items-center justify-center shadow-lg shadow-violet-500/30">
                <Lock className="w-7 h-7" />
              </div>
            </div>

            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                Secure Folder Locked
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                Enter your vault PIN or use biometrics to unlock.
              </p>
            </div>

            {/* Animated PIN Dot Indicators */}
            <div className="flex items-center justify-center gap-3 py-1">
              {[0, 1, 2, 3, 4, 5].map((idx) => {
                const filled = idx < pinInput.length;
                return (
                  <motion.div
                    key={idx}
                    animate={{ scale: filled ? 1.25 : 1 }}
                    transition={{ type: 'spring', stiffness: 450, damping: 22 }}
                    className={`w-3.5 h-3.5 rounded-full transition-colors ${
                      filled
                        ? 'bg-violet-600 dark:bg-violet-400 shadow-sm shadow-violet-500/40'
                        : 'bg-slate-200 dark:bg-slate-700'
                    }`}
                  />
                );
              })}
            </div>

            {pinError && <p className="text-xs font-medium text-rose-600 dark:text-rose-400">{pinError}</p>}

            {/* Tactile Numeric Keypad */}
            <div className="grid grid-cols-3 gap-2.5 max-w-[260px] mx-auto">
              {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map((digit) => (
                <button
                  key={digit}
                  type="button"
                  onClick={() => {
                    if (pinInput.length < 6) {
                      setPinError('');
                      setPinInput((p) => p + digit);
                    }
                  }}
                  className="h-12 rounded-2xl bg-slate-100 dark:bg-[#0D1117] hover:bg-slate-200 dark:hover:bg-slate-800 active:scale-95 text-base font-bold font-mono-tabular text-slate-900 dark:text-white transition-all"
                >
                  {digit}
                </button>
              ))}
              {settings.biometricEnabled ? (
                <button
                  type="button"
                  onClick={handleBiometricUnlock}
                  className="h-12 rounded-2xl bg-violet-50 dark:bg-violet-950/50 hover:bg-violet-100 text-violet-600 dark:text-violet-300 flex items-center justify-center active:scale-95 transition-all"
                  aria-label="Unlock with biometrics"
                >
                  <Fingerprint className="w-5 h-5" />
                </button>
              ) : (
                <button
                  type="button"
                  onClick={() => {
                    setPinInput('');
                    setPinError('');
                  }}
                  className="h-12 rounded-2xl bg-slate-100 dark:bg-[#0D1117] hover:bg-slate-200 dark:hover:bg-slate-800 text-xs font-semibold text-slate-500 active:scale-95 transition-all"
                >
                  Clear
                </button>
              )}
              <button
                type="button"
                onClick={() => {
                  if (pinInput.length < 6) {
                    setPinError('');
                    setPinInput((p) => p + '0');
                  }
                }}
                className="h-12 rounded-2xl bg-slate-100 dark:bg-[#0D1117] hover:bg-slate-200 dark:hover:bg-slate-800 active:scale-95 text-base font-bold font-mono-tabular text-slate-900 dark:text-white transition-all"
              >
                0
              </button>
              <button
                type="button"
                onClick={() => setPinInput((p) => p.slice(0, -1))}
                className="h-12 rounded-2xl bg-slate-100 dark:bg-[#0D1117] hover:bg-slate-200 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 flex items-center justify-center active:scale-95 transition-all"
                aria-label="Backspace"
              >
                <Delete className="w-5 h-5" />
              </button>
            </div>

            <button
              type="submit"
              disabled={pinInput.length < 4}
              className="w-full py-3 rounded-2xl bg-violet-600 hover:bg-violet-700 disabled:opacity-40 text-white text-sm font-semibold flex items-center justify-center gap-2 shadow-md shadow-violet-600/20"
            >
              <Unlock className="w-4 h-4" />
              Unlock Vault
            </button>
          </motion.form>
        ) : (
          <div className="space-y-4">
            <div className="flex items-center gap-3 p-4 rounded-2xl bg-emerald-50 dark:bg-emerald-950/35 border border-emerald-200/80 dark:border-emerald-900/50">
              <CheckCircle2 className="w-5 h-5 text-emerald-600 dark:text-emerald-400 shrink-0" />
              <div>
                <p className="text-sm font-semibold text-emerald-900 dark:text-emerald-200">
                  Vault Unlocked · {secureItems.length} protected {secureItems.length === 1 ? 'item' : 'items'}
                </p>
                <p className="text-xs text-emerald-700 dark:text-emerald-300/80">
                  Auto-locks when switching tools or minimizing the app.
                </p>
              </div>
            </div>

            {secureItems.length === 0 ? (
              <div className="py-14 text-center rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200 dark:border-slate-800">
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
      desc: 'In-app Google Drive, OneDrive & Dropbox folder and file access',
      metric: cloudFiles.length > 0 ? `${cloudFiles.length} files` : cloudAccounts.length > 0 ? `${cloudAccounts.length} linked` : 'Ready',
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
