import React, { useEffect, useState } from 'react';
import { Download, Edit3, FileText, Save, X } from 'lucide-react';
import { FileEntry } from '../../types/files';
import { createOrUpdateTextFile, getBlob } from '../../services/storageDb';
import { formatBytes, formatDate, isTextEditable } from '../../utils/formatters';

interface DocumentViewerModalProps {
  entry: FileEntry;
  onClose: () => void;
  onSaved: () => void;
}

export const DocumentViewerModal: React.FC<DocumentViewerModalProps> = ({
  entry,
  onClose,
  onSaved,
}) => {
  const [pdfUrl, setPdfUrl] = useState<string>('');
  const [textContent, setTextContent] = useState<string>('');
  const [draftContent, setDraftContent] = useState<string>('');
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const isPdf = entry.extension === 'pdf' || entry.mimeType === 'application/pdf';
  const editable = isTextEditable(entry);

  useEffect(() => {
    let active = true;
    let url = '';
    setLoading(true);
    setError('');

    if (!entry.blobKey) {
      setLoading(false);
      setError('Document binary content is unavailable.');
      return;
    }

    getBlob(entry.blobKey)
      .then(async (blob) => {
        if (!active) return;
        if (!blob) {
          setError('Could not load document from storage.');
          setLoading(false);
          return;
        }
        if (isPdf) {
          url = URL.createObjectURL(blob);
          setPdfUrl(url);
        } else if (editable) {
          const text = await blob.text();
          if (!active) return;
          setTextContent(text);
          setDraftContent(text);
        } else {
          // Binary office doc preview metadata
          url = URL.createObjectURL(blob);
          setPdfUrl(url);
        }
        setLoading(false);
      })
      .catch((err) => {
        if (active) {
          setError(err instanceof Error ? err.message : 'Failed to open document.');
          setLoading(false);
        }
      });

    return () => {
      active = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [entry.id, entry.blobKey, isPdf, editable]);

  const handleSave = async () => {
    setSaving(true);
    try {
      await createOrUpdateTextFile({
        parentId: entry.parentId,
        volume: entry.volume,
        name: entry.name,
        content: draftContent,
        existingId: entry.id,
      });
      setTextContent(draftContent);
      setEditing(false);
      onSaved();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save changes.');
    } finally {
      setSaving(false);
    }
  };

  const handleDownload = async () => {
    if (!entry.blobKey) return;
    const blob = await getBlob(entry.blobKey);
    if (!blob) return;
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = entry.name;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 3000);
  };

  const lineCount = textContent ? textContent.split('\n').length : 0;

  return (
    <div
      className="fixed inset-0 z-50 bg-black/50 backdrop-blur-sm flex items-center justify-center p-0 md:p-6"
      role="dialog"
      aria-label={`Document viewer: ${entry.name}`}
    >
      <div className="w-full h-full md:max-w-4xl md:max-h-[88vh] bg-white dark:bg-[#161B22] md:rounded-3xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-2xl">
        {/* Header */}
        <div className="flex items-center justify-between gap-4 px-4 py-3 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-9 h-9 rounded-xl bg-amber-50 text-amber-600 dark:bg-amber-950/70 dark:text-amber-400 flex items-center justify-center shrink-0">
              <FileText className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <h2 className="text-sm font-semibold truncate text-slate-900 dark:text-slate-100">
                {entry.name}
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
                {formatBytes(entry.size)}
                {editable && !loading ? ` · ${lineCount} lines` : ''} · {formatDate(entry.modifiedAt)}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            {editable && !editing && (
              <button
                onClick={() => setEditing(true)}
                className="min-h-[40px] px-3 rounded-xl bg-slate-100 hover:bg-slate-200 dark:bg-slate-800 dark:hover:bg-slate-700 text-xs font-medium flex items-center gap-1.5 transition-colors"
              >
                <Edit3 className="w-3.5 h-3.5" />
                Edit
              </button>
            )}
            {editing && (
              <button
                onClick={handleSave}
                disabled={saving}
                className="min-h-[40px] px-3 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-xs font-medium flex items-center gap-1.5 transition-colors"
              >
                <Save className="w-3.5 h-3.5" />
                {saving ? 'Saving...' : 'Save'}
              </button>
            )}
            <button
              onClick={handleDownload}
              className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 transition-colors"
              aria-label="Download document"
            >
              <Download className="w-4 h-4" />
            </button>
            <button
              onClick={onClose}
              className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 transition-colors"
              aria-label="Close document viewer"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Body */}
        <div className="flex-1 overflow-auto bg-[#F8FAFC] dark:bg-[#0D1117]">
          {loading ? (
            <div className="h-full flex items-center justify-center text-sm text-slate-500">
              Opening document...
            </div>
          ) : error ? (
            <div className="h-full flex items-center justify-center p-6 text-sm text-rose-600 dark:text-rose-400">
              {error}
            </div>
          ) : isPdf && pdfUrl ? (
            <div className="w-full h-full flex flex-col">
              <iframe
                src={pdfUrl}
                title={entry.name}
                className="w-full flex-1 border-0 bg-white"
              />
            </div>
          ) : editable ? (
            editing ? (
              <textarea
                value={draftContent}
                onChange={(e) => setDraftContent(e.target.value)}
                className="w-full h-full p-5 bg-transparent font-mono-tabular text-sm leading-relaxed text-slate-800 dark:text-slate-200 focus:outline-none resize-none"
                spellCheck={false}
              />
            ) : (
              <pre className="p-5 font-mono-tabular text-sm leading-relaxed text-slate-800 dark:text-slate-200 whitespace-pre-wrap break-words">
                {textContent}
              </pre>
            )
          ) : (
            <div className="h-full flex flex-col items-center justify-center p-8 text-center space-y-3">
              <div className="w-14 h-14 rounded-2xl bg-amber-50 text-amber-600 dark:bg-amber-950/70 dark:text-amber-400 flex items-center justify-center">
                <FileText className="w-7 h-7" />
              </div>
              <p className="text-base font-semibold text-slate-900 dark:text-slate-100">
                {entry.name}
              </p>
              <p className="text-sm text-slate-500 dark:text-slate-400 max-w-md">
                This binary office format ({entry.extension.toUpperCase()}) can be downloaded or opened in an external document app.
              </p>
              <button
                onClick={handleDownload}
                className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 text-white text-sm font-medium transition-colors"
              >
                Download File
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
