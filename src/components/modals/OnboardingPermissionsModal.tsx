import React, { useState } from 'react';
import { motion } from 'motion/react';
import { Bell, CheckCircle2, FolderOpen, HardDrive, ShieldCheck, X } from 'lucide-react';
import { isDirectoryPickerAvailable, pickLocalDirectory } from '../../services/localMountService';

interface OnboardingPermissionsModalProps {
  onComplete: (mountedHandle?: FileSystemDirectoryHandle | null) => void;
  onNotify: (msg: string) => void;
}

export const OnboardingPermissionsModal: React.FC<OnboardingPermissionsModalProps> = ({
  onComplete,
  onNotify,
}) => {
  const [notifStatus, setNotifStatus] = useState<'granted' | 'denied' | 'default' | 'unsupported'>(() => {
    if (typeof window === 'undefined' || !('Notification' in window)) return 'unsupported';
    return Notification.permission;
  });
  const [folderGranted, setFolderGranted] = useState(false);
  const [mountedHandle, setMountedHandle] = useState<FileSystemDirectoryHandle | null>(null);

  const handleRequestNotifications = async () => {
    if (typeof window === 'undefined' || !('Notification' in window)) {
      onNotify('Browser notifications are unavailable in this context.');
      return;
    }
    try {
      const result = await Notification.requestPermission();
      setNotifStatus(result);
      if (result === 'granted') {
        onNotify('Update notifications enabled.');
      }
    } catch {
      setNotifStatus('denied');
    }
  };

  const handleGrantStorage = async () => {
    const supported = await isDirectoryPickerAvailable();
    if (!supported) {
      setFolderGranted(true);
      onNotify('Local offline workspace storage is active.');
      return;
    }
    try {
      const dir = await pickLocalDirectory();
      setMountedHandle(dir);
      setFolderGranted(true);
      onNotify(`Granted access to "${dir.name}".`);
    } catch {
      // User dismissed picker cleanly
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 bg-black/65 backdrop-blur-sm flex items-center justify-center p-4"
      role="dialog"
      aria-label="Folio Files Permissions Setup"
    >
      <motion.div
        initial={{ opacity: 0, scale: 0.94, y: 16 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        transition={{ type: 'spring', stiffness: 320, damping: 26 }}
        className="w-full max-w-md rounded-3xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#26262E] p-6 shadow-2xl space-y-5"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3.5">
            <div className="relative flex items-center justify-center w-14 h-14 shrink-0">
              <motion.div
                animate={{ scale: [1, 1.24, 1], opacity: [0.35, 0.08, 0.35] }}
                transition={{ duration: 2.2, repeat: Infinity, ease: 'easeInOut' }}
                className="absolute inset-0 rounded-2xl bg-blue-500/35"
              />
              <div className="relative w-12 h-12 rounded-2xl bg-gradient-to-br from-blue-500 to-indigo-600 text-white flex items-center justify-center shadow-lg shadow-blue-500/25">
                <ShieldCheck className="w-6 h-6" />
              </div>
            </div>
            <div>
              <h2 className="text-lg font-bold text-slate-900 dark:text-white tracking-tight">
                Welcome to Folio Files
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                Allow essential permissions for instant file & update access.
              </p>
            </div>
          </div>
          <button
            onClick={() => onComplete(mountedHandle)}
            className="p-2 rounded-xl text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800"
            aria-label="Skip for now"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="space-y-2.5">
          {/* Card 1: Offline Vault & Workspace */}
          <motion.div
            initial={{ opacity: 0, x: -10 }}
            animate={{ opacity: 1, x: 0 }}
            transition={{ delay: 0.05 }}
            className="flex items-center justify-between gap-3 p-3.5 rounded-2xl bg-slate-50 dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228]"
          >
            <div className="flex items-center gap-3 min-w-0">
              <div className="w-10 h-10 rounded-xl bg-blue-500/15 text-blue-600 dark:text-blue-400 flex items-center justify-center shrink-0">
                <HardDrive className="w-5 h-5" />
              </div>
              <div className="min-w-0">
                <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                  Local &amp; Cloud Files Access
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                  {mountedHandle
                    ? `Mounted: ${mountedHandle.name}`
                    : 'Browse folders, media, archives & Drive'}
                </p>
              </div>
            </div>
            {folderGranted ? (
              <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-xl bg-emerald-500/15 text-emerald-600 dark:text-emerald-400 text-xs font-semibold shrink-0">
                <CheckCircle2 className="w-3.5 h-3.5" />
                Allowed
              </span>
            ) : (
              <button
                onClick={handleGrantStorage}
                className="px-3 py-1.5 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold inline-flex items-center gap-1.5 shrink-0"
              >
                <FolderOpen className="w-3.5 h-3.5" />
                Allow
              </button>
            )}
          </motion.div>

          {/* Card 2: Notifications */}
          <motion.div
            initial={{ opacity: 0, x: -10 }}
            animate={{ opacity: 1, x: 0 }}
            transition={{ delay: 0.12 }}
            className="flex items-center justify-between gap-3 p-3.5 rounded-2xl bg-slate-50 dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228]"
          >
            <div className="flex items-center gap-3 min-w-0">
              <div className="w-10 h-10 rounded-xl bg-violet-500/15 text-violet-600 dark:text-violet-400 flex items-center justify-center shrink-0">
                <Bell className="w-5 h-5" />
              </div>
              <div className="min-w-0">
                <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                  Update Notifications
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                  Alert when a new Folio Files release ships
                </p>
              </div>
            </div>
            {notifStatus === 'granted' ? (
              <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-xl bg-emerald-500/15 text-emerald-600 dark:text-emerald-400 text-xs font-semibold shrink-0">
                <CheckCircle2 className="w-3.5 h-3.5" />
                Allowed
              </span>
            ) : (
              <button
                onClick={handleRequestNotifications}
                disabled={notifStatus === 'unsupported'}
                className="px-3 py-1.5 rounded-xl bg-violet-600 hover:bg-violet-700 disabled:opacity-50 text-white text-xs font-semibold shrink-0"
              >
                {notifStatus === 'denied' ? 'Blocked' : notifStatus === 'unsupported' ? 'N/A' : 'Allow'}
              </button>
            )}
          </motion.div>
        </div>

        <button
          onClick={() => onComplete(mountedHandle)}
          className="w-full py-3 rounded-2xl bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold transition-colors shadow-lg shadow-blue-600/20"
        >
          Continue to Folio Files
        </button>
      </motion.div>
    </div>
  );
};
