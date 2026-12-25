# Tachiyomi / Mihon Carry-Over & 3-Click Google Drive Backups

Komnibus makes migrating from Tachiyomi/Mihon and backing up to Google Drive effortless — **no OAuth Client IDs or developer setup required**.

---

## 1. Carrying Over Your Tachiyomi / Mihon Backups

1. Open **Sources** (bottom tab) → tap the **Cloud Sync** icon in the top-right bar.
2. Tap **Import .tachibk** and pick any Tachiyomi, Mihon, TachiyomiSY, or J2K `.tachibk` / `.proto.gz` backup file.
3. Komnibus carries over your library, chapter read states, page bookmarks, reading history, categories, and Mihon extension repos.

---

## 2. Google Drive & Automatic Daily Backups (Zero Setup)

Komnibus gives you three effortless layers of protection:

1. **Automatic Android Google Cloud Backup (0 Clicks)**
   - Configured via `data_extraction_rules.xml` (`komnibus.db` + preferences, excluding heavy download caches).
   - Android automatically backs up your Komnibus library & reading progress to your Google account via **Settings → Google → Backup**.
2. **Save `.tachibk` Directly to Google Drive (2–3 Clicks)**
   - Tap **Save .tachibk Directly to Google Drive** in **Sources → Cloud Sync**.
   - Komnibus generates a fresh `komnibus-YYYY-MM-DD.tachibk` and hands it straight to Android's native **Save to Drive** screen.
3. **Automatic Daily Backup Folder (Every 24 Hours)**
   - Tap **Pick Daily Folder** and choose any folder on your phone (e.g., `Documents/KomnibusBackups`, or a folder synced to Drive/Syncthing).
   - Toggle **Daily Auto-Backup Folder (Every 24h)** ON and pick your retention window (`3d`, `7d`, `14d`, or `30d`). Komnibus writes daily `.tachibk` copies automatically and prunes older ones.
