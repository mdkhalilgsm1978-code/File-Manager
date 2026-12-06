import JSZip from 'jszip';
import {
  AppSettings,
  CloudAccount,
  CloudFileItem,
  FileEntry,
  InstalledAppItem,
  RecentBatch,
  SmartCategoryId,
  SourceShortcut,
  StorageBreakdown,
  StorageVolume,
  TagItem,
} from '../types/files';
import {
  classifyFileKind,
  getExtension,
  inferMimeType,
} from '../utils/formatters';
import {
  createGeneratedAppIconDataUrl,
  getTempPreviewBlob,
  inspectApkBlob,
} from './archiveService';
import {
  createSampleApkBlob,
  createSamplePdfBlob,
  createSampleVideoBlob,
  createSampleZipBlob,
  createWavBlob,
} from '../utils/binarySeed';

const DB_NAME = 'folio_files_db';
const DB_VERSION = 1;
const STORE_ENTRIES = 'entries';
const STORE_BLOBS = 'blobs';
const STORE_META = 'meta';

export const DEFAULT_SETTINGS: AppSettings = {
  theme: 'system',
  viewMode: 'list',
  gridColumns: 3,
  sortField: 'name',
  sortDirection: 'asc',
  showHidden: false,
  largeFileThresholdMB: 1,
  sdCardEnabled: true,
  securePinHash: null,
  securePinSalt: null,
  biometricEnabled: false,
  biometricCredentialId: null,
  githubRepo: 'mdkhalilgsm1978-code/FolioFiles',
  hasCompletedOnboarding: false,
};

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_ENTRIES)) {
        const store = db.createObjectStore(STORE_ENTRIES, { keyPath: 'id' });
        store.createIndex('parentId', 'parentId', { unique: false });
        store.createIndex('volume', 'volume', { unique: false });
      }
      if (!db.objectStoreNames.contains(STORE_BLOBS)) {
        db.createObjectStore(STORE_BLOBS, { keyPath: 'key' });
      }
      if (!db.objectStoreNames.contains(STORE_META)) {
        db.createObjectStore(STORE_META, { keyPath: 'key' });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

function txPromise<T>(
  db: IDBDatabase,
  stores: string[],
  mode: IDBTransactionMode,
  work: (tx: IDBTransaction) => Promise<T> | IDBRequest<T>
): Promise<T> {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(stores, mode);
    let resultValue: T;
    let resolvedViaWork = false;

    tx.oncomplete = () => {
      if (resolvedViaWork) resolve(resultValue);
    };
    tx.onerror = () => reject(tx.error || new Error('IndexedDB transaction failed'));

    const res = work(tx);
    if (res instanceof Promise) {
      res
        .then((val) => {
          resultValue = val;
          resolvedViaWork = true;
        })
        .catch(reject);
    } else {
      res.onsuccess = () => {
        resultValue = res.result;
        resolvedViaWork = true;
      };
    }
  });
}

function reqToPromise<T>(req: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

function makeId(prefix = 'f'): string {
  return `${prefix}_${crypto.randomUUID()}`;
}

export function getVolumeRootLabel(volume: StorageVolume): string {
  return volume === 'internal' ? 'Internal Storage' : 'SD Card';
}

export async function getSettings(): Promise<AppSettings> {
  const db = await openDb();
  const record = await txPromise<{ key: string; value: AppSettings } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('settings'))
  );
  return { ...DEFAULT_SETTINGS, ...(record?.value || {}) };
}

export async function saveSettings(settings: AppSettings): Promise<void> {
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'settings', value: settings }))
  );
  localStorage.setItem('folio_theme', settings.theme);
}

export async function getBlob(blobKey: string): Promise<Blob | null> {
  const temp = getTempPreviewBlob(blobKey);
  if (temp) return temp;
  const db = await openDb();
  const record = await txPromise<{ key: string; blob: Blob } | undefined>(
    db,
    [STORE_BLOBS],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_BLOBS).get(blobKey))
  );
  return record?.blob || null;
}

export async function putBlob(blobKey: string, blob: Blob): Promise<void> {
  const db = await openDb();
  await txPromise(db, [STORE_BLOBS], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_BLOBS).put({ key: blobKey, blob }))
  );
}

async function getAllEntriesRaw(): Promise<FileEntry[]> {
  const db = await openDb();
  return txPromise<FileEntry[]>(db, [STORE_ENTRIES], 'readonly', (tx) =>
    reqToPromise(tx.objectStore(STORE_ENTRIES).getAll())
  );
}

async function putEntriesRaw(entries: FileEntry[]): Promise<void> {
  const db = await openDb();
  await txPromise(db, [STORE_ENTRIES], 'readwrite', async (tx) => {
    const store = tx.objectStore(STORE_ENTRIES);
    for (const entry of entries) {
      store.put(entry);
    }
    return true;
  });
}

async function fetchImageAsBlob(url: string): Promise<Blob | null> {
  try {
    const res = await fetch(url);
    if (!res.ok) return null;
    return await res.blob();
  } catch {
    return null;
  }
}

export async function ensureSeeded(): Promise<void> {
  const db = await openDb();
  const seeded = await txPromise<{ key: string; value: boolean } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('seeded_v1'))
  );
  if (seeded?.value) return;

  const now = Date.now();
  const hour = 3600 * 1000;
  const day = 24 * hour;

  const entries: FileEntry[] = [];
  const blobs: { key: string; blob: Blob }[] = [];

  const addFolder = (
    id: string,
    name: string,
    parentId: string | null,
    volume: StorageVolume,
    path: string,
    offsetMs = 0
  ) => {
    entries.push({
      id,
      name,
      parentId,
      volume,
      path,
      isFolder: true,
      mimeType: 'inode/directory',
      extension: '',
      kind: 'folder',
      size: 0,
      createdAt: now - offsetMs,
      modifiedAt: now - offsetMs,
      isHidden: name.startsWith('.'),
      isFavorite: false,
      inTrash: false,
      inSecureFolder: false,
    });
  };

  const addFile = (
    name: string,
    parentId: string | null,
    volume: StorageVolume,
    parentPath: string,
    blob: Blob,
    opts?: {
      offsetMs?: number;
      accessedOffsetMs?: number;
      isFavorite?: boolean;
      inTrash?: boolean;
    }
  ) => {
    const blobKey = makeId('blob');
    const ext = getExtension(name);
    const mimeType = blob.type || inferMimeType(name, false);
    const createdAt = now - (opts?.offsetMs ?? hour * 3);
    entries.push({
      id: makeId('file'),
      name,
      parentId,
      volume,
      path: `${parentPath}/${name}`,
      isFolder: false,
      mimeType,
      extension: ext,
      kind: classifyFileKind(name, mimeType, false),
      size: blob.size,
      createdAt,
      modifiedAt: createdAt,
      accessedAt: opts?.accessedOffsetMs !== undefined ? now - opts.accessedOffsetMs : undefined,
      isHidden: name.startsWith('.'),
      isFavorite: Boolean(opts?.isFavorite),
      inTrash: Boolean(opts?.inTrash),
      trashedAt: opts?.inTrash ? now - hour : undefined,
      originalParentId: opts?.inTrash ? parentId : undefined,
      originalPath: opts?.inTrash ? `${parentPath}/${name}` : undefined,
      inSecureFolder: false,
      blobKey,
    });
    blobs.push({ key: blobKey, blob });
  };

  // Internal Storage directories
  addFolder('dir_dcim', 'DCIM', null, 'internal', '/Internal Storage/DCIM', 5 * day);
  addFolder('dir_camera', 'Camera', 'dir_dcim', 'internal', '/Internal Storage/DCIM/Camera', 5 * day);
  addFolder('dir_pictures', 'Pictures', null, 'internal', '/Internal Storage/Pictures', 4 * day);
  addFolder('dir_music', 'Music', null, 'internal', '/Internal Storage/Music', 4 * day);
  addFolder('dir_movies', 'Movies', null, 'internal', '/Internal Storage/Movies', 3 * day);
  addFolder('dir_documents', 'Documents', null, 'internal', '/Internal Storage/Documents', 4 * day);
  addFolder('dir_downloads', 'Downloads', null, 'internal', '/Internal Storage/Downloads', 2 * day);
  addFolder('dir_archives', 'Archives', null, 'internal', '/Internal Storage/Archives', 2 * day);
  addFolder('dir_hidden_thumbs', '.thumbnails', null, 'internal', '/Internal Storage/.thumbnails', 6 * day);

  // SD Card directories
  addFolder('dir_sd_backups', 'Backups', null, 'sdcard', '/SD Card/Backups', 7 * day);
  addFolder('dir_sd_audio', 'Field Recordings', null, 'sdcard', '/SD Card/Field Recordings', 6 * day);

  // Fetch our 4 real generated photographic assets
  const [alpineBlob, tokyoBlob, fernBlob, archBlob] = await Promise.all([
    fetchImageAsBlob('/src/assets/images/photo_alpine_dawn_1796378410596.jpg'),
    fetchImageAsBlob('/src/assets/images/photo_tokyo_rain_1796378410776.jpg'),
    fetchImageAsBlob('/src/assets/images/photo_botanical_dew_1796378411981.jpg'),
    fetchImageAsBlob('/src/assets/images/photo_concrete_arch_1796378412019.jpg'),
  ]);

  if (alpineBlob) {
    addFile('IMG_Dolomites_Dawn.jpg', 'dir_camera', 'internal', '/Internal Storage/DCIM/Camera', alpineBlob, {
      offsetMs: hour * 2,
      accessedOffsetMs: hour * 0.5,
      isFavorite: true,
    });
  }
  if (tokyoBlob) {
    addFile('IMG_Tokyo_Alley_Rain.jpg', 'dir_camera', 'internal', '/Internal Storage/DCIM/Camera', tokyoBlob, {
      offsetMs: hour * 5,
      accessedOffsetMs: hour * 2,
    });
  }
  if (fernBlob) {
    addFile('Macro_Fern_Morning_Dew.jpg', 'dir_pictures', 'internal', '/Internal Storage/Pictures', fernBlob, {
      offsetMs: day * 1,
      isFavorite: true,
    });
  }
  if (archBlob) {
    addFile('Gallery_Concrete_Shadows.jpg', 'dir_pictures', 'internal', '/Internal Storage/Pictures', archBlob, {
      offsetMs: day * 2,
    });
  }

  // Real playable WAV audio tracks
  const track1 = createWavBlob({ frequencies: [261.63, 329.63, 392.0, 523.25], durationSec: 4.5 });
  const track2 = createWavBlob({ frequencies: [220.0, 277.18, 329.63, 440.0], durationSec: 4.0 });
  const fieldWav = createWavBlob({ frequencies: [196.0, 246.94, 293.66], durationSec: 3.5 });

  addFile('Morning_Harmonics.wav', 'dir_music', 'internal', '/Internal Storage/Music', track1, {
    offsetMs: hour * 8,
    accessedOffsetMs: hour * 1.5,
    isFavorite: true,
  });
  addFile('Solstice_Ambient_Loop.wav', 'dir_music', 'internal', '/Internal Storage/Music', track2, {
    offsetMs: day * 1.5,
  });
  addFile('Alpine_Wind_Test.wav', 'dir_sd_audio', 'sdcard', '/SD Card/Field Recordings', fieldWav, {
    offsetMs: day * 3,
  });

  // Real PDF & Text/Markdown/CSV documents
  const pdfBlob = createSamplePdfBlob('Folio Architecture & Storage Guide', [
    'Document Type: Portable Document Format (PDF 1.4)',
    'Scope: Android Scoped Storage & MediaStore Indexing',
    '',
    '1. Internal Storage (/storage/emulated/0) houses primary media,',
    '   downloads, documents, and application archives.',
    '2. Removable SD Card volumes are accessed via Storage Access Framework.',
    '3. Secure Folder items remain isolated in encrypted private storage',
    '   and never surface in general directory search or smart categories.',
    '4. Recycle Bin preserves deleted items with full original path metadata.',
  ]);
  addFile('Android_Storage_Guide.pdf', 'dir_documents', 'internal', '/Internal Storage/Documents', pdfBlob, {
    offsetMs: hour * 4,
    accessedOffsetMs: hour * 1,
    isFavorite: true,
  });

  const notesBlob = new Blob(
    [
      '# Q4 Studio Equipment Inventory\n\n' +
        'Camera Body: Full-frame mirrorless (Firmware 3.2)\n' +
        'Primary Card: 128 GB V90 SDXC\n' +
        'Backup Drive: External NVMe SSD\n\n' +
        '## Next Shoot Checklist\n' +
        '- Format SD card before departure\n' +
        '- Verify battery cycle count\n' +
        '- Archive RAW selects into /Archives/RAW_Batch.zip\n',
    ],
    { type: 'text/markdown' }
  );
  addFile('Studio_Equipment_Notes.md', 'dir_documents', 'internal', '/Internal Storage/Documents', notesBlob, {
    offsetMs: day * 1,
  });

  const csvBlob = new Blob(
    [
      'Folder,Files,Total_MB,Status\n' +
        'DCIM/Camera,248,1420.5,Synced\n' +
        'Documents,42,38.2,Indexed\n' +
        'Downloads,19,215.0,Reviewed\n' +
        'Music,34,310.4,Offline Ready\n',
    ],
    { type: 'text/csv' }
  );
  addFile('Storage_Audit_2026.csv', 'dir_documents', 'internal', '/Internal Storage/Documents', csvBlob, {
    offsetMs: day * 2,
  });

  // Hidden file
  const nomediaBlob = new Blob(['# Prevents media scanner indexing in this folder\n'], { type: 'text/plain' });
  addFile('.nomedia', 'dir_hidden_thumbs', 'internal', '/Internal Storage/.thumbnails', nomediaBlob, {
    offsetMs: day * 6,
  });

  // Real ZIP archive & real APK installers in Downloads / Archives
  const zipBlob = await createSampleZipBlob();
  addFile('Field_Kit_Backup.zip', 'dir_archives', 'internal', '/Internal Storage/Archives', zipBlob, {
    offsetMs: hour * 6,
  });
  addFile('SD_Config_Snapshot.zip', 'dir_sd_backups', 'sdcard', '/SD Card/Backups', zipBlob, {
    offsetMs: day * 4,
  });

  const apkBlob = await createSampleApkBlob({
    packageName: 'com.folio.notes.companion',
    appLabel: 'Folio Quick Notes',
    versionName: '2.4.1',
    versionCode: '241',
    permissions: [
      'android.permission.READ_MEDIA_IMAGES',
      'android.permission.POST_NOTIFICATIONS',
      'android.permission.USE_BIOMETRIC',
    ],
    accentHex: '#2563EB',
    iconGlyph: 'FN',
  });
  addFile('FolioNotes_v2.4.1.apk', 'dir_downloads', 'internal', '/Internal Storage/Downloads', apkBlob, {
    offsetMs: hour * 10,
  });

  const scannerApkBlob = await createSampleApkBlob({
    packageName: 'com.folio.docscanner',
    appLabel: 'Folio PDF Scanner',
    versionName: '1.8.0',
    versionCode: '180',
    permissions: [
      'android.permission.CAMERA',
      'android.permission.READ_MEDIA_IMAGES',
    ],
    accentHex: '#0D9488',
    iconGlyph: 'FP',
  });
  addFile('FolioScanner_v1.8.0.apk', 'dir_downloads', 'internal', '/Internal Storage/Downloads', scannerApkBlob, {
    offsetMs: hour * 12,
  });

  const draftBlob = new Blob(['Temporary exported log from previous build check.\n'], { type: 'text/plain' });
  addFile('old_export_log.txt', 'dir_downloads', 'internal', '/Internal Storage/Downloads', draftBlob, {
    offsetMs: day * 3,
    inTrash: true,
  });

  // Optional real WebM video clip (generated via canvas MediaRecorder if supported, fast 1.5s)
  const videoBlob = await createSampleVideoBlob();
  if (videoBlob && videoBlob.size > 0) {
    addFile('Dolomite_Timelapse.webm', 'dir_movies', 'internal', '/Internal Storage/Movies', videoBlob, {
      offsetMs: hour * 3,
      accessedOffsetMs: hour * 0.8,
    });
  }

  await txPromise(db, [STORE_ENTRIES, STORE_BLOBS, STORE_META], 'readwrite', async (tx) => {
    const eStore = tx.objectStore(STORE_ENTRIES);
    const bStore = tx.objectStore(STORE_BLOBS);
    const mStore = tx.objectStore(STORE_META);
    for (const e of entries) eStore.put(e);
    for (const b of blobs) bStore.put(b);
    mStore.put({ key: 'seeded_v1', value: true });
    mStore.put({ key: 'temp_cache_bytes', value: 4_820_000 });
    return true;
  });
}

export async function listDirectory(
  volume: StorageVolume,
  parentId: string | null,
  showHidden: boolean
): Promise<FileEntry[]> {
  const all = await getAllEntriesRaw();
  return all.filter(
    (e) =>
      e.volume === volume &&
      e.parentId === parentId &&
      !e.inTrash &&
      !e.inSecureFolder &&
      (showHidden || !e.isHidden)
  );
}

export async function listAllFolders(
  volume: StorageVolume,
  showHidden: boolean
): Promise<FileEntry[]> {
  const all = await getAllEntriesRaw();
  return all.filter(
    (e) =>
      e.volume === volume &&
      e.isFolder &&
      !e.inTrash &&
      !e.inSecureFolder &&
      (showHidden || !e.isHidden)
  );
}

export async function getEntryById(id: string): Promise<FileEntry | undefined> {
  const db = await openDb();
  return txPromise<FileEntry | undefined>(db, [STORE_ENTRIES], 'readonly', (tx) =>
    reqToPromise(tx.objectStore(STORE_ENTRIES).get(id))
  );
}

export async function getSmartCategoryEntries(
  category: SmartCategoryId,
  showHidden: boolean,
  largeThresholdBytes: number
): Promise<FileEntry[]> {
  const all = await getAllEntriesRaw();
  const visible = all.filter(
    (e) => !e.inTrash && !e.inSecureFolder && (showHidden || !e.isHidden)
  );

  // Deduplicate by id just in case
  const dedup = new Map<string, FileEntry>();
  for (const item of visible) {
    if (dedup.has(item.id)) continue;

    let match = false;
    switch (category) {
      case 'images':
        match = !item.isFolder && item.kind === 'image';
        break;
      case 'videos':
        match = !item.isFolder && item.kind === 'video';
        break;
      case 'audio':
        match = !item.isFolder && item.kind === 'audio';
        break;
      case 'documents':
        match = !item.isFolder && item.kind === 'document';
        break;
      case 'apk':
        match = !item.isFolder && item.kind === 'apk';
        break;
      case 'archives':
        match = !item.isFolder && item.kind === 'archive';
        break;
      case 'downloads':
        match = !item.isFolder && item.path.startsWith('/Internal Storage/Downloads/');
        break;
      case 'recent':
        match = !item.isFolder && Date.now() - item.modifiedAt < 7 * 24 * 3600 * 1000;
        break;
      case 'large':
        match = !item.isFolder && item.size >= largeThresholdBytes;
        break;
      case 'favorites':
        match = item.isFavorite;
        break;
    }

    if (match) dedup.set(item.id, item);
  }

  return Array.from(dedup.values()).sort((a, b) => b.modifiedAt - a.modifiedAt);
}

export async function getSmartCategoryFolders(
  category: SmartCategoryId,
  showHidden: boolean,
  largeThresholdBytes: number
): Promise<FileEntry[]> {
  const files = (await getSmartCategoryEntries(category, showHidden, largeThresholdBytes)).filter(
    (e) => !e.isFolder
  );
  const groups = new Map<string, FileEntry[]>();
  for (const file of files) {
    const slash = file.path.lastIndexOf('/');
    const parentPath = slash > 0 ? file.path.slice(0, slash) : '';
    if (!parentPath) continue;
    const arr = groups.get(parentPath) || [];
    arr.push(file);
    groups.set(parentPath, arr);
  }

  const folders: FileEntry[] = [];
  for (const [folderPath, groupFiles] of groups.entries()) {
    const slash = folderPath.lastIndexOf('/');
    const folderName = slash >= 0 ? folderPath.slice(slash + 1) : folderPath;
    const totalSize = groupFiles.reduce((acc, f) => acc + f.size, 0);
    const latestMod = groupFiles.reduce((acc, f) => Math.max(acc, f.modifiedAt), 0);
    const sample = groupFiles[0];
    folders.push({
      id: `catfolder:${folderPath}`,
      name: folderName || 'Storage',
      parentId: null,
      volume: sample.volume,
      path: folderPath,
      isFolder: true,
      mimeType: 'inode/directory',
      extension: '',
      kind: 'folder',
      size: totalSize,
      createdAt: latestMod,
      modifiedAt: latestMod,
      isHidden: folderName.startsWith('.'),
      isFavorite: false,
      inTrash: false,
      inSecureFolder: false,
      itemCount: groupFiles.length,
    });
  }

  return folders.sort((a, b) => a.name.localeCompare(b.name));
}

export async function getSmartCategoryFilesInFolder(
  category: SmartCategoryId,
  folderPath: string,
  showHidden: boolean,
  largeThresholdBytes: number
): Promise<FileEntry[]> {
  const files = await getSmartCategoryEntries(category, showHidden, largeThresholdBytes);
  return files.filter((f) => {
    if (f.isFolder) return false;
    const slash = f.path.lastIndexOf('/');
    const parentPath = slash > 0 ? f.path.slice(0, slash) : '';
    return parentPath === folderPath;
  });
}

export async function getRecentlyAccessedFiles(showHidden: boolean): Promise<FileEntry[]> {
  const all = await getAllEntriesRaw();
  return all
    .filter(
      (e) =>
        !e.isFolder &&
        !e.inTrash &&
        !e.inSecureFolder &&
        (showHidden || !e.isHidden) &&
        (e.accessedAt !== undefined || Date.now() - e.modifiedAt < 48 * 3600 * 1000)
    )
    .sort((a, b) => (b.accessedAt ?? b.modifiedAt) - (a.accessedAt ?? a.modifiedAt))
    .slice(0, 12);
}

export async function searchEntries(query: string, showHidden: boolean): Promise<FileEntry[]> {
  const q = query.trim().toLowerCase();
  if (!q) return [];
  const all = await getAllEntriesRaw();
  return all.filter(
    (e) =>
      !e.inTrash &&
      !e.inSecureFolder &&
      (showHidden || !e.isHidden) &&
      (e.name.toLowerCase().includes(q) ||
        e.extension.toLowerCase().includes(q) ||
        e.path.toLowerCase().includes(q))
  );
}

export async function listTrashEntries(): Promise<FileEntry[]> {
  const all = await getAllEntriesRaw();
  return all
    .filter((e) => e.inTrash && !e.inSecureFolder)
    .sort((a, b) => (b.trashedAt ?? 0) - (a.trashedAt ?? 0));
}

export async function listSecureEntries(): Promise<FileEntry[]> {
  const all = await getAllEntriesRaw();
  const secured = all.filter((e) => e.inSecureFolder && !e.inTrash);
  const securedIds = new Set(secured.map((e) => e.id));
  return secured
    .filter((e) => !e.parentId || !securedIds.has(e.parentId))
    .sort((a, b) => b.modifiedAt - a.modifiedAt);
}

async function resolveFolderPath(
  volume: StorageVolume,
  parentId: string | null
): Promise<string> {
  const root = `/${getVolumeRootLabel(volume)}`;
  if (!parentId) return root;
  const parent = await getEntryById(parentId);
  return parent ? parent.path : root;
}

export async function createFolder(
  parentId: string | null,
  volume: StorageVolume,
  name: string
): Promise<FileEntry> {
  const trimmed = name.trim();
  if (!trimmed) throw new Error('Folder name cannot be empty.');
  if (trimmed.includes('/')) throw new Error('Folder name cannot contain "/".');

  const siblings = await listDirectory(volume, parentId, true);
  if (siblings.some((s) => s.name.toLowerCase() === trimmed.toLowerCase())) {
    throw new Error(`"${trimmed}" already exists in this folder.`);
  }

  const parentPath = await resolveFolderPath(volume, parentId);
  const now = Date.now();
  const entry: FileEntry = {
    id: makeId('dir'),
    name: trimmed,
    parentId,
    volume,
    path: `${parentPath}/${trimmed}`,
    isFolder: true,
    mimeType: 'inode/directory',
    extension: '',
    kind: 'folder',
    size: 0,
    createdAt: now,
    modifiedAt: now,
    isHidden: trimmed.startsWith('.'),
    isFavorite: false,
    inTrash: false,
    inSecureFolder: false,
  };
  await putEntriesRaw([entry]);
  return entry;
}

export async function createOrUpdateTextFile(options: {
  parentId: string | null;
  volume: StorageVolume;
  name: string;
  content: string;
  existingId?: string;
}): Promise<FileEntry> {
  const trimmed = options.name.trim();
  if (!trimmed) throw new Error('File name cannot be empty.');
  const mime = inferMimeType(trimmed, false);
  const blob = new Blob([options.content], { type: mime });
  const now = Date.now();

  if (options.existingId) {
    const existing = await getEntryById(options.existingId);
    if (!existing) throw new Error('File no longer exists.');
    const blobKey = existing.blobKey || makeId('blob');
    await putBlob(blobKey, blob);
    const updated: FileEntry = {
      ...existing,
      size: blob.size,
      modifiedAt: now,
      accessedAt: now,
      blobKey,
    };
    await putEntriesRaw([updated]);
    return updated;
  }

  const parentPath = await resolveFolderPath(options.volume, options.parentId);
  const blobKey = makeId('blob');
  await putBlob(blobKey, blob);
  const entry: FileEntry = {
    id: makeId('file'),
    name: trimmed,
    parentId: options.parentId,
    volume: options.volume,
    path: `${parentPath}/${trimmed}`,
    isFolder: false,
    mimeType: mime,
    extension: getExtension(trimmed),
    kind: classifyFileKind(trimmed, mime, false),
    size: blob.size,
    createdAt: now,
    modifiedAt: now,
    accessedAt: now,
    isHidden: trimmed.startsWith('.'),
    isFavorite: false,
    inTrash: false,
    inSecureFolder: false,
    blobKey,
  };
  await putEntriesRaw([entry]);
  return entry;
}

export async function importFiles(
  files: File[],
  parentId: string | null,
  volume: StorageVolume,
  onProgress?: (current: number, total: number) => void
): Promise<FileEntry[]> {
  const parentPath = await resolveFolderPath(volume, parentId);
  const siblings = await listDirectory(volume, parentId, true);
  const existingNames = new Set(siblings.map((s) => s.name.toLowerCase()));

  const created: FileEntry[] = [];
  for (let i = 0; i < files.length; i++) {
    const file = files[i];
    let finalName = file.name;
    let counter = 1;
    while (existingNames.has(finalName.toLowerCase())) {
      const ext = getExtension(file.name);
      const base = ext ? file.name.slice(0, -(ext.length + 1)) : file.name;
      finalName = ext ? `${base} (${counter}).${ext}` : `${base} (${counter})`;
      counter++;
    }
    existingNames.add(finalName.toLowerCase());

    const blobKey = makeId('blob');
    const mime = file.type || inferMimeType(finalName, false);
    await putBlob(blobKey, file);
    const now = Date.now();
    const entry: FileEntry = {
      id: makeId('file'),
      name: finalName,
      parentId,
      volume,
      path: `${parentPath}/${finalName}`,
      isFolder: false,
      mimeType: mime,
      extension: getExtension(finalName),
      kind: classifyFileKind(finalName, mime, false),
      size: file.size,
      createdAt: now,
      modifiedAt: file.lastModified || now,
      isHidden: finalName.startsWith('.'),
      isFavorite: false,
      inTrash: false,
      inSecureFolder: false,
      blobKey,
    };
    created.push(entry);
    onProgress?.(i + 1, files.length);
  }

  await putEntriesRaw(created);
  return created;
}

export async function renameEntry(id: string, newName: string): Promise<FileEntry> {
  const trimmed = newName.trim();
  if (!trimmed) throw new Error('Name cannot be empty.');
  if (trimmed.includes('/')) throw new Error('Name cannot contain "/".');

  const all = await getAllEntriesRaw();
  const target = all.find((e) => e.id === id);
  if (!target) throw new Error('Item not found.');

  const duplicate = all.find(
    (e) =>
      e.id !== id &&
      e.volume === target.volume &&
      e.parentId === target.parentId &&
      !e.inTrash &&
      e.inSecureFolder === target.inSecureFolder &&
      e.name.toLowerCase() === trimmed.toLowerCase()
  );
  if (duplicate) throw new Error(`"${trimmed}" already exists in this location.`);

  const oldPath = target.path;
  const parentSlash = oldPath.lastIndexOf('/');
  const newPath = `${oldPath.slice(0, parentSlash)}/${trimmed}`;
  const now = Date.now();

  const updatedTarget: FileEntry = {
    ...target,
    name: trimmed,
    path: newPath,
    isHidden: trimmed.startsWith('.'),
    extension: target.isFolder ? '' : getExtension(trimmed),
    mimeType: target.isFolder ? 'inode/directory' : inferMimeType(trimmed, false),
    kind: classifyFileKind(trimmed, target.mimeType, target.isFolder),
    modifiedAt: now,
  };

  const toSave: FileEntry[] = [updatedTarget];
  if (target.isFolder) {
    const prefix = `${oldPath}/`;
    for (const item of all) {
      if (item.path.startsWith(prefix)) {
        toSave.push({
          ...item,
          path: newPath + item.path.slice(oldPath.length),
        });
      }
    }
  }

  await putEntriesRaw(toSave);
  return updatedTarget;
}

export async function copyEntries(
  ids: string[],
  targetParentId: string | null,
  targetVolume: StorageVolume,
  onProgress?: (current: number, total: number) => void
): Promise<void> {
  const all = await getAllEntriesRaw();
  const targetParentPath = await resolveFolderPath(targetVolume, targetParentId);
  const siblings = all.filter(
    (e) => e.volume === targetVolume && e.parentId === targetParentId && !e.inTrash && !e.inSecureFolder
  );
  const usedNames = new Set(siblings.map((s) => s.name.toLowerCase()));

  const collectRecursive = (entry: FileEntry, newParentId: string | null, newParentPath: string, isTopLevel: boolean): { src: FileEntry; dst: FileEntry }[] => {
    let name = entry.name;
    if (isTopLevel) {
      let c = 1;
      while (usedNames.has(name.toLowerCase())) {
        const ext = entry.isFolder ? '' : getExtension(entry.name);
        const base = ext ? entry.name.slice(0, -(ext.length + 1)) : entry.name;
        name = ext ? `${base} (Copy${c > 1 ? ` ${c}` : ''}).${ext}` : `${base} (Copy${c > 1 ? ` ${c}` : ''})`;
        c++;
      }
      usedNames.add(name.toLowerCase());
    }

    const newId = makeId(entry.isFolder ? 'dir' : 'file');
    const newPath = `${newParentPath}/${name}`;
    const now = Date.now();
    const dst: FileEntry = {
      ...entry,
      id: newId,
      name,
      parentId: newParentId,
      volume: targetVolume,
      path: newPath,
      createdAt: now,
      modifiedAt: now,
      inSecureFolder: false,
      inTrash: false,
      blobKey: entry.blobKey ? makeId('blob') : undefined,
    };

    const list = [{ src: entry, dst }];
    if (entry.isFolder) {
      const children = all.filter((c) => c.parentId === entry.id && !c.inTrash && !c.inSecureFolder);
      for (const child of children) {
        list.push(...collectRecursive(child, newId, newPath, false));
      }
    }
    return list;
  };

  const pairs: { src: FileEntry; dst: FileEntry }[] = [];
  for (const id of ids) {
    const entry = all.find((e) => e.id === id);
    if (entry) pairs.push(...collectRecursive(entry, targetParentId, targetParentPath, true));
  }

  for (let i = 0; i < pairs.length; i++) {
    const { src, dst } = pairs[i];
    if (src.blobKey && dst.blobKey) {
      const blob = await getBlob(src.blobKey);
      if (blob) await putBlob(dst.blobKey, blob);
    }
    onProgress?.(i + 1, pairs.length);
  }

  await putEntriesRaw(pairs.map((p) => p.dst));
}

export async function moveEntries(
  ids: string[],
  targetParentId: string | null,
  targetVolume: StorageVolume,
  onProgress?: (current: number, total: number) => void
): Promise<void> {
  const all = await getAllEntriesRaw();
  const targetParentPath = await resolveFolderPath(targetVolume, targetParentId);
  const toSave: FileEntry[] = [];

  for (let i = 0; i < ids.length; i++) {
    const entry = all.find((e) => e.id === ids[i]);
    if (!entry) continue;
    if (entry.id === targetParentId) {
      throw new Error('Cannot move a folder into itself.');
    }
    if (entry.isFolder && targetParentPath.startsWith(`${entry.path}/`)) {
      throw new Error(`Cannot move "${entry.name}" into one of its subfolders.`);
    }

    const oldPath = entry.path;
    const newPath = `${targetParentPath}/${entry.name}`;
    toSave.push({
      ...entry,
      parentId: targetParentId,
      volume: targetVolume,
      path: newPath,
      modifiedAt: Date.now(),
    });

    if (entry.isFolder) {
      const prefix = `${oldPath}/`;
      for (const child of all) {
        if (child.path.startsWith(prefix)) {
          toSave.push({
            ...child,
            volume: targetVolume,
            path: newPath + child.path.slice(oldPath.length),
          });
        }
      }
    }
    onProgress?.(i + 1, ids.length);
  }

  await putEntriesRaw(toSave);
}

export async function moveToTrash(
  ids: string[],
  onProgress?: (current: number, total: number) => void
): Promise<void> {
  const all = await getAllEntriesRaw();
  const now = Date.now();
  const toSave: FileEntry[] = [];

  for (let i = 0; i < ids.length; i++) {
    const entry = all.find((e) => e.id === ids[i]);
    if (!entry) continue;
    toSave.push({
      ...entry,
      inTrash: true,
      trashedAt: now,
      originalParentId: entry.parentId,
      originalPath: entry.path,
      isFavorite: false,
    });
    if (entry.isFolder) {
      const prefix = `${entry.path}/`;
      for (const child of all) {
        if (child.path.startsWith(prefix) && !child.inTrash) {
          toSave.push({
            ...child,
            inTrash: true,
            trashedAt: now,
            originalParentId: child.parentId,
            originalPath: child.path,
            isFavorite: false,
          });
        }
      }
    }
    onProgress?.(i + 1, ids.length);
  }
  await putEntriesRaw(toSave);
}

export async function restoreFromTrash(
  ids: string[],
  onProgress?: (current: number, total: number) => void
): Promise<void> {
  const all = await getAllEntriesRaw();
  const activeParentSet = new Set(
    all.filter((e) => e.isFolder && !e.inTrash && !e.inSecureFolder).map((e) => e.id)
  );
  const toSave: FileEntry[] = [];

  for (let i = 0; i < ids.length; i++) {
    const entry = all.find((e) => e.id === ids[i]);
    if (!entry) continue;
    const parentStillExists = entry.originalParentId ? activeParentSet.has(entry.originalParentId) : true;
    const restoredParentId = parentStillExists ? (entry.originalParentId ?? null) : null;
    const baseRestoredPath = parentStillExists
      ? (entry.originalPath || entry.path)
      : `/${getVolumeRootLabel(entry.volume)}/${entry.name}`;

    toSave.push({
      ...entry,
      inTrash: false,
      trashedAt: undefined,
      parentId: restoredParentId,
      path: baseRestoredPath,
    });

    if (entry.isFolder) {
      const oldPrefixBase = entry.originalPath || entry.path;
      const prefix = `${oldPrefixBase}/`;
      for (const child of all) {
        const childOrig = child.originalPath || child.path;
        if (child.inTrash && childOrig.startsWith(prefix)) {
          toSave.push({
            ...child,
            inTrash: false,
            trashedAt: undefined,
            path: baseRestoredPath + childOrig.slice(oldPrefixBase.length),
          });
        }
      }
    }
    onProgress?.(i + 1, ids.length);
  }

  await putEntriesRaw(toSave);
}

export async function permanentlyDelete(
  ids: string[],
  onProgress?: (current: number, total: number) => void
): Promise<void> {
  const all = await getAllEntriesRaw();
  const deleteIds = new Set<string>();
  const deleteBlobKeys: string[] = [];

  for (const id of ids) {
    const entry = all.find((e) => e.id === id);
    if (!entry) continue;
    deleteIds.add(entry.id);
    if (entry.blobKey) deleteBlobKeys.push(entry.blobKey);
    if (entry.isFolder) {
      const prefix = `${entry.path}/`;
      for (const child of all) {
        if (child.path.startsWith(prefix)) {
          deleteIds.add(child.id);
          if (child.blobKey) deleteBlobKeys.push(child.blobKey);
        }
      }
    }
  }

  const db = await openDb();
  const idArr = Array.from(deleteIds);
  await txPromise(db, [STORE_ENTRIES, STORE_BLOBS], 'readwrite', async (tx) => {
    const eStore = tx.objectStore(STORE_ENTRIES);
    const bStore = tx.objectStore(STORE_BLOBS);
    for (let i = 0; i < idArr.length; i++) {
      eStore.delete(idArr[i]);
      onProgress?.(i + 1, idArr.length);
    }
    for (const bk of deleteBlobKeys) {
      bStore.delete(bk);
    }
    return true;
  });
}

export async function emptyTrash(onProgress?: (current: number, total: number) => void): Promise<void> {
  const trash = await listTrashEntries();
  await permanentlyDelete(
    trash.map((t) => t.id),
    onProgress
  );
}

export async function toggleFavorite(id: string): Promise<FileEntry | null> {
  const entry = await getEntryById(id);
  if (!entry || entry.inSecureFolder || entry.inTrash) return null;
  const updated = { ...entry, isFavorite: !entry.isFavorite };
  await putEntriesRaw([updated]);
  return updated;
}

export async function setFavoritesBulk(ids: string[], favorite: boolean): Promise<void> {
  const all = await getAllEntriesRaw();
  const toSave = all
    .filter((e) => ids.includes(e.id) && !e.inSecureFolder && !e.inTrash)
    .map((e) => ({ ...e, isFavorite: favorite }));
  if (toSave.length > 0) await putEntriesRaw(toSave);
}

export async function markAccessed(id: string): Promise<void> {
  const entry = await getEntryById(id);
  if (!entry || entry.inSecureFolder) return;
  await putEntriesRaw([{ ...entry, accessedAt: Date.now() }]);
}

export async function moveToSecureFolder(
  ids: string[],
  onProgress?: (current: number, total: number) => void
): Promise<number> {
  const all = await getAllEntriesRaw();
  const seenIds = new Set<string>();
  const toSave: FileEntry[] = [];
  let movedCount = 0;

  for (let i = 0; i < ids.length; i++) {
    const entry = all.find((e) => e.id === ids[i]);
    if (!entry || entry.inSecureFolder || entry.inTrash) continue;
    if (!seenIds.has(entry.id)) {
      seenIds.add(entry.id);
      toSave.push({
        ...entry,
        inSecureFolder: true,
        inTrash: false,
        isFavorite: false,
        originalParentId: entry.parentId,
        originalPath: entry.path,
      });
      movedCount++;
    }
    if (entry.isFolder) {
      const prefix = `${entry.path}/`;
      for (const child of all) {
        if (!child.inTrash && !child.inSecureFolder && child.path.startsWith(prefix) && !seenIds.has(child.id)) {
          seenIds.add(child.id);
          toSave.push({
            ...child,
            inSecureFolder: true,
            inTrash: false,
            isFavorite: false,
            originalParentId: child.parentId,
            originalPath: child.path,
          });
        }
      }
    }
    onProgress?.(i + 1, ids.length);
  }
  if (movedCount === 0) {
    throw new Error('No valid items found to move into Secure Folder.');
  }
  await putEntriesRaw(toSave);
  return movedCount;
}

export async function restoreFromSecureFolder(
  ids: string[],
  targetParentId: string | null,
  targetVolume: StorageVolume,
  onProgress?: (current: number, total: number) => void
): Promise<void> {
  const all = await getAllEntriesRaw();
  const parentPath = await resolveFolderPath(targetVolume, targetParentId);
  const toSave: FileEntry[] = [];

  for (let i = 0; i < ids.length; i++) {
    const entry = all.find((e) => e.id === ids[i]);
    if (!entry) continue;
    const oldPath = entry.path;
    const newPath = `${parentPath}/${entry.name}`;
    toSave.push({
      ...entry,
      inSecureFolder: false,
      parentId: targetParentId,
      volume: targetVolume,
      path: newPath,
      modifiedAt: Date.now(),
    });
    if (entry.isFolder) {
      const prefix = `${oldPath}/`;
      for (const child of all) {
        if (child.inSecureFolder && child.path.startsWith(prefix)) {
          toSave.push({
            ...child,
            inSecureFolder: false,
            volume: targetVolume,
            path: newPath + child.path.slice(oldPath.length),
          });
        }
      }
    }
    onProgress?.(i + 1, ids.length);
  }
  await putEntriesRaw(toSave);
}

export async function createZipArchive(
  ids: string[],
  archiveName: string,
  targetParentId: string | null,
  targetVolume: StorageVolume,
  onProgress?: (current: number, total: number) => void
): Promise<FileEntry> {
  const all = await getAllEntriesRaw();
  const zip = new JSZip();
  const finalName = archiveName.toLowerCase().endsWith('.zip') ? archiveName : `${archiveName}.zip`;

  const addEntryToZip = async (entry: FileEntry, prefix: string) => {
    const rel = prefix ? `${prefix}/${entry.name}` : entry.name;
    if (entry.isFolder) {
      zip.folder(rel);
      const children = all.filter((c) => c.parentId === entry.id && !c.inTrash && !c.inSecureFolder);
      for (const child of children) {
        await addEntryToZip(child, rel);
      }
    } else if (entry.blobKey) {
      const blob = await getBlob(entry.blobKey);
      if (blob) zip.file(rel, blob);
    }
  };

  for (let i = 0; i < ids.length; i++) {
    const entry = all.find((e) => e.id === ids[i]);
    if (entry) await addEntryToZip(entry, '');
    onProgress?.(i + 1, ids.length + 1);
  }

  const zipBlob = await zip.generateAsync({ type: 'blob', compression: 'DEFLATE' });
  onProgress?.(ids.length + 1, ids.length + 1);

  const file = new File([zipBlob], finalName, { type: 'application/zip' });
  const [created] = await importFiles([file], targetParentId, targetVolume);
  return created;
}

export async function extractZipArchive(
  zipEntry: FileEntry,
  targetParentId: string | null,
  targetVolume: StorageVolume,
  selectedPaths?: string[],
  onProgress?: (current: number, total: number) => void
): Promise<FileEntry> {
  if (!zipEntry.blobKey) throw new Error('Archive data is missing.');
  const blob = await getBlob(zipEntry.blobKey);
  if (!blob) throw new Error('Archive blob could not be read.');

  const zip = await JSZip.loadAsync(blob);
  const folderName = zipEntry.name.replace(/\.zip$/i, '') || 'Extracted';
  const rootFolder = await createFolder(targetParentId, targetVolume, folderName);

  const filterSet = selectedPaths && selectedPaths.length > 0 ? new Set(selectedPaths) : null;
  const entries = Object.values(zip.files).filter((z) => {
    if (z.dir) return false;
    if (!filterSet) return true;
    return filterSet.has(z.name);
  });

  const folderIdCache = new Map<string, string>();
  folderIdCache.set('', rootFolder.id);

  const ensureSubfolders = async (dirParts: string[]): Promise<string> => {
    let acc = '';
    let currentParent = rootFolder.id;
    for (const part of dirParts) {
      if (!part) continue;
      acc = acc ? `${acc}/${part}` : part;
      const cached = folderIdCache.get(acc);
      if (cached) {
        currentParent = cached;
      } else {
        const created = await createFolder(currentParent, targetVolume, part);
        folderIdCache.set(acc, created.id);
        currentParent = created.id;
      }
    }
    return currentParent;
  };

  for (let i = 0; i < entries.length; i++) {
    const zObj = entries[i];
    const parts = zObj.name.split('/').filter(Boolean);
    const fileName = parts[parts.length - 1];
    const dirParts = parts.slice(0, -1);
    const destParentId = await ensureSubfolders(dirParts);
    const fileBlob = await zObj.async('blob');
    const fileObj = new File([fileBlob], fileName, { type: inferMimeType(fileName, false) });
    await importFiles([fileObj], destParentId, targetVolume);
    onProgress?.(i + 1, entries.length);
  }

  return rootFolder;
}

export async function getStorageBreakdown(): Promise<StorageBreakdown> {
  const db = await openDb();
  const all = await getAllEntriesRaw();
  const cacheMeta = await txPromise<{ key: string; value: number } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('temp_cache_bytes'))
  );

  const buckets = {
    images: { bytes: 0, count: 0 },
    videos: { bytes: 0, count: 0 },
    audio: { bytes: 0, count: 0 },
    documents: { bytes: 0, count: 0 },
    archives: { bytes: 0, count: 0 },
    apk: { bytes: 0, count: 0 },
    other: { bytes: 0, count: 0 },
    trash: { bytes: 0, count: 0 },
    secure: { bytes: 0, count: 0 },
  };

  let internalUsedBytes = 0;
  let sdCardUsedBytes = 0;

  for (const e of all) {
    if (e.isFolder) continue;
    if (e.volume === 'internal') internalUsedBytes += e.size;
    else sdCardUsedBytes += e.size;

    if (e.inSecureFolder) {
      buckets.secure.bytes += e.size;
      buckets.secure.count += 1;
    } else if (e.inTrash) {
      buckets.trash.bytes += e.size;
      buckets.trash.count += 1;
    } else {
      const k = e.kind;
      if (k === 'image') {
        buckets.images.bytes += e.size;
        buckets.images.count += 1;
      } else if (k === 'video') {
        buckets.videos.bytes += e.size;
        buckets.videos.count += 1;
      } else if (k === 'audio') {
        buckets.audio.bytes += e.size;
        buckets.audio.count += 1;
      } else if (k === 'document') {
        buckets.documents.bytes += e.size;
        buckets.documents.count += 1;
      } else if (k === 'archive') {
        buckets.archives.bytes += e.size;
        buckets.archives.count += 1;
      } else if (k === 'apk') {
        buckets.apk.bytes += e.size;
        buckets.apk.count += 1;
      } else {
        buckets.other.bytes += e.size;
        buckets.other.count += 1;
      }
    }
  }

  const largestFiles = all
    .filter((e) => !e.isFolder && !e.inTrash && !e.inSecureFolder)
    .sort((a, b) => b.size - a.size)
    .slice(0, 8);

  const cacheBytes = cacheMeta?.value ?? 0;

  // Report realistic device quota if navigator.storage.estimate is available, else standard 128 GB / 64 GB volumes
  let internalCapacityBytes = 128 * 1024 * 1024 * 1024;
  if (navigator.storage && typeof navigator.storage.estimate === 'function') {
    try {
      const est = await navigator.storage.estimate();
      if (est.quota && est.quota > 0) {
        internalCapacityBytes = est.quota;
      }
    } catch {
      // ignore
    }
  }

  return {
    totalUsedBytes: internalUsedBytes + sdCardUsedBytes + cacheBytes,
    internalUsedBytes: internalUsedBytes + cacheBytes,
    internalCapacityBytes,
    sdCardUsedBytes,
    sdCardCapacityBytes: 64 * 1024 * 1024 * 1024,
    cacheBytes,
    largestFiles,
    categories: [
      { id: 'images', label: 'Images', ...buckets.images, colorClass: 'bg-blue-600' },
      { id: 'videos', label: 'Videos', ...buckets.videos, colorClass: 'bg-indigo-500' },
      { id: 'audio', label: 'Audio', ...buckets.audio, colorClass: 'bg-emerald-600' },
      { id: 'documents', label: 'Documents', ...buckets.documents, colorClass: 'bg-amber-500' },
      { id: 'archives', label: 'Archives', ...buckets.archives, colorClass: 'bg-cyan-600' },
      { id: 'apk', label: 'APK Packages', ...buckets.apk, colorClass: 'bg-teal-600' },
      { id: 'other', label: 'Other', ...buckets.other, colorClass: 'bg-slate-500' },
      { id: 'trash', label: 'Recycle Bin', ...buckets.trash, colorClass: 'bg-rose-500' },
      { id: 'secure', label: 'Secure Folder', ...buckets.secure, colorClass: 'bg-violet-600' },
    ],
  };
}

export async function clearTemporaryCache(): Promise<number> {
  const db = await openDb();
  const prev = await txPromise<{ key: string; value: number } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('temp_cache_bytes'))
  );
  const reclaimed = prev?.value ?? 0;
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'temp_cache_bytes', value: 0 }))
  );
  return reclaimed;
}

export interface CategoryStat {
  count: number;
  bytes: number;
}

export async function getCategoryStats(
  showHidden: boolean,
  largeThresholdBytes: number
): Promise<Record<SmartCategoryId, CategoryStat>> {
  const all = await getAllEntriesRaw();
  const visible = all.filter((e) => !e.inTrash && !e.inSecureFolder && (showHidden || !e.isHidden));
  const now = Date.now();
  const stats: Record<SmartCategoryId, CategoryStat> = {
    images: { count: 0, bytes: 0 },
    videos: { count: 0, bytes: 0 },
    audio: { count: 0, bytes: 0 },
    documents: { count: 0, bytes: 0 },
    downloads: { count: 0, bytes: 0 },
    apk: { count: 0, bytes: 0 },
    archives: { count: 0, bytes: 0 },
    recent: { count: 0, bytes: 0 },
    large: { count: 0, bytes: 0 },
    favorites: { count: 0, bytes: 0 },
  };

  for (const e of visible) {
    if (e.isFavorite) {
      stats.favorites.count++;
      stats.favorites.bytes += e.size;
    }
    if (e.isFolder) continue;
    if (e.kind === 'image') {
      stats.images.count++;
      stats.images.bytes += e.size;
    } else if (e.kind === 'video') {
      stats.videos.count++;
      stats.videos.bytes += e.size;
    } else if (e.kind === 'audio') {
      stats.audio.count++;
      stats.audio.bytes += e.size;
    } else if (e.kind === 'document') {
      stats.documents.count++;
      stats.documents.bytes += e.size;
    } else if (e.kind === 'apk') {
      stats.apk.count++;
      stats.apk.bytes += e.size;
    } else if (e.kind === 'archive') {
      stats.archives.count++;
      stats.archives.bytes += e.size;
    }
    if (e.path.startsWith('/Internal Storage/Downloads/')) {
      stats.downloads.count++;
      stats.downloads.bytes += e.size;
    }
    if (now - e.modifiedAt < 7 * 24 * 3600 * 1000) {
      stats.recent.count++;
      stats.recent.bytes += e.size;
    }
    if (e.size >= largeThresholdBytes) {
      stats.large.count++;
      stats.large.bytes += e.size;
    }
  }

  return stats;
}

export async function getCategoryCounts(showHidden: boolean, largeThresholdBytes: number): Promise<Record<SmartCategoryId, number>> {
  const stats = await getCategoryStats(showHidden, largeThresholdBytes);
  return {
    images: stats.images.count,
    videos: stats.videos.count,
    audio: stats.audio.count,
    documents: stats.documents.count,
    downloads: stats.downloads.count,
    apk: stats.apk.count,
    archives: stats.archives.count,
    recent: stats.recent.count,
    large: stats.large.count,
    favorites: stats.favorites.count,
  };
}

const DEFAULT_TAGS: TagItem[] = [
  { id: 'tag_important', name: 'Important', colorHex: '#3B82F6', isPinned: true, createdAt: 1 },
  { id: 'tag_work', name: 'Work', colorHex: '#10B981', isPinned: false, createdAt: 2 },
  { id: 'tag_study', name: 'Study', colorHex: '#8B5CF6', isPinned: false, createdAt: 3 },
  { id: 'tag_life', name: 'Life', colorHex: '#F59E0B', isPinned: false, createdAt: 4 },
];

export async function getTags(): Promise<TagItem[]> {
  const db = await openDb();
  const record = await txPromise<{ key: string; value: TagItem[] } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('tags_v1'))
  );
  if (!record?.value) {
    await txPromise(db, [STORE_META], 'readwrite', (tx) =>
      reqToPromise(tx.objectStore(STORE_META).put({ key: 'tags_v1', value: DEFAULT_TAGS }))
    );
    return DEFAULT_TAGS;
  }
  return [...record.value].sort((a, b) => {
    if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
    return a.createdAt - b.createdAt;
  });
}

export async function saveTags(tags: TagItem[]): Promise<void> {
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'tags_v1', value: tags }))
  );
}

export async function createTagItem(name: string, colorHex = '#3B82F6'): Promise<TagItem[]> {
  const current = await getTags();
  const trimmed = name.trim();
  if (!trimmed || current.some((t) => t.name.toLowerCase() === trimmed.toLowerCase())) {
    return current;
  }
  const next = [
    ...current,
    {
      id: makeId('tag'),
      name: trimmed,
      colorHex,
      isPinned: false,
      createdAt: Date.now(),
    },
  ];
  await saveTags(next);
  return next;
}

export async function deleteTagItem(tagId: string): Promise<TagItem[]> {
  const current = await getTags();
  const next = current.filter((t) => t.id !== tagId);
  await saveTags(next);
  const links = await getTagLinks();
  const updatedLinks: Record<string, string[]> = {};
  for (const [k, ids] of Object.entries(links)) {
    const filtered = ids.filter((id) => id !== tagId);
    if (filtered.length > 0) updatedLinks[k] = filtered;
  }
  await saveTagLinks(updatedLinks);
  return next;
}

export async function getTagLinks(): Promise<Record<string, string[]>> {
  const db = await openDb();
  const record = await txPromise<{ key: string; value: Record<string, string[]> } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('tag_links_v1'))
  );
  return record?.value || {};
}

async function saveTagLinks(links: Record<string, string[]>): Promise<void> {
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'tag_links_v1', value: links }))
  );
}

export async function assignTagToEntries(tagId: string, entryIds: string[]): Promise<Record<string, string[]>> {
  const links = await getTagLinks();
  const list = new Set(links[tagId] || []);
  for (const id of entryIds) list.add(id);
  const next = { ...links, [tagId]: Array.from(list) };
  await saveTagLinks(next);
  return next;
}

export async function removeTagFromEntry(tagId: string, entryId: string): Promise<Record<string, string[]>> {
  const links = await getTagLinks();
  const next = {
    ...links,
    [tagId]: (links[tagId] || []).filter((id) => id !== entryId),
  };
  await saveTagLinks(next);
  return next;
}

export async function getEntriesForTag(tagId: string): Promise<FileEntry[]> {
  const [all, links] = await Promise.all([getAllEntriesRaw(), getTagLinks()]);
  const targetIds = new Set(links[tagId] || []);
  return all.filter((e) => !e.inTrash && !e.inSecureFolder && targetIds.has(e.id));
}

export async function getCloudAccounts(): Promise<CloudAccount[]> {
  const db = await openDb();
  const record = await txPromise<{ key: string; value: CloudAccount[] } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('cloud_accounts_v1'))
  );
  return record?.value || [];
}

export async function saveCloudAccount(account: Omit<CloudAccount, 'id' | 'connectedAt'>): Promise<CloudAccount[]> {
  const current = await getCloudAccounts();
  const nextItem: CloudAccount = {
    ...account,
    id: makeId('cloud'),
    connectedAt: Date.now(),
  };
  const next = [nextItem, ...current];
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'cloud_accounts_v1', value: next }))
  );
  return next;
}

export async function removeCloudAccount(id: string): Promise<CloudAccount[]> {
  const current = await getCloudAccounts();
  const next = current.filter((a) => a.id !== id);
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'cloud_accounts_v1', value: next }))
  );
  return next;
}

export async function getCloudFiles(): Promise<CloudFileItem[]> {
  const db = await openDb();
  const record = await txPromise<{ key: string; value: CloudFileItem[] } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('cloud_files_v1'))
  );
  return (record?.value || []).sort((a, b) => b.addedAt - a.addedAt);
}

export async function addCloudFilesFromPicker(
  files: File[],
  provider: string
): Promise<CloudFileItem[]> {
  const current = await getCloudFiles();
  const added: CloudFileItem[] = [];
  const now = Date.now();
  for (let i = 0; i < files.length; i++) {
    const file = files[i];
    const blobKey = makeId('cloudblob');
    await putBlob(blobKey, file);
    added.push({
      id: makeId('cfile'),
      provider,
      name: file.name,
      mimeType: file.type || inferMimeType(file.name, false),
      size: file.size,
      isFolder: false,
      addedAt: now + i,
      blobKey,
    });
  }
  const next = [...added, ...current];
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'cloud_files_v1', value: next }))
  );
  return next;
}

export async function removeCloudFileItem(id: string): Promise<CloudFileItem[]> {
  const current = await getCloudFiles();
  const target = current.find((item) => item.id === id);
  const next = current.filter((item) => item.id !== id);
  const db = await openDb();
  await txPromise(db, [STORE_META, STORE_BLOBS], 'readwrite', async (tx) => {
    tx.objectStore(STORE_META).put({ key: 'cloud_files_v1', value: next });
    if (target?.blobKey) {
      tx.objectStore(STORE_BLOBS).delete(target.blobKey);
    }
    return true;
  });
  return next;
}

export async function getSourcesSummary(showHidden: boolean): Promise<SourceShortcut[]> {
  const all = await getAllEntriesRaw();
  const visibleFiles = all.filter(
    (e) => !e.isFolder && !e.inTrash && !e.inSecureFolder && (showHidden || !e.isHidden)
  );
  const countMatching = (patterns: string[]) =>
    visibleFiles.filter((f) => {
      const p = f.path.toLowerCase();
      return patterns.some((pat) => p.includes(pat));
    }).length;

  return [
    { id: 'messenger', label: 'Messenger', folderName: 'Messenger', itemCount: countMatching(['/messenger/']) },
    { id: 'whatsapp', label: 'WhatsApp', folderName: 'WhatsApp', itemCount: countMatching(['/whatsapp/']) },
    { id: 'downloads', label: 'Downloads', folderName: 'Downloads', itemCount: countMatching(['/downloads/']) },
    { id: 'bluetooth', label: 'Bluetooth', folderName: 'Bluetooth', itemCount: countMatching(['/bluetooth/']) },
    { id: 'screenshots', label: 'Screenshots', folderName: 'Screenshots', itemCount: countMatching(['/screenshots/', '/pictures/screenshots/']) },
  ];
}

export async function getRecentTimelineBatches(showHidden: boolean): Promise<RecentBatch[]> {
  const all = await getAllEntriesRaw();
  const recentFiles = all
    .filter((e) => !e.isFolder && !e.inTrash && !e.inSecureFolder && (showHidden || !e.isHidden))
    .sort((a, b) => b.modifiedAt - a.modifiedAt)
    .slice(0, 60);

  const now = new Date();
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const dayMs = 24 * 3600 * 1000;

  const getBucket = (ts: number): string => {
    if (ts >= startOfToday) return 'Today';
    if (ts >= startOfToday - dayMs) return 'Yesterday';
    const daysAgo = Math.max(2, Math.floor((startOfToday - ts) / dayMs) + 1);
    if (daysAgo <= 30) return `${daysAgo} days ago`;
    return new Date(ts).toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
  };

  const map = new Map<string, RecentBatch>();
  for (const file of recentFiles) {
    const bucket = getBucket(file.modifiedAt);
    const segments = file.path.split('/').filter(Boolean);
    const folderName = segments.length >= 2 ? segments[segments.length - 2] : 'Storage';
    const folderPath = '/' + segments.slice(0, -1).join('/');
    const key = `${bucket}::${folderPath}`;
    const existing = map.get(key);
    if (existing) {
      existing.items.push(file);
    } else {
      map.set(key, {
        id: key,
        dateBucket: bucket,
        folderName,
        folderPath,
        timeLabel: new Date(file.modifiedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
        items: [file],
      });
    }
  }
  return Array.from(map.values());
}

export async function openSourceFolderById(sourceId: string): Promise<FileEntry | null> {
  const all = await getAllEntriesRaw();
  const folders = all.filter((e) => e.isFolder && !e.inTrash && !e.inSecureFolder);
  const match = folders.find((f) => f.name.toLowerCase() === sourceId.toLowerCase());
  if (match) return match;
  if (sourceId === 'downloads') {
    return folders.find((f) => f.name.toLowerCase() === 'downloads') || null;
  }
  if (sourceId === 'screenshots') {
    return folders.find((f) => f.name.toLowerCase() === 'pictures' || f.name.toLowerCase() === 'dcim') || null;
  }
  return null;
}

const DEFAULT_INSTALLED_APPS: InstalledAppItem[] = [
  {
    packageName: 'com.folio.files',
    appLabel: 'Folio Files',
    versionName: '1.0.7',
    versionCode: '8',
    sizeBytes: 18_420_000,
    installedAt: Date.now() - 14 * 24 * 3600 * 1000,
    iconDataUrl: createGeneratedAppIconDataUrl('FF', '#2563EB'),
    accentHex: '#2563EB',
    permissions: [
      'android.permission.MANAGE_EXTERNAL_STORAGE',
      'android.permission.POST_NOTIFICATIONS',
      'android.permission.USE_BIOMETRIC',
    ],
  },
  {
    packageName: 'com.folio.player',
    appLabel: 'Folio Audio Studio',
    versionName: '3.1.2',
    versionCode: '312',
    sizeBytes: 11_280_000,
    installedAt: Date.now() - 9 * 24 * 3600 * 1000,
    iconDataUrl: createGeneratedAppIconDataUrl('FA', '#0D9488'),
    accentHex: '#0D9488',
    permissions: [
      'android.permission.READ_MEDIA_AUDIO',
      'android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    ],
  },
  {
    packageName: 'com.folio.vault',
    appLabel: 'Folio Safe Locker',
    versionName: '2.0.4',
    versionCode: '204',
    sizeBytes: 8_940_000,
    installedAt: Date.now() - 4 * 24 * 3600 * 1000,
    iconDataUrl: createGeneratedAppIconDataUrl('FS', '#7C3AED'),
    accentHex: '#7C3AED',
    permissions: [
      'android.permission.USE_BIOMETRIC',
      'android.permission.READ_MEDIA_IMAGES',
    ],
  },
];

export async function getInstalledApps(): Promise<InstalledAppItem[]> {
  const db = await openDb();
  const record = await txPromise<{ key: string; value: InstalledAppItem[] } | undefined>(
    db,
    [STORE_META],
    'readonly',
    (tx) => reqToPromise(tx.objectStore(STORE_META).get('installed_apps_v1'))
  );
  if (!record?.value) {
    await txPromise(db, [STORE_META], 'readwrite', (tx) =>
      reqToPromise(tx.objectStore(STORE_META).put({ key: 'installed_apps_v1', value: DEFAULT_INSTALLED_APPS }))
    );
    return DEFAULT_INSTALLED_APPS;
  }
  return record.value;
}

export async function installApkEntry(entry: FileEntry): Promise<InstalledAppItem[]> {
  const current = await getInstalledApps();
  let appLabel = entry.name.replace(/\.apk$/i, '');
  let packageName = `com.folio.pkg.${appLabel.toLowerCase().replace(/[^a-z0-9]/g, '')}`;
  let versionName = '1.0.0';
  let versionCode = '100';
  let iconDataUrl: string | null = createGeneratedAppIconDataUrl(appLabel.slice(0, 2) || 'AP', '#16A34A');
  let permissions: string[] = [];

  if (entry.blobKey) {
    const blob = await getBlob(entry.blobKey);
    if (blob) {
      const info = await inspectApkBlob(blob, entry.name);
      appLabel = info.appLabel || appLabel;
      if (info.packageName !== 'Unknown package') packageName = info.packageName;
      versionName = info.versionName;
      versionCode = info.versionCode;
      iconDataUrl = info.iconDataUrl || iconDataUrl;
      permissions = info.permissions;
    }
  }

  const nextItem: InstalledAppItem = {
    packageName,
    appLabel,
    versionName,
    versionCode,
    sizeBytes: entry.size,
    installedAt: Date.now(),
    iconDataUrl,
    accentHex: '#2563EB',
    permissions,
    sourceApkId: entry.id,
  };

  const filtered = current.filter((a) => a.packageName !== packageName);
  const next = [nextItem, ...filtered];
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'installed_apps_v1', value: next }))
  );
  return next;
}

export async function uninstallInstalledApp(packageName: string): Promise<InstalledAppItem[]> {
  const current = await getInstalledApps();
  const next = current.filter((a) => a.packageName !== packageName);
  const db = await openDb();
  await txPromise(db, [STORE_META], 'readwrite', (tx) =>
    reqToPromise(tx.objectStore(STORE_META).put({ key: 'installed_apps_v1', value: next }))
  );
  return next;
}



