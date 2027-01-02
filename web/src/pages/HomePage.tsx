import React from 'react';
import {
  BookOpen,
  Compass,
  Palette,
  Puzzle,
  Search,
  Settings,
  Users,
} from 'lucide-react';
import type { AppTab, Entry, KomnibusPaletteSpec, WeeklyPullItem, Work } from '../core/models';
import { usePreferences } from '../core/preferences';
import { READING_GUIDES_CATALOG } from '../core/readingGuidesCatalog';
import {
  KomnibusCard,
  KomnibusEmptyCard,
  KomnibusPageTitleBadge,
  KomnibusSectionHeader,
} from '../theme/KomnibusChrome';

interface HomePageProps {
  palette: KomnibusPaletteSpec;
  works: Work[];
  entries: Entry[];
  thumbnails: Record<string, string>;
  pullItems: WeeklyPullItem[];
  onNavigate: (tab: AppTab) => void;
  onOpenWork: (work: Work) => void;
  onOpenThemePicker: () => void;
  onOpenNotesParty: () => void;
  onOpenSyncSettings: () => void;
}

export const HomePage: React.FC<HomePageProps> = ({
  palette,
  works,
  entries,
  thumbnails,
  pullItems,
  onNavigate,
  onOpenWork,
  onOpenThemePicker,
  onOpenNotesParty,
  onOpenSyncSettings,
}) => {
  const { prefs } = usePreferences();
  const activeCount = 1 + prefs.selfHostedServers.length + (prefs.suwayomiBaseUrl ? 1 : 0);
  const pinnedGuides = READING_GUIDES_CATALOG.filter((g) => prefs.pinnedGuideIds.includes(g.id));

  const recentEntries = [...entries]
    .filter((e) => e.lastPageRead > 0)
    .sort((a, b) => b.updatedAtEpochMs - a.updatedAtEpochMs)
    .slice(0, 6);

  return (
    <div className="komnibus-page">
      <div className="komnibus-page-header">
        <KomnibusPageTitleBadge
          title="Komnibus"
          tag={palette.issueTag}
          palette={palette}
          style={prefs.visualStyle}
        />
        <div className="komnibus-header-actions">
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: palette.onBackground }}
            onClick={() => onNavigate('library')}
            aria-label="Search library"
          >
            <Search size={20} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: palette.onBackground }}
            onClick={onOpenNotesParty}
            aria-label="Notes Party"
          >
            <Users size={20} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: palette.onBackground }}
            onClick={onOpenThemePicker}
            aria-label="Theme Picker"
          >
            <Palette size={20} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: palette.onBackground }}
            onClick={onOpenSyncSettings}
            aria-label="Settings & Sync"
          >
            <Settings size={20} />
          </button>
        </div>
      </div>

      <div className="komnibus-scroll">
        <KomnibusSectionHeader title="Continue Reading" palette={palette} style={prefs.visualStyle} />
        {recentEntries.length === 0 ? (
          <KomnibusEmptyCard
            icon={<BookOpen size={26} strokeWidth={2.3} />}
            title="Your Reading Desk Is Clear"
            subtitle="Connect a local comic folder, Komga/Kavita server, or extension repository to start reading."
            buttonLabel="Add Sources & Repos"
            palette={palette}
            style={prefs.visualStyle}
            onButton={() => onNavigate('sources')}
          />
        ) : (
          <div className="komnibus-hstrip">
            {recentEntries.map((entry) => {
              const work = works.find((w) => w.id === entry.workId);
              if (!work) return null;
              const thumb = thumbnails[work.id] ?? work.coverUrl;
              return (
                <KomnibusCard
                  key={entry.id}
                  palette={palette}
                  style={prefs.visualStyle}
                  className="komnibus-pull-card"
                  onClick={() => onOpenWork(work)}
                >
                  {thumb ? (
                    <img src={thumb} alt={work.title} className="komnibus-pull-cover" />
                  ) : (
                    <div
                      className="komnibus-pull-cover-placeholder"
                      style={{ backgroundColor: palette.elevated, color: palette.onSurfaceVariant }}
                    >
                      <BookOpen size={28} />
                    </div>
                  )}
                  <div className="komnibus-pull-meta">
                    <div className="komnibus-pull-title" style={{ color: palette.onBackground }}>
                      {work.title}
                    </div>
                    <div className="komnibus-pull-date" style={{ color: palette.onSurfaceVariant }}>
                      p. {entry.lastPageRead + 1} / {entry.pageCount || '?'}
                    </div>
                  </div>
                </KomnibusCard>
              );
            })}
          </div>
        )}

        <KomnibusSectionHeader
          title="This Week On Your Pull List"
          palette={palette}
          style={prefs.visualStyle}
          actionLabel="Calendar"
          onAction={() => onNavigate('pulllist')}
        />
        <div className="komnibus-hstrip">
          {pullItems.slice(0, 12).map((item) => (
            <KomnibusCard
              key={item.id}
              palette={palette}
              style={prefs.visualStyle}
              className="komnibus-pull-card"
              onClick={() => onNavigate('pulllist')}
            >
              {item.coverUrl ? (
                <img
                  src={item.coverUrl}
                  alt={item.title}
                  className="komnibus-pull-cover"
                  loading="lazy"
                />
              ) : (
                <div
                  className="komnibus-pull-cover-placeholder"
                  style={{
                    background: `linear-gradient(150deg, ${
                      item.publisher === 'Marvel'
                        ? '#7f1d1d, #dc2626'
                        : item.publisher === 'DC'
                        ? '#0c4a6e, #0284c7'
                        : '#1e293b, #475569'
                    })`,
                    color: '#fff',
                  }}
                >
                  <span
                    style={{
                      fontSize: 9.5,
                      fontWeight: 900,
                      letterSpacing: 0.8,
                      padding: '3px 7px',
                      borderRadius: 4,
                      backgroundColor: 'rgba(0,0,0,0.35)',
                    }}
                  >
                    {item.publisher.toUpperCase()}
                  </span>
                  <span style={{ fontSize: 13, fontWeight: 900, lineHeight: 1.2 }}>
                    {item.title}
                  </span>
                </div>
              )}
              <div className="komnibus-pull-meta">
                <div className="komnibus-pull-title" style={{ color: palette.onBackground }}>
                  {item.title}
                </div>
                <div className="komnibus-pull-date" style={{ color: palette.onSurfaceVariant }}>
                  {item.releaseDate}
                </div>
              </div>
            </KomnibusCard>
          ))}
        </div>

        <KomnibusSectionHeader
          title={`From Your Sources (${activeCount})`}
          palette={palette}
          style={prefs.visualStyle}
          actionLabel="Manage"
          onAction={() => onNavigate('sources')}
        />
        <KomnibusEmptyCard
          icon={<Puzzle size={26} strokeWidth={2.3} />}
          title="Clean-Room By Design"
          subtitle="Komnibus ships with zero bundled third-party sources. Add local CBZ/PDF comics, self-hosted OPDS/Komga/Kavita servers, or Suwayomi anytime."
          palette={palette}
          style={prefs.visualStyle}
        />

        <KomnibusSectionHeader
          title="Active Reading Guides"
          palette={palette}
          style={prefs.visualStyle}
          actionLabel="All Guides"
          onAction={() => onNavigate('guides')}
        />
        {pinnedGuides.length === 0 ? (
          <KomnibusEmptyCard
            icon={<Compass size={26} strokeWidth={2.3} />}
            title="No Pinned Reading Guides Yet"
            subtitle="Import community event reading orders and Komnibus will track each issue across your local files and installed sources."
            buttonLabel="Browse Reading Guides"
            palette={palette}
            style={prefs.visualStyle}
            onButton={() => onNavigate('guides')}
          />
        ) : (
          <div className="komnibus-hstrip">
            {pinnedGuides.map((g) => {
              const done = g.steps.filter((_, idx) =>
                prefs.completedGuideSteps.includes(`${g.id}_${idx}`)
              ).length;
              return (
                <KomnibusCard
                  key={g.id}
                  palette={palette}
                  style={prefs.visualStyle}
                  className="komnibus-guide-card"
                  padding="14px"
                  onClick={() => onNavigate('guides')}
                >
                  <div style={{ fontSize: 10, fontWeight: 900, color: palette.primary }}>
                    {g.publisher} • {done}/{g.steps.length} DONE
                  </div>
                  <div style={{ fontSize: 14, fontWeight: 800, color: palette.onBackground, marginTop: 4 }}>
                    {g.title}
                  </div>
                </KomnibusCard>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};
