# AGENTS.md

Portable repository context for AI coding agents working on OnlyMusic.
Keep this file free of machine-specific paths and ephemeral state.

## Project Overview

- **App:** OnlyMusic — Android music player (Kotlin, Jetpack Compose, Material 3, Media3, Hilt, Room, OkHttp, nanojson).
- **License:** AGPL-3.0-or-later. Include the SPDX header on new source/build files:
  ```kotlin
  /*
   * SPDX-License-Identifier: AGPL-3.0-or-later
   * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
   */
  ```
- **Toolchain:** Gradle wrapper (`./gradlew`), version catalog in `gradle/libs.versions.toml`, `minSdk = 26`, Java 11 bytecode target (`buildSrc/src/main/kotlin/AndroidConfig.kt`), JDK 21 in CI.
- **Signing:** Optional debug/release signing via `keystore.properties` (see `keystore.properties.example`).

## Module Architecture & Boundaries

| Module | Role | Project Deps |
| --- | --- | --- |
| `:core` | Shared models (`MediaListItem`, `ArtistRef`), repository contracts (`MediaRepository`, `SearchRepository`, `PlaylistPage`, `PlaylistPageState`), shared Compose theme & components | none |
| `:data` | Room DB (`OnlyMusicDatabase`), DAOs, entities, `MusicRepository`, `CachingMusicRepository`, `QueueRepository`, `RecentsRepository`, `SearchHistoryRepository` | `:core` |
| `:extractor` | Self-contained YouTube Music Innertube extractor + cancellable suspending OkHttp/nanojson (`YoutubeMusicRepository`, `DownloaderImpl`, `innertube/*`, `di/ExtractorModule`) | `:core` |
| `:features:player` | Player UI, queue UI, and `PlayerViewModel` | `:core` |
| `:features:search` | Search UI and `SearchViewModel` | `:core`, `:data` |
| `:app` | Entry point, Hilt wiring, navigation, `PlayerService` (`MediaSessionService`), `YouTubeStreamUrlResolver`, `StreamUrlCache` | all modules |
| `buildSrc` | Convention plugins (`onlymusic.android.application`, `onlymusic.android.library`), `AndroidConfig.kt`, `SigningConfig.kt` | — |

Rules:
- Keep OkHttp, `nanojson`, and Innertube/extractor types encapsulated inside `:extractor`.
- Keep feature-specific logic out of `:core` and `:data` unless genuinely shared.
- Repositories in `settings.gradle.kts` use `FAIL_ON_PROJECT_REPOS`; JitPack is scoped to `com.github.TeamNewPipe.*` (used for `nanojson`).

## Key Architectural Invariants

- **Stateless `MediaRepository` pagination:** `YoutubeMusicRepository` is a `@Singleton` and must not hold mutable paging state. `loadPlaylistUri`, `loadAutoPlaylistUri`, and `loadMorePlaylistItems(currentPageState)` are `suspend` functions returning `Result<PlaylistPage>` with an opaque `PlaylistPageState` (`InnertubePageState`). Active paging state lives in `PlayerCustomCommandHandler` (`AtomicReference<PlaylistPageState?>` in `app/.../service/PlayerService.kt`), using `compareAndSet` so stale in-flight pages are discarded after queue changes. `COMMAND_ENQUEUE_PLAYLIST_URI` leaves the active cursor unchanged; `COMMAND_ENQUEUE_RADIO` replaces it so load-more continues the mix; `processLoadStreamUri` / `processLoadMediaItem` clears it to `null`.
- **Structured artist metadata & command pass-through:** `WEB_REMIX` search, radio, and playlist responses provide `ArtistRef` entries with stable YouTube Music `browseId`s. `MainScreen` passes full `MediaListItem` metadata via `PlayerService.buildStreamCommandBundle` so `COMMAND_LOAD_STREAM_URI`, `COMMAND_ENQUEUE_URI`, and `COMMAND_ENQUEUE_NEXT_URI` skip `loadMediaUri()` and preserve `artists`; `loadMediaUri()` remains the fallback for bare URI intents/commands. `CachingMusicRepository` replaces `SongArtistCrossRef` links per song and deduplicates/backfills `Artist` rows by `browseId`.
- **Delegation:** `CachingMusicRepository` delegates `MediaRepository` via `MediaRepository by mediaRepository`.
- **Lazy stream URL resolution:** Search/playlist results carry watch-page URLs. `YouTubeStreamUrlResolver` (Media3 `ResolvingDataSource.Resolver` in `app/.../service/StreamUrlResolver.kt`) resolves direct playable URLs at playback time using `StreamUrlCache` (5-hour TTL) backed by `YoutubeStreamResolver` (`VISIONOS` client; descriptive audio `xtags`/protobuf, `jsoup`, and Rhino JS deciphering are intentionally omitted).
- **Suspending extractor calls & cancellation:** `InnertubeClient`, `YoutubeStreamResolver`, and `YoutubeSuggestionsClient` perform network I/O via `OkHttpClient.executeCancellable` (`enqueue` + `suspendCancellableCoroutine`, cancelling the OkHttp `Call` on coroutine cancellation) and read response bodies on `Dispatchers.IO`. When wrapping them, rethrow `CancellationException` and catch `Exception` (not `Throwable`) so fatal JVM `Error`s propagate.
- **Room migrations & schemas:** Checked-in schemas live in `data/schemas/dev.crazo7924.onlymusic.data.db.OnlyMusicDatabase/` (currently v1–v5). Any entity/DB change requires incrementing the DB version, writing a migration, and committing the exported schema JSON.
- **Hilt/Kotlin workaround:** `app/build.gradle.kts` keeps `ksp(libs.kotlin.metadataJvm)` to avoid Hilt metadata lag on newer Kotlin releases. Do not remove without verifying Hilt KSP builds.

## Build, Lint & Test Commands

Run from repository root:

```bash
./gradlew detekt --continue
./gradlew testDebugUnitTest --continue
./gradlew assembleDebug
./gradlew :app:compileDebugAndroidTestKotlin   # compile-check instrumented tests without a device
./gradlew :app:connectedDebugAndroidTest       # requires device/emulator
```

Notes:
- Unit tests run with `-XX:+EnableDynamicAgentLoading` (configured in root `build.gradle.kts` for MockK/ByteBuddy on JDK 21+).
- Shared `detekt.yml` applies to every subproject with `dev.detekt`. Active rules to watch include `TooManyFunctions`, `LongParameterList`, `LongMethod`, `UnusedPrivateFunction`, `MagicNumber`, and `IgnoredReturnValue`.

## Testing Conventions

- Never rely on live YouTube/Innertube network calls in unit or instrumented tests; use canned JSON fixtures, fakes, or mocks.
- `:app` instrumented tests run under `HiltTestRunner` and install `TestRepositoryModule` (replacing `RepositoryModule` and `ExtractorModule`) with `FakeMusicRepository`.
- Keep unit tests in `<module>/src/test/` and UI/service tests in `<module>/src/androidTest/`.

## Git & Workflow Conventions

- Trunk-based development on `main` (do not push directly to `main`); use short-lived branches (`feat/`, `fix/`, `refactor/`, `chore/`, `docs/`).
- Use Conventional Commits (e.g., `refactor(media): make playlist pagination stateless`).
- Wrap commit message lines at **max 72 characters**.
- Do not stage/commit local `.idea/` modifications unless explicitly requested.
