/**
 * @komnibus/ext-sdk — TypeScript definitions for sandboxed Komnibus QuickJS plugins.
 *
 * Plugins run inside an isolated QuickJS runtime (32 MB memory cap, zero OS/FS access)
 * and interact with the host solely through the four injected bridge functions below.
 */

export type KomnibusFormat = "WESTERN_COMIC" | "MANGA" | "WEBTOON";
export type KomnibusEntryType =
  | "ISSUE"
  | "ANNUAL"
  | "SPECIAL"
  | "ONE_SHOT"
  | "CHAPTER"
  | "VOLUME"
  | "EPISODE";

export interface KomnibusPluginManifest {
  id: string;
  name: string;
  language?: string;
  formats?: KomnibusFormat[];
  supportsLatest?: boolean;
}

export interface KomnibusWorkStub {
  sourceKey: string;
  title: string;
  coverUrl?: string | null;
  format?: KomnibusFormat;
}

export interface KomnibusPagedWorks {
  items: KomnibusWorkStub[];
  hasNextPage: boolean;
}

export interface KomnibusWorkDetails {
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
  format?: KomnibusFormat;
}

export interface KomnibusEntryStub {
  sourceKey: string;
  title: string;
  number?: number | null;
  type?: KomnibusEntryType;
  scanlatorOrImprint?: string | null;
  publishedAtEpochMs?: number | null;
}

export interface KomnibusPageSource {
  index: number;
  imageUrl: string;
  headers?: Record<string, string>;
}

export interface KomnibusHttpResponse {
  status: number;
  body: string;
  finalUrl: string;
}

export interface KomnibusDomNode {
  text: string;
  html: string;
  attrs: Record<string, string>;
}

export interface KomnibusPlugin {
  manifest: KomnibusPluginManifest;
  getPopular(page: number): KomnibusPagedWorks | string;
  getLatest(page: number): KomnibusPagedWorks | string;
  search(query: string, page: number): KomnibusPagedWorks | string;
  getWorkDetails(workKey: string): KomnibusWorkDetails | string;
  getEntries(workKey: string): KomnibusEntryStub[] | string;
  getPageList(entryKey: string): KomnibusPageSource[] | string;
}

declare global {
  /** Execute a sandboxed HTTP/HTTPS GET request; returns JSON-encoded KomnibusHttpResponse. */
  function hostHttpGet(url: string, headersJson?: string): string;

  /** Parse HTML with native Kotlin Jsoup and return JSON-encoded KomnibusDomNode[]. */
  function hostHtmlSelect(html: string, cssSelector: string): string;

  /** Read a plugin-scoped key/value preference string. */
  function hostStorageGet(key: string): string;

  /** Write a plugin-scoped key/value preference string. */
  function hostStorageSet(key: string, value: string): boolean;

  // eslint-disable-next-line no-var
  var komnibusPlugin: KomnibusPlugin;
}
