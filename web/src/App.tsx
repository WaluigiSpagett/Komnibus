import React, { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Calendar,
  Compass,
  Home,
  Library,
  Puzzle,
  X,
} from 'lucide-react';
import type { AppTab, Entry, ThemeColorMode, WeeklyPullItem, Work } from './core/models';
import {
  fetchAllEntries,
  fetchAllThumbnails,
  fetchAllWorks,
  getFileBlob,
  requestPersistentStorage,
} from './core/db';
import { fetchWeeklyPullList } from './core/pullListService';
import { PreferencesProvider, usePreferences } from './core/preferences';
import { DARK_PALETTES, LIGHT_PALETTES, resolvePalette } from './theme/palettes';
import { ComicPaperBackdrop } from './theme/KomnibusChrome';
import { HomePage } from './pages/HomePage';
import { LibraryPage } from './pages/LibraryPage';
import { PullListPage } from './pages/PullListPage';
import { GuidesPage } from './pages/GuidesPage';
import { SourcesPage } from './pages/SourcesPage';
import {
  LocalCbzPageSource,
  LocalPdfPageSource,
  type ComicPageSource,
} from './reader/archivePageSource';
import { ReaderView } from './reader/ReaderView';
import { syncAllPartiesOnOpen } from './notes/githubNotesTransport';
import { NotesPartySheet } from './notes/NotesPartySheet';
import { CrossDeviceSyncSheet } from './sync/CrossDeviceSyncSheet';

const NAV_ITEMS: { id: AppTab; label: string; icon: React.ComponentType<{ size?: number; strokeWidth?: number }> }[] = [
  { id: 'home', label: 'Home', icon: Home },
  { id: 'library', label: 'Library', icon: Library },
  { id: 'pulllist', label: 'Pull List', icon: Calendar },
  { id: 'guides', label: 'Guides', icon: Compass },
  { id: 'sources', label: 'Sources', icon: Puzzle },
];

function initialTabFromUrl(): AppTab {
  try {
    const t = new URLSearchParams(window.location.search).get('tab');
    if (t === 'home' || t === 'library' || t === 'pulllist' || t === 'guides' || t === 'sources') {
      return t;
    }
  } catch {
    // ignore
  }
  return 'home';
}

const KomnibusShell: React.FC = () => {
  const { prefs, updatePrefs } = usePreferences();
  const [activeTab, setActiveTab] = useState<AppTab>(initialTabFromUrl);
  const [isWide, setIsWide] = useState(() => window.innerWidth >= 720);

  const [works, setWorks] = useState<Work[]>([]);
  const [entries, setEntries] = useState<Entry[]>([]);
  const [thumbnails, setThumbnails] = useState<Record<string, string>>({});
  const [pullItems, setPullItems] = useState<WeeklyPullItem[]>([]);

  const [showThemePicker, setShowThemePicker] = useState(false);
  const [showNotesParty, setShowNotesParty] = useState(false);
  const [showSyncSettings, setShowSyncSettings] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  const [readerState, setReaderState] = useState<{
    work: Work;
    entry: Entry;
    source: ComicPageSource;
  } | null>(null);

  const showToast = useCallback((msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast((curr) => (curr === msg ? null : curr)), 3200);
  }, []);

  const refreshLibrary = useCallback(async () => {
    const [w, e, t] = await Promise.all([
      fetchAllWorks(),
      fetchAllEntries(),
      fetchAllThumbnails(),
    ]);
    setWorks(w);
    setEntries(e);
    setThumbnails(t);
  }, []);

  const refreshPullList = useCallback(async () => {
    const res = await fetchWeeklyPullList();
    setPullItems(res.items);
  }, []);

  useEffect(() => {
    const onResize = () => setIsWide(window.innerWidth >= 720);
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  useEffect(() => {
    void requestPersistentStorage();
    void refreshLibrary();
    void refreshPullList();
    // Auto-sync Notes Party on app open
    void syncAllPartiesOnOpen().then((res) => {
      if (prefs.partyAlertsEnabled && res.newNotesCount > 0) {
        showToast(`${res.newNotesCount} new spoiler-free party note(s) arrived!`);
      }
    });
  }, []);

  const systemDark = useMemo(
    () => typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)').matches,
    []
  );
  const isDark =
    prefs.themeMode === 'DARK' || (prefs.themeMode === 'SYSTEM' && systemDark);
  const palette = resolvePalette(
    isDark,
    prefs.lightPaletteId,
    prefs.darkPaletteId,
    prefs.eInkModeEnabled
  );

  // Keep iOS status bar theme-color synced with active palette
  useEffect(() => {
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', palette.background);
    document.body.style.backgroundColor = palette.background;
  }, [palette.background]);

  const openLocalEntry = async (work: Work, entry: Entry) => {
    if (!entry.localFileKey) return;
    const blob = await getFileBlob(entry.localFileKey);
    if (!blob) {
      showToast('Comic file missing from local IndexedDB storage.');
      return;
    }
    try {
      const source =
        entry.fileType === 'pdf'
          ? await LocalPdfPageSource.open(blob, entry.externalKey)
          : new LocalCbzPageSource(new Uint8Array(await blob.arrayBuffer()), entry.externalKey);
      setReaderState({ work, entry, source });
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Unable to open comic file.');
    }
  };

  return (
    <div className="komnibus-app-shell" style={{ color: palette.onBackground }}>
      <ComicPaperBackdrop
        palette={palette}
        style={prefs.visualStyle}
        eInkMode={prefs.eInkModeEnabled}
      />

      {isWide && (
        <nav
          className="komnibus-rail"
          style={{
            backgroundColor: palette.isDark ? '#0B0F17' : '#FFFFFF',
          }}
        >
          {NAV_ITEMS.map(({ id, label, icon: Icon }) => {
            const active = activeTab === id;
            return (
              <button
                key={id}
                type="button"
                className="komnibus-rail-btn"
                onClick={() => setActiveTab(id)}
              >
                <div
                  className="komnibus-rail-pill"
                  style={{
                    backgroundColor: active ? palette.primary : 'transparent',
                    color: active ? palette.onPrimary : palette.onSurfaceVariant,
                  }}
                >
                  <Icon size={20} strokeWidth={2.3} />
                </div>
                <span
                  className="komnibus-rail-label"
                  style={{
                    color: active ? palette.primary : palette.onSurfaceVariant,
                  }}
                >
                  {label}
                </span>
              </button>
            );
          })}
        </nav>
      )}

      <main className="komnibus-main-content">
        {activeTab === 'home' && (
          <HomePage
            palette={palette}
            works={works}
            entries={entries}
            thumbnails={thumbnails}
            pullItems={pullItems}
            onNavigate={setActiveTab}
            onOpenWork={(w) => {
              const first = entries.find((e) => e.workId === w.id);
              if (first) void openLocalEntry(w, first);
              else setActiveTab('library');
            }}
            onOpenThemePicker={() => setShowThemePicker(true)}
            onOpenNotesParty={() => setShowNotesParty(true)}
            onOpenSyncSettings={() => setShowSyncSettings(true)}
          />
        )}
        {activeTab === 'library' && (
          <LibraryPage
            palette={palette}
            works={works}
            entries={entries}
            thumbnails={thumbnails}
            isWide={isWide}
            onNavigate={setActiveTab}
            onOpenEntry={(w, e) => void openLocalEntry(w, e)}
            onRefreshLibrary={() => void refreshLibrary()}
          />
        )}
        {activeTab === 'pulllist' && (
          <PullListPage
            palette={palette}
            items={pullItems}
            onRefresh={() => void refreshPullList()}
          />
        )}
        {activeTab === 'guides' && <GuidesPage palette={palette} onToast={showToast} />}
        {activeTab === 'sources' && (
          <SourcesPage
            palette={palette}
            onRefreshLibrary={() => void refreshLibrary()}
            onOpenReader={(work, entry, source) => setReaderState({ work, entry, source })}
            onToast={showToast}
          />
        )}
      </main>

      {!isWide && (
        <nav
          className="komnibus-bottom-nav"
          style={{ backgroundColor: palette.isDark ? '#0B0F17' : '#FFFFFF' }}
        >
          {NAV_ITEMS.map(({ id, label, icon: Icon }) => {
            const active = activeTab === id;
            return (
              <button
                key={id}
                type="button"
                className="komnibus-rail-btn"
                onClick={() => setActiveTab(id)}
              >
                <Icon
                  size={20}
                  strokeWidth={2.3}
                />
                <span
                  className="komnibus-rail-label"
                  style={{ color: active ? palette.primary : palette.onSurfaceVariant }}
                >
                  {label}
                </span>
              </button>
            );
          })}
        </nav>
      )}

      {/* Theme Picker Modal */}
      {showThemePicker && (
        <div className="komnibus-modal-backdrop" onClick={() => setShowThemePicker(false)}>
          <div
            className="komnibus-modal"
            style={{ backgroundColor: palette.surface, color: palette.onBackground }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="komnibus-modal-header">
              <span style={{ fontWeight: 900, fontSize: 16 }}>Theme & Hero Palette</span>
              <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={() => setShowThemePicker(false)}>
                <X size={18} />
              </button>
            </div>
            <div className="komnibus-modal-body">
              <div style={{ display: 'flex', gap: 8 }}>
                {(['DARK', 'LIGHT', 'SYSTEM'] as ThemeColorMode[]).map((m) => (
                  <button
                    key={m}
                    type="button"
                    className="komnibus-chip"
                    style={{
                      flex: 1,
                      justifyContent: 'center',
                      backgroundColor: prefs.themeMode === m ? palette.primary : palette.elevated,
                      color: prefs.themeMode === m ? palette.onPrimary : palette.onBackground,
                    }}
                    onClick={() => updatePrefs({ themeMode: m })}
                  >
                    {m}
                  </button>
                ))}
              </div>
              <label style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13.5, fontWeight: 700 }}>
                E-Ink High-Contrast Mode
                <input
                  type="checkbox"
                  checked={prefs.eInkModeEnabled}
                  onChange={(e) => updatePrefs({ eInkModeEnabled: e.target.checked })}
                />
              </label>
              <div style={{ fontSize: 11, fontWeight: 900, color: palette.onSurfaceVariant }}>
                {isDark ? 'DARK HERO PALETTES' : 'LIGHT HERO PALETTES'}
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {(isDark ? DARK_PALETTES : LIGHT_PALETTES).map((p) => {
                  const selected = (isDark ? prefs.darkPaletteId : prefs.lightPaletteId) === p.id;
                  return (
                    <button
                      key={p.id}
                      type="button"
                      className="komnibus-list-row"
                      style={{
                        backgroundColor: p.background,
                        color: p.onBackground,
                        border: `2px solid ${selected ? p.primary : p.outline}`,
                      }}
                      onClick={() =>
                        updatePrefs(isDark ? { darkPaletteId: p.id } : { lightPaletteId: p.id })
                      }
                    >
                      <span style={{ width: 18, height: 18, borderRadius: 999, backgroundColor: p.primary }} />
                      <div style={{ flex: 1 }}>
                        <div style={{ fontWeight: 800, fontSize: 13 }}>{p.displayName}</div>
                        <div style={{ fontSize: 10.5, opacity: 0.75 }}>{p.subtitle}</div>
                      </div>
                      <span style={{ fontSize: 10, fontWeight: 900, color: p.secondary }}>{p.issueTag}</span>
                    </button>
                  );
                })}
              </div>
            </div>
          </div>
        </div>
      )}

      {showNotesParty && (
        <NotesPartySheet
          palette={palette}
          onClose={() => setShowNotesParty(false)}
          onToast={showToast}
        />
      )}

      {showSyncSettings && (
        <CrossDeviceSyncSheet
          palette={palette}
          onClose={() => setShowSyncSettings(false)}
          onToast={showToast}
        />
      )}

      {readerState && (
        <ReaderView
          work={readerState.work}
          entry={readerState.entry}
          source={readerState.source}
          palette={palette}
          onClose={() => {
            readerState.source.dispose();
            setReaderState(null);
            void refreshLibrary();
          }}
        />
      )}

      {toast && (
        <div
          className="komnibus-toast"
          style={{ backgroundColor: palette.primary, color: palette.onPrimary }}
        >
          {toast}
        </div>
      )}
    </div>
  );
};

export const App: React.FC = () => (
  <PreferencesProvider>
    <KomnibusShell />
  </PreferencesProvider>
);
export default App;
