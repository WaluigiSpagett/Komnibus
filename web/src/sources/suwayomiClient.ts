export interface SuwayomiExtension {
  pkgName: string;
  name: string;
  lang: string;
  versionName: string;
  versionCode: number;
  iconUrl?: string | null;
  repo?: string | null;
  isInstalled: boolean;
  isObsolete: boolean;
  hasUpdate: boolean;
}

export interface SuwayomiSource {
  id: string;
  name: string;
  lang: string;
  iconUrl?: string | null;
  isConfigurable: boolean;
  supportsLatest: boolean;
}

export interface SuwayomiManga {
  id: number;
  title: string;
  thumbnailUrl?: string | null;
  sourceId?: string | null;
  description?: string | null;
  author?: string | null;
  artist?: string | null;
  genre?: string[] | null;
  status?: string | null;
  inLibrary?: boolean | null;
}

export interface SuwayomiChapter {
  id: number;
  name: string;
  chapterNumber: number;
  scanlator?: string | null;
  uploadDate?: string | number | null;
  pageCount?: number | null;
  isRead?: boolean | null;
}

export class SuwayomiClient {
  public readonly baseUrl: string;

  constructor(baseUrl: string) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
  }

  public resolvedUrl(raw?: string | null): string | null {
    if (!raw) return null;
    const trimmed = raw.trim();
    if (!trimmed) return null;
    if (/^https?:\/\//i.test(trimmed)) return trimmed;
    const path = trimmed.startsWith('/') ? trimmed : `/${trimmed}`;
    return `${this.baseUrl}${path}`;
  }

  private async execute<T>(query: string, variables?: Record<string, unknown>): Promise<T> {
    const resp = await fetch(`${this.baseUrl}/api/graphql`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ query, ...(variables ? { variables } : {}) }),
    });
    if (!resp.ok) {
      throw new Error(`Suwayomi HTTP ${resp.status}`);
    }
    const json = (await resp.json()) as { data?: T; errors?: { message: string }[] };
    if (json.errors?.length) {
      throw new Error(json.errors[0].message);
    }
    if (!json.data) {
      throw new Error('Suwayomi returned empty GraphQL data.');
    }
    return json.data;
  }

  async healthCheck(): Promise<boolean> {
    try {
      await this.execute<{ __typename: string }>('{ __typename }');
      return true;
    } catch {
      return false;
    }
  }

  async fetchExtensionRepos(): Promise<string[]> {
    try {
      const data = await this.execute<{ extensionStores: { nodes: { indexUrl: string }[] } }>(
        'query { extensionStores { nodes { indexUrl } } }'
      );
      return data.extensionStores.nodes.map((n) => n.indexUrl);
    } catch {
      const legacy = await this.execute<{ settings: { extensionRepos: string[] } }>(
        'query { settings { extensionRepos } }'
      );
      return legacy.settings.extensionRepos;
    }
  }

  async addExtensionStore(indexUrl: string): Promise<string> {
    try {
      const data = await this.execute<{ addExtensionStore: { extensionStore: { indexUrl: string } } }>(
        `mutation AddStore($indexUrl: String!) {
          addExtensionStore(input: { indexUrl: $indexUrl }) { extensionStore { indexUrl } }
        }`,
        { indexUrl }
      );
      return data.addExtensionStore.extensionStore.indexUrl;
    } catch {
      const current: string[] = await this.fetchExtensionRepos().catch(() => [] as string[]);
      const next = current.includes(indexUrl) ? current : [...current, indexUrl];
      await this.execute(
        `mutation SetRepos($repos: [String!]) {
          setSettings(input: { settings: { extensionRepos: $repos } }) { settings { extensionRepos } }
        }`,
        { repos: next }
      );
      return indexUrl;
    }
  }

  async removeExtensionStore(indexUrl: string): Promise<void> {
    await this.execute(
      `mutation RemoveStore($indexUrl: String!) {
        removeExtensionStore(input: { indexUrl: $indexUrl }) { extensionStore { indexUrl } }
      }`,
      { indexUrl }
    );
  }

  async fetchExtensions(): Promise<SuwayomiExtension[]> {
    const data = await this.execute<{ fetchExtensions: { extensions: SuwayomiExtension[] } }>(
      `mutation {
        fetchExtensions(input: {}) {
          extensions {
            pkgName name lang versionName versionCode iconUrl repo isInstalled isObsolete hasUpdate
          }
        }
      }`
    );
    return data.fetchExtensions.extensions;
  }

  async updateExtension(pkgName: string, patch: { install?: boolean; uninstall?: boolean; update?: boolean }): Promise<void> {
    await this.execute(
      `mutation UpdateExt($id: String!, $patch: UpdateExtensionPatchInput!) {
        updateExtension(input: { id: $id, patch: $patch }) { extension { pkgName isInstalled } }
      }`,
      { id: pkgName, patch }
    );
  }

  async fetchSources(): Promise<SuwayomiSource[]> {
    const data = await this.execute<{ sources: { nodes: SuwayomiSource[] } }>(
      'query { sources { nodes { id name lang iconUrl isConfigurable supportsLatest } } }'
    );
    return data.sources.nodes.filter((s) => s.id !== '0');
  }

  async fetchSourceManga(
    sourceId: string,
    type: 'POPULAR' | 'LATEST' | 'SEARCH',
    page = 1,
    query?: string
  ): Promise<{ mangas: SuwayomiManga[]; hasNextPage: boolean }> {
    const data = await this.execute<{
      fetchSourceManga: { mangas: SuwayomiManga[]; hasNextPage: boolean };
    }>(
      `mutation FetchSource($source: LongString!, $type: FetchSourceMangaType!, $page: Int!, $query: String) {
        fetchSourceManga(input: { source: $source, type: $type, page: $page, query: $query }) {
          mangas { id title thumbnailUrl sourceId }
          hasNextPage
        }
      }`,
      { source: sourceId, type, page, ...(query?.trim() ? { query } : {}) }
    );
    return data.fetchSourceManga;
  }

  async fetchMangaDetails(mangaId: number): Promise<SuwayomiManga> {
    const data = await this.execute<{ fetchManga: { manga: SuwayomiManga } }>(
      `mutation FetchManga($id: Int!) {
        fetchManga(input: { id: $id }) {
          manga { id title thumbnailUrl sourceId description author artist genre status inLibrary }
        }
      }`,
      { id: mangaId }
    );
    return data.fetchManga.manga;
  }

  async fetchChapters(mangaId: number): Promise<SuwayomiChapter[]> {
    const data = await this.execute<{ fetchChapters: { chapters: SuwayomiChapter[] } }>(
      `mutation FetchChapters($id: Int!) {
        fetchChapters(input: { mangaId: $id }) {
          chapters { id name chapterNumber scanlator uploadDate pageCount isRead }
        }
      }`,
      { id: mangaId }
    );
    return data.fetchChapters.chapters;
  }

  async fetchChapterPages(chapterId: number): Promise<string[]> {
    const data = await this.execute<{ fetchChapterPages: { pages: string[] } }>(
      `mutation FetchPages($id: Int!) {
        fetchChapterPages(input: { chapterId: $id }) { pages }
      }`,
      { id: chapterId }
    );
    return data.fetchChapterPages.pages;
  }
}
