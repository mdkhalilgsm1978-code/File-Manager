import React, { useMemo, useState } from 'react';
import { ArrowLeft, ChevronRight, Pin, Plus, Search, Trash2, X } from 'lucide-react';
import { FileEntry, TagItem } from '../../types/files';
import { FileIcon } from '../FileIcon';
import { formatBytes, formatDate } from '../../utils/formatters';

interface TagsViewProps {
  tags: TagItem[];
  tagLinks: Record<string, string[]>;
  selectedTag: TagItem | null;
  selectedTagEntries: FileEntry[];
  onSelectTag: (tag: TagItem | null) => void;
  onCreateTag: (name: string, colorHex: string) => Promise<void>;
  onDeleteTag: (tag: TagItem) => Promise<void>;
  onUntagEntry: (tagId: string, entryId: string) => Promise<void>;
  onOpenFile: (entry: FileEntry, contextList: FileEntry[]) => void;
}

const TAG_COLORS = ['#3B82F6', '#10B981', '#8B5CF6', '#F59E0B', '#EF4444', '#06B6D4'];

export const TagsView: React.FC<TagsViewProps> = ({
  tags,
  tagLinks,
  selectedTag,
  selectedTagEntries,
  onSelectTag,
  onCreateTag,
  onDeleteTag,
  onUntagEntry,
  onOpenFile,
}) => {
  const [query, setQuery] = useState('');
  const [showCreate, setShowCreate] = useState(false);
  const [draftName, setDraftName] = useState('');
  const [draftColor, setDraftColor] = useState(TAG_COLORS[0]);

  const filteredTags = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return tags;
    return tags.filter((t) => t.name.toLowerCase().includes(q));
  }, [tags, query]);

  if (selectedTag) {
    return (
      <div className="space-y-4">
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <button
              onClick={() => onSelectTag(null)}
              className="w-9 h-9 rounded-xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#222228] flex items-center justify-center hover:bg-slate-50 dark:hover:bg-[#1C1C22]"
              aria-label="Back to Tags"
            >
              <ArrowLeft className="w-4 h-4" />
            </button>
            <div className="flex items-center gap-2.5">
              <span
                className="w-3 h-3 rounded-full shrink-0"
                style={{ backgroundColor: selectedTag.colorHex }}
              />
              <div>
                <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                  {selectedTag.name}
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular">
                  {selectedTagEntries.length}{' '}
                  {selectedTagEntries.length === 1 ? 'item' : 'items'}
                </p>
              </div>
            </div>
          </div>

          {!selectedTag.isPinned && (
            <button
              onClick={() => onDeleteTag(selectedTag)}
              className="px-3 py-1.5 rounded-xl text-xs font-medium text-rose-600 dark:text-rose-400 hover:bg-rose-50 dark:hover:bg-rose-950/30 flex items-center gap-1.5"
            >
              <Trash2 className="w-3.5 h-3.5" />
              Delete Tag
            </button>
          )}
        </div>

        {selectedTagEntries.length === 0 ? (
          <div className="py-16 px-6 text-center rounded-3xl bg-white dark:bg-[#121214] border border-slate-200 dark:border-[#222228] space-y-1.5">
            <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">
              No files tagged &ldquo;{selectedTag.name}&rdquo; yet
            </p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Open Device storage and select &ldquo;Add to Tag...&rdquo; from any file menu or bulk bar.
            </p>
          </div>
        ) : (
          <div className="rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] divide-y divide-slate-100 dark:divide-[#222228]">
            {selectedTagEntries.map((entry) => (
              <div
                key={entry.id}
                className="flex items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50 dark:hover:bg-[#16161A]"
              >
                <button
                  onClick={() => onOpenFile(entry, selectedTagEntries)}
                  className="flex items-center gap-3 min-w-0 flex-1 text-left"
                >
                  <FileIcon
                    kind={entry.kind}
                    extension={entry.extension}
                    folderName={entry.isFolder ? entry.name : undefined}
                    size="sm"
                  />
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                      {entry.name}
                    </p>
                    <p className="text-xs text-slate-500 dark:text-slate-400 font-mono-tabular truncate">
                      {entry.isFolder ? 'Folder' : formatBytes(entry.size)} ·{' '}
                      {formatDate(entry.modifiedAt)}
                    </p>
                  </div>
                </button>
                <button
                  onClick={() => onUntagEntry(selectedTag.id, entry.id)}
                  className="w-8 h-8 rounded-lg flex items-center justify-center text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
                  aria-label={`Remove ${entry.name} from tag`}
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
            ))}
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="space-y-4 relative pb-16">
      {/* Search + Create Header */}
      <div className="flex items-center gap-2.5">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-slate-400 absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search"
            className="w-full pl-11 pr-9 py-3 rounded-full bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#222228] text-sm text-slate-900 dark:text-slate-100 placeholder:text-slate-400 focus:outline-none focus:border-blue-500"
          />
          {query && (
            <button
              onClick={() => setQuery('')}
              aria-label="Clear search"
              className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400"
            >
              <X className="w-4 h-4" />
            </button>
          )}
        </div>
        <button
          onClick={() => setShowCreate(true)}
          className="h-11 px-4 rounded-full bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold flex items-center gap-1.5 shrink-0"
        >
          <Plus className="w-4 h-4" />
          <span className="hidden sm:inline">New Tag</span>
        </button>
      </div>

      {/* Tag List Cards */}
      <div className="space-y-2.5">
        {filteredTags.length === 0 ? (
          <div className="py-14 px-6 text-center rounded-3xl bg-white dark:bg-[#121214] border border-slate-200 dark:border-[#222228] space-y-1">
            <p className="text-sm font-semibold text-slate-900 dark:text-slate-100">No tags found</p>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Create a custom tag to organize important files in one click.
            </p>
          </div>
        ) : (
          filteredTags.map((tag) => {
            const count = (tagLinks[tag.id] || []).length;
            return (
              <button
                key={tag.id}
                onClick={() => onSelectTag(tag)}
                className="w-full flex items-center justify-between px-4 py-4 rounded-2xl bg-white dark:bg-[#121214] border border-slate-200/80 dark:border-[#222228] hover:border-slate-300 dark:hover:border-slate-700 transition-colors text-left"
              >
                <div className="flex items-center gap-3 min-w-0">
                  {tag.isPinned ? (
                    <Pin className="w-4 h-4 shrink-0" style={{ color: tag.colorHex }} />
                  ) : (
                    <span
                      className="w-2.5 h-2.5 rounded-full shrink-0"
                      style={{ backgroundColor: tag.colorHex }}
                    />
                  )}
                  <span className="text-sm font-medium text-slate-900 dark:text-slate-100 truncate">
                    {tag.name}
                  </span>
                </div>
                <div className="flex items-center gap-2 text-slate-400">
                  <span className="text-xs font-mono-tabular">{count}</span>
                  <ChevronRight className="w-4 h-4" />
                </div>
              </button>
            );
          })
        )}
      </div>

      {/* Mobile Floating Action Button */}
      <button
        onClick={() => setShowCreate(true)}
        aria-label="Create Tag"
        className="sm:hidden fixed right-5 bottom-22 z-20 w-13 h-13 rounded-full bg-blue-600 hover:bg-blue-700 text-white shadow-lg flex items-center justify-center"
      >
        <Plus className="w-6 h-6" />
      </button>

      {/* Create Tag Modal */}
      {showCreate && (
        <div
          className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm flex items-center justify-center p-4"
          onClick={() => setShowCreate(false)}
        >
          <form
            onClick={(e) => e.stopPropagation()}
            onSubmit={async (e) => {
              e.preventDefault();
              if (!draftName.trim()) return;
              await onCreateTag(draftName.trim(), draftColor);
              setDraftName('');
              setShowCreate(false);
            }}
            className="w-full max-w-sm p-5 rounded-3xl bg-white dark:bg-[#16161A] border border-slate-200 dark:border-[#26262E] space-y-4 shadow-2xl"
          >
            <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
              Create New Tag
            </h3>
            <input
              type="text"
              autoFocus
              value={draftName}
              onChange={(e) => setDraftName(e.target.value)}
              placeholder="Tag name"
              className="w-full px-3.5 py-2.5 rounded-xl bg-slate-50 dark:bg-[#0D0D10] border border-slate-200 dark:border-[#26262E] text-sm text-slate-900 dark:text-slate-100 focus:outline-none focus:border-blue-500"
            />
            <div className="flex items-center gap-2.5">
              {TAG_COLORS.map((hex) => (
                <button
                  key={hex}
                  type="button"
                  onClick={() => setDraftColor(hex)}
                  className={`w-7 h-7 rounded-full transition-transform ${
                    draftColor === hex ? 'ring-2 ring-offset-2 ring-blue-500 scale-110' : ''
                  }`}
                  style={{ backgroundColor: hex }}
                  aria-label={`Color ${hex}`}
                />
              ))}
            </div>
            <div className="flex justify-end gap-2 pt-1">
              <button
                type="button"
                onClick={() => setShowCreate(false)}
                className="px-4 py-2 rounded-xl text-xs font-medium text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={!draftName.trim()}
                className="px-4 py-2 rounded-xl bg-blue-600 hover:bg-blue-700 disabled:opacity-40 text-white text-xs font-semibold"
              >
                Create
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
