export type StorageVolume = 'internal' | 'sdcard';

export type FileKind =
  | 'folder'
  | 'image'
  | 'video'
  | 'audio'
  | 'document'
  | 'apk'
  | 'archive'
  | 'other';

export type SmartCategoryId =
  | 'images'
  | 'videos'
  | 'audio'
  | 'documents'
  | 'downloads'
  | 'apk'
  | 'archives'
  | 'recent'
  | 'large'
  | 'favorites';

export type SortField = 'name' | 'size' | 'date' | 'type';
export type SortDirection = 'asc' | 'desc';
export type ViewMode = 'list' | 'grid';
export type ThemeMode = 'light' | 'dark' | 'system';
export type NavTab = 'home' | 'recents' | 'tags' | 'tools' | 'browse' | 'settings';

export interface FileEntry {
  id: string;
  name: string;
  parentId: string | null;
  volume: StorageVolume;
  path: string;
  isFolder: boolean;
  mimeType: string;
  extension: string;
  kind: FileKind;
  size: number;
  createdAt: number;
  modifiedAt: number;
  accessedAt?: number;
  isHidden: boolean;
  isFavorite: boolean;
  inTrash: boolean;
  trashedAt?: number;
  originalParentId?: string | null;
  originalPath?: string;
  inSecureFolder: boolean;
  blobKey?: string;
  itemCount?: number;
}

export interface TagItem {
  id: string;
  name: string;
  colorHex: string;
  isPinned: boolean;
  createdAt: number;
}

export interface CloudAccount {
  id: string;
  provider: string;
  displayName: string;
  accountLabel: string;
  endpointUrl: string;
  connectedAt: number;
}

export interface CloudFileItem {
  id: string;
  provider: string;
  name: string;
  mimeType: string;
  size: number;
  isFolder: boolean;
  addedAt: number;
  blobKey?: string;
}

export interface SourceShortcut {
  id: string;
  label: string;
  folderName: string;
  itemCount: number;
}

export interface RecentBatch {
  id: string;
  dateBucket: string;
  folderName: string;
  folderPath: string;
  timeLabel: string;
  items: FileEntry[];
}

export interface AppSettings {
  theme: ThemeMode;
  viewMode: ViewMode;
  gridColumns: 2 | 3 | 4;
  sortField: SortField;
  sortDirection: SortDirection;
  showHidden: boolean;
  largeFileThresholdMB: number;
  sdCardEnabled: boolean;
  securePinHash: string | null;
  securePinSalt: string | null;
  biometricEnabled: boolean;
  biometricCredentialId: string | null;
  githubRepo: string;
  hasCompletedOnboarding: boolean;
}

export interface StorageBreakdown {
  totalUsedBytes: number;
  internalUsedBytes: number;
  internalCapacityBytes: number;
  sdCardUsedBytes: number;
  sdCardCapacityBytes: number;
  categories: {
    id: 'images' | 'videos' | 'audio' | 'documents' | 'archives' | 'apk' | 'other' | 'trash' | 'secure';
    label: string;
    bytes: number;
    count: number;
    colorClass: string;
  }[];
  largestFiles: FileEntry[];
  cacheBytes: number;
}

export interface ProgressTask {
  id: string;
  label: string;
  current: number;
  total: number;
  currentItem?: string;
  minimized?: boolean;
  status: 'running' | 'done' | 'error';
  errorMessage?: string;
}

export interface InstalledAppItem {
  packageName: string;
  appLabel: string;
  versionName: string;
  versionCode: string;
  sizeBytes: number;
  installedAt: number;
  iconDataUrl: string | null;
  accentHex: string;
  permissions: string[];
  sourceApkId?: string;
}

export interface ZipEntryInfo {
  path: string;
  name: string;
  isFolder: boolean;
  size: number;
  compressedSize: number;
  date: Date;
}

export interface ApkInspectionResult {
  fileName: string;
  fileSize: number;
  packageName: string;
  versionName: string;
  versionCode: string;
  minSdk: string;
  targetSdk: string;
  appLabel: string;
  permissions: string[];
  abis: string[];
  dexCount: number;
  entryCount: number;
  signed: boolean;
  signatureFiles: string[];
  iconDataUrl: string | null;
  breakdown: {
    dexBytes: number;
    resourcesBytes: number;
    nativeLibsBytes: number;
    assetsAndOtherBytes: number;
  };
}

export type ToolScreen =
  | 'hub'
  | 'cloud'
  | 'analyzer'
  | 'trash'
  | 'secure'
  | 'favorites'
  | 'mounted';
