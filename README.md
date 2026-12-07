# GitHub Tools

Manage your GitHub account entirely from your Android phone — no computer needed. Browse repositories as folders, view and edit code, and upload single files or **whole folders** with their exact structure, in one commit.

- **Package:** `com.zeronmodz.githubtools`
- **App name:** GitHub Tools
- **Version:** 1.0 (versionCode 1)
- **Min Android:** 8.0 (API 26) · **Target:** Android 16 (API 36)

> **Push note for maintainers:** this repo was created with a 1-commit
> `README.md` (the default GitHub title). When pushing this source for
> the first time, fetch the remote README and merge it instead of
> force-overwriting — in practice the remote README is only the default
> title, and this file is its intended replacement.

## Features

### Sign in — every token way GitHub offers
- **Personal Access Token (primary):** classic PAT (`repo` scope) or fine-grained PAT (Contents: read & write). Paste it once; it is stored encrypted (AES-256-GCM, Android Keystore) and never leaves the device except to `api.github.com`.
- **OAuth Device Flow:** create an OAuth App (GitHub → Settings → Developer settings → OAuth Apps), paste its client ID in Settings, then sign in with a code on `github.com/login/device`. No client secret needed.
- **Any other Bearer token:** an OAuth token or a GitHub App installation token also works — paste it as a token. GitHub decides what the token can do; the app only sends it as `Authorization: Bearer`.

### Repositories
- All your repos, newest-updated first, paginated, with search.
- Folder-style cards: public/private, language, stars, last updated.
- Create a repository, delete one (with confirmation), star / unstar.

### Repo browser — the real folder structure
- Branch selector, recursive git tree, breadcrumbs, in-folder filter.
- Tap a folder to open it, tap a file to view it. Sizes shown for files.

### File viewer
- Text files with line numbers and real syntax highlighting (Kotlin, Java, XML, JSON, Gradle, Markdown).
- Binary / large files (> 1 MB) are detected and offered for download instead of rendered.
- Copy to clipboard, download to the device.

### Code editor
- Monospace editing, save with a commit message (create or update).
- Create new files, create folders (via `.gitkeep`), delete files, delete whole folders in one commit, rename files.

### Single file upload
- Pick any file from the file manager. ≤ 1 MB goes through the Contents API; larger files use the blob/commit path. One commit either way.

### Bulk folder upload (the flagship)
Pick a folder and the app recreates its **exact** structure in the repo — every subfolder, every file name — in **one commit**:
1. Recursively scans the folder (system file picker / SAF). `.git` is skipped. Empty folders get a `.gitkeep` so they survive.
2. Creates one blob per file, **5 in parallel**.
3. Builds one tree, one commit on the branch head, moves the branch ref.
4. Shows per-file progress, lists failures, and offers **retry failed files only**.

### Design
- Material 3, Google Material colors, dynamic color on Android 12+ (from wallpaper).
- Themes: System / Light / Dark / **AMOLED black**, plus 5 seed colours.
- Every screen works in light and dark.

### Shizuku — honest note
**Shizuku does not speed up uploads or the network.** Upload speed here comes from parallel blob uploads + one single commit + OkHttp connection pooling. Shizuku is offered only as an *optional* way to read a picked folder's files directly from the filesystem when the system picker is awkward. The app works **fully without Shizuku** (SAF). If Shizuku is not installed, the option is hidden silently.

## How to get a token
1. On github.com: profile → Settings → Developer settings → Personal access tokens.
2. Classic: *Generate new token (classic)*, tick `repo`.
   Fine-grained: *Generate new token*, pick your repositories, set **Contents → Read and write**.
3. Copy the token (shown once) and paste it in the app. Never share it.

## Build
```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```
CI (`.github/workflows/android.yml`) builds the debug APK on every push to `main` and on pull requests. JDK 17, Gradle 9.5.0, AGP 9.3.3, Kotlin 2.2.20, Compose BOM 2026.12.00 (Material 3 1.5.0).

## Releases
Every release ships the APK **and** a source-code zip of the exact source that was built (e.g. `GitHubTools-v1.0-source.zip`).

## Limits (honest)
- GitHub caps a single blob at 100 MB — bigger files are refused with a clear message.
- GitHub's API rate limit applies (5,000 requests/hour for an authenticated user); bulk upload uses ~1 request per file + 3.
- The recursive tree API truncates past 100,000 entries; extremely large repos may show an incomplete tree.
- Nothing here is proven on a real phone yet — see `REPORT.md`. CI is the compile proof.
