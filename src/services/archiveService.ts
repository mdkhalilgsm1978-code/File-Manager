import JSZip from 'jszip';
import { ApkInspectionResult, ZipEntryInfo } from '../types/files';

const apkIconCache = new Map<string, string | null>();
const tempPreviewBlobMap = new Map<string, Blob>();

export function registerTempPreviewBlob(blob: Blob): string {
  const key = `zip_preview_${crypto.randomUUID()}`;
  tempPreviewBlobMap.set(key, blob);
  return key;
}

export function getTempPreviewBlob(key: string): Blob | null {
  return tempPreviewBlobMap.get(key) || null;
}

export function revokeTempPreviewBlob(key?: string): void {
  if (!key) return;
  tempPreviewBlobMap.delete(key);
}

export function clearTempPreviewBlobs(): void {
  tempPreviewBlobMap.clear();
}

export async function inspectZipBlob(blob: Blob): Promise<ZipEntryInfo[]> {
  const zip = await JSZip.loadAsync(blob);
  const items: ZipEntryInfo[] = [];

  zip.forEach((relativePath, zipEntry) => {
    const cleanPath = relativePath.replace(/\/+$/, '');
    const parts = cleanPath.split('/');
    const name = parts[parts.length - 1] || cleanPath;
    // @ts-expect-error internal _data property provides uncompressed/compressed byte counts when present
    const dataMeta = zipEntry._data as { uncompressedSize?: number; compressedSize?: number } | undefined;
    items.push({
      path: relativePath,
      name,
      isFolder: zipEntry.dir,
      size: dataMeta?.uncompressedSize ?? 0,
      compressedSize: dataMeta?.compressedSize ?? 0,
      date: zipEntry.date || new Date(),
    });
  });

  return items.sort((a, b) => {
    if (a.isFolder !== b.isFolder) return a.isFolder ? -1 : 1;
    return a.path.localeCompare(b.path);
  });
}

export async function readZipEntryBlob(zipBlob: Blob, entryPath: string): Promise<Blob> {
  const zip = await JSZip.loadAsync(zipBlob);
  const entry = zip.file(entryPath);
  if (!entry) throw new Error(`Entry not found in archive: ${entryPath}`);
  return entry.async('blob');
}

function extractReadableStrings(bytes: Uint8Array): string[] {
  const results: string[] = [];
  let current = '';

  for (let i = 0; i < bytes.length; i++) {
    const b = bytes[i];
    if (b >= 32 && b <= 126) {
      current += String.fromCharCode(b);
    } else {
      if (current.length >= 4) results.push(current);
      current = '';
    }
  }
  if (current.length >= 4) results.push(current);

  let utf16 = '';
  for (let i = 0; i + 1 < bytes.length; i += 2) {
    const lo = bytes[i];
    const hi = bytes[i + 1];
    if (hi === 0 && lo >= 32 && lo <= 126) {
      utf16 += String.fromCharCode(lo);
    } else {
      if (utf16.length >= 4) results.push(utf16);
      utf16 = '';
    }
  }
  if (utf16.length >= 4) results.push(utf16);

  return Array.from(new Set(results));
}

function pickBestIconEntry(zip: JSZip): JSZip.JSZipObject | null {
  let best: JSZip.JSZipObject | null = null;
  let bestScore = -1;
  for (const entry of Object.values(zip.files)) {
    if (entry.dir) continue;
    const p = entry.name.toLowerCase();
    if (!/\.(png|webp|jpg|jpeg)$/i.test(p)) continue;
    let score = 0;
    if (/ic_launcher(_round)?\.(png|webp)$/i.test(p)) score += 100;
    else if (/launcher|app_icon|icon\.(png|webp)$/i.test(p)) score += 60;
    else if (p.startsWith('res/mipmap')) score += 40;
    else if (p.startsWith('res/drawable')) score += 20;
    else continue;

    if (p.includes('xxxhdpi')) score += 15;
    else if (p.includes('xxhdpi')) score += 12;
    else if (p.includes('xhdpi')) score += 9;
    else if (p.includes('hdpi')) score += 6;

    if (score > bestScore) {
      bestScore = score;
      best = entry;
    }
  }
  return best;
}

async function blobToDataUrl(blob: Blob): Promise<string | null> {
  return new Promise<string | null>((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(typeof reader.result === 'string' ? reader.result : null);
    reader.onerror = () => resolve(null);
    reader.readAsDataURL(blob);
  });
}

export async function extractApkIconDataUrl(
  blobKey: string,
  loadBlob: (key: string) => Promise<Blob | null>
): Promise<string | null> {
  if (apkIconCache.has(blobKey)) {
    return apkIconCache.get(blobKey) ?? null;
  }
  try {
    const blob = await loadBlob(blobKey);
    if (!blob) return null;
    const zip = await JSZip.loadAsync(blob);
    const iconEntry = pickBestIconEntry(zip);
    if (!iconEntry) {
      apkIconCache.set(blobKey, null);
      return null;
    }
    const iconBlob = await iconEntry.async('blob');
    const url = await blobToDataUrl(iconBlob);
    apkIconCache.set(blobKey, url);
    return url;
  } catch {
    apkIconCache.set(blobKey, null);
    return null;
  }
}

export function createGeneratedAppIconDataUrl(glyph: string, accentHex: string): string {
  const safeGlyph = glyph.slice(0, 2).toUpperCase();
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 96 96">
    <defs>
      <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0%" stop-color="${accentHex}"/>
        <stop offset="100%" stop-color="#0F172A"/>
      </linearGradient>
    </defs>
    <rect x="4" y="4" width="88" height="88" rx="22" fill="url(#g)"/>
    <rect x="5" y="5" width="86" height="42" rx="21" fill="#ffffff" fill-opacity="0.14"/>
    <text x="48" y="55" text-anchor="middle" fill="#ffffff" font-family="system-ui,sans-serif" font-size="32" font-weight="700">${safeGlyph}</text>
  </svg>`;
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`;
}

export async function inspectApkBlob(blob: Blob, fileName: string): Promise<ApkInspectionResult> {
  const zip = await JSZip.loadAsync(blob);
  const entries = Object.values(zip.files);

  let dexCount = 0;
  let dexBytes = 0;
  let resourcesBytes = 0;
  let nativeLibsBytes = 0;
  let assetsAndOtherBytes = 0;
  const abiSet = new Set<string>();
  const signatureFiles: string[] = [];

  for (const entry of entries) {
    if (entry.dir) continue;
    // @ts-expect-error internal _data size metadata
    const size = (entry._data?.uncompressedSize as number) || 0;
    const p = entry.name;

    if (/^classes\d*\.dex$/.test(p)) {
      dexCount++;
      dexBytes += size;
    } else if (p === 'resources.arsc' || p.startsWith('res/')) {
      resourcesBytes += size;
    } else if (p.startsWith('lib/')) {
      nativeLibsBytes += size;
      const parts = p.split('/');
      if (parts[1]) abiSet.add(parts[1]);
    } else {
      assetsAndOtherBytes += size;
    }

    if (p.startsWith('META-INF/') && /\.(RSA|DSA|EC|SF|MF)$/i.test(p)) {
      signatureFiles.push(p);
    }
  }

  let packageName = 'Unknown package';
  let versionName = '1.0';
  let versionCode = '1';
  let minSdk = '24';
  let targetSdk = '35';
  let appLabel = fileName.replace(/\.apk$/i, '');
  const permissionsSet = new Set<string>();

  const manifestEntry = zip.file('AndroidManifest.xml');
  if (manifestEntry) {
    const manifestBytes = await manifestEntry.async('uint8array');
    const strings = extractReadableStrings(manifestBytes);

    for (const s of strings) {
      if (s.startsWith('package=')) packageName = s.replace('package=', '').trim();
      else if (s.startsWith('versionName=')) versionName = s.replace('versionName=', '').trim();
      else if (s.startsWith('versionCode=')) versionCode = s.replace('versionCode=', '').trim();
      else if (s.startsWith('appLabel=')) appLabel = s.replace('appLabel=', '').trim();
      else if (s.startsWith('minSdkVersion=')) minSdk = s.replace('minSdkVersion=', '').trim();
      else if (s.startsWith('targetSdkVersion=')) targetSdk = s.replace('targetSdkVersion=', '').trim();
      else if (s.includes('android.permission.')) {
        const match = s.match(/android\.permission\.[A-Z0-9_]+/);
        if (match) permissionsSet.add(match[0]);
      } else if (
        packageName === 'Unknown package' &&
        /^[a-z][a-z0-9_]*(\.[a-z0-9_]+){2,}$/.test(s) &&
        !s.startsWith('android.') &&
        !s.startsWith('schemas.')
      ) {
        packageName = s;
      }
    }
  }

  const iconEntry = pickBestIconEntry(zip);
  const iconDataUrl = iconEntry ? await blobToDataUrl(await iconEntry.async('blob')) : null;

  return {
    fileName,
    fileSize: blob.size,
    packageName,
    versionName,
    versionCode,
    minSdk,
    targetSdk,
    appLabel,
    permissions: Array.from(permissionsSet),
    abis: Array.from(abiSet),
    dexCount,
    entryCount: entries.filter((e) => !e.dir).length,
    signed: signatureFiles.length > 0,
    signatureFiles,
    iconDataUrl,
    breakdown: {
      dexBytes,
      resourcesBytes,
      nativeLibsBytes,
      assetsAndOtherBytes,
    },
  };
}
