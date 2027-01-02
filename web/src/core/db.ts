import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import type { Entry, NoteReply, NotesParty, PageNote, Work } from './models';

interface KomnibusDbSchema extends DBSchema {
  works: { key: string; value: Work };
  entries: { key: string; value: Entry; indexes: { 'by-workId': string } };
  files: { key: string; value: Blob };
  thumbnails: { key: string; value: string };
  notes: { key: string; value: PageNote; indexes: { 'by-issue': string } };
  replies: { key: string; value: NoteReply; indexes: { 'by-note': string } };
  parties: { key: string; value: NotesParty };
}

let dbPromise: Promise<IDBPDatabase<KomnibusDbSchema>> | null = null;

export function getDb(): Promise<IDBPDatabase<KomnibusDbSchema>> {
  if (!dbPromise) {
    dbPromise = openDB<KomnibusDbSchema>('komnibus-web-v1', 1, {
      upgrade(db) {
        if (!db.objectStoreNames.contains('works')) {
          db.createObjectStore('works', { keyPath: 'id' });
        }
        if (!db.objectStoreNames.contains('entries')) {
          const entries = db.createObjectStore('entries', { keyPath: 'id' });
          entries.createIndex('by-workId', 'workId');
        }
        if (!db.objectStoreNames.contains('files')) {
          db.createObjectStore('files');
        }
        if (!db.objectStoreNames.contains('thumbnails')) {
          db.createObjectStore('thumbnails');
        }
        if (!db.objectStoreNames.contains('notes')) {
          const notes = db.createObjectStore('notes', { keyPath: 'id' });
          notes.createIndex('by-issue', 'canonicalIssueKey');
        }
        if (!db.objectStoreNames.contains('replies')) {
          const replies = db.createObjectStore('replies', { keyPath: 'id' });
          replies.createIndex('by-note', 'noteId');
        }
        if (!db.objectStoreNames.contains('parties')) {
          db.createObjectStore('parties', { keyPath: 'partyId' });
        }
      },
    });
  }
  return dbPromise;
}

export async function requestPersistentStorage(): Promise<boolean> {
  if (typeof navigator !== 'undefined' && navigator.storage && navigator.storage.persist) {
    try {
      return await navigator.storage.persist();
    } catch {
      return false;
    }
  }
  return false;
}

export async function upsertWork(work: Work): Promise<void> {
  const db = await getDb();
  await db.put('works', work);
}

export async function deleteWork(workId: string): Promise<void> {
  const db = await getDb();
  const entries = await db.getAllFromIndex('entries', 'by-workId', workId);
  const tx = db.transaction(['works', 'entries', 'files', 'thumbnails'], 'readwrite');
  await tx.objectStore('works').delete(workId);
  await tx.objectStore('thumbnails').delete(workId);
  for (const e of entries) {
    await tx.objectStore('entries').delete(e.id);
    if (e.localFileKey) {
      await tx.objectStore('files').delete(e.localFileKey);
    }
  }
  await tx.done;
}

export async function fetchAllWorks(): Promise<Work[]> {
  const db = await getDb();
  return db.getAll('works');
}

export async function upsertEntry(entry: Entry): Promise<void> {
  const db = await getDb();
  await db.put('entries', entry);
}

export async function fetchEntriesForWork(workId: string): Promise<Entry[]> {
  const db = await getDb();
  const list = await db.getAllFromIndex('entries', 'by-workId', workId);
  return list.sort((a, b) => a.number - b.number);
}

export async function fetchAllEntries(): Promise<Entry[]> {
  const db = await getDb();
  return db.getAll('entries');
}

export async function saveFileBlob(key: string, blob: Blob): Promise<void> {
  const db = await getDb();
  await db.put('files', blob, key);
}

export async function getFileBlob(key: string): Promise<Blob | undefined> {
  const db = await getDb();
  return db.get('files', key);
}

export async function saveThumbnail(workId: string, dataUrl: string): Promise<void> {
  const db = await getDb();
  await db.put('thumbnails', dataUrl, workId);
}

export async function getThumbnail(workId: string): Promise<string | undefined> {
  const db = await getDb();
  return db.get('thumbnails', workId);
}

export async function fetchAllThumbnails(): Promise<Record<string, string>> {
  const db = await getDb();
  const keys = await db.getAllKeys('thumbnails');
  const out: Record<string, string> = {};
  for (const k of keys) {
    const val = await db.get('thumbnails', k);
    if (val) out[k] = val;
  }
  return out;
}

export async function upsertNote(note: PageNote): Promise<void> {
  const db = await getDb();
  await db.put('notes', note);
}

export async function deleteNote(noteId: string): Promise<void> {
  const db = await getDb();
  await db.delete('notes', noteId);
}

export async function fetchNotesForIssue(canonicalIssueKey: string): Promise<PageNote[]> {
  const db = await getDb();
  return db.getAllFromIndex('notes', 'by-issue', canonicalIssueKey);
}

export async function fetchAllNotes(): Promise<PageNote[]> {
  const db = await getDb();
  return db.getAll('notes');
}

export async function upsertReply(reply: NoteReply): Promise<void> {
  const db = await getDb();
  await db.put('replies', reply);
}

export async function fetchRepliesForNote(noteId: string): Promise<NoteReply[]> {
  const db = await getDb();
  const list = await db.getAllFromIndex('replies', 'by-note', noteId);
  return list.sort((a, b) => a.createdAtEpochMs - b.createdAtEpochMs);
}

export async function upsertParty(party: NotesParty): Promise<void> {
  const db = await getDb();
  await db.put('parties', party);
}

export async function deleteParty(partyId: string): Promise<void> {
  const db = await getDb();
  await db.delete('parties', partyId);
}

export async function fetchAllParties(): Promise<NotesParty[]> {
  const db = await getDb();
  return db.getAll('parties');
}
