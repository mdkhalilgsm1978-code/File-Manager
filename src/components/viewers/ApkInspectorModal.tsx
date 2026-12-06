import React, { useEffect, useState } from 'react';
import { Cpu, Layers, Package, ShieldCheck, ShieldAlert, X } from 'lucide-react';
import { ApkInspectionResult, FileEntry } from '../../types/files';
import { getBlob } from '../../services/storageDb';
import { inspectApkBlob } from '../../services/archiveService';
import { formatBytes } from '../../utils/formatters';

interface ApkInspectorModalProps {
  entry: FileEntry;
  onClose: () => void;
  onDownload: (entry: FileEntry) => void;
  onInstall?: (entry: FileEntry) => void;
}

export const ApkInspectorModal: React.FC<ApkInspectorModalProps> = ({
  entry,
  onClose,
  onDownload,
  onInstall,
}) => {
  const [info, setInfo] = useState<ApkInspectionResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');

    if (!entry.blobKey) {
      setLoading(false);
      setError('APK binary data is missing.');
      return;
    }

    getBlob(entry.blobKey)
      .then(async (blob) => {
        if (!active) return;
        if (!blob) throw new Error('APK file could not be read.');
        const res = await inspectApkBlob(blob, entry.name);
        if (active) {
          setInfo(res);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (active) {
          setError(err instanceof Error ? err.message : 'Unable to inspect APK package.');
          setLoading(false);
        }
      });

    return () => {
      active = false;
    };
  }, [entry.id, entry.blobKey, entry.name]);

  return (
    <div
      className="fixed inset-0 z-50 bg-black/50 backdrop-blur-sm flex items-center justify-center p-3 md:p-6"
      role="dialog"
      aria-label={`APK Inspector: ${entry.name}`}
    >
      <div className="w-full max-w-2xl max-h-[88vh] bg-white dark:bg-[#161B22] rounded-3xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between gap-4 px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center gap-3 min-w-0">
            {info?.iconDataUrl ? (
              <img
                src={info.iconDataUrl}
                alt={info.appLabel}
                className="w-11 h-11 rounded-2xl object-cover shrink-0"
              />
            ) : (
              <div className="w-11 h-11 rounded-2xl bg-teal-50 text-teal-600 dark:bg-teal-950/70 dark:text-teal-400 flex items-center justify-center shrink-0">
                <Package className="w-6 h-6" />
              </div>
            )}
            <div className="min-w-0">
              <h2 className="text-base font-semibold truncate text-slate-900 dark:text-slate-100">
                {info?.appLabel || entry.name}
              </h2>
              <p className="text-xs font-mono-tabular text-slate-500 dark:text-slate-400 truncate">
                {info ? `${info.packageName} · v${info.versionName} (${info.versionCode})` : entry.name}
              </p>
            </div>
          </div>

          <button
            onClick={onClose}
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500 transition-colors"
            aria-label="Close APK inspector"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-5 space-y-5">
          {loading ? (
            <div className="py-12 text-center text-sm text-slate-500">Inspecting APK manifest and DEX entries...</div>
          ) : error || !info ? (
            <div className="py-12 text-center text-sm text-rose-600 dark:text-rose-400">{error}</div>
          ) : (
            <>
              {/* Key Specs Grid */}
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                <div className="p-3.5 rounded-2xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200/70 dark:border-slate-800">
                  <div className="text-xs text-slate-500 dark:text-slate-400">Package Size</div>
                  <div className="mt-1 text-sm font-semibold font-mono-tabular text-slate-900 dark:text-slate-100">
                    {formatBytes(info.fileSize)}
                  </div>
                </div>
                <div className="p-3.5 rounded-2xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200/70 dark:border-slate-800">
                  <div className="text-xs text-slate-500 dark:text-slate-400">SDK Range</div>
                  <div className="mt-1 text-sm font-semibold font-mono-tabular text-slate-900 dark:text-slate-100">
                    API {info.minSdk} – {info.targetSdk}
                  </div>
                </div>
                <div className="p-3.5 rounded-2xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200/70 dark:border-slate-800">
                  <div className="text-xs text-slate-500 dark:text-slate-400">DEX / Entries</div>
                  <div className="mt-1 text-sm font-semibold font-mono-tabular text-slate-900 dark:text-slate-100">
                    {info.dexCount} DEX · {info.entryCount}
                  </div>
                </div>
                <div className="p-3.5 rounded-2xl bg-slate-50 dark:bg-[#0D1117] border border-slate-200/70 dark:border-slate-800">
                  <div className="text-xs text-slate-500 dark:text-slate-400">Signature</div>
                  <div className="mt-1 flex items-center gap-1.5 text-sm font-semibold text-slate-900 dark:text-slate-100">
                    {info.signed ? (
                      <>
                        <ShieldCheck className="w-4 h-4 text-emerald-600 dark:text-emerald-400" />
                        <span>Signed</span>
                      </>
                    ) : (
                      <>
                        <ShieldAlert className="w-4 h-4 text-amber-500" />
                        <span>Unsigned</span>
                      </>
                    )}
                  </div>
                </div>
              </div>

              {/* Native ABIs */}
              <div>
                <div className="flex items-center gap-2 text-xs font-medium text-slate-500 dark:text-slate-400 mb-2">
                  <Cpu className="w-3.5 h-3.5" />
                  <span>Native Architectures</span>
                </div>
                <p className="text-sm font-mono-tabular text-slate-800 dark:text-slate-200">
                  {info.abis.length > 0 ? info.abis.join(' · ') : 'Architecture-independent (Pure Dalvik/ART)'}
                </p>
              </div>

              {/* Component Size Breakdown */}
              <div>
                <div className="flex items-center gap-2 text-xs font-medium text-slate-500 dark:text-slate-400 mb-2.5">
                  <Layers className="w-3.5 h-3.5" />
                  <span>Uncompressed Payload Breakdown</span>
                </div>
                <div className="space-y-2 text-xs">
                  {[
                    { label: 'Dalvik Bytecode (DEX)', bytes: info.breakdown.dexBytes, color: 'bg-blue-600' },
                    { label: 'Resources & Manifest', bytes: info.breakdown.resourcesBytes, color: 'bg-amber-500' },
                    { label: 'Native Libraries (.so)', bytes: info.breakdown.nativeLibsBytes, color: 'bg-teal-600' },
                    { label: 'Assets & Signing', bytes: info.breakdown.assetsAndOtherBytes, color: 'bg-slate-400' },
                  ].map((row) => {
                    const total =
                      info.breakdown.dexBytes +
                      info.breakdown.resourcesBytes +
                      info.breakdown.nativeLibsBytes +
                      info.breakdown.assetsAndOtherBytes || 1;
                    const pct = Math.round((row.bytes / total) * 100);
                    return (
                      <div key={row.label} className="space-y-1">
                        <div className="flex justify-between text-slate-700 dark:text-slate-300">
                          <span>{row.label}</span>
                          <span className="font-mono-tabular">
                            {formatBytes(row.bytes)} ({pct}%)
                          </span>
                        </div>
                        <div className="h-1.5 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
                          <div className={`h-full ${row.color}`} style={{ width: `${pct}%` }} />
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Declared Permissions */}
              <div>
                <h3 className="text-xs font-medium text-slate-500 dark:text-slate-400 mb-2">
                  Declared Permissions ({info.permissions.length})
                </h3>
                {info.permissions.length === 0 ? (
                  <p className="text-sm text-slate-500 dark:text-slate-400">
                    No explicit permissions extracted from AndroidManifest.xml.
                  </p>
                ) : (
                  <div className="rounded-2xl border border-slate-200 dark:border-slate-800 divide-y divide-slate-100 dark:divide-slate-800">
                    {info.permissions.map((perm) => (
                      <div
                        key={perm}
                        className="px-3.5 py-2.5 text-xs font-mono-tabular text-slate-700 dark:text-slate-300 break-all"
                      >
                        {perm}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </>
          )}
        </div>

        <div className="flex items-center justify-end gap-2 px-5 py-3.5 border-t border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-[#0D1117]">
          <button
            onClick={() => onDownload(entry)}
            className="px-4 py-2 rounded-xl bg-slate-200 hover:bg-slate-300 dark:bg-slate-800 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-100 text-xs font-medium transition-colors"
          >
            Export APK File
          </button>
          {onInstall && (
            <button
              onClick={() => onInstall(entry)}
              className="px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold transition-colors"
            >
              Install App
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
