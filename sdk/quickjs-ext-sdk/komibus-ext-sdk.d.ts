/**
 * @komibus/ext-sdk — TypeScript definitions for sandboxed Komibus QuickJS plugins.
 *
 * Plugins run inside an isolated QuickJS runtime (32 MB memory cap, zero OS/FS access)
 * and interact with the host solely through the four injected bridge functions below.
 */

export type KomibusFormat = "WESTERN_COMIC" | "MANGA" | "WEBTOON";
export type KomibusEntryType =
  | "ISSUE"
  | "ANNUAL"
  | "SPECIAL"
  | "ONE_SHOT"
  | "CHAPTER"
  | "VOLUME"
  | "EPISODE";

export interface KomibusPluginManifest {
  id: string;
  name: string;
  language?: string;
  formats?: KomibusFormat[];
  supportsLatest?: boolean;
}

export interface KomibusWorkStub {
  sourceKey: string;
  title: string;
  coverUrl?: string | null;
  format?: KomibusFormat;
}

export interface KomibusPagedWorks {
  items: KomibusWorkStub[];
  hasNextPage: boolean;
}

export interface KomibusWorkDetails {
  sourceKey: string;
  title: string;
  coverUrl?: string | null;
  summary?: string | null;
  publisher?: string | null;
  startYear?: number | null;
  authors?: string[];
  artists?: string[];
  characters?: string[];
  genres?: string[];
  format?: KomibusFormat;
}

export interface KomibusEntryStub {
  sourceKey: string;
  title: string;
  number?: number | null;
  type?: KomibusEntryType;
  scanlatorOrImprint?: string | null;
  publishedAtEpochMs?: number | null;
}

export interface KomibusPageSource {
  index: number;
  imageUrl: string;
  headers?: Record<string, string>;
}

export interface KomibusHttpResponse {
  status: number;
  body: string;
  finalUrl: string;
}

export interface KomibusDomNode {
  text: string;
  html: string;
  attrs: Record<string, string>;
}

export interface KomibusPlugin {
  manifest: KomibusPluginManifest;
  getPopular(page: number): KomibusPagedWorks | string;
  getLatest(page: number): KomibusPagedWorks | string;
  search(query: string, page: number): KomibusPagedWorks | string;
  getWorkDetails(workKey: string): KomibusWorkDetails | string;
  getEntries(workKey: string): KomibusEntryStub[] | string;
  getPageList(entryKey: string): KomibusPageSource[] | string;
}

declare global {
  /** Execute a sandboxed HTTP/HTTPS GET request; returns JSON-encoded KomibusHttpResponse. */
  function hostHttpGet(url: string, headersJson?: string): string;

  /** Parse HTML with native Kotlin Jsoup and return JSON-encoded KomibusDomNode[]. */
  function hostHtmlSelect(html: string, cssSelector: string): string;

  /** Read a plugin-scoped key/value preference string. */
  function hostStorageGet(key: string): string;

  /** Write a plugin-scoped key/value preference string. */
  function hostStorageSet(key: string, value: string): boolean;

  // eslint-disable-next-line no-var
  var komibusPlugin: KomibusPlugin;
}
