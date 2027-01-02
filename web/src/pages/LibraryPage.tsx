import React, { useMemo, useState } from 'react';
import {
  ArrowDownUp,
  BookOpen,
  Check,
  FolderPlus,
  Layers,
  Library as LibraryIcon,
  ListFilter,
  Plus,
  Trash2,
} from 'lucide-react';
import type { AppTab, ComicFormat, Entry, KomnibusPaletteSpec, ReadingStatus, Work } from '../core/models';
import { usePreferences } from '../core/preferences';
import { deleteWork } from '../core/db';
import {
  KomnibusChip,
  KomnibusEmptyCard,
  KomnibusPageTitleBadge,
} from '../theme/KomnibusChrome';

interface LibraryPageProps {
  palette: KomnibusPaletteSpec;
  works: Work[];
  entries: Entry[];
  thumbnails: Record<string, string>;
  isWide: boolean;
  onNavigate: (tab: AppTab) => void;
  onOpenEntry: (work: Work, entry: Entry) => void;
  onRefreshLibrary: () => void;
}

type FormatFilter = 'DOWNLOADED' | 'ALL' | ComicFormat;

export const LibraryPage: React.FC<LibraryPageProps> = ({
  palette,
  works,
  entries,
  thumbnails,
  isWide,
  onNavigate,
  onOpenEntry,
  onRefreshLibrary,
}) => {
  const { prefs, addCustomShelf, toggleWorkShelf, setWorkStatus } = usePreferences();
  const [formatFilter, setFormatFilter] = useState<FormatFilter>('ALL');
  const [selectedShelf, setSelectedShelf] = useState<string | null>(null);
  const [selectedWorkId, setSelectedWorkId] = useState<string | null>(null);
  const [showAddShelf, setShowAddShelf] = useState(false);
  const [newShelfName, setNewShelfName] = useState('');

  const filteredWorks = useMemo(() => {
    return works.filter((w) => {
      if (formatFilter === 'DOWNLOADED' && !w.localFileKey) return false;
      if (
        (formatFilter === 'WESTERN_COMIC' || formatFilter === 'MANGA' || formatFilter === 'WEBTOON') &&
        w.format !== formatFilter
      ) {
        return false;
      }
      if (selectedShelf && !(prefs.workShelves[w.id] ?? []).includes(selectedShelf)) {
        return false;
      }
      return true;
    });
  }, [works, formatFilter, selectedShelf, prefs.workShelves]);

  const selectedWork = filteredWorks.find((w) => w.id === selectedWorkId) ?? null;

  const listPane = (
    <div style={{ display: 'flex', flexDirection: 'column', flex: 1, minHeight: 0 }}>
      <div className="komnibus-page-header">
        <KomnibusPageTitleBadge
          title="Library"
          tag="VAULT"
          palette={palette}
          style={prefs.visualStyle}
        />
        <div className="komnibus-header-actions">
          <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} aria-label="Display">
            <Layers size={18} />
          </button>
          <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} aria-label="Filter">
            <ListFilter size={18} />
          </button>
          <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} aria-label="Sort">
            <ArrowDownUp size={18} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: palette.onBackground }}
            onClick={() => onNavigate('sources')}
            aria-label="Import comics"
          >
            <FolderPlus size={18} />
          </button>
        </div>
      </div>

      <div style={{ padding: '0 20px 8px', display: 'flex', flexDirection: 'column', gap: 8 }}>
        <div className="komnibus-chip-row">
          <KomnibusChip
            label="Downloaded"
            icon={<Check size={13} />}
            active={formatFilter === 'DOWNLOADED'}
            palette={palette}
            onClick={() => setFormatFilter('DOWNLOADED')}
          />
          <KomnibusChip
            label="All"
            active={formatFilter === 'ALL'}
            palette={palette}
            onClick={() => setFormatFilter('ALL')}
          />
          <KomnibusChip
            label="Comics"
            active={formatFilter === 'WESTERN_COMIC'}
            palette={palette}
            onClick={() => setFormatFilter('WESTERN_COMIC')}
          />
          <KomnibusChip
            label="Manga"
            active={formatFilter === 'MANGA'}
            palette={palette}
            onClick={() => setFormatFilter('MANGA')}
          />
          <KomnibusChip
            label="Webtoons"
            active={formatFilter === 'WEBTOON'}
            palette={palette}
            onClick={() => setFormatFilter('WEBTOON')}
          />
        </div>

        <div className="komnibus-chip-row">
          <KomnibusChip
            label="Shelf"
            icon={<Plus size={13} />}
            active={false}
            palette={palette}
            onClick={() => setShowAddShelf(true)}
          />
          {prefs.customShelves.map((s) => (
            <KomnibusChip
              key={s}
              label={s}
              active={selectedShelf === s}
              palette={palette}
              onClick={() => setSelectedShelf(selectedShelf === s ? null : s)}
            />
          ))}
        </div>
      </div>

      <div className="komnibus-scroll" style={{ paddingTop: 6 }}>
        {filteredWorks.length === 0 ? (
          <KomnibusEmptyCard
            icon={<LibraryIcon size={26} strokeWidth={2.3} />}
            title="Your Library Is Empty"
            subtitle="Comics, manga, and webtoons you add from local storage, self-hosted servers, or extension repos will appear here."
            buttonLabel="Configure Sources"
            palette={palette}
            style={prefs.visualStyle}
            onButton={() => onNavigate('sources')}
          />
        ) : (
          <div className="komnibus-cover-grid">
            {filteredWorks.map((w) => {
              const thumb = thumbnails[w.id] ?? w.coverUrl;
              const isSelected = w.id === selectedWorkId;
              return (
                <button
                  key={w.id}
                  type="button"
                  onClick={() => {
                    setSelectedWorkId(w.id);
                    if (!isWide) {
                      const workEntries = entries.filter((e) => e.workId === w.id);
                      if (workEntries.length > 0) onOpenEntry(w, workEntries[0]);
                    }
                  }}
                  style={{
                    background: 'transparent',
                    border: isSelected ? `2px solid ${palette.primary}` : '2px solid transparent',
                    borderRadius: 10,
                    padding: 2,
                    textAlign: 'left',
                    cursor: 'pointer',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 6,
                  }}
                >
                  {thumb ? (
                    <img
                      src={thumb}
                      alt={w.title}
                      style={{ width: '100%', aspectRatio: '2 / 3', objectFit: 'cover', borderRadius: 8 }}
                    />
                  ) : (
                    <div
                      style={{
                        width: '100%',
                        aspectRatio: '2 / 3',
                        borderRadius: 8,
                        backgroundColor: palette.surface,
                        border: `1px solid ${palette.outline}55`,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      <BookOpen size={28} color={palette.onSurfaceVariant} />
                    </div>
                  )}
                  <span style={{ fontSize: 12, fontWeight: 700, color: palette.onBackground }}>
                    {w.title}
                  </span>
                </button>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );

  const detailPane = (
    <div
      className="komnibus-library-right"
      style={{ backgroundColor: palette.isDark ? palette.background : `${palette.background}` }}
    >
      {!selectedWork ? (
        <div
          style={{
            flex: 1,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            justifyContent: 'center',
            gap: 12,
            color: palette.onSurfaceVariant,
          }}
        >
          <LibraryIcon size={44} strokeWidth={1.8} />
          <div style={{ fontSize: 15, fontWeight: 700 }}>Select a comic to inspect details</div>
        </div>
      ) : (
        <div style={{ padding: 24, display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div style={{ display: 'flex', gap: 16 }}>
            {(thumbnails[selectedWork.id] ?? selectedWork.coverUrl) && (
              <img
                src={(thumbnails[selectedWork.id] ?? selectedWork.coverUrl)!}
                alt={selectedWork.title}
                style={{ width: 120, aspectRatio: '2 / 3', objectFit: 'cover', borderRadius: 10 }}
              />
            )}
            <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 8 }}>
              <h2 style={{ margin: 0, fontSize: 20, fontWeight: 900, color: palette.onBackground }}>
                {selectedWork.title}
              </h2>
              <div style={{ fontSize: 12, color: palette.onSurfaceVariant }}>
                {selectedWork.format.replace('_', ' ')}
                {selectedWork.publisher ? ` • ${selectedWork.publisher}` : ''}
              </div>
              <select
                className="komnibus-input"
                value={prefs.workReadingStatuses[selectedWork.id] ?? 'NONE'}
                onChange={(e) => setWorkStatus(selectedWork.id, e.target.value as ReadingStatus)}
                style={{
                  maxWidth: 200,
                  backgroundColor: palette.surface,
                  color: palette.onBackground,
                  border: `1px solid ${palette.outline}66`,
                }}
              >
                {(['NONE', 'READING', 'COMPLETED', 'PLAN_TO_READ', 'ON_HOLD', 'DROPPED'] as ReadingStatus[]).map(
                  (st) => (
                    <option key={st} value={st}>
                      {st.replace(/_/g, ' ')}
                    </option>
                  )
                )}
              </select>
              <div className="komnibus-chip-row">
                {prefs.customShelves.map((s) => (
                  <KomnibusChip
                    key={s}
                    label={s}
                    active={(prefs.workShelves[selectedWork.id] ?? []).includes(s)}
                    palette={palette}
                    onClick={() => toggleWorkShelf(selectedWork.id, s)}
                  />
                ))}
              </div>
              <button
                type="button"
                className="komnibus-chip"
                style={{ alignSelf: 'flex-start', color: palette.primary }}
                onClick={async () => {
                  await deleteWork(selectedWork.id);
                  setSelectedWorkId(null);
                  onRefreshLibrary();
                }}
              >
                <Trash2 size={14} /> Remove
              </button>
            </div>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ fontSize: 11.5, fontWeight: 900, color: palette.onSurfaceVariant }}>
              ISSUES & CHAPTERS
            </div>
            {entries
              .filter((e) => e.workId === selectedWork.id)
              .map((entry) => (
                <button
                  key={entry.id}
                  type="button"
                  className="komnibus-list-row"
                  style={{ backgroundColor: palette.surface, color: palette.onBackground }}
                  onClick={() => onOpenEntry(selectedWork, entry)}
                >
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 700, fontSize: 14 }}>{entry.title}</div>
                    <div style={{ fontSize: 11.5, color: palette.onSurfaceVariant }}>
                      p. {entry.lastPageRead + 1} / {entry.pageCount || '?'}
                    </div>
                  </div>
                  <span style={{ fontSize: 12, fontWeight: 900, color: palette.primary }}>READ</span>
                </button>
              ))}
          </div>
        </div>
      )}
    </div>
  );

  return (
    <div className="komnibus-page">
      {isWide ? (
        <div className="komnibus-library-split">
          <div className="komnibus-library-left">{listPane}</div>
          {detailPane}
        </div>
      ) : (
        listPane
      )}

      {showAddShelf && (
        <div className="komnibus-modal-backdrop" onClick={() => setShowAddShelf(false)}>
          <div
            className="komnibus-modal"
            style={{ backgroundColor: palette.surface, color: palette.onBackground, maxWidth: 380 }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="komnibus-modal-header">
              <span style={{ fontWeight: 900 }}>New Shelf</span>
            </div>
            <div className="komnibus-modal-body">
              <input
                className="komnibus-input"
                placeholder="e.g. Hickman Saga"
                value={newShelfName}
                onChange={(e) => setNewShelfName(e.target.value)}
                style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
              />
              <button
                type="button"
                className="komnibus-primary-btn"
                style={{ backgroundColor: palette.primary, color: palette.onPrimary }}
                onClick={() => {
                  addCustomShelf(newShelfName);
                  setNewShelfName('');
                  setShowAddShelf(false);
                }}
              >
                Create Shelf
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
