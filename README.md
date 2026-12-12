# ChatApp (Kotlin Multiplatform)

A Kotlin Multiplatform + Compose Multiplatform chat client for connecting to an OpenAI-compatible HTTPS chat completions server on **Desktop (JVM)** and **Android**.

## Screenshots

### Desktop (Multi-Chat Sidebar, Compaction & Reasoning)

![Desktop Chat](docs/screenshots/desktop-chat.png)

### Default Generation Settings & HTTPS Server Configuration

| Default Generation Settings | Server & Security Settings |
| :---: | :---: |
| ![Default Generation Settings](docs/screenshots/desktop-default-settings.png) | ![HTTPS API Server Settings](docs/screenshots/desktop-server-settings.png) |

### Android / Mobile & Biometric Vault

| Mobile Chat | Biometric Vault Lock |
| :---: | :---: |
| <img src="docs/screenshots/mobile-chat.png" alt="Mobile Chat" width="320" /> | <img src="docs/screenshots/android-vault-lock.png" alt="Android Biometric Vault Lock" width="320" /> |

## Features

- **Strict HTTPS / TLS validation**: Uses OkHttp with the OS/JVM system trust store (Let's Encrypt compatible; plain `http://` URLs are rejected and Android disables cleartext traffic).
- **Multi-chat left sidebar**: Create, switch, duplicate, rename, delete, and clear chats. Persistent collapsible sidebar on Desktop/wide screens and navigation drawer on mobile/compact screens.
- **Duplicate chats**: Fork any conversation (from the sidebar menu or chat top bar) into an independent copy with all messages and per-chat generation settings preserved.
- **Per-chat generation settings**: Every chat maintains its own `model`, `systemPrompt`, `temperature`, `top_p`, and `max_tokens`, persisted across restarts.
- **Default Generation Settings screen**: Dedicated screen to configure default generation settings inherited by newly created chats (with one-click apply to current chat).
- **Manual conversation compaction**: Compact button summarizes older messages via the connected model into a collapsible **Compacted Context** card (optionally keeping the last 2 messages verbatim) to reclaim context window space.
- **Virtualized infinite-scroll message list**: Windowed lazy loading (40-message pages with scroll-position preservation), stable `key`/`contentType`, `@Immutable` models, and non-intrusive bottom tracking keep large conversations smooth.
- **Encrypted local storage**:
  - **Desktop**: AES-256-GCM encrypted vault in OS-private app data (`%LOCALAPPDATA%\ChatApp\secure` on Windows, `~/Library/Application Support/ChatApp/secure` on macOS, `$XDG_DATA_HOME/ChatApp/secure` on Linux) with Windows DPAPI (`CryptProtectData`) master-key protection and owner-only NTFS/POSIX permissions.
  - **Android**: AES-256-GCM encrypted vault in `noBackupFilesDir/secure` (`android:allowBackup="false"`) unlocked on app initialization via **BiometricPrompt + AndroidKeyStore `CryptoObject`** (KEK/DEK architecture, with Device Credential and Keystore-only fallbacks).

## Prerequisites

- **JDK 21** (automatically managed or configured via `JAVA_HOME`)
- **Android SDK** (for `:androidApp` builds — set `ANDROID_HOME` or create a local untracked `local.properties` with `sdk.dir=/path/to/Android/Sdk`)

## Project Structure

- `:shared` — Kotlin Multiplatform module (`commonMain`, `desktopMain`, `androidMain`, `commonTest`, `desktopTest`).
- `:desktopApp` — JVM Compose Desktop launcher (`org.giraffemail.chatapp.desktop.MainKt`).
- `:androidApp` — Android application module (`org.giraffemail.chatapp.android.MainActivity`).

## Installing on Android (GitHub Releases)

1. Open the [**Releases**](https://github.com/pydlv/ChatApp/releases) page on your Android phone and download the latest `ChatApp-<version>-android.apk`.
2. Tap the downloaded `.apk` (enable *"Install unknown apps"* for your browser/Files app if prompted).
3. Optional: Use [Obtainium](https://github.com/ImranR98/Obtainium) pointed at `https://github.com/pydlv/ChatApp` for automatic update checks without Google Play or ADB.

## Running from Source

### Desktop (JVM)

```bash
./gradlew :desktopApp:run
```

### Android (Debug APK)

```bash
./gradlew :androidApp:assembleDebug
```

### Unit Tests

```bash
./gradlew :shared:desktopTest
```

### Automated Releases

Pushing a version tag (e.g. `git tag v1.0.0 && git push origin v1.0.0`) runs [`.github/workflows/release.yml`](.github/workflows/release.yml), verifies unit tests, builds the Android APK (release-signed when repository secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` are configured), and publishes it with `SHA256SUMS.txt` to GitHub Releases.

## Connecting to an OpenAI-Compatible HTTPS Server

1. Launch **ChatApp** and open **Server & Security** settings.
2. Enter your server's HTTPS URL (e.g. `https://api.example.com` or `https://api.example.com:8443`).
3. Confirm the **Chat API Path** (`/v1/chat/completions` by default, or `/chat/completions` if your reverse proxy uses that path).
4. Optionally enter your Bearer API key and click **Test Connection** to verify TLS + discover available models.

## License

Licensed under the [MIT License](LICENSE).
