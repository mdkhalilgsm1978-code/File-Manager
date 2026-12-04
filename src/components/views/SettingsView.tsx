import React, { useState } from 'react';
import {
  Download,
  Fingerprint,
  HardDrive,
  Info,
  Monitor,
  Moon,
  RefreshCw,
  Shield,
  Sparkles,
  Sun,
} from 'lucide-react';
import {
  AppSettings,
  SortDirection,
  SortField,
  StorageBreakdown,
  ThemeMode,
  ViewMode,
} from '../../types/files';
import { clearTemporaryCache } from '../../services/storageDb';
import { formatBytes } from '../../utils/formatters';

interface SettingsViewProps {
  settings: AppSettings;
  breakdown: StorageBreakdown | null;
  onUpdateSettings: (patch: Partial<AppSettings>) => Promise<void>;
  onRefreshAll: () => Promise<void>;
  onNotify: (msg: string) => void;
}

export const SettingsView: React.FC<SettingsViewProps> = ({
  settings,
  breakdown,
  onUpdateSettings,
  onRefreshAll,
  onNotify,
}) => {
  const [clearing, setClearing] = useState(false);
  const [repoInput, setRepoInput] = useState(settings.githubRepo);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [latestRelease, setLatestRelease] = useState<{
    tagName: string;
    notes: string;
    apkName: string | null;
    apkUrl: string | null;
    apkSize: number;
  } | null>(null);

  const CURRENT_VERSION = '1.0.0';

  const isNewerTag = (remoteTag: string, current: string) => {
    const parse = (v: string) =>
      v
        .replace(/^v/i, '')
        .split('.')
        .map((n) => parseInt(n.replace(/\D.*$/, ''), 10) || 0);
    const r = parse(remoteTag);
    const c = parse(current);
    const len = Math.max(r.length, c.length);
    for (let i = 0; i < len; i++) {
      const rv = r[i] ?? 0;
      const cv = c[i] ?? 0;
      if (rv > cv) return true;
      if (rv < cv) return false;
    }
    return false;
  };

  const handleCheckUpdates = async () => {
    const cleanRepo = repoInput.trim().replace(/^https:\/\/github\.com\//, '').replace(/^\/+|\/+$/g, '');
    if (!cleanRepo.includes('/')) {
      onNotify('Enter repository in owner/repo format.');
      return;
    }
    if (cleanRepo !== settings.githubRepo) {
      await onUpdateSettings({ githubRepo: cleanRepo });
    }
    setCheckingUpdate(true);
    try {
      const res = await fetch(`https://api.github.com/repos/${cleanRepo}/releases/latest`, {
        headers: { Accept: 'application/vnd.github+json' },
      });
      if (res.status === 404) {
        setLatestRelease(null);
        onNotify('No published releases found on this repository yet.');
        return;
      }
      if (!res.ok) {
        onNotify(`GitHub check failed (HTTP ${res.status}).`);
        return;
      }
      const data = await res.json();
      const tagName = String(data.tag_name || '');
      if (!tagName || !isNewerTag(tagName, CURRENT_VERSION)) {
        setLatestRelease(null);
        onNotify(`You are on the latest version (v${CURRENT_VERSION}).`);
        return;
      }
      const assets = Array.isArray(data.assets) ? data.assets : [];
      const apkAsset =
        assets.find((a: { name?: string }) => typeof a.name === 'string' && a.name.toLowerCase().includes('release') && a.name.toLowerCase().endsWith('.apk')) ||
        assets.find((a: { name?: string }) => typeof a.name === 'string' && a.name.toLowerCase().endsWith('.apk')) ||
        null;

      setLatestRelease({
        tagName,
        notes: String(data.body || 'New release available.'),
        apkName: apkAsset?.name ?? null,
        apkUrl: apkAsset?.browser_download_url ?? null,
        apkSize: Number(apkAsset?.size || 0),
      });
      onNotify(`Update available: ${tagName}`);
    } catch {
      onNotify('Offline or unable to reach GitHub Releases.');
    } finally {
      setCheckingUpdate(false);
    }
  };

  const handleClearCache = async () => {
    setClearing(true);
    const bytes = await clearTemporaryCache();
    await onRefreshAll();
    setClearing(false);
    onNotify(`Cleared ${formatBytes(bytes)} of temporary cache.`);
  };

  const handleToggleBiometric = async () => {
    if (settings.biometricEnabled) {
      await onUpdateSettings({ biometricEnabled: false, biometricCredentialId: null });
      onNotify('Biometric unlock disabled.');
      return;
    }
    if (!window.PublicKeyCredential) {
      onNotify('WebAuthn biometrics are not supported in this browser.');
      return;
    }
    try {
      const challenge = new Uint8Array(32);
      crypto.getRandomValues(challenge);
      const userId = new Uint8Array(16);
      crypto.getRandomValues(userId);
      const cred = await navigator.credentials.create({
        publicKey: {
          challenge,
          rp: { name: 'Folio Files' },
          user: { id: userId, name: 'device-owner', displayName: 'Device Owner' },
          pubKeyCredParams: [{ type: 'public-key', alg: -7 }],
          authenticatorSelection: {
            authenticatorAttachment: 'platform',
            userVerification: 'required',
          },
          timeout: 30000,
        },
      });
      await onUpdateSettings({
        biometricEnabled: true,
        biometricCredentialId: cred?.id || 'enrolled',
      });
      onNotify('Biometric unlock enrolled.');
    } catch {
      onNotify('Biometric enrollment was cancelled or unsupported on this device.');
    }
  };

  return (
    <div className="max-w-3xl space-y-6">
      {/* Appearance */}
      <section className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 space-y-4">
        <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">Appearance</h2>

        <div className="grid grid-cols-3 gap-2">
          {(
            [
              { id: 'light', label: 'Light', icon: <Sun className="w-4 h-4" /> },
              { id: 'dark', label: 'Dark', icon: <Moon className="w-4 h-4" /> },
              { id: 'system', label: 'System', icon: <Monitor className="w-4 h-4" /> },
            ] as { id: ThemeMode; label: string; icon: React.ReactNode }[]
          ).map((t) => {
            const active = settings.theme === t.id;
            return (
              <button
                key={t.id}
                onClick={() => onUpdateSettings({ theme: t.id })}
                className={`py-3 px-3 rounded-2xl border text-xs font-medium flex items-center justify-center gap-2 transition-colors ${
                  active
                    ? 'bg-blue-600 border-blue-600 text-white'
                    : 'bg-slate-50 dark:bg-[#0D1117] border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300 hover:border-slate-300 dark:hover:border-slate-700'
                }`}
              >
                {t.icon}
                <span>{t.label}</span>
              </button>
            );
          })}
        </div>
      </section>

      {/* Display & Sorting */}
      <section className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 space-y-5">
        <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
          Display & Browsing
        </h2>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
              Default Layout
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Choose how directories and categories open
            </p>
          </div>
          <div className="flex items-center gap-1 p-1 rounded-xl bg-slate-100 dark:bg-[#0D1117]">
            {(['list', 'grid'] as ViewMode[]).map((mode) => (
              <button
                key={mode}
                onClick={() => onUpdateSettings({ viewMode: mode })}
                className={`px-3.5 py-1.5 rounded-lg text-xs font-medium capitalize transition-colors ${
                  settings.viewMode === mode
                    ? 'bg-white dark:bg-[#1E2530] text-slate-900 dark:text-white shadow-sm'
                    : 'text-slate-500 dark:text-slate-400'
                }`}
              >
                {mode}
              </button>
            ))}
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <p className="text-sm font-medium text-slate-800 dark:text-slate-200">Grid Density</p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Number of columns when viewing in Grid mode
            </p>
          </div>
          <div className="flex items-center gap-1 p-1 rounded-xl bg-slate-100 dark:bg-[#0D1117]">
            {([2, 3, 4] as const).map((cols) => (
              <button
                key={cols}
                onClick={() => onUpdateSettings({ gridColumns: cols })}
                className={`px-3 py-1.5 rounded-lg text-xs font-mono-tabular font-medium transition-colors ${
                  settings.gridColumns === cols
                    ? 'bg-white dark:bg-[#1E2530] text-slate-900 dark:text-white shadow-sm'
                    : 'text-slate-500 dark:text-slate-400'
                }`}
              >
                {cols} col
              </button>
            ))}
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
              Default Sort Order
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Sort folders first, followed by files
            </p>
          </div>
          <div className="flex items-center gap-2">
            <select
              value={settings.sortField}
              onChange={(e) => onUpdateSettings({ sortField: e.target.value as SortField })}
              className="px-3 py-2 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-xs font-medium text-slate-800 dark:text-slate-200"
              aria-label="Default sort field"
            >
              <option value="name">Name</option>
              <option value="date">Date Modified</option>
              <option value="size">File Size</option>
              <option value="type">File Type</option>
            </select>
            <select
              value={settings.sortDirection}
              onChange={(e) => onUpdateSettings({ sortDirection: e.target.value as SortDirection })}
              className="px-3 py-2 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-xs font-medium text-slate-800 dark:text-slate-200"
              aria-label="Sort direction"
            >
              <option value="asc">Ascending</option>
              <option value="desc">Descending</option>
            </select>
          </div>
        </div>

        <div className="flex items-center justify-between gap-3">
          <div>
            <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
              Show Hidden Files
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Display dot-prefixed folders and files such as .nomedia
            </p>
          </div>
          <button
            role="switch"
            aria-checked={settings.showHidden}
            onClick={() => onUpdateSettings({ showHidden: !settings.showHidden })}
            className={`w-12 h-7 rounded-full transition-colors p-1 flex items-center ${
              settings.showHidden ? 'bg-blue-600 justify-end' : 'bg-slate-300 dark:bg-slate-700 justify-start'
            }`}
          >
            <span className="w-5 h-5 rounded-full bg-white shadow-sm" />
          </button>
        </div>

        <div className="flex items-center justify-between gap-3">
          <div>
            <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
              External SD Card Volume
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Show removable SD Card volume alongside Internal Storage
            </p>
          </div>
          <button
            role="switch"
            aria-checked={settings.sdCardEnabled}
            onClick={() => onUpdateSettings({ sdCardEnabled: !settings.sdCardEnabled })}
            className={`w-12 h-7 rounded-full transition-colors p-1 flex items-center ${
              settings.sdCardEnabled ? 'bg-blue-600 justify-end' : 'bg-slate-300 dark:bg-slate-700 justify-start'
            }`}
          >
            <span className="w-5 h-5 rounded-full bg-white shadow-sm" />
          </button>
        </div>
      </section>

      {/* Security & Storage */}
      <section className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 space-y-4">
        <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
          Security & Storage Maintenance
        </h2>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-xl bg-violet-50 text-violet-600 dark:bg-violet-950/70 dark:text-violet-400 flex items-center justify-center">
              <Fingerprint className="w-4 h-4" />
            </div>
            <div>
              <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
                Biometric Unlock for Secure Folder
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                {settings.biometricEnabled ? 'Platform passkey enrolled' : 'PIN only'}
              </p>
            </div>
          </div>
          <button
            onClick={handleToggleBiometric}
            className="px-3.5 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-xs font-medium"
          >
            {settings.biometricEnabled ? 'Disable' : 'Enable'}
          </button>
        </div>

        {settings.securePinHash && (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-xl bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300 flex items-center justify-center">
                <Shield className="w-4 h-4" />
              </div>
              <div>
                <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
                  Reset Secure Folder PIN
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Clears PIN hash so you can set a new PIN next time
                </p>
              </div>
            </div>
            <button
              onClick={async () => {
                await onUpdateSettings({ securePinHash: null, securePinSalt: null });
                onNotify('Secure Folder PIN cleared.');
              }}
              className="px-3.5 py-2 rounded-xl bg-rose-50 hover:bg-rose-100 dark:bg-rose-950/60 text-rose-600 dark:text-rose-400 text-xs font-medium"
            >
              Reset PIN
            </button>
          </div>
        )}

        <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-xl bg-blue-50 text-blue-600 dark:bg-blue-950/70 dark:text-blue-400 flex items-center justify-center">
              <HardDrive className="w-4 h-4" />
            </div>
            <div>
              <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
                Storage & Temporary Cache
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                {breakdown
                  ? `${formatBytes(breakdown.totalUsedBytes)} total · ${formatBytes(
                      breakdown.cacheBytes
                    )} cache`
                  : 'Calculating...'}
              </p>
            </div>
          </div>
          <button
            onClick={handleClearCache}
            disabled={clearing || (breakdown?.cacheBytes ?? 0) === 0}
            className="px-3.5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 disabled:opacity-40 text-white text-xs font-medium flex items-center gap-1.5"
          >
            <Sparkles className="w-3.5 h-3.5" />
            Clear Cache
          </button>
        </div>
      </section>

      {/* App Updates */}
      <section className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
              App Updates
            </h2>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Checks GitHub Releases for newer APK versions (v{CURRENT_VERSION} installed)
            </p>
          </div>
          <button
            onClick={handleCheckUpdates}
            disabled={checkingUpdate}
            className="px-3.5 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white text-xs font-medium flex items-center gap-1.5"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${checkingUpdate ? 'animate-spin' : ''}`} />
            <span>{checkingUpdate ? 'Checking...' : 'Check for Updates'}</span>
          </button>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input
            type="text"
            value={repoInput}
            onChange={(e) => setRepoInput(e.target.value)}
            placeholder="owner/repo"
            aria-label="GitHub repository"
            className="flex-1 min-w-[220px] px-3.5 py-2 rounded-xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200 dark:border-slate-700 text-xs font-mono-tabular text-slate-800 dark:text-slate-200"
          />
          {repoInput.trim() !== settings.githubRepo && repoInput.trim().includes('/') && (
            <button
              onClick={() => onUpdateSettings({ githubRepo: repoInput.trim() })}
              className="px-3.5 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-xs font-medium"
            >
              Save Repo
            </button>
          )}
        </div>

        {latestRelease && (
          <div className="p-4 rounded-2xl bg-blue-50/70 dark:bg-blue-950/30 border border-blue-200/80 dark:border-blue-900/60 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <p className="text-xs font-semibold text-blue-900 dark:text-blue-200">
                New release available: {latestRelease.tagName}
                {latestRelease.apkSize > 0 ? ` · ${formatBytes(latestRelease.apkSize)}` : ''}
              </p>
              {latestRelease.apkUrl && (
                <a
                  href={latestRelease.apkUrl}
                  download={latestRelease.apkName || 'FolioFiles-update.apk'}
                  className="px-3 py-1.5 rounded-lg bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium inline-flex items-center gap-1.5"
                >
                  <Download className="w-3.5 h-3.5" />
                  <span>Get APK</span>
                </a>
              )}
            </div>
            <p className="text-xs text-slate-600 dark:text-slate-300 whitespace-pre-line line-clamp-4">
              {latestRelease.notes}
            </p>
          </div>
        )}
      </section>

      {/* About */}
      <section className="p-5 rounded-3xl bg-white dark:bg-[#161B22] border border-slate-200/80 dark:border-slate-800 flex items-start gap-3.5">
        <div className="w-10 h-10 rounded-2xl bg-slate-100 dark:bg-slate-800 flex items-center justify-center shrink-0 text-slate-600 dark:text-slate-300">
          <Info className="w-5 h-5" />
        </div>
        <div className="space-y-1">
          <h2 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
            Folio Files · Version {CURRENT_VERSION}
          </h2>
          <p className="text-xs text-slate-500 dark:text-slate-400 leading-relaxed">
            Offline-first Material 3 file manager supporting smart categories, built-in media and document viewers, ZIP archive creation and extraction, APK manifest inspection, Storage Analyzer, Recycle Bin, and isolated PIN-protected Secure Folder.
          </p>
        </div>
      </section>
    </div>
  );
};
