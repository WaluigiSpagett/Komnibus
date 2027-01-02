export type AppTab = 'home' | 'library' | 'pulllist' | 'guides' | 'sources';

export type ComicFormat = 'WESTERN_COMIC' | 'MANGA' | 'WEBTOON';

export type EntryType = 'ISSUE' | 'CHAPTER' | 'VOLUME' | 'OMNIBUS';

export type ReadingStatus =
  | 'NONE'
  | 'READING'
  | 'COMPLETED'
  | 'PLAN_TO_READ'
  | 'ON_HOLD'
  | 'DROPPED';

export type ReadingMode =
  | 'SINGLE_PAGE_LTR'
  | 'SINGLE_PAGE_RTL'
  | 'TWO_PAGE_SPREAD_LTR'
  | 'TWO_PAGE_SPREAD_RTL'
  | 'WEBTOON_VERTICAL'
  | 'SMART_PANEL_LTR'
  | 'SMART_PANEL_RTL';

export type StickyNoteVisibilityMode = 'FULL_STICKIES' | 'PINS_ONLY' | 'HIDDEN';

export type ThemeColorMode = 'DARK' | 'LIGHT' | 'SYSTEM';

export type AppVisualStyle = 'COMIC_HERO' | 'CLEAN_MATERIAL';

export type ReaderColorFilter = 'NORMAL' | 'SEPIA' | 'GRAYSCALE' | 'INVERT' | 'BLUE_LIGHT';

export function isReadingModeRtl(mode: ReadingMode): boolean {
  return mode === 'SINGLE_PAGE_RTL' || mode === 'TWO_PAGE_SPREAD_RTL' || mode === 'SMART_PANEL_RTL';
}

export function isReadingModeSmartPanel(mode: ReadingMode): boolean {
  return mode === 'SMART_PANEL_LTR' || mode === 'SMART_PANEL_RTL';
}

export const READING_MODE_LABELS: Record<ReadingMode, string> = {
  SINGLE_PAGE_LTR: 'Single Page (LTR)',
  SINGLE_PAGE_RTL: 'Manga (RTL)',
  TWO_PAGE_SPREAD_LTR: 'Two-Page Spread (LTR)',
  TWO_PAGE_SPREAD_RTL: 'Two-Page Spread (RTL)',
  WEBTOON_VERTICAL: 'Webtoon Vertical',
  SMART_PANEL_LTR: 'Smart Panel (LTR)',
  SMART_PANEL_RTL: 'Smart Panel (RTL)',
};

export interface Work {
  id: string;
  sourceId: string;
  externalKey: string;
  title: string;
  format: ComicFormat;
  coverUrl?: string | null;
  publisher?: string | null;
  year?: number | null;
  synopsis?: string | null;
  inLibrary: boolean;
  localFileKey?: string | null;
  fileType?: 'cbz' | 'pdf' | 'folder' | 'remote' | null;
  updatedAtEpochMs?: number;
}

export interface Entry {
  id: string;
  workId: string;
  externalKey: string;
  title: string;
  number: number;
  type: EntryType;
  pageCount: number;
  lastPageRead: number;
  isRead: boolean;
  updatedAtEpochMs: number;
  localFileKey?: string | null;
  fileType?: 'cbz' | 'pdf' | 'folder' | 'remote' | null;
}

export interface InkPoint {
  x: number;
  y: number;
  p?: number;
}

export interface InkStroke {
  colorHex: string;
  width: number;
  points: InkPoint[];
}

export interface PageNote {
  id: string;
  canonicalIssueKey: string;
  authorId: string;
  authorName: string;
  pageIndex: number;
  pageVisualHash?: string | null; // decimal or hex string for JSON safety across 64-bit dHash
  xNorm: number;
  yNorm: number;
  text: string;
  colorHex: string;
  strokes?: InkStroke[];
  createdAtEpochMs: number;
  updatedAtEpochMs: number;
}

export interface NoteReply {
  id: string;
  noteId: string;
  authorId: string;
  authorName: string;
  text: string;
  createdAtEpochMs: number;
}

export interface NotesParty {
  partyId: string;
  name: string;
  repoOwner: string;
  repoName: string;
  githubToken: string;
  authorId: string;
  authorName: string;
  joinedAtEpochMs: number;
}

export interface PartyMemberProgress {
  authorId: string;
  authorName: string;
  canonicalIssueKey: string;
  issueTitle: string;
  pageIndex: number;
  pageCount: number;
  updatedAtEpochMs: number;
}

export interface PanelBox {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

export interface SmartPanelStop {
  kind: 'overview' | 'panel';
  box: PanelBox;
}

export interface SelfHostedServerConfig {
  id: string;
  name: string;
  kind: 'Komga' | 'Kavita' | 'OPDS';
  baseUrl: string;
  username: string;
  token?: string;
}

export interface CuratedGuide {
  id: string;
  title: string;
  publisher: string;
  badgeText: string;
  category: string;
  vibeCategory: string;
  yearRange: string;
  issueCount: number;
  subtitle: string;
  whyReadIt: string;
  accentHex: string;
  steps: string[];
}

export interface WeeklyPullItem {
  id: string;
  title: string;
  publisher: string;
  releaseDate: string;
  coverUrl?: string | null;
  format?: ComicFormat;
}

export interface KomnibusSyncSnapshot {
  works: Work[];
  entries: Entry[];
  customShelves: string[];
  pageBookmarks: Record<string, number[]>;
  workShelves?: Record<string, string[]>;
  workReadingStatuses?: Record<string, ReadingStatus>;
  completedGuideSteps?: string[];
  pulledItemIds?: string[];
  updatedAtEpochMs?: number;
}

export interface AutoSyncOffer {
  repo: string;
  token: string;
  subfolder: string;
}

export interface KomnibusPaletteSpec {
  id: string;
  displayName: string;
  subtitle: string;
  issueTag: string;
  background: string;
  surface: string;
  elevated: string;
  primary: string;
  onPrimary: string;
  secondary: string;
  onSecondary: string;
  onBackground: string;
  onSurfaceVariant: string;
  outline: string;
  isDark: boolean;
}
