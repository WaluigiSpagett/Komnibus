import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronRight,
  Cloud,
  FolderPlus,
  Hexagon,
  RefreshCw,
  Server,
  ShieldAlert,
  Trash2,
  X,
} from 'lucide-react';
import type { Entry, KomnibusPaletteSpec, SelfHostedServerConfig, Work } from '../core/models';
import { usePreferences } from '../core/preferences';
import { saveFileBlob, saveThumbnail, upsertEntry, upsertWork } from '../core/db';
import {
  LocalCbzPageSource,
  LocalPdfPageSource,
  generateThumbnailFromSource,
  type ComicPageSource,
} from '../reader/archivePageSource';
import {
  SuwayomiClient,
  type SuwayomiExtension,
  type SuwayomiSource,
} from '../sources/suwayomiClient';
import { testSelfHostedConnection } from '../sources/selfHostedClient';
import { SourceBrowseView } from '../sources/SourceBrowseView';
import {
  KomnibusEmptyCard,
  KomnibusFab,
  KomnibusPageTitleBadge,
  KomnibusSectionHeader,
} from '../theme/KomnibusChrome';

interface SourcesPageProps {
  palette: KomnibusPaletteSpec;
  onRefreshLibrary: () => void;
  onOpenReader: (work: Work, entry: Entry, source: ComicPageSource) => void;
  onToast: (msg: string) => void;
}

export const SourcesPage: React.FC<SourcesPageProps> = ({
  palette,
  onRefreshLibrary,
  onOpenReader,
  onToast,
}) => {
  const { prefs, updatePrefs } = usePreferences();
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [showServerModal, setShowServerModal] = useState(false);
  const [serverKind, setServerKind] = useState<SelfHostedServerConfig['kind']>('Komga');
  const [serverName, setServerName] = useState('');
  const [serverUrl, setServerUrl] = useState('');
  const [testResult, setTestResult] = useState<string | null>(null);

  const [showRepoModal, setShowRepoModal] = useState(false);
  const [suwayomiUrlInput, setSuwayomiUrlInput] = useState(prefs.suwayomiBaseUrl);
  const [repoUrlInput, setRepoUrlInput] = useState('');
  const [repoError, setRepoError] = useState<string | null>(null);

  const [suwayomiSources, setSuwayomiSources] = useState<SuwayomiSource[]>([]);
  const [suwayomiRepos, setSuwayomiRepos] = useState<string[]>([]);
  const [suwayomiExts, setSuwayomiExts] = useState<SuwayomiExtension[]>([]);
  const [extFilter, setExtFilter] = useState('');
  const [browsingSource, setBrowsingSource] = useState<SuwayomiSource | null>(null);

  const suwayomiClient = prefs.suwayomiBaseUrl ? new SuwayomiClient(prefs.suwayomiBaseUrl) : null;

  const refreshSuwayomi = async (overrideUrl?: string) => {
    const targetUrl = (overrideUrl ?? prefs.suwayomiBaseUrl).trim();
    if (!targetUrl) return;
    const client = new SuwayomiClient(targetUrl);
    try {
      const ok = await client.healthCheck();
      if (!ok) throw new Error('Server unreachable (check HTTPS / CORS / URL).');
      const [repos, srcs] = await Promise.all([
        client.fetchExtensionRepos(),
        client.fetchSources(),
      ]);
      setSuwayomiRepos(repos);
      setSuwayomiSources(srcs);
      if (repos.length > 0) {
        const exts = await client.fetchExtensions();
        setSuwayomiExts(exts);
      }
      setRepoError(null);
    } catch (err) {
      setRepoError(err instanceof Error ? err.message : 'Failed connecting to Suwayomi');
    }
  };

  useEffect(() => {
    if (prefs.suwayomiBaseUrl) {
      void refreshSuwayomi();
    }
  }, [prefs.suwayomiBaseUrl]);

  const handleFileImport = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files ?? []);
    if (files.length === 0) return;

    let imported = 0;
    for (const file of files) {
      const ext = file.name.split('.').pop()?.toLowerCase() ?? '';
      if (ext !== 'cbz' && ext !== 'zip' && ext !== 'pdf') continue;
      const id = `local_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
      const title = file.name.replace(/\.(cbz|zip|pdf)$/i, '');
      const fileKey = `file_${id}`;
      await saveFileBlob(fileKey, file);

      let pageCount = 0;
      let thumb: string | null = null;
      try {
        if (ext === 'pdf') {
          const src = await LocalPdfPageSource.open(file, file.name);
          pageCount = src.pageCount;
          thumb = await generateThumbnailFromSource(src);
          src.dispose();
        } else {
          const buf = new Uint8Array(await file.arrayBuffer());
          const src = new LocalCbzPageSource(buf, file.name);
          pageCount = src.pageCount;
          thumb = await generateThumbnailFromSource(src);
          src.dispose();
        }
      } catch {
        // still import file metadata
      }

      const work: Work = {
        id,
        sourceId: 'local',
        externalKey: file.name,
        title,
        format: 'WESTERN_COMIC',
        coverUrl: null,
        inLibrary: true,
        localFileKey: fileKey,
        fileType: ext === 'pdf' ? 'pdf' : 'cbz',
        updatedAtEpochMs: Date.now(),
      };
      const entry: Entry = {
        id: `entry_${id}`,
        workId: id,
        externalKey: file.name,
        title,
        number: 1,
        type: 'ISSUE',
        pageCount,
        lastPageRead: 0,
        isRead: false,
        updatedAtEpochMs: Date.now(),
        localFileKey: fileKey,
        fileType: ext === 'pdf' ? 'pdf' : 'cbz',
      };
      await upsertWork(work);
      await upsertEntry(entry);
      if (thumb) await saveThumbnail(id, thumb);
      imported += 1;
    }

    e.target.value = '';
    onRefreshLibrary();
    if (imported > 0) {
      onToast(`Imported ${imported} comic file(s) for offline reading!`);
    }
  };

  const activeCount = 1 + prefs.selfHostedServers.length + suwayomiSources.length;

  return (
    <div className="komnibus-page">
      <input
        ref={fileInputRef}
        type="file"
        accept=".cbz,.zip,.pdf"
        multiple
        style={{ display: 'none' }}
        onChange={(e) => void handleFileImport(e)}
      />

      <div className="komnibus-page-header">
        <KomnibusPageTitleBadge
          title="Sources"
          tag="HUB"
          palette={palette}
          style={prefs.visualStyle}
        />
        <button
          type="button"
          className="komnibus-icon-btn"
          style={{ color: palette.onBackground }}
          onClick={() => void refreshSuwayomi()}
          aria-label="Refresh sources"
        >
          <RefreshCw size={18} />
        </button>
      </div>

      <div style={{ padding: '0 20px 10px', display: 'flex', gap: 12 }}>
        <button
          type="button"
          className="komnibus-wide-pill"
          style={{
            backgroundColor: palette.isDark ? `${palette.primary}32` : `${palette.secondary}6E`,
            color: palette.onBackground,
            border: palette.isDark ? 'none' : '1px solid rgba(16,18,24,0.2)',
          }}
          onClick={() => fileInputRef.current?.click()}
        >
          <FolderPlus size={18} />
          Add CBZ / PDF
        </button>
        <button
          type="button"
          className="komnibus-wide-pill"
          style={{
            backgroundColor: palette.isDark ? `${palette.primary}32` : `${palette.secondary}6E`,
            color: palette.onBackground,
            border: palette.isDark ? 'none' : '1px solid rgba(16,18,24,0.2)',
          }}
          onClick={() => setShowServerModal(true)}
        >
          <Cloud size={18} />
          Komga / OPDS
        </button>
      </div>

      <div className="komnibus-scroll" style={{ paddingTop: 4 }}>
        <KomnibusSectionHeader
          title={`Active Sources (${activeCount})`}
          palette={palette}
          style={prefs.visualStyle}
        />

        <button
          type="button"
          className="komnibus-list-row"
          style={{ backgroundColor: palette.surface, color: palette.onBackground }}
          onClick={() => fileInputRef.current?.click()}
        >
          <FolderPlus size={20} color={palette.onSurfaceVariant} />
          <div style={{ flex: 1 }}>
            <div style={{ fontWeight: 800, fontSize: 15 }}>Local Comics</div>
            <div style={{ fontSize: 12, color: palette.onSurfaceVariant }}>
              LOCAL • Tap to import .cbz or .pdf offline
            </div>
          </div>
          <ChevronRight size={18} color={palette.onSurfaceVariant} />
        </button>

        {suwayomiSources.map((src) => (
          <button
            key={src.id}
            type="button"
            className="komnibus-list-row"
            style={{ backgroundColor: palette.surface, color: palette.onBackground }}
            onClick={() => setBrowsingSource(src)}
          >
            <ShieldAlert size={20} color={palette.primary} />
            <div style={{ flex: 1 }}>
              <div style={{ fontWeight: 800, fontSize: 15 }}>{src.name}</div>
              <div style={{ fontSize: 12, color: palette.onSurfaceVariant }}>
                MIHON • {src.lang.toUpperCase()} • Tap to browse catalog
              </div>
            </div>
            <ChevronRight size={18} color={palette.onSurfaceVariant} />
          </button>
        ))}

        {prefs.selfHostedServers.map((srv) => (
          <div
            key={srv.id}
            className="komnibus-list-row"
            style={{ backgroundColor: palette.surface, color: palette.onBackground }}
          >
            <Server size={20} color={palette.secondary} />
            <div style={{ flex: 1 }}>
              <div style={{ fontWeight: 800, fontSize: 15 }}>
                {srv.name} ({srv.kind})
              </div>
              <div style={{ fontSize: 12, color: palette.onSurfaceVariant }}>{srv.baseUrl}</div>
            </div>
            <button
              type="button"
              className="komnibus-icon-btn"
              style={{ color: palette.onSurfaceVariant }}
              onClick={() =>
                updatePrefs({
                  selfHostedServers: prefs.selfHostedServers.filter((x) => x.id !== srv.id),
                })
              }
            >
              <Trash2 size={16} />
            </button>
          </div>
        ))}

        <KomnibusSectionHeader
          title="Subscribed Open Repositories"
          palette={palette}
          style={prefs.visualStyle}
        />

        {repoError && (
          <div style={{ background: '#b91c1c', color: '#fff', padding: 10, borderRadius: 8, fontSize: 12 }}>
            {repoError}
          </div>
        )}

        {suwayomiRepos.length === 0 ? (
          <KomnibusEmptyCard
            icon={<Hexagon size={26} strokeWidth={2.3} />}
            title="No Repositories Added Yet"
            subtitle="Connect an optional HTTPS Suwayomi-Server URL to add Mihon/Keiyoushi index.pb repos, or import .cbz/.pdf comics directly for offline reading."
            buttonLabel="Connect Suwayomi / Repo"
            palette={palette}
            style={prefs.visualStyle}
            onButton={() => setShowRepoModal(true)}
          />
        ) : (
          <>
            {suwayomiRepos.map((repo) => (
              <div
                key={repo}
                className="komnibus-list-row"
                style={{ backgroundColor: palette.surface, color: palette.onBackground }}
              >
                <Hexagon size={18} color={palette.primary} />
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontWeight: 800, fontSize: 14 }}>Mihon Extension Store</div>
                  <div style={{ fontSize: 11, color: palette.onSurfaceVariant, overflow: 'hidden', textOverflow: 'ellipsis' }}>
                    {repo}
                  </div>
                </div>
              </div>
            ))}

            {suwayomiExts.length > 0 && (
              <>
                <KomnibusSectionHeader
                  title={`Mihon Extensions (${suwayomiExts.length})`}
                  palette={palette}
                  style={prefs.visualStyle}
                />
                <input
                  className="komnibus-input"
                  placeholder="Filter extensions (e.g. BatCave)..."
                  value={extFilter}
                  onChange={(e) => setExtFilter(e.target.value)}
                  style={{
                    backgroundColor: palette.surface,
                    color: palette.onBackground,
                    border: `1px solid ${palette.outline}66`,
                  }}
                />
                {suwayomiExts
                  .filter(
                    (e) =>
                      !extFilter.trim() ||
                      e.name.toLowerCase().includes(extFilter.toLowerCase()) ||
                      e.pkgName.toLowerCase().includes(extFilter.toLowerCase())
                  )
                  .slice(0, 50)
                  .map((ext) => (
                    <div
                      key={ext.pkgName}
                      className="komnibus-list-row"
                      style={{ backgroundColor: palette.surface, color: palette.onBackground }}
                    >
                      <div style={{ flex: 1 }}>
                        <div style={{ fontWeight: 800, fontSize: 14 }}>{ext.name}</div>
                        <div style={{ fontSize: 11, color: palette.onSurfaceVariant }}>
                          v{ext.versionName} • {ext.lang.toUpperCase()}
                        </div>
                      </div>
                      <button
                        type="button"
                        className="komnibus-primary-btn"
                        style={{
                          marginTop: 0,
                          backgroundColor: ext.isInstalled ? palette.elevated : palette.primary,
                          color: ext.isInstalled ? palette.onBackground : palette.onPrimary,
                          padding: '7px 14px',
                        }}
                        onClick={async () => {
                          if (!suwayomiClient) return;
                          await suwayomiClient.updateExtension(ext.pkgName, {
                            install: !ext.isInstalled,
                            uninstall: ext.isInstalled,
                          });
                          await refreshSuwayomi();
                        }}
                      >
                        {ext.isInstalled ? 'Uninstall' : 'Install'}
                      </button>
                    </div>
                  ))}
              </>
            )}
          </>
        )}
      </div>

      <KomnibusFab palette={palette} onClick={() => setShowRepoModal(true)} ariaLabel="Add repository" />

      {showServerModal && (
        <div className="komnibus-modal-backdrop" onClick={() => setShowServerModal(false)}>
          <div
            className="komnibus-modal"
            style={{ backgroundColor: palette.surface, color: palette.onBackground }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="komnibus-modal-header">
              <span style={{ fontWeight: 900, fontSize: 16 }}>Add Komga / Kavita / OPDS</span>
              <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={() => setShowServerModal(false)}>
                <X size={18} />
              </button>
            </div>
            <div className="komnibus-modal-body">
              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>Server Type</label>
                <select
                  className="komnibus-input"
                  value={serverKind}
                  onChange={(e) => setServerKind(e.target.value as SelfHostedServerConfig['kind'])}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                >
                  <option value="Komga">Komga</option>
                  <option value="Kavita">Kavita</option>
                  <option value="OPDS">OPDS</option>
                </select>
              </div>
              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>Display Name</label>
                <input
                  className="komnibus-input"
                  placeholder="Home Komga"
                  value={serverName}
                  onChange={(e) => setServerName(e.target.value)}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                />
              </div>
              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>HTTPS Server URL</label>
                <input
                  className="komnibus-input"
                  placeholder="https://komga.your-tailnet.ts.net"
                  value={serverUrl}
                  onChange={(e) => setServerUrl(e.target.value)}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                />
              </div>
              {testResult && <div style={{ fontSize: 12, color: palette.secondary }}>{testResult}</div>}
              <div style={{ display: 'flex', gap: 10 }}>
                <button
                  type="button"
                  className="komnibus-chip"
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground }}
                  onClick={async () => {
                    const ok = await testSelfHostedConnection(serverUrl.trim());
                    setTestResult(ok ? 'Connection succeeded!' : 'Could not reach server (check HTTPS & CORS).');
                  }}
                >
                  Test Connection
                </button>
                <button
                  type="button"
                  className="komnibus-primary-btn"
                  style={{ marginTop: 0, flex: 1, backgroundColor: palette.primary, color: palette.onPrimary }}
                  onClick={() => {
                    if (!serverUrl.trim()) return;
                    const cfg: SelfHostedServerConfig = {
                      id: `srv_${Date.now()}`,
                      name: serverName.trim() || serverKind,
                      kind: serverKind,
                      baseUrl: serverUrl.trim(),
                      username: '',
                    };
                    updatePrefs({ selfHostedServers: [...prefs.selfHostedServers, cfg] });
                    setServerName('');
                    setServerUrl('');
                    setTestResult(null);
                    setShowServerModal(false);
                    onToast(`Added ${cfg.name}`);
                  }}
                >
                  Save Server
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {showRepoModal && (
        <div className="komnibus-modal-backdrop" onClick={() => setShowRepoModal(false)}>
          <div
            className="komnibus-modal"
            style={{ backgroundColor: palette.surface, color: palette.onBackground }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="komnibus-modal-header">
              <span style={{ fontWeight: 900, fontSize: 16 }}>Suwayomi & Mihon Repo</span>
              <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={() => setShowRepoModal(false)}>
                <X size={18} />
              </button>
            </div>
            <div className="komnibus-modal-body">
              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>Optional Remote Suwayomi URL (HTTPS)</label>
                <input
                  className="komnibus-input"
                  placeholder="https://suwayomi.your-tailnet.ts.net"
                  value={suwayomiUrlInput}
                  onChange={(e) => setSuwayomiUrlInput(e.target.value)}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                />
              </div>
              <div className="komnibus-field">
                <label style={{ color: palette.onSurfaceVariant }}>Keiyoushi / Mihon Repo URL (optional)</label>
                <input
                  className="komnibus-input"
                  placeholder="https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
                  value={repoUrlInput}
                  onChange={(e) => setRepoUrlInput(e.target.value)}
                  style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
                />
              </div>
              <button
                type="button"
                className="komnibus-primary-btn"
                style={{ backgroundColor: palette.primary, color: palette.onPrimary }}
                onClick={async () => {
                  const trimmed = suwayomiUrlInput.trim();
                  updatePrefs({ suwayomiBaseUrl: trimmed });
                  if (trimmed && repoUrlInput.trim()) {
                    const c = new SuwayomiClient(trimmed);
                    try {
                      await c.addExtensionStore(repoUrlInput.trim());
                    } catch (err) {
                      setRepoError(err instanceof Error ? err.message : 'Failed adding repo');
                    }
                  }
                  if (trimmed) await refreshSuwayomi(trimmed);
                  setShowRepoModal(false);
                }}
              >
                Connect & Refresh
              </button>
            </div>
          </div>
        </div>
      )}

      {browsingSource && suwayomiClient && (
        <SourceBrowseView
          source={browsingSource}
          client={suwayomiClient}
          palette={palette}
          onClose={() => setBrowsingSource(null)}
          onOpenReader={(work, entry, src) => {
            setBrowsingSource(null);
            onOpenReader(work, entry, src);
          }}
          onToast={onToast}
        />
      )}
    </div>
  );
};
