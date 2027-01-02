import type { NotesParty, PageNote, PartyMemberProgress } from '../core/models';
import { fetchAllNotes, fetchAllParties, upsertNote } from '../core/db';

function slugifyIssueKey(raw: string): string {
  return raw
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 80) || 'issue';
}

function encodeBase64Utf8(str: string): string {
  const bytes = new TextEncoder().encode(str);
  let bin = '';
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin);
}

function decodeBase64Utf8(b64: string): string {
  const clean = b64.replace(/\s+/g, '');
  const bin = atob(clean);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    bytes[i] = bin.charCodeAt(i);
  }
  return new TextDecoder().decode(bytes);
}

export interface PartySyncSummary {
  newNotesCount: number;
  progress: PartyMemberProgress[];
  errors: string[];
}

async function ghGetJson<T>(url: string, token: string): Promise<{ data: T; sha?: string } | null> {
  const resp = await fetch(url, {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/vnd.github+json',
    },
  });
  if (resp.status === 404) return null;
  if (!resp.ok) throw new Error(`GitHub HTTP ${resp.status}`);
  const payload = (await resp.json()) as { content?: string; sha?: string };
  if (!payload.content) return null;
  const decoded = JSON.parse(decodeBase64Utf8(payload.content)) as T;
  return { data: decoded, sha: payload.sha };
}

async function ghPutJson(
  url: string,
  token: string,
  message: string,
  bodyObj: unknown
): Promise<void> {
  let sha: string | undefined;
  const existingResp = await fetch(url, {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/vnd.github+json',
    },
  });
  if (existingResp.ok) {
    const existing = (await existingResp.json()) as { sha?: string };
    sha = existing.sha;
  }
  const resp = await fetch(url, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/vnd.github+json',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      message,
      content: encodeBase64Utf8(JSON.stringify(bodyObj, null, 2)),
      ...(sha ? { sha } : {}),
    }),
  });
  if (!resp.ok) throw new Error(`GitHub PUT HTTP ${resp.status}`);
}

export async function pushAuthorNotesForIssue(
  party: NotesParty,
  canonicalIssueKey: string,
  notes: PageNote[]
): Promise<void> {
  const slug = slugifyIssueKey(canonicalIssueKey);
  const path = `comics/${slug}/author_${party.authorId}.json`;
  const url = `https://api.github.com/repos/${party.repoOwner}/${party.repoName}/contents/${path}`;
  await ghPutJson(url, party.githubToken, `chore(notes): update ${party.authorName} notes for ${slug}`, {
    authorId: party.authorId,
    authorName: party.authorName,
    canonicalIssueKey,
    updatedAtEpochMs: Date.now(),
    notes,
  });
}

export async function pushReadingProgress(
  party: NotesParty,
  progress: Omit<PartyMemberProgress, 'authorId' | 'authorName' | 'updatedAtEpochMs'>
): Promise<void> {
  const path = `party/progress/author_${party.authorId}.json`;
  const url = `https://api.github.com/repos/${party.repoOwner}/${party.repoName}/contents/${path}`;
  await ghPutJson(url, party.githubToken, `chore(progress): update ${party.authorName}`, {
    ...progress,
    authorId: party.authorId,
    authorName: party.authorName,
    updatedAtEpochMs: Date.now(),
  });
}

/**
 * Syncs all joined Notes Parties on app open. Returns spoiler-free count of new notes
 * and member reading progress.
 */
export async function syncAllPartiesOnOpen(): Promise<PartySyncSummary> {
  const parties = await fetchAllParties();
  if (parties.length === 0) return { newNotesCount: 0, progress: [], errors: [] };

  const localNotes = await fetchAllNotes();
  const localIds = new Set(localNotes.map((n) => n.id));
  let newNotesCount = 0;
  const progressList: PartyMemberProgress[] = [];
  const errors: string[] = [];

  for (const party of parties) {
    try {
      // 1. Fetch member progress files
      const progDirUrl = `https://api.github.com/repos/${party.repoOwner}/${party.repoName}/contents/party/progress`;
      const progDirResp = await fetch(progDirUrl, {
        headers: { Authorization: `Bearer ${party.githubToken}`, Accept: 'application/vnd.github+json' },
      });
      if (progDirResp.ok) {
        const items = (await progDirResp.json()) as { name: string; url: string }[];
        for (const item of items) {
          if (!item.name.endsWith('.json')) continue;
          const file = await ghGetJson<PartyMemberProgress>(item.url, party.githubToken);
          if (file?.data) progressList.push(file.data);
        }
      }

      // 2. Fetch comic note folders
      const comicsUrl = `https://api.github.com/repos/${party.repoOwner}/${party.repoName}/contents/comics`;
      const comicsResp = await fetch(comicsUrl, {
        headers: { Authorization: `Bearer ${party.githubToken}`, Accept: 'application/vnd.github+json' },
      });
      if (comicsResp.ok) {
        const folders = (await comicsResp.json()) as { type: string; url: string }[];
        for (const folder of folders) {
          if (folder.type !== 'dir') continue;
          const subResp = await fetch(folder.url, {
            headers: { Authorization: `Bearer ${party.githubToken}`, Accept: 'application/vnd.github+json' },
          });
          if (!subResp.ok) continue;
          const files = (await subResp.json()) as { name: string; url: string }[];
          for (const f of files) {
            if (!f.name.startsWith('author_') || !f.name.endsWith('.json')) continue;
            const parsed = await ghGetJson<{ notes?: PageNote[] }>(f.url, party.githubToken);
            for (const note of parsed?.data.notes ?? []) {
              if (!localIds.has(note.id)) {
                localIds.add(note.id);
                newNotesCount += 1;
              }
              await upsertNote(note);
            }
          }
        }
      }
    } catch (err) {
      errors.push(`${party.name}: ${err instanceof Error ? err.message : 'Sync failed'}`);
    }
  }

  return { newNotesCount, progress: progressList, errors };
}
