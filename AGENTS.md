## Workflow

- setup: Android SDK (API 37) in `local.properties` (`sdk.dir=...`); Gradle fetches its own JDK 21
- build: `./gradlew assembleDebug`
- test all (CI's format, unit, lint and build checks; CI also runs the emulator tests below): `./gradlew spotlessCheck testDebugUnitTest lintDebug assembleDebug --continue`
- test one module: `./gradlew :core:data:testDebugUnitTest` (or `:app:`, `:core:ui:`, ...); the `forge/*` modules are plain JVM ones: `./gradlew :forge:github:test`
- test one class or case: `./gradlew :app:testDebugUnitTest --tests "fr.arthurbrugiere.forgeline.feed.FeedViewModelTest"` (append `.methodName` for one case)
- emulator tests: `./gradlew :app:connectedDebugAndroidTest :core:data:connectedDebugAndroidTest`
- live contract tests (real forges): `./gradlew :forge:github:liveTest :forge:forgejo:liveTest :forge:gitlab:liveTest :forge:tangled:liveTest :forge:sourcehut:liveTest --continue`, with `LIVE_TEST_PAT`, `CODEBERG_LIVE_TOKEN`, `GITLAB_LIVE_TOKEN`, `SOURCEHUT_LIVE_TOKEN`, `TANGLED_LIVE_HANDLE` and `TANGLED_LIVE_APP_PASSWORD` in the environment; checks without a token are skipped
- screenshots: `./gradlew :app:recordRoborazziDebug` renders `app/src/test/screenshots/` (git-ignored, not compared in CI)
- lint: `./gradlew lintDebug`
- format: `./gradlew spotlessApply` (CI runs `spotlessCheck`; rules in `.editorconfig`)
- baseline profile: `./gradlew :app:generateBaselineProfile` on the managed `pixel6Api34` device
- device benchmarks: `./gradlew :baselineprofile:pixel6Api34BenchmarkReleaseAndroidTest` (startup, scrolling, and `ScreenBenchmark`: long READMEs, big source files, a long issue, with frame, memory and `Forgeline.*` trace-section timings)
- JVM benchmarks: `./gradlew :tools:benchmarks:jmh` (forge response parsing, diffs, CI logs, release notes, markdown; `-Pbenchmarks=TextBenchmark` runs one class)

## Layout

- `app`: screens, view-models, navigation, notifications, widget
- `core/model`, `core/data` (Room cache, repositories), `core/forge` (the forge interface), `core/ui`, `core/markdown`, `core/testing` (fakes)
- `forge/common`, `forge/github`, `forge/gitlab`, `forge/forgejo` (Codeberg, self-hosted Forgejo, and Gitea: gitea.com and self-hosted, see `docs/GITEA.md`), `forge/tangled` (Tangled: read from its index, stars and follows written to the person's AT Protocol server, see `docs/TANGLED.md`), `forge/sourcehut` (git.sr.ht, see `docs/SOURCEHUT.md`): one client per forge
- `baselineprofile`: profile generation and benchmarks
- `config-checks`: tests over the repository itself (workflows, store listing, test conventions, the no-comments rule), run with the unit tests
- `tools/trending`: builds the daily Trending snapshot the `trending.yml` workflow publishes
- `tools/benchmarks`: JMH benchmarks over the pure-Kotlin modules, run by `performance.yml`
- `site`: the landing page; `fastlane/metadata`: store listings; `docs`: per-forge notes, release notes, releasing

## Conventions

- Every change ships with tests: view-model and Robolectric screen tests in `app/src/test`, API tests against recorded fixtures per forge, and a live contract test when a new forge endpoint is used
- Nothing is tied to one forge: a feature a forge can't do is hidden or says so, never faked
- Behaviour choices go in Settings, with the current behaviour as the default
- New Hilt bindings need a twin in the androidTest fake module (`app/src/androidTest/.../di`)
- Product and design rules: `PRODUCT.md` and `DESIGN.md`
- Release: tag `vX.Y.Z` with `docs/release-notes/vX.Y.Z.md` written first; the workflow takes the version name from the tag (see `docs/RELEASING.md`)
- Scheduled workflows: live contract tests nightly at 03:00 UTC, Trending snapshot daily; performance benchmarks run by hand before a release

## Commits

Trunk-based: commit to `main`. Subjects are short imperatives saying what the user gets, as in `git log` (e.g. "Show an issue's parent and sub-issues, and change them", "Mark a pull request's files as viewed"). Each commit is self-contained and does one logical change.
