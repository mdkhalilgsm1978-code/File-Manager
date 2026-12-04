import { FileEntry } from '../types/files';
import { classifyFileKind, getExtension, inferMimeType } from '../utils/formatters';

export interface MountedDirNode {
  name: string;
  handle: FileSystemDirectoryHandle;
}

export async function isDirectoryPickerAvailable(): Promise<boolean> {
  return typeof window !== 'undefined' && 'showDirectoryPicker' in window;
}

export async function pickLocalDirectory(): Promise<FileSystemDirectoryHandle> {
  const picker = (window as unknown as {
    showDirectoryPicker?: (opts?: { mode?: 'read' | 'readwrite' }) => Promise<FileSystemDirectoryHandle>;
  }).showDirectoryPicker;

  if (!picker) {
    throw new Error(
      'Direct folder mounting is not supported in this browser. Use Import Files or Import Folder instead.'
    );
  }
  return picker({ mode: 'readwrite' });
}

export interface MountedEntry {
  id: string;
  name: string;
  isFolder: boolean;
  size: number;
  modifiedAt: number;
  kind: FileEntry['kind'];
  extension: string;
  mimeType: string;
  handle: FileSystemFileHandle | FileSystemDirectoryHandle;
}

export async function readMountedDirectory(
  dirHandle: FileSystemDirectoryHandle,
  showHidden: boolean
): Promise<MountedEntry[]> {
  const items: MountedEntry[] = [];
  const entriesIter = (dirHandle as unknown as {
    values: () => AsyncIterable<FileSystemFileHandle | FileSystemDirectoryHandle>;
  }).values();

  for await (const handle of entriesIter) {
    if (!showHidden && handle.name.startsWith('.')) continue;
    const isFolder = handle.kind === 'directory';
    let size = 0;
    let modifiedAt = Date.now();
    let mimeType = 'inode/directory';

    if (!isFolder) {
      const file = await (handle as FileSystemFileHandle).getFile();
      size = file.size;
      modifiedAt = file.lastModified;
      mimeType = file.type || inferMimeType(handle.name, false);
    }

    items.push({
      id: `mounted_${handle.name}_${isFolder ? 'd' : 'f'}`,
      name: handle.name,
      isFolder,
      size,
      modifiedAt,
      extension: isFolder ? '' : getExtension(handle.name),
      mimeType,
      kind: classifyFileKind(handle.name, mimeType, isFolder),
      handle,
    });
  }

  return items.sort((a, b) => {
    if (a.isFolder !== b.isFolder) return a.isFolder ? -1 : 1;
    return a.name.localeCompare(b.name, undefined, { numeric: true });
  });
}

export async function shareFileBlob(entry: FileEntry, blob: Blob): Promise<'shared' | 'downloaded'> {
  const file = new File([blob], entry.name, { type: entry.mimeType || 'application/octet-stream' });
  if (navigator.share && navigator.canShare && navigator.canShare({ files: [file] })) {
    await navigator.share({
      title: entry.name,
      files: [file],
    });
    return 'shared';
  }
  triggerBlobDownload(blob, entry.name);
  return 'downloaded';
}

export function triggerBlobDownload(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}
