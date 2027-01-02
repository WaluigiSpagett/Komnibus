import { describe, expect, it } from 'vitest';
import { zipSync, strToU8 } from 'fflate';
import {
  decryptBytes,
  encodeBase64Url,
  encryptBytes,
  generateSessionKey,
  isEncryptedPayload,
  sealPartyToken,
  unsealPartyToken,
} from '../sync/syncSecretCrypto';
import { SyncMergeEngine, resolveAutoSyncOffer } from '../sync/githubCrossDeviceSync';
import {
  CoverAndSplashClassifier,
  SmartPanelNavigationPlanner,
} from '../reader/smartPanelEngine';
import {
  computePageDHash,
  hammingDistance,
  isNoteTrustedForPage,
} from '../notes/pageVisualHasher';
import { SuwayomiClient } from '../sources/suwayomiClient';
import { LocalCbzPageSource } from '../reader/archivePageSource';
import { DARK_PALETTES, LIGHT_PALETTES, resolvePalette } from '../theme/palettes';

describe('SyncSecretCrypto', () => {
  it('encrypts and decrypts KENC AES-256-GCM payloads', async () => {
    const key = generateSessionKey();
    const plaintext = strToU8('{"komnibus":"sync-test-payload"}');
    const sealed = await encryptBytes(plaintext, key);
    expect(isEncryptedPayload(sealed)).toBe(true);
    const decrypted = await decryptBytes(sealed, key);
    expect(decrypted).not.toBeNull();
    expect(new TextDecoder().decode(decrypted!)).toBe('{"komnibus":"sync-test-payload"}');
    expect(encodeBase64Url(key).length).toBeGreaterThan(30);
  });

  it('seals and unseals party tokens with HKDF-SHA256', async () => {
    const envelope = await sealPartyToken('party_pat_secret', 'sync_pat_master');
    expect(envelope?.startsWith('v1:')).toBe(true);
    const opened = await unsealPartyToken(envelope!, 'sync_pat_master');
    expect(opened).toBe('party_pat_secret');
    const wrong = await unsealPartyToken(envelope!, 'wrong_token');
    expect(wrong).toBeNull();
  });
});

describe('SyncMergeEngine & AutoSyncOffer', () => {
  it('keeps furthest reading progress and unions shelves and bookmarks', () => {
    const merged = SyncMergeEngine.merge(
      {
        works: [{ id: 'w1', sourceId: 'local', externalKey: 'a.cbz', title: 'Local', format: 'WESTERN_COMIC', inLibrary: true }],
        entries: [{ id: 'e1', workId: 'w1', externalKey: 'a.cbz', title: '#1', number: 1, type: 'ISSUE', pageCount: 22, lastPageRead: 4, isRead: false, updatedAtEpochMs: 100 }],
        customShelves: ['Favorites'],
        pageBookmarks: { e1: [2] },
      },
      {
        works: [{ id: 'w2', sourceId: 'local', externalKey: 'b.cbz', title: 'Remote', format: 'MANGA', inLibrary: true }],
        entries: [{ id: 'e1', workId: 'w1', externalKey: 'a.cbz', title: '#1', number: 1, type: 'ISSUE', pageCount: 22, lastPageRead: 15, isRead: false, updatedAtEpochMs: 200 }],
        customShelves: ['Sci-Fi'],
        pageBookmarks: { e1: [7] },
      }
    );
    expect(merged.works).toHaveLength(2);
    expect(merged.entries.find((e) => e.id === 'e1')?.lastPageRead).toBe(15);
    expect(merged.customShelves).toEqual(['Favorites', 'Sci-Fi']);
    expect(merged.pageBookmarks.e1).toEqual([2, 7]);
  });

  it('offers auto-sync from party repo credentials when auto-sync is off', () => {
    expect(
      resolveAutoSyncOffer({
        githubSyncAutoEnabled: false,
        githubSyncRepo: '',
        githubSyncToken: '',
        githubSyncSubfolder: '',
        partyRepoOwner: 'will',
        partyRepoName: 'notes',
        partyGithubToken: 'ptok',
      })
    ).toEqual({ repo: 'will/notes', token: 'ptok', subfolder: 'komnibus-sync' });
  });
});

describe('SmartPanelEngine', () => {
  it('skips artist-credited covers and full-page splashes', () => {
    const cover = [
      { left: 0.02, top: 0.02, right: 0.98, bottom: 0.98 },
      { left: 0.05, top: 0.85, right: 0.45, bottom: 0.95 },
    ];
    expect(CoverAndSplashClassifier.isCoverOrNoZoomSplash(cover, 0, false, 0)).toBe(true);
  });

  it('supports backwards tap across pages and deduplicates double spreads', () => {
    const back = SmartPanelNavigationPlanner.resolveStepNavigation({
      currentPage: 2,
      pageCount: 10,
      stopIndex: 0,
      stopCount: 4,
      delta: -1,
    });
    expect(back).toEqual({ type: 'changePage', pageIndex: 1, startAtLastStop: true });

    const deduped = SmartPanelNavigationPlanner.deduplicatePanels([
      { left: 0.05, top: 0.05, right: 0.45, bottom: 0.45 },
      { left: 0.06, top: 0.06, right: 0.44, bottom: 0.44 },
      { left: 0.55, top: 0.05, right: 0.95, bottom: 0.45 },
    ]);
    expect(deduped).toHaveLength(2);
  });
});

describe('PageVisualHasher', () => {
  it('computes stable 9x8 dHash and trusts matching hashes across page offsets', () => {
    const gray = Array.from({ length: 72 }, (_, i) => (i % 9) * 25);
    const h1 = computePageDHash(gray).toString(16).padStart(16, '0');
    expect(hammingDistance(h1, h1)).toBe(0);
    expect(isNoteTrustedForPage(2, h1, 5, h1)).toBe(true);
    expect(isNoteTrustedForPage(2, '0000000000000000', 5, 'ffffffffffffffff')).toBe(false);
  });
});

describe('SuwayomiClient & Palettes & CBZ', () => {
  it('resolves relative Suwayomi URLs', () => {
    const c = new SuwayomiClient('https://suwayomi.example.com/');
    expect(c.resolvedUrl('/api/v1/manga/4/thumbnail')).toBe(
      'https://suwayomi.example.com/api/v1/manga/4/thumbnail'
    );
    expect(c.resolvedUrl('https://cdn.test/1.jpg')).toBe('https://cdn.test/1.jpg');
  });

  it('includes all 7 dark and 6 light hero palettes plus E-Ink mode', () => {
    expect(DARK_PALETTES).toHaveLength(7);
    expect(LIGHT_PALETTES).toHaveLength(6);
    expect(resolvePalette(true, 'FOUR_COLOR_CLASSIC', 'CAPED_NOIR', true).id).toBe('E_INK');
    expect(resolvePalette(false, 'FOUR_COLOR_CLASSIC', 'CAPED_NOIR', false).primary).toBe('#E62429');
  });

  it('parses and naturally sorts image entries from a CBZ archive', () => {
    const archive = zipSync({
      'page10.png': new Uint8Array([1, 2, 3]),
      'page2.jpg': new Uint8Array([4, 5, 6]),
      '__MACOSX/._page2.jpg': new Uint8Array([0]),
      'ComicInfo.xml': strToU8('<ComicInfo/>'),
    });
    const source = new LocalCbzPageSource(archive, 'test.cbz');
    expect(source.pageCount).toBe(2);
    expect(source.computeFastFileFingerprint()).toContain('test.cbz');
    source.dispose();
  });
});
