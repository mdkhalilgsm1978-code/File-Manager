import React from 'react';
import {
  File,
  FileArchive,
  FileAudio,
  FileCode2,
  FileImage,
  FileSpreadsheet,
  FileText,
  FileVideo,
  Folder,
  Package,
} from 'lucide-react';
import { FileKind } from '../types/files';

interface FileIconProps {
  kind: FileKind;
  extension?: string;
  size?: 'sm' | 'md' | 'lg';
  thumbnailUrl?: string;
}

export const FileIcon: React.FC<FileIconProps> = ({
  kind,
  extension = '',
  size = 'md',
  thumbnailUrl,
}) => {
  const boxSize =
    size === 'sm'
      ? 'w-9 h-9 rounded-xl'
      : size === 'lg'
      ? 'w-14 h-14 rounded-2xl'
      : 'w-11 h-11 rounded-xl';

  const iconSize = size === 'sm' ? 'w-4 h-4' : size === 'lg' ? 'w-7 h-7' : 'w-5 h-5';

  if (kind === 'image' && thumbnailUrl) {
    return (
      <div className={`${boxSize} overflow-hidden bg-slate-200 dark:bg-slate-800 shrink-0`}>
        <img
          src={thumbnailUrl}
          alt=""
          referrerPolicy="no-referrer"
          className="w-full h-full object-cover"
        />
      </div>
    );
  }

  let palette = 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300';
  let IconComponent = File;

  switch (kind) {
    case 'folder':
      palette = 'bg-blue-50 text-blue-600 dark:bg-blue-950/70 dark:text-blue-400';
      IconComponent = Folder;
      break;
    case 'image':
      palette = 'bg-sky-50 text-sky-600 dark:bg-sky-950/70 dark:text-sky-400';
      IconComponent = FileImage;
      break;
    case 'video':
      palette = 'bg-indigo-50 text-indigo-600 dark:bg-indigo-950/70 dark:text-indigo-400';
      IconComponent = FileVideo;
      break;
    case 'audio':
      palette = 'bg-emerald-50 text-emerald-600 dark:bg-emerald-950/70 dark:text-emerald-400';
      IconComponent = FileAudio;
      break;
    case 'apk':
      palette = 'bg-teal-50 text-teal-600 dark:bg-teal-950/70 dark:text-teal-400';
      IconComponent = Package;
      break;
    case 'archive':
      palette = 'bg-cyan-50 text-cyan-700 dark:bg-cyan-950/70 dark:text-cyan-400';
      IconComponent = FileArchive;
      break;
    case 'document':
      if (['csv', 'xls', 'xlsx'].includes(extension)) {
        palette = 'bg-green-50 text-green-700 dark:bg-green-950/70 dark:text-green-400';
        IconComponent = FileSpreadsheet;
      } else if (['json', 'xml', 'kt', 'kts', 'ts', 'tsx', 'html', 'css'].includes(extension)) {
        palette = 'bg-amber-50 text-amber-700 dark:bg-amber-950/70 dark:text-amber-400';
        IconComponent = FileCode2;
      } else {
        palette = 'bg-amber-50 text-amber-600 dark:bg-amber-950/70 dark:text-amber-400';
        IconComponent = FileText;
      }
      break;
    default:
      palette = 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300';
      IconComponent = File;
  }

  return (
    <div className={`${boxSize} ${palette} flex items-center justify-center shrink-0`}>
      <IconComponent className={iconSize} strokeWidth={1.8} />
    </div>
  );
};
