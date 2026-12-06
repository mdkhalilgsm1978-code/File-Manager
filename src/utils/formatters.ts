import { FileEntry, FileKind, SortDirection, SortField } from '../types/files';

export function formatBytes(bytes: number, decimals = 1): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const k = 1024;
  const dm = decimals < 0 ? 0 : decimals;
  const sizes = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  const idx = Math.min(i, sizes.length - 1);
  const value = bytes / Math.pow(k, idx);
  return `${idx === 0 ? Math.round(value) : value.toFixed(dm)} ${sizes[idx]}`;
}

export function formatDate(ts: number): string {
  const date = new Date(ts);
  const now = new Date();
  const diffMs = now.getTime() - ts;
  const diffMins = Math.floor(diffMs / 60000);

  if (diffMins < 1) return 'Just now';
  if (diffMins < 60) return `${diffMins}m ago`;

  const isSameDay =
    date.getDate() === now.getDate() &&
    date.getMonth() === now.getMonth() &&
    date.getFullYear() === now.getFullYear();

  const timeStr = date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  if (isSameDay) return `Today, ${timeStr}`;

  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const isYesterday =
    date.getDate() === yesterday.getDate() &&
    date.getMonth() === yesterday.getMonth() &&
    date.getFullYear() === yesterday.getFullYear();

  if (isYesterday) return `Yesterday, ${timeStr}`;

  return date.toLocaleDateString([], {
    month: 'short',
    day: 'numeric',
    year: date.getFullYear() !== now.getFullYear() ? 'numeric' : undefined,
  });
}

export function formatFullTimestamp(ts: number): string {
  return new Date(ts).toLocaleString([], {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

export function formatDuration(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return '0:00';
  const mins = Math.floor(seconds / 60);
  const secs = Math.floor(seconds % 60);
  return `${mins}:${secs.toString().padStart(2, '0')}`;
}

export function getExtension(name: string): string {
  const base = name.startsWith('.') ? name.slice(1) : name;
  const idx = base.lastIndexOf('.');
  if (idx <= 0 || idx === base.length - 1) return '';
  return base.slice(idx + 1).toLowerCase();
}

const IMAGE_EXTS = new Set(['jpg', 'jpeg', 'png', 'webp', 'gif', 'bmp', 'svg', 'heic', 'heif', 'avif', 'ico']);
const VIDEO_EXTS = new Set(['mp4', 'webm', 'mov', 'mkv', 'avi', 'm4v', '3gp', 'flv', 'wmv']);
const AUDIO_EXTS = new Set(['mp3', 'wav', 'ogg', 'm4a', 'flac', 'aac', 'opus', 'wma', 'aiff']);
const DOC_EXTS = new Set([
  'pdf',
  'doc',
  'docx',
  'txt',
  'rtf',
  'odt',
  'md',
  'xls',
  'xlsx',
  'ods',
  'ppt',
  'pptx',
  'csv',
  'tsv',
  'json',
  'xml',
  'log',
  'kt',
  'kts',
  'ts',
  'tsx',
  'js',
  'jsx',
  'mjs',
  'py',
  'java',
  'c',
  'cpp',
  'h',
  'yaml',
  'yml',
  'sh',
  'html',
  'htm',
  'css',
]);
const ARCHIVE_EXTS = new Set(['zip', 'rar', '7z', 'tar', 'gz', 'bz2', 'xz']);

export function classifyFileKind(name: string, mimeType: string, isFolder: boolean): FileKind {
  if (isFolder) return 'folder';
  const ext = getExtension(name);
  if (ext === 'apk' || mimeType === 'application/vnd.android.package-archive') return 'apk';
  if (IMAGE_EXTS.has(ext) || mimeType.startsWith('image/')) return 'image';
  if (VIDEO_EXTS.has(ext) || mimeType.startsWith('video/')) return 'video';
  if (AUDIO_EXTS.has(ext) || mimeType.startsWith('audio/')) return 'audio';
  if (ARCHIVE_EXTS.has(ext) || mimeType.includes('zip') || mimeType.includes('rar')) return 'archive';
  if (DOC_EXTS.has(ext) || mimeType.startsWith('text/') || mimeType === 'application/pdf') return 'document';
  return 'other';
}

export function inferMimeType(name: string, isFolder: boolean): string {
  if (isFolder) return 'inode/directory';
  const ext = getExtension(name);
  const map: Record<string, string> = {
    jpg: 'image/jpeg',
    jpeg: 'image/jpeg',
    png: 'image/png',
    webp: 'image/webp',
    gif: 'image/gif',
    bmp: 'image/bmp',
    heic: 'image/heic',
    heif: 'image/heif',
    avif: 'image/avif',
    svg: 'image/svg+xml',
    mp4: 'video/mp4',
    webm: 'video/webm',
    mov: 'video/quicktime',
    mkv: 'video/x-matroska',
    mp3: 'audio/mpeg',
    wav: 'audio/wav',
    ogg: 'audio/ogg',
    m4a: 'audio/mp4',
    flac: 'audio/flac',
    aac: 'audio/aac',
    opus: 'audio/opus',
    pdf: 'application/pdf',
    txt: 'text/plain',
    md: 'text/markdown',
    json: 'application/json',
    csv: 'text/csv',
    xml: 'application/xml',
    kt: 'text/x-kotlin',
    doc: 'application/msword',
    docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    xls: 'application/vnd.ms-excel',
    xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    ppt: 'application/vnd.ms-powerpoint',
    pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
    zip: 'application/zip',
    rar: 'application/vnd.rar',
    apk: 'application/vnd.android.package-archive',
  };
  return map[ext] || 'application/octet-stream';
}

export function isTextEditable(entry: FileEntry): boolean {
  const textExts = new Set(['txt', 'md', 'json', 'csv', 'xml', 'log', 'kt', 'kts', 'ts', 'tsx', 'js', 'jsx', 'py', 'java', 'yaml', 'yml', 'sh', 'html', 'css', 'nomedia', 'env']);
  return textExts.has(entry.extension) || entry.mimeType.startsWith('text/');
}

export function sortEntries(
  entries: FileEntry[],
  field: SortField,
  direction: SortDirection
): FileEntry[] {
  const factor = direction === 'asc' ? 1 : -1;
  return [...entries].sort((a, b) => {
    if (a.isFolder !== b.isFolder) return a.isFolder ? -1 : 1;
    switch (field) {
      case 'name':
        return a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' }) * factor;
      case 'size':
        return (a.size - b.size) * factor;
      case 'date':
        return (a.modifiedAt - b.modifiedAt) * factor;
      case 'type': {
        const typeCmp = (a.extension || a.kind).localeCompare(b.extension || b.kind);
        if (typeCmp !== 0) return typeCmp * factor;
        return a.name.localeCompare(b.name) * factor;
      }
      default:
        return 0;
    }
  });
}

export async function hashPin(pin: string, salt: string): Promise<string> {
  const encoder = new TextEncoder();
  const data = encoder.encode(`${salt}:${pin}:folio_vault_v1`);
  const digest = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

export function generateSalt(): string {
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}
