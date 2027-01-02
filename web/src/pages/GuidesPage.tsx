import React, { useMemo, useState } from 'react';
import {
  BookOpen,
  Compass,
  Plus,
  RefreshCw,
  Search,
  Shuffle,
  Sparkles,
} from 'lucide-react';
import type { CuratedGuide, KomnibusPaletteSpec } from '../core/models';
import { usePreferences } from '../core/preferences';
import { GUIDE_VIBES, READING_GUIDES_CATALOG } from '../core/readingGuidesCatalog';
import {
  KomnibusCard,
  KomnibusChip,
  KomnibusFab,
  KomnibusPageTitleBadge,
  KomnibusSectionHeader,
} from '../theme/KomnibusChrome';

interface GuidesPageProps {
  palette: KomnibusPaletteSpec;
  onToast: (msg: string) => void;
}

export const GuidesPage: React.FC<GuidesPageProps> = ({ palette, onToast }) => {
  const { prefs, togglePinnedGuide, toggleGuideStep } = usePreferences();
  const [mode, setMode] = useState<'DISCOVER' | 'MY'>('DISCOVER');
  const [query, setQuery] = useState('');
  const [spotlightIndex, setSpotlightIndex] = useState(0);
  const [selectedVibe, setSelectedVibe] = useState('All Runs');

  const spotlight = READING_GUIDES_CATALOG[spotlightIndex % READING_GUIDES_CATALOG.length];
  const movieGuides = READING_GUIDES_CATALOG.filter((g) => g.category === 'Movies & TV');

  const visibleGuides = useMemo(() => {
    const base =
      mode === 'MY'
        ? READING_GUIDES_CATALOG.filter((g) => prefs.pinnedGuideIds.includes(g.id))
        : READING_GUIDES_CATALOG;
    return base.filter((g) => {
      if (selectedVibe !== 'All Runs' && g.vibeCategory !== selectedVibe) return false;
      if (
        query.trim() &&
        !`${g.title} ${g.subtitle} ${g.whyReadIt} ${g.publisher}`
          .toLowerCase()
          .includes(query.toLowerCase())
      ) {
        return false;
      }
      return true;
    });
  }, [mode, prefs.pinnedGuideIds, selectedVibe, query]);

  const renderStripCard = (g: CuratedGuide) => {
    const pinned = prefs.pinnedGuideIds.includes(g.id);
    return (
      <KomnibusCard
        key={g.id}
        palette={palette}
        style={prefs.visualStyle}
        className="komnibus-guide-card"
        onClick={() => {
          if (!pinned) togglePinnedGuide(g.id);
          onToast(pinned ? `Viewing "${g.title}"` : `Added "${g.title}" to My Guides!`);
        }}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 10,
            padding: 12,
            background: `linear-gradient(120deg, #0B1510, ${g.accentHex})`,
          }}
        >
          <div
            style={{
              width: 50,
              height: 70,
              borderRadius: 8,
              backgroundColor: 'rgba(0,0,0,0.35)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              color: '#fff',
              flexShrink: 0,
            }}
          >
            <BookOpen size={20} />
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 4, minWidth: 0 }}>
            <div style={{ display: 'flex', gap: 4, flexWrap: 'wrap' }}>
              <span
                style={{
                  fontSize: 8.5,
                  fontWeight: 900,
                  padding: '2px 5px',
                  borderRadius: 3,
                  background: '#16A34A',
                  color: '#fff',
                }}
              >
                {g.publisher}
              </span>
              <span
                style={{
                  fontSize: 8.5,
                  fontWeight: 900,
                  padding: '2px 5px',
                  borderRadius: 3,
                  background: '#FFCC00',
                  color: '#101218',
                }}
              >
                {g.badgeText}
              </span>
            </div>
            <div
              style={{
                fontSize: 12.5,
                fontWeight: 800,
                color: '#fff',
                lineHeight: 1.25,
                display: '-webkit-box',
                WebkitLineClamp: 2,
                WebkitBoxOrient: 'vertical',
                overflow: 'hidden',
              }}
            >
              {g.title}
            </div>
          </div>
        </div>
        <div style={{ padding: 12, display: 'flex', flexDirection: 'column', gap: 6 }}>
          <div style={{ fontSize: 9, fontWeight: 900, color: palette.primary }}>WHY READ IT</div>
          <div
            style={{
              fontSize: 11.5,
              color: palette.onSurfaceVariant,
              lineHeight: 1.35,
              display: '-webkit-box',
              WebkitLineClamp: 3,
              WebkitBoxOrient: 'vertical',
              overflow: 'hidden',
            }}
          >
            {g.whyReadIt}
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 4 }}>
            <span style={{ fontSize: 10, fontWeight: 700, color: palette.onSurfaceVariant }}>
              {g.category} • {g.issueCount} issues
            </span>
            <span style={{ fontSize: 10, fontWeight: 900, color: palette.primary }}>
              {pinned ? 'IN MY GUIDES' : '+ ADD RUN'}
            </span>
          </div>
        </div>
      </KomnibusCard>
    );
  };

  return (
    <div className="komnibus-page">
      <div className="komnibus-page-header">
        <KomnibusPageTitleBadge
          title="Guides"
          tag="DISCOVER"
          palette={palette}
          style={prefs.visualStyle}
        />
        <button
          type="button"
          className="komnibus-icon-btn"
          style={{ color: palette.onBackground }}
          onClick={() => setSpotlightIndex((i) => i + 1)}
          aria-label="Shuffle spotlight"
        >
          <RefreshCw size={18} />
        </button>
      </div>

      <div style={{ padding: '0 20px 8px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        <div className="komnibus-chip-row">
          <KomnibusChip
            label={`Discover Runs (${READING_GUIDES_CATALOG.length})`}
            icon={<Compass size={13} />}
            active={mode === 'DISCOVER'}
            palette={palette}
            onClick={() => setMode('DISCOVER')}
          />
          <KomnibusChip
            label={`My Guides (${prefs.pinnedGuideIds.length})`}
            active={mode === 'MY'}
            palette={palette}
            onClick={() => setMode('MY')}
          />
        </div>

        <div
          className="komnibus-search-box"
          style={{
            backgroundColor: palette.surface,
            border: `1.2px solid ${palette.isDark ? palette.outline : '#101218'}`,
          }}
        >
          <Search size={18} color={palette.onSurfaceVariant} />
          <input
            className="komnibus-search-input"
            placeholder="Search Doomsday, Hickman, Batman, Supergirl, noir..."
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            style={{ color: palette.onBackground }}
          />
        </div>
      </div>

      <div className="komnibus-scroll" style={{ paddingTop: 6 }}>
        {mode === 'DISCOVER' && (
          <div
            className="komnibus-hero-card"
            style={{
              background: `linear-gradient(125deg, #0B1510 0%, #101828 45%, ${spotlight.accentHex} 100%)`,
              border: '1.5px solid rgba(16,18,24,0.65)',
              color: '#fff',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
              <span
                style={{
                  fontSize: 10,
                  fontWeight: 900,
                  padding: '4px 8px',
                  borderRadius: 4,
                  backgroundColor: '#FFCC00',
                  color: '#101218',
                }}
              >
                {spotlight.badgeText}
              </span>
              <span
                style={{
                  fontSize: 10,
                  fontWeight: 900,
                  padding: '4px 8px',
                  borderRadius: 4,
                  backgroundColor: spotlight.accentHex,
                  color: '#fff',
                }}
              >
                {spotlight.publisher} • {spotlight.category.toUpperCase()}
              </span>
              <button
                type="button"
                onClick={() => setSpotlightIndex((i) => i + 1)}
                style={{
                  marginLeft: 'auto',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 5,
                  border: 'none',
                  borderRadius: 999,
                  backgroundColor: 'rgba(255,255,255,0.18)',
                  color: '#fff',
                  padding: '5px 10px',
                  fontSize: 10,
                  fontWeight: 900,
                  cursor: 'pointer',
                }}
              >
                <Shuffle size={12} /> NEXT
              </button>
            </div>

            <div style={{ display: 'flex', gap: 14, alignItems: 'flex-start' }}>
              <div
                style={{
                  width: 82,
                  height: 118,
                  borderRadius: 10,
                  backgroundColor: 'rgba(0,0,0,0.35)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  flexShrink: 0,
                }}
              >
                <Sparkles size={28} color="#fff" />
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                <div style={{ fontSize: 19, fontWeight: 900, lineHeight: 1.2 }}>{spotlight.title}</div>
                <div style={{ fontSize: 12, fontWeight: 800, color: '#FFCC00' }}>
                  {spotlight.yearRange} • {spotlight.issueCount} key issues
                </div>
                <div style={{ fontSize: 13.5, opacity: 0.9, lineHeight: 1.38 }}>{spotlight.subtitle}</div>
              </div>
            </div>

            <div
              style={{
                backgroundColor: 'rgba(255,255,255,0.1)',
                borderRadius: 10,
                padding: 12,
                display: 'flex',
                flexDirection: 'column',
                gap: 4,
              }}
            >
              <div style={{ fontSize: 10, fontWeight: 900, color: '#FFCC00' }}>
                WHY YOU SHOULD READ IT
              </div>
              <div style={{ fontSize: 12.5, lineHeight: 1.4, opacity: 0.92 }}>
                {spotlight.whyReadIt}
              </div>
            </div>

            <button
              type="button"
              onClick={() => {
                if (!prefs.pinnedGuideIds.includes(spotlight.id)) {
                  togglePinnedGuide(spotlight.id);
                }
                onToast(`Added "${spotlight.title}" to My Guides!`);
              }}
              style={{
                border: 'none',
                borderRadius: 8,
                backgroundColor: '#E62429',
                color: '#fff',
                padding: '12px 16px',
                fontSize: 12,
                fontWeight: 900,
                letterSpacing: 0.6,
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                gap: 6,
                cursor: 'pointer',
              }}
            >
              <Plus size={16} strokeWidth={3} />
              {prefs.pinnedGuideIds.includes(spotlight.id)
                ? 'IN MY GUIDES'
                : 'ADD TO MY GUIDES & START'}
            </button>
          </div>
        )}

        {mode === 'MY' && visibleGuides.length > 0 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            {visibleGuides.map((g) => (
              <KomnibusCard key={g.id} palette={palette} style={prefs.visualStyle} padding="14px">
                <div style={{ fontWeight: 900, fontSize: 15, color: palette.onBackground }}>{g.title}</div>
                <div style={{ fontSize: 11.5, color: palette.onSurfaceVariant, marginBottom: 10 }}>
                  {g.publisher} • {g.yearRange}
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                  {g.steps.map((step, idx) => {
                    const key = `${g.id}_${idx}`;
                    const done = prefs.completedGuideSteps.includes(key);
                    return (
                      <label
                        key={key}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          gap: 8,
                          fontSize: 13,
                          color: done ? palette.onSurfaceVariant : palette.onBackground,
                          textDecoration: done ? 'line-through' : 'none',
                        }}
                      >
                        <input
                          type="checkbox"
                          checked={done}
                          onChange={() => toggleGuideStep(key)}
                        />
                        {step}
                      </label>
                    );
                  })}
                </div>
              </KomnibusCard>
            ))}
          </div>
        )}

        {mode === 'DISCOVER' && (
          <>
            <KomnibusSectionHeader
              title="Read Before The Movie"
              palette={palette}
              style={prefs.visualStyle}
            />
            <div className="komnibus-hstrip">{movieGuides.map(renderStripCard)}</div>

            <KomnibusSectionHeader
              title="Browse Runs By Vibe"
              palette={palette}
              style={prefs.visualStyle}
            />
            <div className="komnibus-chip-row">
              {GUIDE_VIBES.map((v) => (
                <KomnibusChip
                  key={v}
                  label={v}
                  active={selectedVibe === v}
                  palette={palette}
                  onClick={() => setSelectedVibe(v)}
                />
              ))}
            </div>
            <div className="komnibus-hstrip">{visibleGuides.map(renderStripCard)}</div>
          </>
        )}
      </div>

      <KomnibusFab
        palette={palette}
        onClick={() => setSpotlightIndex((i) => i + 1)}
        ariaLabel="Shuffle reading guide"
      />
    </div>
  );
};
