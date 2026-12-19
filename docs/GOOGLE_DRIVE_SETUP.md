# Tachiyomi / Mihon Carry-Over & Daily Google Drive Backups

Komibus supports **two-way Tachiyomi / Mihon `.tachibk` compatibility** and **automatic daily backups to Google Drive** (and/or any local Android backup folder).

---

## 1. Carrying Over Your Tachiyomi / Mihon Backups

1. Open **Sources** (bottom tab) → tap the **Cloud Sync** icon in the top-right bar.
2. Tap **Import .tachibk** and pick any Tachiyomi, Mihon, TachiyomiSY, or J2K `.tachibk` / `.proto.gz` backup file.
3. Komibus carries over:
   - Your entire library (`BackupManga`), metadata, `favorite` state, and per-series reading mode (`viewer_flags`)
   - All chapter read states, page bookmarks (`lastPageRead`), and reading history timestamps (`BackupHistory`)
   - Categories (`BackupCategory`) mapped onto series tags
   - Subscribed Mihon extension repositories (`BackupExtensionRepos`) automatically added to Komibus

You can also tap **Export .tachibk** anytime to export your Komibus library back into a standard Tachiyomi/Mihon `.tachibk` file.

---

## 2. Setting Up Automatic Daily Backups to Google Drive

Because Komibus is open source with no centralized server, you connect directly to **your own** Google Drive using OAuth 2.0 PKCE with the least-privilege `drive.file` scope (Komibus can **only** access the `Komibus Backups` folder it creates — never any other file in your Drive).

### Quick 2-Minute Google Cloud Setup (Free)
1. Go to [Google Cloud Console](https://console.cloud.google.com/) and create a project (e.g., `Komibus Backup`).
2. Under **APIs & Services → Library**, enable **Google Drive API**.
3. Under **APIs & Services → OAuth consent screen**:
   - Choose **External**, add your app name (`Komibus`), and add your own Gmail address under **Test users**.
4. Under **APIs & Services → Credentials → Create Credentials → OAuth client ID**:
   - Application type: **Android** (Package name `app.komibus` + your signing SHA-1) **or** **iOS / Custom URI / Desktop** allowing custom URI scheme redirect `app.komibus:/oauth2redirect`.
   - Copy the generated **Client ID** (`xxxx.apps.googleusercontent.com`).
5. In Komibus: **Sources → Cloud Sync → Daily Backups to Google Drive**:
   - Paste your Client ID and tap **Connect Google Drive**.
   - Sign in with Google in your browser — you'll be redirected right back to Komibus with **Automatic Daily Backup (24h)** enabled!

### What Gets Backed Up Daily
Every 24 hours (when connected to Wi-Fi/network and battery is not low), `DailyBackupWorker` uploads into your Google Drive `Komibus Backups` folder:
- `komibus-YYYY-MM-DD.tachibk` — Standard Tachiyomi/Mihon-compatible backup
- `komibus-YYYY-MM-DD.komibus.json` — Full Komibus snapshot (also preserves Reading Guides & Pull List rules)

Older backups beyond your selected retention window (`3d`, `7d`, `14d`, or `30d`) are automatically pruned. You can restore any cloud backup with one tap via **Browse & Restore Google Drive Backups**.

### Zero-Setup Alternative: Daily Backup Folder
If you prefer not to create a Google Cloud OAuth Client ID, tap **Pick Daily Backup Folder** in the same sheet to choose any folder on your phone (or a folder synced by Google Drive / Syncthing / Autosync). Komibus will automatically write daily `.tachibk` + `.komibus.json` backups there and prune old copies every 24 hours.
