import React, { useState } from 'react';
import { QrCode, RefreshCw, ShieldCheck, X } from 'lucide-react';
import type { AutoSyncOffer, KomnibusPaletteSpec } from '../core/models';
import { usePreferences } from '../core/preferences';
import { resolveAutoSyncOffer, runGitHubCrossDeviceSync } from './githubCrossDeviceSync';
import { QrScannerModal } from './QrScannerModal';

interface CrossDeviceSyncSheetProps {
  palette: KomnibusPaletteSpec;
  onClose: () => void;
  onToast: (msg: string) => void;
}

export const CrossDeviceSyncSheet: React.FC<CrossDeviceSyncSheetProps> = ({
  palette,
  onClose,
  onToast,
}) => {
  const { prefs, updatePrefs, saveGitHubSyncConfig } = usePreferences();
  const [repo, setRepo] = useState(prefs.githubSyncRepo);
  const [token, setToken] = useState(prefs.githubSyncToken);
  const [subfolder, setSubfolder] = useState(prefs.githubSyncSubfolder || 'komnibus-sync');
  const [autoEnabled, setAutoEnabled] = useState(prefs.githubSyncAutoEnabled);
  const [syncing, setSyncing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showQr, setShowQr] = useState(false);
  const [autoOffer, setAutoOffer] = useState<AutoSyncOffer | null>(null);

  const handleSync = async () => {
    setSyncing(true);
    setError(null);
    try {
      saveGitHubSyncConfig(repo, token, subfolder, autoEnabled);
      const res = await runGitHubCrossDeviceSync({
        repo,
        token,
        subfolder,
        customShelves: prefs.customShelves,
        pageBookmarks: prefs.pageBookmarks,
      });
      updatePrefs({
        customShelves: res.merged.customShelves,
        pageBookmarks: res.merged.pageBookmarks,
        githubSyncLastAtEpochMs: Date.now(),
      });
      onToast(`Synced ${res.merged.works.length} comic(s) & ${res.merged.entries.length} issue(s).`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Sync failed');
    } finally {
      setSyncing(false);
    }
  };

  const handleQrPayload = (raw: string) => {
    setShowQr(false);
    try {
      const data = JSON.parse(raw) as {
        repo?: string;
        token?: string;
        subfolder?: string;
        partyRepoOwner?: string;
        partyRepoName?: string;
        partyGithubToken?: string;
      };
      const offer = resolveAutoSyncOffer({
        githubSyncAutoEnabled: prefs.githubSyncAutoEnabled,
        githubSyncRepo: data.repo ?? '',
        githubSyncToken: data.token ?? '',
        githubSyncSubfolder: data.subfolder ?? 'komnibus-sync',
        partyRepoOwner: data.partyRepoOwner,
        partyRepoName: data.partyRepoName,
        partyGithubToken: data.partyGithubToken,
      });
      if (offer) {
        setAutoOffer(offer);
      } else if (data.repo && data.token) {
        setRepo(data.repo);
        setToken(data.token);
        setSubfolder(data.subfolder ?? 'komnibus-sync');
        onToast('Sync credentials loaded from QR.');
      }
    } catch {
      setError('Invalid QR payload.');
    }
  };

  return (
    <div className="komnibus-modal-backdrop" onClick={onClose}>
      <div
        className="komnibus-modal"
        style={{ backgroundColor: palette.surface, color: palette.onBackground }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="komnibus-modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontWeight: 900, fontSize: 16 }}>
            <ShieldCheck size={18} color={palette.primary} />
            Cross-Device Sync
          </div>
          <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="komnibus-modal-body">
          {autoOffer && (
            <div
              style={{
                backgroundColor: `${palette.primary}22`,
                border: `1.5px solid ${palette.primary}`,
                borderRadius: 12,
                padding: 12,
                display: 'flex',
                flexDirection: 'column',
                gap: 8,
              }}
            >
              <div style={{ fontWeight: 900, fontSize: 13 }}>Enable Cross-Device Auto-Sync?</div>
              <div style={{ fontSize: 12, color: palette.onSurfaceVariant }}>
                This QR includes a GitHub sync key for <strong>{autoOffer.repo}</strong>. Enable automatic sync across your devices?
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  type="button"
                  className="komnibus-primary-btn"
                  style={{ marginTop: 0, backgroundColor: palette.primary, color: palette.onPrimary }}
                  onClick={() => {
                    setRepo(autoOffer.repo);
                    setToken(autoOffer.token);
                    setSubfolder(autoOffer.subfolder);
                    setAutoEnabled(true);
                    saveGitHubSyncConfig(autoOffer.repo, autoOffer.token, autoOffer.subfolder, true);
                    setAutoOffer(null);
                    onToast('Cross-device auto-sync enabled!');
                  }}
                >
                  Enable Auto-Sync
                </button>
                <button
                  type="button"
                  className="komnibus-chip"
                  style={{ background: palette.elevated, color: palette.onBackground }}
                  onClick={() => setAutoOffer(null)}
                >
                  Not Now
                </button>
              </div>
            </div>
          )}

          {error && (
            <div style={{ background: '#b91c1c', color: '#fff', padding: 10, borderRadius: 8, fontSize: 12 }}>
              {error}
            </div>
          )}

          <button
            type="button"
            className="komnibus-wide-pill"
            style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
            onClick={() => setShowQr(true)}
          >
            <QrCode size={18} />
            Scan Android Sync QR Code
          </button>

          <div className="komnibus-field">
            <label style={{ color: palette.onSurfaceVariant }}>GitHub Sync Repo (owner/repo)</label>
            <input
              className="komnibus-input"
              placeholder="you/komnibus-sync"
              value={repo}
              onChange={(e) => setRepo(e.target.value)}
              style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
            />
          </div>

          <div className="komnibus-field">
            <label style={{ color: palette.onSurfaceVariant }}>GitHub Fine-Grained Token</label>
            <input
              className="komnibus-input"
              type="password"
              placeholder="github_pat_..."
              value={token}
              onChange={(e) => setToken(e.target.value)}
              style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
            />
          </div>

          <div className="komnibus-field">
            <label style={{ color: palette.onSurfaceVariant }}>Subfolder</label>
            <input
              className="komnibus-input"
              value={subfolder}
              onChange={(e) => setSubfolder(e.target.value)}
              style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
            />
          </div>

          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 13.5, fontWeight: 700 }}>
            Auto-Sync on App Open
            <input type="checkbox" checked={autoEnabled} onChange={(e) => setAutoEnabled(e.target.checked)} />
          </label>

          <button
            type="button"
            className="komnibus-primary-btn"
            style={{ backgroundColor: palette.primary, color: palette.onPrimary, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 8 }}
            disabled={syncing}
            onClick={() => void handleSync()}
          >
            <RefreshCw size={14} />
            {syncing ? 'Syncing…' : 'Save & Sync Now'}
          </button>

          {prefs.githubSyncLastAtEpochMs > 0 && (
            <div style={{ fontSize: 11, color: palette.onSurfaceVariant, textAlign: 'center' }}>
              Last synced: {new Date(prefs.githubSyncLastAtEpochMs).toLocaleString()}
            </div>
          )}
        </div>
      </div>

      {showQr && (
        <QrScannerModal
          palette={palette}
          onScan={handleQrPayload}
          onClose={() => setShowQr(false)}
        />
      )}
    </div>
  );
};
