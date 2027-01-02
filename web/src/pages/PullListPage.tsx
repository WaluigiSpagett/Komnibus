import React, { useMemo, useState } from 'react';
import { Bell, Bookmark, BookOpen, RefreshCw, Search } from 'lucide-react';
import type { KomnibusPaletteSpec, WeeklyPullItem } from '../core/models';
import { usePreferences } from '../core/preferences';
import {
  KomnibusChip,
  KomnibusFab,
  KomnibusPageTitleBadge,
  KomnibusSectionHeader,
} from '../theme/KomnibusChrome';

interface PullListPageProps {
  palette: KomnibusPaletteSpec;
  items: WeeklyPullItem[];
  onRefresh: () => void;
}

const FILTER_CHIPS = ['All Year', 'This Week', 'Next Week', 'Comics', 'Manga', 'My Pulls', 'Alerts'] as const;
const MONTH_CHIPS = ['All Months', 'Jan 2027', 'Feb 2027', 'Mar 2027', 'Apr 2027'] as const;

export const PullListPage: React.FC<PullListPageProps> = ({ palette, items, onRefresh }) => {
  const { prefs, togglePulledItem, toggleAlertItem } = usePreferences();
  const [tab, setTab] = useState<'CALENDAR' | 'FOLLOWING'>('CALENDAR');
  const [query, setQuery] = useState('');
  const [filterChip, setFilterChip] = useState<string>('All Year');
  const [monthChip, setMonthChip] = useState<string>('All Months');

  const filtered = useMemo(() => {
    return items.filter((item) => {
      if (tab === 'FOLLOWING' && !prefs.pulledItemIds.includes(item.id)) return false;
      if (query.trim() && !`${item.title} ${item.publisher}`.toLowerCase().includes(query.toLowerCase())) {
        return false;
      }
      if (filterChip === 'Comics' && item.format === 'MANGA') return false;
      if (filterChip === 'Manga' && item.format !== 'MANGA') return false;
      if (filterChip === 'My Pulls' && !prefs.pulledItemIds.includes(item.id)) return false;
      if (filterChip === 'Alerts' && !prefs.alertItemIds.includes(item.id)) return false;
      return true;
    });
  }, [items, tab, query, filterChip, prefs.pulledItemIds, prefs.alertItemIds]);

  const grouped = useMemo(() => {
    const map = new Map<string, WeeklyPullItem[]>();
    for (const item of filtered) {
      const list = map.get(item.releaseDate) ?? [];
      list.push(item);
      map.set(item.releaseDate, list);
    }
    return Array.from(map.entries()).sort(([a], [b]) => a.localeCompare(b));
  }, [filtered]);

  return (
    <div className="komnibus-page">
      <div className="komnibus-page-header">
        <KomnibusPageTitleBadge
          title="Pull List"
          tag="WEEKLY"
          palette={palette}
          style={prefs.visualStyle}
        />
        <div className="komnibus-header-actions">
          <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} aria-label="Alerts">
            <Bell size={20} />
          </button>
          <button
            type="button"
            className="komnibus-icon-btn"
            style={{ color: palette.onBackground }}
            onClick={onRefresh}
            aria-label="Refresh pull list"
          >
            <RefreshCw size={20} />
          </button>
        </div>
      </div>

      <div style={{ padding: '0 20px 8px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        <div className="komnibus-chip-row">
          <KomnibusChip
            label={`Calendar (${items.length})`}
            active={tab === 'CALENDAR'}
            palette={palette}
            onClick={() => setTab('CALENDAR')}
          />
          <KomnibusChip
            label={`Following (${prefs.pulledItemIds.length})`}
            active={tab === 'FOLLOWING'}
            palette={palette}
            onClick={() => setTab('FOLLOWING')}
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
            placeholder="Search upcoming comics, manga, DC, Marvel..."
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            style={{ color: palette.onBackground }}
          />
        </div>

        <div className="komnibus-chip-row">
          {FILTER_CHIPS.map((c) => (
            <KomnibusChip
              key={c}
              label={c}
              active={filterChip === c}
              palette={palette}
              onClick={() => setFilterChip(c)}
            />
          ))}
        </div>

        <div className="komnibus-chip-row">
          {MONTH_CHIPS.map((m) => (
            <KomnibusChip
              key={m}
              label={m}
              active={monthChip === m}
              palette={palette}
              onClick={() => setMonthChip(m)}
            />
          ))}
        </div>
      </div>

      <div className="komnibus-scroll" style={{ paddingTop: 6 }}>
        {grouped.length === 0 ? (
          <div style={{ textAlign: 'center', color: palette.onSurfaceVariant, padding: 36, fontSize: 13 }}>
            No matching releases found.
          </div>
        ) : (
          grouped.map(([date, list]) => (
            <div key={date} style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <KomnibusSectionHeader
                title={`${date} (${list.length})`}
                palette={palette}
                style={prefs.visualStyle}
              />
              {list.map((item) => {
                const pulled = prefs.pulledItemIds.includes(item.id);
                const alerted = prefs.alertItemIds.includes(item.id);
                return (
                  <div
                    key={item.id}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 12,
                      padding: '10px 12px',
                      backgroundColor: palette.surface,
                      borderRadius: 10,
                      border: `1px solid ${palette.outline}44`,
                    }}
                  >
                    {item.coverUrl ? (
                      <img
                        src={item.coverUrl}
                        alt={item.title}
                        style={{ width: 44, height: 66, objectFit: 'cover', borderRadius: 6 }}
                        loading="lazy"
                      />
                    ) : (
                      <div
                        style={{
                          width: 44,
                          height: 66,
                          borderRadius: 6,
                          backgroundColor: palette.elevated,
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          color: palette.onSurfaceVariant,
                        }}
                      >
                        <BookOpen size={18} />
                      </div>
                    )}
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontWeight: 800, fontSize: 14, color: palette.onBackground }}>
                        {item.title}
                      </div>
                      <div style={{ fontSize: 11.5, color: palette.onSurfaceVariant }}>
                        {item.publisher} • {item.releaseDate}
                      </div>
                    </div>
                    <button
                      type="button"
                      className="komnibus-icon-btn"
                      style={{ color: alerted ? palette.primary : palette.onSurfaceVariant }}
                      onClick={() => toggleAlertItem(item.id)}
                      aria-label="Toggle alert"
                    >
                      <Bell size={18} fill={alerted ? palette.primary : 'none'} />
                    </button>
                    <button
                      type="button"
                      className="komnibus-icon-btn"
                      style={{ color: pulled ? palette.primary : palette.onSurfaceVariant }}
                      onClick={() => togglePulledItem(item.id)}
                      aria-label="Toggle pull"
                    >
                      <Bookmark size={18} fill={pulled ? palette.primary : 'none'} />
                    </button>
                  </div>
                );
              })}
            </div>
          ))
        )}
      </div>

      <KomnibusFab palette={palette} onClick={onRefresh} ariaLabel="Refresh pull list" />
    </div>
  );
};
