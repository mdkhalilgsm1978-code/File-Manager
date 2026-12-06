import { getApp, getApps, initializeApp } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  User,
} from 'firebase/auth';
import firebaseConfig from '../../firebase-applet-config.json';

export const GOOGLE_DRIVE_SCOPES = [
  'https://www.googleapis.com/auth/drive.readonly',
  'https://www.googleapis.com/auth/userinfo.email',
  'https://www.googleapis.com/auth/userinfo.profile',
] as const;

const app = getApps().length > 0 ? getApp() : initializeApp(firebaseConfig);
const auth = getAuth(app);

const provider = new GoogleAuthProvider();
for (const scope of GOOGLE_DRIVE_SCOPES) {
  provider.addScope(scope);
}
provider.setCustomParameters({ prompt: 'select_account' });

// Store OAuth access token strictly in JS memory only (never localStorage or sessionStorage).
let cachedAccessToken: string | null = null;
let isSigningIn = false;

export interface GoogleAuthSession {
  user: User | null;
  hasToken: boolean;
}

export interface DriveFileEntry {
  id: string;
  name: string;
  mimeType: string;
  size: number;
  modifiedTime: string;
  isFolder: boolean;
  thumbnailLink?: string;
  iconLink?: string;
  parents?: string[];
}

export function getDriveAccessToken(): string | null {
  return cachedAccessToken;
}

export function initGoogleAuth(
  onSessionChange: (session: GoogleAuthSession) => void
): () => void {
  return onAuthStateChanged(auth, (user) => {
    if (user) {
      if (!cachedAccessToken && !isSigningIn) {
        cachedAccessToken = null;
      }
      onSessionChange({ user, hasToken: Boolean(cachedAccessToken) });
    } else {
      cachedAccessToken = null;
      onSessionChange({ user: null, hasToken: false });
    }
  });
}

export async function signInWithGoogle(): Promise<{ user: User; accessToken: string }> {
  isSigningIn = true;
  try {
    const result = await signInWithPopup(auth, provider);
    const credential = GoogleAuthProvider.credentialFromResult(result);
    if (!credential?.accessToken) {
      throw new Error('Could not obtain Google Drive access token.');
    }
    cachedAccessToken = credential.accessToken;
    return { user: result.user, accessToken: cachedAccessToken };
  } finally {
    isSigningIn = false;
  }
}

export async function signOutGoogle(): Promise<void> {
  cachedAccessToken = null;
  await auth.signOut();
}

function escapeDriveQueryString(input: string): string {
  return input.replace(/\\/g, '\\\\').replace(/'/g, "\\'");
}

export async function listDriveFiles(
  folderId = 'root',
  searchQuery = ''
): Promise<DriveFileEntry[]> {
  const token = cachedAccessToken;
  if (!token) {
    throw new Error('AUTH_REQUIRED');
  }

  const trimmedSearch = searchQuery.trim();
  const q = trimmedSearch
    ? `trashed = false and name contains '${escapeDriveQueryString(trimmedSearch)}'`
    : `'${escapeDriveQueryString(folderId)}' in parents and trashed = false`;

  const params = new URLSearchParams({
    q,
    fields: 'files(id,name,mimeType,size,modifiedTime,thumbnailLink,iconLink,parents)',
    pageSize: '100',
    orderBy: 'folder,name_natural',
    supportsAllDrives: 'true',
    includeItemsFromAllDrives: 'true',
  });

  const res = await fetch(`https://www.googleapis.com/drive/v3/files?${params.toString()}`, {
    headers: {
      Authorization: `Bearer ${token}`,
    },
  });

  if (res.status === 401) {
    cachedAccessToken = null;
    throw new Error('AUTH_REQUIRED');
  }

  if (!res.ok) {
    const errText = await res.text().catch(() => '');
    throw new Error(errText || `Google Drive request failed (${res.status})`);
  }

  const data = (await res.json()) as {
    files?: Array<{
      id: string;
      name: string;
      mimeType: string;
      size?: string;
      modifiedTime?: string;
      thumbnailLink?: string;
      iconLink?: string;
      parents?: string[];
    }>;
  };

  return (data.files || []).map((f) => ({
    id: f.id,
    name: f.name,
    mimeType: f.mimeType || 'application/octet-stream',
    size: Number(f.size || 0),
    modifiedTime: f.modifiedTime || '',
    isFolder: f.mimeType === 'application/vnd.google-apps.folder',
    thumbnailLink: f.thumbnailLink,
    iconLink: f.iconLink,
    parents: f.parents,
  }));
}

const GOOGLE_EXPORT_MAP: Record<string, { mimeType: string; ext: string }> = {
  'application/vnd.google-apps.document': { mimeType: 'application/pdf', ext: '.pdf' },
  'application/vnd.google-apps.spreadsheet': { mimeType: 'text/csv', ext: '.csv' },
  'application/vnd.google-apps.presentation': { mimeType: 'application/pdf', ext: '.pdf' },
  'application/vnd.google-apps.drawing': { mimeType: 'image/png', ext: '.png' },
};

export async function downloadDriveFileBlob(
  file: DriveFileEntry
): Promise<{ blob: Blob; effectiveName: string; effectiveMimeType: string }> {
  const token = cachedAccessToken;
  if (!token) {
    throw new Error('AUTH_REQUIRED');
  }

  const exportSpec = GOOGLE_EXPORT_MAP[file.mimeType];
  const url = exportSpec
    ? `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(file.id)}/export?mimeType=${encodeURIComponent(exportSpec.mimeType)}`
    : `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(file.id)}?alt=media&supportsAllDrives=true`;

  const res = await fetch(url, {
    headers: {
      Authorization: `Bearer ${token}`,
    },
  });

  if (res.status === 401) {
    cachedAccessToken = null;
    throw new Error('AUTH_REQUIRED');
  }

  if (!res.ok) {
    throw new Error(`Unable to download "${file.name}" (${res.status}).`);
  }

  const blob = await res.blob();
  const effectiveMimeType = exportSpec ? exportSpec.mimeType : file.mimeType || blob.type || 'application/octet-stream';
  const effectiveName = exportSpec && !file.name.toLowerCase().endsWith(exportSpec.ext)
    ? `${file.name}${exportSpec.ext}`
    : file.name;

  return { blob, effectiveName, effectiveMimeType };
}
