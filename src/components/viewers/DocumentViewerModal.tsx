import React, { useEffect, useRef, useState } from 'react';
import * as pdfjsLib from 'pdfjs-dist';
import pdfjsWorker from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import {
  Download,
  Edit3,
  FileText,
  RotateCcw,
  Save,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { FileEntry } from '../../types/files';
import { createOrUpdateTextFile, getBlob } from '../../services/storageDb';
import { formatBytes, formatDate, isTextEditable } from '../../utils/formatters';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfjsWorker;

interface DocumentViewerModalProps {
  entry: FileEntry;
  onClose: () => void;
  onSaved: () => void;
}

interface PdfPageCanvasProps {
  doc: pdfjsLib.PDFDocumentProxy;
  pageNumber: number;
  zoom: number;
  containerWidth: number;
}

const PdfPageCanvas: React.FC<PdfPageCanvasProps> = ({
  doc,
  pageNumber,
  zoom,
  containerWidth,
}) => {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [dims, setDims] = useState<{ w: number; h: number }>({ w: 600, h: 800 });

  useEffect(() => {
    let cancelled = false;
    let renderTask: pdfjsLib.RenderTask | null = null;

    (async () => {
      try {
        const page = await doc.getPage(pageNumber);
        if (cancelled) return;
        const baseViewport = page.getViewport({ scale: 1 });
        const targetBaseWidth = Math.max(280, Math.min(900, containerWidth));
        const fitScale = targetBaseWidth / baseViewport.width;
        const displayScale = fitScale * zoom;
        const cssWidth = baseViewport.width * displayScale;
        const cssHeight = baseViewport.height * displayScale;
        setDims({ w: cssWidth, h: cssHeight });

        const dpr = Math.min(window.devicePixelRatio || 1, 2.5);
        const renderViewport = page.getViewport({ scale: displayScale * dpr });
        const canvas = canvasRef.current;
        if (!canvas) return;
        canvas.width = Math.max(1, Math.floor(renderViewport.width));
        canvas.height = Math.max(1, Math.floor(renderViewport.height));
        const ctx = canvas.getContext('2d');
        if (!ctx) return;

        renderTask = page.render({
          canvas,
          canvasContext: ctx,
          viewport: renderViewport,
        });
        await renderTask.promise;
      } catch {
        // Ignore cancelled render task
      }
    })();

    return () => {
      cancelled = true;
      renderTask?.cancel();
    };
  }, [doc, pageNumber, zoom, containerWidth]);

  return (
    <div
      className="relative bg-white rounded-lg shadow-2xl overflow-hidden shrink-0"
      style={{ width: `${dims.w}px`, height: `${dims.h}px` }}
    >
      <canvas ref={canvasRef} className="w-full h-full block" />
      <span className="absolute bottom-2 right-2.5 px-2 py-0.5 rounded-full bg-black/55 text-white text-[10px] font-mono-tabular">
        {pageNumber}
      </span>
    </div>
  );
};

export const DocumentViewerModal: React.FC<DocumentViewerModalProps> = ({
  entry,
  onClose,
  onSaved,
}) => {
  const [pdfDoc, setPdfDoc] = useState<pdfjsLib.PDFDocumentProxy | null>(null);
  const [numPages, setNumPages] = useState(0);
  const [zoom, setZoom] = useState(1);
  const [containerWidth, setContainerWidth] = useState(720);
  const [textContent, setTextContent] = useState<string>('');
  const [draftContent, setDraftContent] = useState<string>('');
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [showControls, setShowControls] = useState(true);

  const scrollRef = useRef<HTMLDivElement>(null);
  const pinchStartDistRef = useRef<number | null>(null);
  const pinchStartZoomRef = useRef<number>(1);
  const lastTapRef = useRef<number>(0);

  const isPdf = entry.extension === 'pdf' || entry.mimeType === 'application/pdf';
  const isTempPreview = entry.id.startsWith('zip_preview_');
  const editable = !isPdf && isTextEditable(entry) && !isTempPreview;

  useEffect(() => {
    const updateWidth = () => {
      if (scrollRef.current) {
        setContainerWidth(scrollRef.current.clientWidth || 720);
      }
    };
    updateWidth();
    window.addEventListener('resize', updateWidth);
    return () => window.removeEventListener('resize', updateWidth);
  }, []);

  useEffect(() => {
    let active = true;
    let loadingTask: pdfjsLib.PDFDocumentLoadingTask | null = null;
    let loadedDoc: pdfjsLib.PDFDocumentProxy | null = null;
    setLoading(true);
    setError('');
    setPdfDoc(null);
    setNumPages(0);
    setZoom(1);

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
          const buffer = await blob.arrayBuffer();
          loadingTask = pdfjsLib.getDocument({ data: new Uint8Array(buffer) });
          loadedDoc = await loadingTask.promise;
          if (!active) {
            void loadedDoc.cleanup();
            void loadingTask.destroy();
            return;
          }
          setPdfDoc(loadedDoc);
          setNumPages(loadedDoc.numPages);
        } else if (isTextEditable(entry)) {
          const text = await blob.text();
          if (!active) return;
          setTextContent(text);
          setDraftContent(text);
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
      void loadedDoc?.cleanup();
      void loadingTask?.destroy();
    };
  }, [entry.id, entry.blobKey, isPdf]);

  const clampZoom = (z: number) => Math.min(4, Math.max(0.6, Number(z.toFixed(2))));

  const handleTouchStart = (e: React.TouchEvent<HTMLDivElement>) => {
    if (!isPdf) return;
    if (e.touches.length === 2) {
      const dx = e.touches[0].clientX - e.touches[1].clientX;
      const dy = e.touches[0].clientY - e.touches[1].clientY;
      pinchStartDistRef.current = Math.hypot(dx, dy);
      pinchStartZoomRef.current = zoom;
    } else if (e.touches.length === 1) {
      const now = Date.now();
      if (now - lastTapRef.current < 280) {
        setZoom((z) => (z > 1.2 ? 1 : 2));
      }
      lastTapRef.current = now;
    }
  };

  const handleTouchMove = (e: React.TouchEvent<HTMLDivElement>) => {
    if (!isPdf || e.touches.length !== 2 || pinchStartDistRef.current === null) return;
    const dx = e.touches[0].clientX - e.touches[1].clientX;
    const dy = e.touches[0].clientY - e.touches[1].clientY;
    const dist = Math.hypot(dx, dy);
    const ratio = dist / Math.max(10, pinchStartDistRef.current);
    setZoom(clampZoom(pinchStartZoomRef.current * ratio));
  };

  const handleTouchEnd = () => {
    pinchStartDistRef.current = null;
  };

  const handleWheel = (e: React.WheelEvent<HTMLDivElement>) => {
    if (!isPdf || (!e.ctrlKey && !e.metaKey)) return;
    e.preventDefault();
    setZoom((z) => clampZoom(z + (e.deltaY < 0 ? 0.2 : -0.2)));
  };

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

  if (isPdf) {
    return (
      <div
        className="fixed inset-0 z-50 bg-[#121418] text-white flex flex-col select-none"
        role="dialog"
        aria-label={`PDF viewer: ${entry.name}`}
      >
        {showControls && (
          <div className="fixed top-0 left-0 right-0 z-30 flex items-center justify-between gap-3 px-4 py-3 bg-[#121418]/80 backdrop-blur-md border-b border-white/10">
            <div className="flex items-center gap-3 min-w-0">
              <button
                onClick={onClose}
                className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-white/10 text-white transition-colors"
                aria-label="Close document viewer"
              >
                <X className="w-5 h-5" />
              </button>
              <div className="min-w-0">
                <h2 className="text-sm font-semibold truncate text-white">{entry.name}</h2>
                <p className="text-xs text-slate-300 tabular-nums truncate">
                  {numPages > 0 ? `${numPages} ${numPages === 1 ? 'page' : 'pages'} · ` : ''}
                  {Math.round(zoom * 100)}%
                </p>
              </div>
            </div>

            <div className="flex items-center gap-1.5 shrink-0">
              {numPages > 0 && (
                <div className="flex items-center gap-1 bg-white/10 rounded-xl p-1">
                  <button
                    onClick={() => setZoom((z) => clampZoom(z - 0.25))}
                    disabled={zoom <= 0.6}
                    className="w-8 h-8 rounded-lg flex items-center justify-center hover:bg-white/15 disabled:opacity-35 text-white"
                    aria-label="Zoom out PDF"
                  >
                    <ZoomOut className="w-4 h-4" />
                  </button>
                  <span className="px-1.5 text-xs font-mono-tabular font-semibold text-white min-w-[44px] text-center">
                    {Math.round(zoom * 100)}%
                  </span>
                  <button
                    onClick={() => setZoom((z) => clampZoom(z + 0.25))}
                    disabled={zoom >= 4}
                    className="w-8 h-8 rounded-lg flex items-center justify-center hover:bg-white/15 disabled:opacity-35 text-white"
                    aria-label="Zoom in PDF"
                  >
                    <ZoomIn className="w-4 h-4" />
                  </button>
                  {zoom !== 1 && (
                    <button
                      onClick={() => setZoom(1)}
                      className="w-8 h-8 rounded-lg flex items-center justify-center hover:bg-white/15 text-sky-300"
                      aria-label="Reset PDF zoom"
                      title="Reset zoom"
                    >
                      <RotateCcw className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
              )}
              <button
                onClick={handleDownload}
                className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl hover:bg-white/10 text-white transition-colors"
                aria-label="Download PDF"
              >
                <Download className="w-4 h-4" />
              </button>
            </div>
          </div>
        )}

        <div
          ref={scrollRef}
          onTouchStart={handleTouchStart}
          onTouchMove={handleTouchMove}
          onTouchEnd={handleTouchEnd}
          onWheel={handleWheel}
          onClick={() => setShowControls((s) => !s)}
          className="flex-1 overflow-auto bg-[#121418]"
        >
          {loading ? (
            <div className="h-full flex items-center justify-center text-sm text-slate-300">
              Opening PDF...
            </div>
          ) : error ? (
            <div className="h-full flex items-center justify-center p-6 text-sm text-rose-400">
              {error}
            </div>
          ) : pdfDoc ? (
            <div
              className={`min-w-full min-h-full flex flex-col items-center ${
                numPages === 1 ? 'justify-center' : ''
              } py-20 px-4 gap-4`}
            >
              {Array.from({ length: numPages }, (_, i) => i + 1).map((pageNum) => (
                <PdfPageCanvas
                  key={pageNum}
                  doc={pdfDoc}
                  pageNumber={pageNum}
                  zoom={zoom}
                  containerWidth={Math.max(280, containerWidth - 32)}
                />
              ))}
            </div>
          ) : null}
        </div>
      </div>
    );
  }

  return (
    <div
      className="fixed inset-0 z-50 bg-black/55 backdrop-blur-sm flex items-center justify-center p-0 md:p-6"
      role="dialog"
      aria-label={`Document viewer: ${entry.name}`}
    >
      <div className="w-full h-full md:max-w-4xl md:max-h-[90vh] bg-white dark:bg-[#161B22] md:rounded-3xl border border-slate-200 dark:border-slate-800 flex flex-col overflow-hidden shadow-2xl">
        {/* Header */}
        <div className="flex items-center justify-between gap-3 px-4 py-3 border-b border-slate-200 dark:border-slate-800">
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
                {isTextEditable(entry) && !loading ? ` · ${lineCount} lines` : ''} ·{' '}
                {formatDate(entry.modifiedAt)}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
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
        <div
          ref={scrollRef}
          className="flex-1 overflow-auto bg-[#F1F5F9] dark:bg-[#0D1117]"
        >
          {loading ? (
            <div className="h-full flex items-center justify-center text-sm text-slate-500">
              Opening document...
            </div>
          ) : error ? (
            <div className="h-full flex items-center justify-center p-6 text-sm text-rose-600 dark:text-rose-400">
              {error}
            </div>
          ) : isTextEditable(entry) ? (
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
