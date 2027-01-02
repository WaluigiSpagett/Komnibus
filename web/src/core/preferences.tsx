import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import type {
  AppVisualStyle,
  ReaderColorFilter,
  ReadingMode,
  ReadingStatus,
  SelfHostedServerConfig,
  StickyNoteVisibilityMode,
  ThemeColorMode,
} from './models';

export interface PreferencesState {
  crispInkShaderEnabled: boolean;
  panelAiUpscaleEnabled: boolean;
  incognitoMode: boolean;
  themeMode: ThemeColorMode;
  lightPaletteId: string;
  darkPaletteId: string;
  visualStyle: AppVisualStyle;
  eInkModeEnabled: boolean;
  defaultReadingMode: ReadingMode;
  readerColorFilter: ReaderColorFilter;
  stickyNoteVisibilityMode: StickyNoteVisibilityMode;
  customShelves: string[];
  lockedShelves: string[];
  workShelves: Record<string, string[]>;
  workReadingStatuses: Record<string, ReadingStatus>;
  pageBookmarks: Record<string, number[]>;
  completedGuideSteps: string[];
  pinnedGuideIds: string[];
  pulledItemIds: string[];
  alertItemIds: string[];
  selfHostedServers: SelfHostedServerConfig[];
  suwayomiBaseUrl: string;
  githubSyncRepo: string;
  githubSyncToken: string;
  githubSyncSubfolder: string;
  githubSyncAutoEnabled: boolean;
  githubSyncLastAtEpochMs: number;
  partyAlertsEnabled: boolean;
  authorId: string;
  authorName: string;
}

const STORAGE_KEY = 'komnibus_prefs_v1';

function randomAuthorId(): string {
  return `web_${Math.random().toString(36).slice(2, 10)}`;
}

export function defaultPreferences(): PreferencesState {
  return {
    crispInkShaderEnabled: false,
    panelAiUpscaleEnabled: false,
    incognitoMode: false,
    themeMode: 'DARK',
    lightPaletteId: 'FOUR_COLOR_CLASSIC',
    darkPaletteId: 'CAPED_NOIR',
    visualStyle: 'COMIC_HERO',
    eInkModeEnabled: false,
    defaultReadingMode: 'SINGLE_PAGE_LTR',
    readerColorFilter: 'NORMAL',
    stickyNoteVisibilityMode: 'FULL_STICKIES',
    customShelves: ['Favorites', 'To Read'],
    lockedShelves: [],
    workShelves: {},
    workReadingStatuses: {},
    pageBookmarks: {},
    completedGuideSteps: [],
    pinnedGuideIds: [],
    pulledItemIds: [],
    alertItemIds: [],
    selfHostedServers: [],
    suwayomiBaseUrl: '',
    githubSyncRepo: '',
    githubSyncToken: '',
    githubSyncSubfolder: 'komnibus-sync',
    githubSyncAutoEnabled: false,
    githubSyncLastAtEpochMs: 0,
    partyAlertsEnabled: true,
    authorId: randomAuthorId(),
    authorName: 'Reader',
  };
}

function loadPreferences(): PreferencesState {
  const base = defaultPreferences();
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<PreferencesState>;
      Object.assign(base, parsed);
    }
  } catch {
    // ignore storage errors
  }
  // Support deterministic ?theme=light|dark query param for CI screenshot capture
  try {
    const params = new URLSearchParams(window.location.search);
    const themeParam = params.get('theme');
    if (themeParam === 'light') base.themeMode = 'LIGHT';
    if (themeParam === 'dark') base.themeMode = 'DARK';
  } catch {
    // ignore
  }
  return base;
}

interface PreferencesContextValue {
  prefs: PreferencesState;
  updatePrefs: (patch: Partial<PreferencesState>) => void;
  togglePulledItem: (id: string) => void;
  toggleAlertItem: (id: string) => void;
  togglePinnedGuide: (id: string) => void;
  toggleGuideStep: (stepKey: string) => void;
  toggleBookmark: (entryId: string, pageIndex: number) => void;
  toggleWorkShelf: (workId: string, shelf: string) => void;
  addCustomShelf: (name: string) => void;
  setWorkStatus: (workId: string, status: ReadingStatus) => void;
  saveGitHubSyncConfig: (repo: string, token: string, subfolder: string, autoEnabled: boolean) => void;
}

const PreferencesContext = createContext<PreferencesContextValue | null>(null);

export const PreferencesProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [prefs, setPrefs] = useState<PreferencesState>(loadPreferences);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(prefs));
    } catch {
      // ignore quota errors
    }
  }, [prefs]);

  const updatePrefs = useCallback((patch: Partial<PreferencesState>) => {
    setPrefs((prev) => ({ ...prev, ...patch }));
  }, []);

  const togglePulledItem = useCallback((id: string) => {
    setPrefs((prev) => {
      const exists = prev.pulledItemIds.includes(id);
      return {
        ...prev,
        pulledItemIds: exists
          ? prev.pulledItemIds.filter((x) => x !== id)
          : [...prev.pulledItemIds, id],
      };
    });
  }, []);

  const toggleAlertItem = useCallback((id: string) => {
    setPrefs((prev) => {
      const exists = prev.alertItemIds.includes(id);
      return {
        ...prev,
        alertItemIds: exists
          ? prev.alertItemIds.filter((x) => x !== id)
          : [...prev.alertItemIds, id],
      };
    });
  }, []);

  const togglePinnedGuide = useCallback((id: string) => {
    setPrefs((prev) => {
      const exists = prev.pinnedGuideIds.includes(id);
      return {
        ...prev,
        pinnedGuideIds: exists
          ? prev.pinnedGuideIds.filter((x) => x !== id)
          : [...prev.pinnedGuideIds, id],
      };
    });
  }, []);

  const toggleGuideStep = useCallback((stepKey: string) => {
    setPrefs((prev) => {
      const exists = prev.completedGuideSteps.includes(stepKey);
      return {
        ...prev,
        completedGuideSteps: exists
          ? prev.completedGuideSteps.filter((x) => x !== stepKey)
          : [...prev.completedGuideSteps, stepKey],
      };
    });
  }, []);

  const toggleBookmark = useCallback((entryId: string, pageIndex: number) => {
    setPrefs((prev) => {
      const curr = prev.pageBookmarks[entryId] ?? [];
      const next = curr.includes(pageIndex)
        ? curr.filter((p) => p !== pageIndex)
        : [...curr, pageIndex].sort((a, b) => a - b);
      return {
        ...prev,
        pageBookmarks: { ...prev.pageBookmarks, [entryId]: next },
      };
    });
  }, []);

  const toggleWorkShelf = useCallback((workId: string, shelf: string) => {
    setPrefs((prev) => {
      const curr = prev.workShelves[workId] ?? [];
      const next = curr.includes(shelf) ? curr.filter((s) => s !== shelf) : [...curr, shelf];
      return {
        ...prev,
        workShelves: { ...prev.workShelves, [workId]: next },
      };
    });
  }, []);

  const addCustomShelf = useCallback((name: string) => {
    const trimmed = name.trim();
    if (!trimmed) return;
    setPrefs((prev) => {
      if (prev.customShelves.includes(trimmed)) return prev;
      return { ...prev, customShelves: [...prev.customShelves, trimmed] };
    });
  }, []);

  const setWorkStatus = useCallback((workId: string, status: ReadingStatus) => {
    setPrefs((prev) => ({
      ...prev,
      workReadingStatuses: { ...prev.workReadingStatuses, [workId]: status },
    }));
  }, []);

  const saveGitHubSyncConfig = useCallback(
    (repo: string, token: string, subfolder: string, autoEnabled: boolean) => {
      setPrefs((prev) => ({
        ...prev,
        githubSyncRepo: repo.trim(),
        githubSyncToken: token.trim(),
        githubSyncSubfolder: subfolder.trim() || 'komnibus-sync',
        githubSyncAutoEnabled: autoEnabled,
      }));
    },
    []
  );

  return (
    <PreferencesContext.Provider
      value={{
        prefs,
        updatePrefs,
        togglePulledItem,
        toggleAlertItem,
        togglePinnedGuide,
        toggleGuideStep,
        toggleBookmark,
        toggleWorkShelf,
        addCustomShelf,
        setWorkStatus,
        saveGitHubSyncConfig,
      }}
    >
      {children}
    </PreferencesContext.Provider>
  );
};

export function usePreferences(): PreferencesContextValue {
  const ctx = useContext(PreferencesContext);
  if (!ctx) throw new Error('usePreferences must be used within PreferencesProvider');
  return ctx;
}
