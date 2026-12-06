import React from 'react';
import { FileKind } from '../types/files';

interface FileIconProps {
  kind: FileKind;
  extension?: string;
  folderName?: string;
  size?: 'sm' | 'md' | 'lg';
  thumbnailUrl?: string;
}

export const FolioLogoSvg: React.FC<{ className?: string }> = ({ className = 'w-8 h-8' }) => (
  <svg viewBox="0 0 40 40" className={className} fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="folioLogoBg" x1="0" y1="0" x2="40" y2="40" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#3B82F6" />
        <stop offset="100%" stopColor="#1D4ED8" />
      </linearGradient>
      <linearGradient id="folioLogoFolder" x1="9" y1="10" x2="31" y2="30" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#FFFFFF" />
        <stop offset="100%" stopColor="#E2E8F0" />
      </linearGradient>
    </defs>
    <rect width="40" height="40" rx="11" fill="url(#folioLogoBg)" />
    <rect x="0.75" y="0.75" width="38.5" height="38.5" rx="10.25" stroke="#FFFFFF" strokeOpacity="0.24" strokeWidth="1.5" />
    <path
      d="M9 11.5C9 10.67 9.67 10 10.5 10H17.6L20.4 13H29.5C30.33 13 31 13.67 31 14.5V28.5C31 29.33 30.33 30 29.5 30H10.5C9.67 30 9 29.33 9 28.5V11.5Z"
      fill="url(#folioLogoFolder)"
    />
    <rect x="13" y="17.5" width="14" height="2.8" rx="1.4" fill="#93C5FD" />
    <rect x="13" y="22.5" width="10" height="2.8" rx="1.4" fill="#3B82F6" />
  </svg>
);

export const ManilaFolderSvg: React.FC<{
  badge?: 'downloads' | 'camera' | 'music' | 'docs' | 'archives' | 'hidden';
  className?: string;
}> = ({ badge, className = 'w-11 h-11' }) => {
  const uid = React.useId().replace(/:/g, '');
  return (
    <svg viewBox="0 0 64 64" className={`${className} drop-shadow-sm`} fill="none" aria-hidden="true">
      <defs>
        <linearGradient id={`fb_${uid}`} x1="8" y1="10" x2="56" y2="55" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#D89E5D" />
          <stop offset="100%" stopColor="#A96E34" />
        </linearGradient>
        <linearGradient id={`ff_${uid}`} x1="12" y1="19" x2="48" y2="55" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#F5C78E" />
          <stop offset="55%" stopColor="#E4AD6D" />
          <stop offset="100%" stopColor="#C98A46" />
        </linearGradient>
        <linearGradient id={`fp_${uid}`} x1="20" y1="13" x2="52" y2="46" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#FFFFFF" />
          <stop offset="100%" stopColor="#E2E8F0" />
        </linearGradient>
      </defs>
      {/* Ambient base shadow */}
      <ellipse cx="32" cy="56" rx="22" ry="3" fill="#0F172A" fillOpacity="0.16" />
      {/* Back Folder Tab */}
      <path
        d="M8 15C8 12.2386 10.2386 10 13 10H24.5C26.1 10 27.6 10.75 28.5 12L31.5 16H51C53.7614 16 56 18.2386 56 21V50C56 52.7614 53.7614 55 51 55H13C10.2386 55 8 52.7614 8 50V15Z"
        fill={`url(#fb_${uid})`}
      />
      {/* Layered 3D Paper Sheets */}
      <rect x="20" y="13" width="32" height="34" rx="2.5" fill="#E2E8F0" />
      <rect x="23" y="15.5" width="27" height="31" rx="2" fill={`url(#fp_${uid})`} />
      <line x1="27" y1="21" x2="45" y2="21" stroke="#CBD5E1" strokeWidth="1.8" strokeLinecap="round" />
      <line x1="27" y1="26" x2="42" y2="26" stroke="#E2E8F0" strokeWidth="1.8" strokeLinecap="round" />
      {/* Front 3D Folder Flap */}
      <path
        d="M8 23C8 20.7909 9.79086 19 12 19H49C51.2091 19 53 20.7909 53 23V50C53 52.7614 50.7614 55 48 55H13C10.2386 55 8 52.7614 8 50V23Z"
        fill={`url(#ff_${uid})`}
      />
      {/* Top specular highlight */}
      <path
        d="M9.5 22.5C9.5 21.1 10.6 20 12 20H49C50.4 20 51.5 21.1 51.5 22.5"
        stroke="#FFFFFF"
        strokeOpacity="0.55"
        strokeWidth="1.4"
        strokeLinecap="round"
      />
      {/* Bottom bevel */}
      <path
        d="M8 49H53V50C53 52.7614 50.7614 55 48 55H13C10.2386 55 8 52.7614 8 50V49Z"
        fill="#9F652E"
        fillOpacity="0.45"
      />

      {badge === 'downloads' && (
        <g>
          <rect x="4" y="25" width="27" height="27" rx="7" fill="#FFFFFF" stroke="#CBD5E1" strokeWidth="1.5" />
          <circle cx="17.5" cy="38.5" r="8.5" fill="#EFF6FF" stroke="#2563EB" strokeWidth="2.1" />
          <path
            d="M17.5 34.5V42M17.5 42L14.2 38.8M17.5 42L20.8 38.8"
            stroke="#2563EB"
            strokeWidth="2.1"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </g>
      )}
      {badge === 'camera' && (
        <g>
          <rect x="5" y="26" width="24" height="24" rx="6.5" fill="#FFFFFF" stroke="#CBD5E1" strokeWidth="1.4" />
          <path
            d="M11 35C11 33.9 11.9 33 13 33H14.5L15.6 31.5H18.4L19.5 33H21C22.1 33 23 33.9 23 35V42C23 43.1 22.1 44 21 44H13C11.9 44 11 43.1 11 42V35Z"
            stroke="#7C3AED"
            strokeWidth="1.8"
            strokeLinejoin="round"
          />
          <circle cx="17" cy="38.5" r="2.5" stroke="#7C3AED" strokeWidth="1.8" />
        </g>
      )}
      {badge === 'music' && (
        <g>
          <rect x="5" y="26" width="24" height="24" rx="6.5" fill="#FFFFFF" stroke="#CBD5E1" strokeWidth="1.4" />
          <path
            d="M15 41V32.5L21.5 31V39.5"
            stroke="#0D9488"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
          <circle cx="13" cy="41.5" r="2.3" fill="#0D9488" />
          <circle cx="19.5" cy="40" r="2.3" fill="#0D9488" />
        </g>
      )}
      {badge === 'docs' && (
        <g>
          <rect x="5" y="26" width="24" height="24" rx="6.5" fill="#FFFFFF" stroke="#CBD5E1" strokeWidth="1.4" />
          <path
            d="M11.5 33.5H22.5M11.5 38H22.5M11.5 42.5H18.5"
            stroke="#2563EB"
            strokeWidth="2"
            strokeLinecap="round"
          />
        </g>
      )}
      {badge === 'archives' && (
        <g>
          <rect x="5" y="26" width="24" height="24" rx="6.5" fill="#FFFFFF" stroke="#CBD5E1" strokeWidth="1.4" />
          <rect x="12" y="32" width="10" height="12" rx="2" stroke="#D97706" strokeWidth="1.8" />
          <path d="M17 32V44M15.5 35H18.5M15.5 38H18.5" stroke="#D97706" strokeWidth="1.6" strokeLinecap="round" />
        </g>
      )}
      {badge === 'hidden' && (
        <g>
          <rect x="5" y="26" width="24" height="24" rx="6.5" fill="#FFFFFF" stroke="#CBD5E1" strokeWidth="1.4" />
          <circle cx="17" cy="38" r="3" stroke="#64748B" strokeWidth="1.8" />
          <path d="M11 38C12.8 34.8 21.2 34.8 23 38C21.2 41.2 12.8 41.2 11 38Z" stroke="#64748B" strokeWidth="1.6" />
        </g>
      )}
    </svg>
  );
};

export const MainStorageDriveSvg: React.FC<{ className?: string }> = ({ className = 'w-12 h-12' }) => (
  <svg viewBox="0 0 64 64" className={`${className} drop-shadow-sm`} fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="driveTop" x1="15" y1="11" x2="50" y2="44" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#F1F5F9" />
        <stop offset="100%" stopColor="#CBD5E1" />
      </linearGradient>
      <linearGradient id="driveFront" x1="10" y1="44" x2="54" y2="53" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#64748B" />
        <stop offset="100%" stopColor="#475569" />
      </linearGradient>
    </defs>
    <path d="M15 11H49L54 45H10L15 11Z" fill="url(#driveTop)" />
    <path d="M16 12H48" stroke="#FFFFFF" strokeOpacity="0.8" strokeWidth="1.5" strokeLinecap="round" />
    <rect x="10" y="44" width="44" height="9" rx="2.5" fill="url(#driveFront)" />
    <rect x="10" y="44" width="44" height="2.5" fill="#94A3B8" />
    <circle cx="16.5" cy="48.5" r="2.2" fill="#4ADE80" />
    <rect x="36" y="47" width="12" height="3" rx="1.5" fill="#334155" />
  </svg>
);

export const SdCardDriveSvg: React.FC<{ className?: string }> = ({ className = 'w-12 h-12' }) => (
  <svg viewBox="0 0 64 64" className={`${className} drop-shadow-sm`} fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="sdBody" x1="14" y1="10" x2="50" y2="54" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#14B8A6" />
        <stop offset="55%" stopColor="#0F766E" />
        <stop offset="100%" stopColor="#115E59" />
      </linearGradient>
      <linearGradient id="sdPin" x1="0" y1="15" x2="0" y2="24" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#FDE047" />
        <stop offset="100%" stopColor="#D97706" />
      </linearGradient>
    </defs>
    <path
      d="M20 10H46C48.2 10 50 11.8 50 14V50C50 52.2 48.2 54 46 54H18C15.8 54 14 52.2 14 50V22L20 10Z"
      fill="url(#sdBody)"
    />
    <path d="M21 11.5H45.5" stroke="#99F6E4" strokeOpacity="0.6" strokeWidth="1.4" strokeLinecap="round" />
    <rect x="22" y="15" width="4" height="9" rx="1" fill="url(#sdPin)" />
    <rect x="28" y="15" width="4" height="9" rx="1" fill="url(#sdPin)" />
    <rect x="34" y="15" width="4" height="9" rx="1" fill="url(#sdPin)" />
    <rect x="40" y="15" width="4" height="9" rx="1" fill="url(#sdPin)" />
    <rect x="20" y="34" width="24" height="12" rx="3" fill="#FFFFFF" fillOpacity="0.16" />
    <rect x="23" y="38" width="14" height="2" rx="1" fill="#CCFBF1" fillOpacity="0.7" />
  </svg>
);

export const StoragePieSvg: React.FC<{ className?: string }> = ({ className = 'w-12 h-12' }) => (
  <svg viewBox="0 0 64 64" className={`${className} drop-shadow-sm`} fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="pieBase" x1="10" y1="10" x2="54" y2="54" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#3B82F6" />
        <stop offset="100%" stopColor="#1D4ED8" />
      </linearGradient>
      <linearGradient id="pieSlice" x1="10" y1="10" x2="32" y2="32" gradientUnits="userSpaceOnUse">
        <stop offset="0%" stopColor="#F8FAFC" />
        <stop offset="100%" stopColor="#BFDBFE" />
      </linearGradient>
    </defs>
    <circle cx="32" cy="32" r="22" fill="url(#pieBase)" />
    <path d="M32 32V10A22 22 0 0 0 10 32H32Z" fill="url(#pieSlice)" />
    <path d="M32 32H54A22 22 0 0 1 32 54V32Z" fill="#0EA5E9" fillOpacity="0.65" />
    <circle cx="32" cy="32" r="21" stroke="#FFFFFF" strokeOpacity="0.25" strokeWidth="1.5" />
  </svg>
);

export const SquircleGlyph: React.FC<{
  variant:
    | 'images'
    | 'audio'
    | 'videos'
    | 'documents'
    | 'pdf'
    | 'sheet'
    | 'code'
    | 'apk'
    | 'archives'
    | 'recent'
    | 'large'
    | 'favorites'
    | 'other';
  size?: 'sm' | 'md' | 'lg';
}> = ({ variant, size = 'md' }) => {
  const box =
    size === 'sm'
      ? 'w-9 h-9 rounded-xl'
      : size === 'lg'
      ? 'w-14 h-14 rounded-2xl'
      : 'w-11 h-11 rounded-2xl';
  const svgDim = size === 'sm' ? 'w-5 h-5' : size === 'lg' ? 'w-8 h-8' : 'w-6 h-6';

  const tintClasses: Record<typeof variant, string> = {
    images: 'bg-gradient-to-br from-violet-50 to-purple-100/80 dark:from-violet-950/60 dark:to-purple-900/40 border-violet-200/80 dark:border-violet-800/60',
    audio: 'bg-gradient-to-br from-teal-50 to-emerald-100/80 dark:from-teal-950/60 dark:to-emerald-900/40 border-teal-200/80 dark:border-teal-800/60',
    videos: 'bg-gradient-to-br from-rose-50 to-red-100/80 dark:from-rose-950/60 dark:to-red-900/40 border-rose-200/80 dark:border-rose-800/60',
    documents: 'bg-gradient-to-br from-blue-50 to-indigo-100/80 dark:from-blue-950/60 dark:to-indigo-900/40 border-blue-200/80 dark:border-blue-800/60',
    pdf: 'bg-gradient-to-br from-red-50 to-rose-100/80 dark:from-red-950/60 dark:to-rose-900/40 border-red-200/80 dark:border-red-800/60',
    sheet: 'bg-gradient-to-br from-emerald-50 to-green-100/80 dark:from-emerald-950/60 dark:to-green-900/40 border-emerald-200/80 dark:border-emerald-800/60',
    code: 'bg-gradient-to-br from-amber-50 to-orange-100/80 dark:from-amber-950/60 dark:to-orange-900/40 border-amber-200/80 dark:border-amber-800/60',
    apk: 'bg-gradient-to-br from-lime-50 to-emerald-100/80 dark:from-lime-950/60 dark:to-emerald-900/40 border-lime-200/80 dark:border-lime-800/60',
    archives: 'bg-gradient-to-br from-amber-50 to-yellow-100/80 dark:from-amber-950/60 dark:to-yellow-900/40 border-amber-200/80 dark:border-amber-800/60',
    recent: 'bg-gradient-to-br from-slate-50 to-slate-200/70 dark:from-slate-800 dark:to-slate-900 border-slate-200 dark:border-slate-700',
    large: 'bg-gradient-to-br from-orange-50 to-amber-100/80 dark:from-orange-950/60 dark:to-amber-900/40 border-orange-200/80 dark:border-orange-800/60',
    favorites: 'bg-gradient-to-br from-rose-50 to-pink-100/80 dark:from-rose-950/60 dark:to-pink-900/40 border-rose-200/80 dark:border-rose-800/60',
    other: 'bg-gradient-to-br from-slate-50 to-slate-100 dark:from-slate-800/80 dark:to-slate-900 border-slate-200 dark:border-slate-700',
  };

  return (
    <div
      className={`${box} ${tintClasses[variant]} border shadow-sm relative overflow-hidden flex items-center justify-center shrink-0`}
    >
      {/* Top 3D Specular Sheen */}
      <div className="absolute inset-x-0 top-0 h-1/2 bg-gradient-to-b from-white/55 to-transparent dark:from-white/10 pointer-events-none" />
      <div className="relative z-10 flex items-center justify-center">
        {variant === 'images' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <rect x="5" y="7" width="22" height="18" rx="3.5" fill="#7E22CE" fillOpacity="0.14" stroke="#7E22CE" strokeWidth="2.1" />
            <path d="M6.5 22L12 16.5L16.8 20.5L20.5 17.2L25.5 22V23.5H6.5V22Z" fill="#7E22CE" />
            <circle cx="20.5" cy="12.5" r="2" fill="#9333EA" />
          </svg>
        )}
        {variant === 'audio' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path
              d="M14 22V8.5L24 6.5V19.5"
              stroke="#0D9488"
              strokeWidth="2.6"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
            <circle cx="11" cy="22.5" r="3.5" fill="#0D9488" />
            <circle cx="21" cy="20" r="3.5" fill="#14B8A6" />
          </svg>
        )}
        {variant === 'videos' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <rect x="6" y="7" width="20" height="18" rx="3.5" fill="#DC2626" fillOpacity="0.14" stroke="#DC2626" strokeWidth="2.1" />
            <path d="M13.5 12.2L20.5 16L13.5 19.8V12.2Z" fill="#DC2626" />
          </svg>
        )}
        {variant === 'documents' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path
              d="M7 9H25M7 13.7H25M7 18.3H25M7 23H19"
              stroke="#2563EB"
              strokeWidth="2.6"
              strokeLinecap="round"
            />
          </svg>
        )}
        {variant === 'pdf' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path
              d="M8 5H19L24 10V27H8V5Z"
              fill="#DC2626"
              fillOpacity="0.12"
              stroke="#DC2626"
              strokeWidth="2"
              strokeLinejoin="round"
            />
            <path d="M19 5V10H24" stroke="#DC2626" strokeWidth="2" strokeLinejoin="round" />
            <rect x="10.5" y="15.5" width="11" height="6.5" rx="1.5" fill="#DC2626" />
            <text x="16" y="20.5" textAnchor="middle" fill="#FFFFFF" fontSize="5.2" fontWeight="700">
              PDF
            </text>
          </svg>
        )}
        {variant === 'sheet' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <rect x="7" y="6" width="18" height="20" rx="2.5" fill="#059669" fillOpacity="0.12" stroke="#059669" strokeWidth="2" />
            <path d="M7 12H25M7 18H25M14 12V26" stroke="#059669" strokeWidth="1.8" />
          </svg>
        )}
        {variant === 'code' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path
              d="M12 10L6.5 16L12 22M20 10L25.5 16L20 22M17.5 8L14.5 24"
              stroke="#D97706"
              strokeWidth="2.3"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        )}
        {variant === 'apk' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path d="M10 14C10 10.7 12.7 8 16 8C19.3 8 22 10.7 22 14H10Z" fill="#65A30D" />
            <line x1="12" y1="6.5" x2="13.8" y2="9" stroke="#65A30D" strokeWidth="1.8" strokeLinecap="round" />
            <line x1="20" y1="6.5" x2="18.2" y2="9" stroke="#65A30D" strokeWidth="1.8" strokeLinecap="round" />
            <circle cx="13.5" cy="11.5" r="1" fill="#FFFFFF" />
            <circle cx="18.5" cy="11.5" r="1" fill="#FFFFFF" />
            <rect x="10" y="15" width="12" height="9" rx="2" fill="#84CC16" />
            <rect x="6.5" y="15" width="2.4" height="7.5" rx="1.2" fill="#65A30D" />
            <rect x="23.1" y="15" width="2.4" height="7.5" rx="1.2" fill="#65A30D" />
            <rect x="12" y="23.5" width="2.6" height="4" rx="1.3" fill="#65A30D" />
            <rect x="17.4" y="23.5" width="2.6" height="4" rx="1.3" fill="#65A30D" />
          </svg>
        )}
        {variant === 'archives' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <rect x="7" y="7" width="18" height="18" rx="3.5" fill="#D97706" fillOpacity="0.14" stroke="#D97706" strokeWidth="2.1" />
            <line x1="16" y1="7" x2="16" y2="25" stroke="#D97706" strokeWidth="2" />
            <path d="M13.5 11H18.5M13.5 15H18.5M13.5 19H18.5" stroke="#D97706" strokeWidth="1.8" strokeLinecap="round" />
          </svg>
        )}
        {variant === 'recent' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <circle cx="16" cy="16" r="10" stroke="#64748B" strokeWidth="2.4" />
            <path d="M16 10.5V16L20 18.5" stroke="#64748B" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        )}
        {variant === 'large' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <rect x="6" y="18" width="20" height="6" rx="1.8" fill="#EA580C" />
            <rect x="8" y="11" width="16" height="5.5" rx="1.8" fill="#F97316" />
            <rect x="11" y="5" width="10" height="4.5" rx="1.5" fill="#FB923C" />
          </svg>
        )}
        {variant === 'favorites' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path
              d="M16 25.5L7.8 17.6C5.4 15.2 5.4 11.3 7.8 8.9C10.1 6.6 13.8 6.8 16 9.3C18.2 6.8 21.9 6.6 24.2 8.9C26.6 11.3 26.6 15.2 24.2 17.6L16 25.5Z"
              fill="#E11D48"
            />
          </svg>
        )}
        {variant === 'other' && (
          <svg viewBox="0 0 32 32" className={svgDim} fill="none">
            <path
              d="M9 6H19L23 10V26H9V6Z"
              stroke="#64748B"
              strokeWidth="2"
              strokeLinejoin="round"
            />
            <path d="M19 6V10H23" stroke="#64748B" strokeWidth="2" strokeLinejoin="round" />
          </svg>
        )}
      </div>
    </div>
  );
};

export const FileIcon: React.FC<FileIconProps> = ({
  kind,
  extension = '',
  folderName = '',
  size = 'md',
  thumbnailUrl,
}) => {
  const boxSize =
    size === 'sm'
      ? 'w-9 h-9 rounded-xl'
      : size === 'lg'
      ? 'w-14 h-14 rounded-2xl'
      : 'w-11 h-11 rounded-2xl';

  if ((kind === 'image' || kind === 'video' || kind === 'apk') && thumbnailUrl) {
    return (
      <div
        className={`${boxSize} overflow-hidden bg-slate-100 dark:bg-slate-800 border border-slate-200/80 dark:border-slate-700/80 shadow-sm shrink-0`}
      >
        <img
          src={thumbnailUrl}
          alt=""
          referrerPolicy="no-referrer"
          className="w-full h-full object-cover"
        />
      </div>
    );
  }

  if (kind === 'folder') {
    const lower = folderName.toLowerCase();
    const badge =
      lower === 'downloads'
        ? 'downloads'
        : lower === 'dcim' || lower === 'camera' || lower === 'pictures'
        ? 'camera'
        : lower === 'music' || lower === 'field recordings'
        ? 'music'
        : lower === 'documents'
        ? 'docs'
        : lower === 'archives' || lower === 'backups'
        ? 'archives'
        : lower.startsWith('.')
        ? 'hidden'
        : undefined;

    const svgSize = size === 'sm' ? 'w-9 h-9' : size === 'lg' ? 'w-14 h-14' : 'w-11 h-11';
    return (
      <div className="shrink-0 flex items-center justify-center">
        <ManilaFolderSvg badge={badge} className={svgSize} />
      </div>
    );
  }

  if (kind === 'image') return <SquircleGlyph variant="images" size={size} />;
  if (kind === 'audio') return <SquircleGlyph variant="audio" size={size} />;
  if (kind === 'video') return <SquircleGlyph variant="videos" size={size} />;
  if (kind === 'apk') return <SquircleGlyph variant="apk" size={size} />;
  if (kind === 'archive') return <SquircleGlyph variant="archives" size={size} />;
  if (kind === 'document') {
    if (extension === 'pdf') return <SquircleGlyph variant="pdf" size={size} />;
    if (['csv', 'xls', 'xlsx'].includes(extension)) return <SquircleGlyph variant="sheet" size={size} />;
    if (['json', 'xml', 'kt', 'kts', 'ts', 'tsx', 'js', 'jsx', 'mjs', 'py', 'java', 'c', 'cpp', 'h', 'yaml', 'yml', 'sh', 'html', 'htm', 'css', 'md'].includes(extension)) {
      return <SquircleGlyph variant="code" size={size} />;
    }
    return <SquircleGlyph variant="documents" size={size} />;
  }

  return <SquircleGlyph variant="other" size={size} />;
};
