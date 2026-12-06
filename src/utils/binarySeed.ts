import JSZip from 'jszip';

export function createWavBlob(options: {
  frequencies: number[];
  durationSec: number;
  sampleRate?: number;
}): Blob {
  const sampleRate = options.sampleRate ?? 22050;
  const numSamples = Math.floor(sampleRate * options.durationSec);
  const buffer = new ArrayBuffer(44 + numSamples * 2);
  const view = new DataView(buffer);

  const writeStr = (offset: number, str: string) => {
    for (let i = 0; i < str.length; i++) {
      view.setUint8(offset + i, str.charCodeAt(i));
    }
  };

  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + numSamples * 2, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  writeStr(36, 'data');
  view.setUint32(40, numSamples * 2, true);

  const freqs = options.frequencies;
  const segLen = numSamples / freqs.length;

  for (let i = 0; i < numSamples; i++) {
    const t = i / sampleRate;
    const segIdx = Math.min(freqs.length - 1, Math.floor(i / segLen));
    const localPos = (i % segLen) / segLen;
    const env = Math.sin(Math.PI * Math.min(1, localPos * 1.15));
    const f = freqs[segIdx];
    const fundamental = Math.sin(2 * Math.PI * f * t);
    const harmonic = 0.32 * Math.sin(2 * Math.PI * (f * 1.5) * t);
    const sub = 0.2 * Math.sin(2 * Math.PI * (f * 0.5) * t);
    const sample = (fundamental + harmonic + sub) * 0.28 * env;
    const clamped = Math.max(-1, Math.min(1, sample));
    view.setInt16(44 + i * 2, clamped * 32767, true);
  }

  return new Blob([buffer], { type: 'audio/wav' });
}

export function createSamplePdfBlob(title: string, lines: string[]): Blob {
  const esc = (s: string) => s.replace(/\\/g, '\\\\').replace(/\(/g, '\\(').replace(/\)/g, '\\)');
  const textOps = [
    'BT',
    '/F1 18 Tf',
    '54 742 Td',
    `(${esc(title)}) Tj`,
    '/F1 11 Tf',
    '0 -28 Td',
  ];
  for (const line of lines) {
    textOps.push(`(${esc(line)}) Tj`);
    textOps.push('0 -18 Td');
  }
  textOps.push('ET');
  const streamContent = textOps.join('\n');

  const objects: string[] = [
    '1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n',
    '2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n',
    '3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n',
    `4 0 obj\n<< /Length ${streamContent.length} >>\nstream\n${streamContent}\nendstream\nendobj\n`,
    '5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n',
  ];

  let pdf = '%PDF-1.4\n';
  const offsets: number[] = [0];
  for (const obj of objects) {
    offsets.push(pdf.length);
    pdf += obj;
  }
  const xrefStart = pdf.length;
  pdf += `xref\n0 ${objects.length + 1}\n`;
  pdf += '0000000000 65535 f \n';
  for (let i = 1; i < offsets.length; i++) {
    pdf += `${offsets[i].toString().padStart(10, '0')} 00000 n \n`;
  }
  pdf += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefStart}\n%%EOF`;

  return new Blob([pdf], { type: 'application/pdf' });
}

export async function createSampleZipBlob(): Promise<Blob> {
  const zip = new JSZip();
  zip.file(
    'README.txt',
    'Folio Backup Bundle\nIncludes field notes, configuration manifest, preview card, and PDF guide.\nClick any file inside this archive to preview it before extracting.'
  );
  zip.file(
    'config/storage_profile.json',
    JSON.stringify(
      {
        profile: 'android_scoped_storage',
        apiLevel: 35,
        compression: 'DEFLATE',
        verified: true,
      },
      null,
      2
    )
  );
  zip.file(
    'notes/travel_itinerary.md',
    '# Field Packing List\n\n- 35mm Prime Lens\n- 64GB UHS-II SD Card\n- USB-C Card Reader\n- Weatherproof Pouch\n'
  );
  const cardPng = await createLauncherIconPng('KIT', '#0F766E');
  zip.file('media/kit_badge.png', cardPng);
  zip.file(
    'docs/Archive_Manifest.pdf',
    createSamplePdfBlob('Archive Manifest Summary', [
      'Bundle: Field_Kit_Backup.zip',
      'Preview Mode: Direct In-Memory Extraction',
      'Supports pinch-to-zoom PDF viewing and image previews without unpacking.',
    ])
  );
  return zip.generateAsync({ type: 'blob', compression: 'DEFLATE' });
}

async function createLauncherIconPng(label: string, accentHex: string): Promise<Blob> {
  if (typeof document === 'undefined') {
    return new Blob([new Uint8Array([137, 80, 78, 71])], { type: 'image/png' });
  }
  const canvas = document.createElement('canvas');
  canvas.width = 192;
  canvas.height = 192;
  const ctx = canvas.getContext('2d');
  if (ctx) {
    ctx.fillStyle = accentHex;
    ctx.beginPath();
    ctx.roundRect(12, 12, 168, 168, 40);
    ctx.fill();

    ctx.fillStyle = '#FFFFFF';
    ctx.font = 'bold 72px sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(label, 96, 100);
  }
  return new Promise((resolve) => {
    canvas.toBlob((blob) => {
      resolve(blob || new Blob([new Uint8Array([137, 80, 78, 71])], { type: 'image/png' }));
    }, 'image/png');
  });
}

export async function createSampleApkBlob(options: {
  packageName: string;
  appLabel: string;
  versionName: string;
  versionCode: string;
  permissions: string[];
  accentHex: string;
  iconGlyph: string;
}): Promise<Blob> {
  const zip = new JSZip();
  const manifestContent = [
    'AndroidManifest.xml',
    `package=${options.packageName}`,
    `versionName=${options.versionName}`,
    `versionCode=${options.versionCode}`,
    `appLabel=${options.appLabel}`,
    'minSdkVersion=26',
    'targetSdkVersion=35',
    ...options.permissions,
  ].join('\0');

  zip.file('AndroidManifest.xml', manifestContent);
  zip.file('classes.dex', new Uint8Array(48 * 1024).fill(0x64));
  zip.file('classes2.dex', new Uint8Array(18 * 1024).fill(0x65));
  zip.file('resources.arsc', new Uint8Array(24 * 1024).fill(0x72));
  zip.file('lib/arm64-v8a/libfolio_core.so', new Uint8Array(32 * 1024).fill(0x7f));
  zip.file('lib/armeabi-v7a/libfolio_core.so', new Uint8Array(26 * 1024).fill(0x7f));
  zip.file('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nCreated-By: Android Gradle 8.7\n');
  zip.file('META-INF/CERT.RSA', new Uint8Array(2048).fill(0x30));
  const iconPng = await createLauncherIconPng(options.iconGlyph, options.accentHex);
  zip.file('res/mipmap-xxhdpi-v4/ic_launcher.png', iconPng);

  return zip.generateAsync({ type: 'blob', compression: 'DEFLATE' });
}

export async function createSampleVideoBlob(): Promise<Blob | null> {
  if (typeof document === 'undefined' || typeof MediaRecorder === 'undefined') return null;
  const canvas = document.createElement('canvas');
  canvas.width = 640;
  canvas.height = 360;
  const ctx = canvas.getContext('2d');
  if (!ctx || typeof canvas.captureStream !== 'function') return null;

  const mime = MediaRecorder.isTypeSupported('video/webm;codecs=vp8')
    ? 'video/webm;codecs=vp8'
    : MediaRecorder.isTypeSupported('video/webm')
    ? 'video/webm'
    : '';
  if (!mime) return null;

  return new Promise((resolve) => {
    try {
      const stream = canvas.captureStream(24);
      const recorder = new MediaRecorder(stream, { mimeType: mime, videoBitsPerSecond: 600_000 });
      const chunks: Blob[] = [];
      recorder.ondataavailable = (e) => {
        if (e.data.size > 0) chunks.push(e.data);
      };
      recorder.onstop = () => {
        stream.getTracks().forEach((t) => t.stop());
        resolve(new Blob(chunks, { type: 'video/webm' }));
      };
      recorder.onerror = () => resolve(null);

      let frame = 0;
      const totalFrames = 36; // ~1.5s clip
      recorder.start();

      const draw = () => {
        const progress = frame / totalFrames;
        const grad = ctx.createLinearGradient(0, 0, 640, 360);
        grad.addColorStop(0, '#0F172A');
        grad.addColorStop(0.55, '#1E3A8A');
        grad.addColorStop(1, '#0F766E');
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, 640, 360);

        // Clean geometric motion arc
        ctx.strokeStyle = 'rgba(255,255,255,0.22)';
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(320, 180, 90, 0, Math.PI * 2);
        ctx.stroke();

        ctx.strokeStyle = '#60A5FA';
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.arc(320, 180, 90, -Math.PI / 2, -Math.PI / 2 + progress * Math.PI * 2);
        ctx.stroke();

        ctx.fillStyle = '#F8FAFC';
        ctx.font = '600 22px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('Dolomite Ridge Timelapse', 320, 174);
        ctx.fillStyle = 'rgba(248,250,252,0.72)';
        ctx.font = '14px monospace';
        ctx.fillText(`FRAME ${String(frame + 1).padStart(2, '0')} / ${totalFrames}`, 320, 202);

        frame++;
        if (frame < totalFrames) {
          setTimeout(draw, 40);
        } else {
          setTimeout(() => recorder.stop(), 60);
        }
      };
      draw();
    } catch {
      resolve(null);
    }
  });
}
