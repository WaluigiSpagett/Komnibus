import type { AutoSyncOffer, Entry, KomnibusSyncSnapshot, Work } from '../core/models';
import { fetchAllEntries, fetchAllWorks, upsertEntry, upsertWork } from '../core/db';

export function resolveAutoSyncOffer(params: {
  githubSyncAutoEnabled: boolean;
  githubSyncRepo: string;
  githubSyncToken: string;
  githubSyncSubfolder: string;
  partyRepoOwner?: string;
  partyRepoName?: string;
  partyGithubToken?: string;
}): AutoSyncOffer | null {
  if (params.githubSyncAutoEnabled) return null;
  if (params.githubSyncRepo.trim() && params.githubSyncToken.trim()) {
    return {
      repo: params.githubSyncRepo.trim(),
      token: params.githubSyncToken.trim(),
      subfolder: params.githubSyncSubfolder.trim() || 'komnibus-sync',
    };
  }
  if (params.partyRepoOwner?.trim() && params.partyRepoName?.trim() && params.partyGithubToken?.trim()) {
    return {
      repo: `${params.partyRepoOwner.trim()}/${params.partyRepoName.trim()}`,
      token: params.partyGithubToken.trim(),
      subfolder: 'komnibus-sync',
    };
  }
  return null;
}

export class SyncMergeEngine {
  static merge(local: KomnibusSyncSnapshot, remote: KomnibusSyncSnapshot): KomnibusSyncSnapshot {
    const workMap = new Map<string, Work>();
    for (const w of local.works) workMap.set(w.id, w);
    for (const w of remote.works) {
      const existing = workMap.get(w.id);
      if (!existing || (w.updatedAtEpochMs ?? 0) >= (existing.updatedAtEpochMs ?? 0)) {
        workMap.set(w.id, { ...existing, ...w });
      }
    }

    const entryMap = new Map<string, Entry>();
    for (const e of local.entries) entryMap.set(e.id, e);
    for (const e of remote.entries) {
      const existing = entryMap.get(e.id);
      if (!existing) {
        entryMap.set(e.id, e);
      } else {
        const furthestPage = Math.max(existing.lastPageRead, e.lastPageRead);
        const latest = e.updatedAtEpochMs >= existing.updatedAtEpochMs ? e : existing;
        entryMap.set(e.id, {
          ...latest,
          lastPageRead: furthestPage,
          isRead: existing.isRead || e.isRead,
        });
      }
    }

    const shelves = Array.from(new Set([...local.customShelves, ...remote.customShelves]));
    const bookmarks: Record<string, number[]> = { ...local.pageBookmarks };
    for (const [k, pages] of Object.entries(remote.pageBookmarks)) {
      const merged = Array.from(new Set([...(bookmarks[k] ?? []), ...pages])).sort((a, b) => a - b);
      bookmarks[k] = merged;
    }

    return {
      works: Array.from(workMap.values()),
      entries: Array.from(entryMap.values()),
      customShelves: shelves,
      pageBookmarks: bookmarks,
      workShelves: { ...(local.workShelves ?? {}), ...(remote.workShelves ?? {}) },
      workReadingStatuses: { ...(local.workReadingStatuses ?? {}), ...(remote.workReadingStatuses ?? {}) },
      completedGuideSteps: Array.from(
        new Set([...(local.completedGuideSteps ?? []), ...(remote.completedGuideSteps ?? [])])
      ),
      pulledItemIds: Array.from(new Set([...(local.pulledItemIds ?? []), ...(remote.pulledItemIds ?? [])])),
      updatedAtEpochMs: Math.max(local.updatedAtEpochMs ?? 0, remote.updatedAtEpochMs ?? 0, Date.now()),
    };
  }
}

function encodeBase64Utf8(str: string): string {
  const bytes = new TextEncoder().encode(str);
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}

function decodeBase64Utf8(b64: string): string {
  const bin = atob(b64.replace(/\s+/g, ''));
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

export async function runGitHubCrossDeviceSync(params: {
  repo: string;
  token: string;
  subfolder: string;
  customShelves: string[];
  pageBookmarks: Record<string, number[]>;
}): Promise<{ merged: KomnibusSyncSnapshot; pushed: boolean }> {
  const cleanedRepo = params.repo.trim().replace(/^https:\/\/github\.com\//i, '').replace(/\.git$/i, '');
  const folder = params.subfolder.trim() || 'komnibus-sync';
  const url = `https://api.github.com/repos/${cleanedRepo}/contents/${folder}/state.json`;

  const local: KomnibusSyncSnapshot = {
    works: await fetchAllWorks(),
    entries: await fetchAllEntries(),
    customShelves: params.customShelves,
    pageBookmarks: params.pageBookmarks,
    updatedAtEpochMs: Date.now(),
  };

  let remote: KomnibusSyncSnapshot | null = null;
  let sha: string | undefined;
  const getResp = await fetch(url, {
    headers: { Authorization: `Bearer ${params.token}`, Accept: 'application/vnd.github+json' },
  });
  if (getResp.status === 401 || getResp.status === 403) {
    throw new Error('GitHub token expired or invalid.');
  }
  if (getResp.ok) {
    const payload = (await getResp.json()) as { content?: string; sha?: string };
    sha = payload.sha;
    if (payload.content) {
      remote = JSON.parse(decodeBase64Utf8(payload.content)) as KomnibusSyncSnapshot;
    }
  }

  const merged = remote ? SyncMergeEngine.merge(local, remote) : local;
  for (const w of merged.works) await upsertWork(w);
  for (const e of merged.entries) await upsertEntry(e);

  const putResp = await fetch(url, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${params.token}`,
      Accept: 'application/vnd.github+json',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      message: 'chore(sync): update Komnibus cross-device state',
      content: encodeBase64Utf8(JSON.stringify(merged)),
      ...(sha ? { sha } : {}),
    }),
  });
  if (!putResp.ok) throw new Error(`GitHub sync upload failed (HTTP ${putResp.status}).`);
  return { merged, pushed: true };
}
