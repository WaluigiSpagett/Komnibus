import React, { useEffect, useState } from 'react';
import { RefreshCw, Trash2, Users, X } from 'lucide-react';
import type { KomnibusPaletteSpec, NotesParty, PartyMemberProgress } from '../core/models';
import { deleteParty, fetchAllParties, upsertParty } from '../core/db';
import { usePreferences } from '../core/preferences';
import { syncAllPartiesOnOpen } from './githubNotesTransport';

interface NotesPartySheetProps {
  palette: KomnibusPaletteSpec;
  onClose: () => void;
  onToast: (msg: string) => void;
}

export const NotesPartySheet: React.FC<NotesPartySheetProps> = ({ palette, onClose, onToast }) => {
  const { prefs, updatePrefs } = usePreferences();
  const [parties, setParties] = useState<NotesParty[]>([]);
  const [progress, setProgress] = useState<PartyMemberProgress[]>([]);
  const [syncing, setSyncing] = useState(false);

  const [partyName, setPartyName] = useState('');
  const [repoInput, setRepoInput] = useState('');
  const [tokenInput, setTokenInput] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void fetchAllParties().then(setParties);
  }, []);

  const handleJoin = async () => {
    setError(null);
    const cleaned = repoInput.trim().replace(/^https:\/\/github\.com\//i, '').replace(/\.git$/i, '');
    const parts = cleaned.split('/').filter(Boolean);
    if (parts.length !== 2) {
      setError('Enter repository as owner/repo');
      return;
    }
    if (!tokenInput.trim()) {
      setError('Enter your GitHub Personal Access Token for this party repo.');
      return;
    }
    const party: NotesParty = {
      partyId: `party_${Date.now()}`,
      name: partyName.trim() || `${parts[1]} Reading Club`,
      repoOwner: parts[0],
      repoName: parts[1],
      githubToken: tokenInput.trim(),
      authorId: prefs.authorId,
      authorName: prefs.authorName || 'Reader',
      joinedAtEpochMs: Date.now(),
    };
    await upsertParty(party);
    setParties((prev) => [...prev, party]);
    setPartyName('');
    setRepoInput('');
    setTokenInput('');
    onToast(`Joined "${party.name}"!`);
  };

  const handleSync = async () => {
    setSyncing(true);
    setError(null);
    const res = await syncAllPartiesOnOpen();
    setProgress(res.progress);
    setSyncing(false);
    if (res.errors.length > 0) {
      setError(res.errors.join(' • '));
    } else {
      onToast(
        res.newNotesCount > 0
          ? `Synced ${res.newNotesCount} new spoiler-free party note(s).`
          : 'Notes Party is up to date.'
      );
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
            <Users size={18} color={palette.primary} />
            Notes Party
          </div>
          <div style={{ display: 'flex', gap: 6 }}>
            <button
              type="button"
              className="komnibus-icon-btn"
              style={{ color: palette.onBackground }}
              onClick={() => void handleSync()}
              disabled={syncing}
              aria-label="Sync now"
            >
              <RefreshCw size={18} />
            </button>
            <button type="button" className="komnibus-icon-btn" style={{ color: palette.onBackground }} onClick={onClose}>
              <X size={18} />
            </button>
          </div>
        </div>

        <div className="komnibus-modal-body">
          <div className="komnibus-field">
            <label style={{ color: palette.onSurfaceVariant }}>Your Display Name</label>
            <input
              className="komnibus-input"
              value={prefs.authorName}
              onChange={(e) => updatePrefs({ authorName: e.target.value })}
              style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
            />
          </div>

          {error && (
            <div style={{ background: '#b91c1c', color: '#fff', padding: 10, borderRadius: 8, fontSize: 12 }}>
              {error}
            </div>
          )}

          {parties.length > 0 && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ fontSize: 11, fontWeight: 900, color: palette.onSurfaceVariant }}>
                JOINED PARTIES ({parties.length})
              </div>
              {parties.map((p) => (
                <div
                  key={p.partyId}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    backgroundColor: palette.elevated,
                    borderRadius: 10,
                    padding: '10px 12px',
                  }}
                >
                  <div>
                    <div style={{ fontWeight: 800, fontSize: 13.5 }}>{p.name}</div>
                    <div style={{ fontSize: 11, color: palette.onSurfaceVariant }}>
                      {p.repoOwner}/{p.repoName}
                    </div>
                  </div>
                  <button
                    type="button"
                    className="komnibus-icon-btn"
                    style={{ color: palette.onSurfaceVariant }}
                    onClick={async () => {
                      await deleteParty(p.partyId);
                      setParties((prev) => prev.filter((x) => x.partyId !== p.partyId));
                    }}
                  >
                    <Trash2 size={16} />
                  </button>
                </div>
              ))}
            </div>
          )}

          {progress.length > 0 && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div style={{ fontSize: 11, fontWeight: 900, color: palette.onSurfaceVariant }}>
                MEMBER READING PROGRESS
              </div>
              {progress.map((m) => (
                <div
                  key={`${m.authorId}_${m.canonicalIssueKey}`}
                  style={{
                    backgroundColor: palette.elevated,
                    borderRadius: 8,
                    padding: '8px 10px',
                    fontSize: 12.5,
                  }}
                >
                  <strong>{m.authorName}</strong> — {m.issueTitle} (p. {m.pageIndex + 1} / {m.pageCount || '?'})
                </div>
              ))}
            </div>
          )}

          <div style={{ display: 'flex', flexDirection: 'column', gap: 10, borderTop: `1px solid ${palette.outline}44`, paddingTop: 12 }}>
            <div style={{ fontSize: 11, fontWeight: 900, color: palette.onSurfaceVariant }}>
              CREATE OR JOIN GITHUB NOTES PARTY
            </div>
            <div className="komnibus-field">
              <label style={{ color: palette.onSurfaceVariant }}>Party Name</label>
              <input
                className="komnibus-input"
                placeholder="Batman Reading Club"
                value={partyName}
                onChange={(e) => setPartyName(e.target.value)}
                style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
              />
            </div>
            <div className="komnibus-field">
              <label style={{ color: palette.onSurfaceVariant }}>GitHub Repo (owner/repo)</label>
              <input
                className="komnibus-input"
                placeholder="you/komnibus-notes"
                value={repoInput}
                onChange={(e) => setRepoInput(e.target.value)}
                style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
              />
            </div>
            <div className="komnibus-field">
              <label style={{ color: palette.onSurfaceVariant }}>GitHub Fine-Grained Token</label>
              <input
                className="komnibus-input"
                type="password"
                placeholder="github_pat_..."
                value={tokenInput}
                onChange={(e) => setTokenInput(e.target.value)}
                style={{ backgroundColor: palette.elevated, color: palette.onBackground, border: `1px solid ${palette.outline}` }}
              />
            </div>
            <button
              type="button"
              className="komnibus-primary-btn"
              style={{ backgroundColor: palette.primary, color: palette.onPrimary }}
              onClick={() => void handleJoin()}
            >
              Join / Save Party
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
