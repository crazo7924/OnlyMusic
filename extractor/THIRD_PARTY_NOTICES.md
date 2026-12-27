# Third-Party Notices

This module (`:extractor`) contains code adapted from the following open-source
projects:

## NewPipe Extractor

- **Source:** https://github.com/TeamNewPipe/NewPipeExtractor (commit `def457368`)
- **Copyright:** Copyright (C) 2015-2026 Christian Schabesberger and contributors
- **License:** GNU General Public License v3.0 or later (GPL-3.0-or-later)
  (compatible with OnlyMusic's AGPL-3.0-or-later license under GPLv3 Section 13)
- **Files adapted:**
  - `YoutubeStreamResolver.kt` (adapted from `ClientsConstants.java`,
    `YoutubeStreamHelper.java`, `YoutubeParsingHelper.java`, and
    `YoutubeStreamExtractor.java`)
  - `YoutubeSuggestionsClient.kt` (adapted from `YoutubeSuggestionExtractor.java`)

## NewPipe (DownloaderImpl)

- **Source:** https://github.com/TeamNewPipe/NewPipe
- **License:** GNU General Public License v3.0 or later (GPL-3.0-or-later)
- **Files adapted:**
  - `DownloaderImpl.kt` (HTTP client timeout/retry defaults)
