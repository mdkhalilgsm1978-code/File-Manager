import JSZip from 'jszip';
import { ApkInspectionResult, ZipEntryInfo } from '../types/files';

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

  // Scan ASCII / UTF-8 printable sequences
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

  // Also scan UTF-16LE strings commonly stored inside Android Binary XML (AXML) string pools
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
  let iconEntry: JSZip.JSZipObject | null = null;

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

    if (/ic_launcher.*\.(png|webp)$/i.test(p)) {
      if (!iconEntry || p.includes('xxhdpi') || p.includes('xxxhdpi')) {
        iconEntry = entry;
      }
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

  let iconDataUrl: string | null = null;
  if (iconEntry) {
    const iconBlob = await iconEntry.async('blob');
    iconDataUrl = await new Promise<string | null>((resolve) => {
      const reader = new FileReader();
      reader.onload = () => resolve(typeof reader.result === 'string' ? reader.result : null);
      reader.onerror = () => resolve(null);
      reader.readAsDataURL(iconBlob);
    });
  }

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
