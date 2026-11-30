# Warnings no test stands behind

When the comments were dropped (2026-11-30), these warnings were all that kept a mistake from being made again. Give each one a test or a check, then take it off the list. The old words are in git: `git show c9a8d933^:<file>`.

## Broken on purpose, and no test failed

17 of the lines the comments warned about were each broken in turn, running their module's JVM tests. Eight were caught. These nine weren't:

| Where | What must hold | Why |
|---|---|---|
| `app/.../di/HttpEngine.kt` | Every engine shares one connection pool | Pictures served by a forge's own host opened a second connection beside the API's |
| `app/.../di/HttpEngine.kt` | Every engine shares one dispatcher | Each engine kept threads of its own |
| `app/.../ui/Common.kt`, `rememberNow` | The time isn't read again on a mere recomposition | Every recomposition handed every row a new time, so all were drawn again |
| `app/.../ui/Common.kt`, `rememberNow` | The time is read again when the screen comes back to the front | "5m" stays "5m" otherwise |
| `app/.../ui/LineNumbers.kt` | The column is measured at the reader's text size | A fixed width broke "123" over two lines at large text |
| `app/src/main/AndroidManifest.xml` | WorkManager's initializer stays removed | It would run at launch and slow it |
| `core/data/.../issue/IssueRepository.kt`, transfer | What is kept is dropped before the change is announced | Whoever hears of it would find the old place still kept |
| `forge/gitlab/.../trending/GitLabTrendingCrawler.kt` | The top 5,000 projects are read (50 pages of 100) | Fewer pages lose the projects around 11 stars |
| `forge/gitlab/.../GitLabFeedApi.kt` | `reopened` is read beside `opened` | GitLab says "opened" for both, so this one is rarely seen |

## Not tried: no JVM test reaches them

| Where | What must hold | Why |
|---|---|---|
| `baselineprofile/.../Journeys.kt` | A list is found again for each fling | One held from before goes stale when the screen swaps its loading state for its content |
| `baselineprofile/.../Journeys.kt` | A tab is found by its description, and a missing one fails | Looked for by text, tabs were skipped and the profile recorded without them |
| `baselineprofile/.../Journeys.kt` | Back is pressed until the tabs show, looking before each press | A single press didn't always get there |
| `app/.../widget/InboxWidget.kt` | The repositories are injected lazily | They open the database, at launch otherwise |
| `.github/workflows/trending.yml`, `fetch` | Six tries, 10 s apart and doubling | GitHub Pages answered 503 for a few seconds and failed a whole run (2026-11-17) |
| `.github/workflows/live.yml` | `LIVE_TEST_PAT` is a person's token, never `GITHUB_TOKEN` | GitHub answers the workflow's own 403 for `/user`, notifications and stars |
| `gradle.properties` | `versionCode` and `versionName` keep their two lines | F-Droid's recipe rewrites them |

## How far this goes

The other warnings (about 120 with a date, a crash or a "Regression:", and 157 milder ones) were matched to tests by their words, not broken. Every "Regression:" outside `Journeys.kt` and those above appears to have a test, going by its name; the milder ones were only skimmed, so one may be missing here.
