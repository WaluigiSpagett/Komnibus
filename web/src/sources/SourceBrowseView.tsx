import React, { useEffect, useState } from 'react';
import { BookOpen, ChevronLeft, ChevronRight, RefreshCw, Search } from 'lucide-react';
import type { Entry, KomnibusPaletteSpec, Work } from '../core/models';
import { upsertEntry, upsertWork } from '../core/db';
import { KomnibusChip, KomnibusSectionHeader } from '../theme/KomnibusChrome';
import { usePreferences } from '../core/preferences';
import { RemoteUrlsPageSource, type ComicPageSource } from '../reader/archivePageSource';
import type { SuwayomiChapter, SuwayomiClient, SuwayomiManga, SuwayomiSource } from './suwayomiClient';

interface SourceBrowseViewProps {
  source: SuwayomiSource;
  client: SuwayomiClient;
  palette: KomnibusPaletteSpec;
  onClose: () => void;
  onOpenReader: (work: Work, entry: Entry, pageSource: ComicPageSource) => void;
  onToast: (msg: string) => void;
}

export const SourceBrowseView: React.FC<SourceBrowseViewProps> = ({
  source,
  client,
  palette,
  onClose,
  onOpenReader,
  onToast,
}) => {
  const { prefs } = usePreferences();
  const [mode, setMode] = useState<'POPULAR' | 'LATEST' | 'SEARCH'>('POPULAR');
  const [query, setQuery] = useState('');
  const [mangas, setMangas] = useState<SuwayomiManga[]>([]);
  const [page, setPage] = useState(1);
  const [hasNextPage, setHasNextPage] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [selectedManga, setSelectedManga] = useState<SuwayomiManga | null>(null);
  const [details, setDetails] = useState<SuwayomiManga | null>(null);
  const [chapters, setChapters] = useState<SuwayomiChapter[]>([]);
  const [detailLoading, setDetailLoading] = useState(false);

  const loadList = async (reset: boolean, targetMode = mode) => {
    const nextPage = reset ? 1 : page + 1;
    if (targetMode === 'SEARCH' && !query.trim()) {
      setMangas([]);
      setHasNextPage(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const res = await client.fetchSourceManga(
        source.id,
        targetMode,
        nextPage,
        targetMode === 'SEARCH' ? query : undefined
      );
      setMangas((prev) => (reset ? res.mangas : [...prev, ...res.mangas]));
      setPage(nextPage);
      setHasNextPage(res.hasNextPage);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed loading catalog');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadList(true, 'POPULAR');
  }, [source.id]);

  const openManga = async (m: SuwayomiManga) => {
    setSelectedManga(m);
    setDetails(m);
    setChapters([]);
    setDetailLoading(true);
    try {
      const [d, c] = await Promise.all([
        client.fetchMangaDetails(m.id),
        client.fetchChapters(m.id),
      ]);
      setDetails(d);
      setChapters(c);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed loading series details');
    } finally {
      setDetailLoading(false);
    }
  };

  const toWork = (m: SuwayomiManga): Work => ({
    id: `suwayomi:${source.id}:${m.id}`,
    sourceId: `suwayomi:${source.id}`,
    externalKey: String(m.id),
    title: m.title,
    format: 'WESTERN_COMIC',
    coverUrl: client.resolvedUrl(m.thumbnailUrl),
    publisher: source.name,
    synopsis: m.description ?? null,
    inLibrary: true,
    fileType: 'remote',
    updatedAtEpochMs: Date.now(),
  });

  const addToLibrary = async () => {
    if (!details) return;
    const work = toWork(details);
    await upsertWork(work);
    for (const ch of chapters) {
      await upsertEntry({
        id: `suwayomi:${ch.id}`,
        workId: work.id,
        externalKey: String(ch.id),
        title: ch.name,
        number: ch.chapterNumber,
        type: 'ISSUE',
        pageCount: ch.pageCount ?? 0,
        lastPageRead: 0,
        isRead: Boolean(ch.isRead),
        updatedAtEpochMs: Date.now(),
        fileType: 'remote',
      });
    }
    onToast(`Added "${work.title}" to Library.`);
  };

  const openChapter = async (ch: SuwayomiChapter) => {
    if (!details) return;
    try {
      const rawPages = await client.fetchChapterPages(ch.id);
      const urls = rawPages.map((p) => client.resolvedUrl(p)).filter((u): u is string => Boolean(u));
      if (urls.length === 0) {
        onToast('This issue returned no pages.');
        return;
      }
      const work = toWork(details);
      const entry: Entry = {
        id: `suwayomi:${ch.id}`,
        workId: work.id,
        externalKey: String(ch.id),
        title: ch.name,
        number: ch.chapterNumber,
        type: 'ISSUE',
        pageCount: urls.length,
        lastPageRead: 0,
        isRead: false,
        updatedAtEpochMs: Date.now(),
        fileType: 'remote',
      };
      onOpenReader(work, entry, new RemoteUrlsPageSource(urls, `suwayomi_${ch.id}`));
    } catch (err) {
      onToast(err instanceof Error ? err.message : 'Failed opening issue');
    }
  };

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 150,
        backgroundColor: palette.background,
        color: palette.onBackground,
        display: 'flex',
        flexDirection: 'column',
      }}
    >
      <div className="komnibus-page-header" style={{ borderBottom: `1px solid ${palette.outline}44` }}>
        <button
          type="button"
          className="komnibus-chip"
          style={{ background: palette.surface, color: palette.onBackground }}
          onClick={() => (selectedManga ? setSelectedManga(null) : onClose())}
        >
          <ChevronLeft size={16} />
          {selectedManga ? 'Back' : 'Done'}
        </button>
        <div style={{ fontWeight: 900, fontSize: 16 }}>{selectedManga ? selectedManga.title : source.name}</div>
        <button
          type="button"
          className="komnibus-icon-btn"
          style={{ color: palette.onBackground }}
          onClick={() => (selectedManga ? void openManga(selectedManga) : void loadList(true))}
        >
          <RefreshCw size={18} />
        </button>
      </div>

      {!selectedManga ? (
        <div className="komnibus-scroll">
          <div className="komnibus-chip-row">
            {(['POPULAR', ...(source.supportsLatest ? ['LATEST'] : []), 'SEARCH'] as ('POPULAR' | 'LATEST' | 'SEARCH')[]).map(
              (m) => (
                <KomnibusChip
                  key={m}
                  label={m === 'POPULAR' ? 'Popular' : m === 'LATEST' ? 'Latest' : 'Search'}
                  active={mode === m}
                  palette={palette}
                  onClick={() => {
                    setMode(m);
                    if (m !== 'SEARCH') void loadList(true, m);
                  }}
                />
              )
            )}
          </div>

          {mode === 'SEARCH' && (
            <div className="komnibus-search-box" style={{ background: palette.surface, border: `1px solid ${palette.outline}88` }}>
              <Search size={18} color={palette.onSurfaceVariant} />
              <input
                className="komnibus-search-input"
                placeholder={`Search ${source.name}...`}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && void loadList(true, 'SEARCH')}
                style={{ color: palette.onBackground }}
              />
            </div>
          )}

          {error && (
            <div style={{ background: '#b91c1c', color: '#fff', padding: 10, borderRadius: 8, fontSize: 12 }}>
              {error}
            </div>
          )}

          {loading && mangas.length === 0 ? (
            <div style={{ textAlign: 'center', padding: 48, color: palette.onSurfaceVariant }}>
              Loading {source.name}…
            </div>
          ) : (
            <>
              <div className="komnibus-cover-grid">
                {mangas.map((m) => {
                  const thumb = client.resolvedUrl(m.thumbnailUrl);
                  return (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => void openManga(m)}
                      style={{
                        background: 'transparent',
                        border: 'none',
                        padding: 0,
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
                          alt={m.title}
                          style={{ width: '100%', aspectRatio: '2 / 3', objectFit: 'cover', borderRadius: 8 }}
                        />
                      ) : (
                        <div
                          style={{
                            width: '100%',
                            aspectRatio: '2 / 3',
                            borderRadius: 8,
                            background: palette.surface,
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                          }}
                        >
                          <BookOpen size={24} color={palette.onSurfaceVariant} />
                        </div>
                      )}
                      <span style={{ fontSize: 12, fontWeight: 700, color: palette.onBackground }}>{m.title}</span>
                    </button>
                  );
                })}
              </div>

              {hasNextPage && (
                <div style={{ display: 'flex', justifyContent: 'center', padding: '12px 0' }}>
                  <button
                    type="button"
                    className="komnibus-primary-btn"
                    style={{ backgroundColor: palette.primary, color: palette.onPrimary }}
                    disabled={loading}
                    onClick={() => void loadList(false)}
                  >
                    {loading ? 'Loading…' : 'Load More'}
                  </button>
                </div>
              )}
            </>
          )}
        </div>
      ) : (
        <div className="komnibus-scroll">
          <div style={{ display: 'flex', gap: 16, alignItems: 'flex-start' }}>
            {client.resolvedUrl(details?.thumbnailUrl) && (
              <img
                src={client.resolvedUrl(details?.thumbnailUrl)!}
                alt={details?.title}
                style={{ width: 120, aspectRatio: '2 / 3', objectFit: 'cover', borderRadius: 10 }}
              />
            )}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8, flex: 1 }}>
              <h2 style={{ margin: 0, fontSize: 20, fontWeight: 900 }}>{details?.title}</h2>
              {details?.author && (
                <div style={{ fontSize: 12.5, color: palette.onSurfaceVariant }}>By {details.author}</div>
              )}
              {details?.description && (
                <p style={{ margin: 0, fontSize: 13, lineHeight: 1.45, color: palette.onSurfaceVariant }}>
                  {details.description}
                </p>
              )}
              <button
                type="button"
                className="komnibus-primary-btn"
                style={{ alignSelf: 'flex-start', backgroundColor: palette.primary, color: palette.onPrimary }}
                onClick={() => void addToLibrary()}
              >
                Add to Library
              </button>
            </div>
          </div>

          <KomnibusSectionHeader
            title={`Issues & Chapters (${chapters.length})`}
            palette={palette}
            style={prefs.visualStyle}
          />
          {detailLoading ? (
            <div style={{ color: palette.onSurfaceVariant, padding: 16 }}>Loading issues…</div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {chapters.map((ch) => (
                <button
                  key={ch.id}
                  type="button"
                  className="komnibus-list-row"
                  style={{ background: palette.surface, color: palette.onBackground }}
                  onClick={() => void openChapter(ch)}
                >
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 700, fontSize: 14 }}>{ch.name}</div>
                    {ch.scanlator && (
                      <div style={{ fontSize: 11.5, color: palette.onSurfaceVariant }}>{ch.scanlator}</div>
                    )}
                  </div>
                  <ChevronRight size={18} color={palette.onSurfaceVariant} />
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
