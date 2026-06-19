# Fix: delayed / stale tab previews on Firefox for Android

## Symptom

On Android, the tab preview (thumbnail) shown in the tab tray is **always a few
seconds out of date** — after you scroll, interact with a page, or a page
finishes loading, opening the tab switcher shows the page as it looked a moment
*before*, never its current state.

## Root cause

Tab thumbnails have an asynchronous **write** path and a **read** path that are
not synchronized, and the navigation into the tab tray does not wait for the
write to finish.

**Write path** — `BrowserThumbnails.requestScreenshot()`
(`mobile/android/android-components/components/browser/thumbnails/.../BrowserThumbnails.kt`):

```kotlin
engineView.captureThumbnail { bitmap ->          // async GeckoView compositor round-trip
    ...
    store.dispatch(ContentAction.UpdateThumbnailAction(tabId, bitmap))
}
```

`engineView.captureThumbnail { … }` is **fire-and-forget**. The callback (and the
resulting `UpdateThumbnailAction`) arrives only after the compositor responds —
this is the slow, "few seconds" part. `ThumbnailsMiddleware` then persists the
bitmap to **disk**, also asynchronously.

**Read path** — the tab tray loads the thumbnail from **disk** via
`ThumbnailLoader.loadIntoView` → `ThumbnailStorage.loadThumbnail`.

**The race** — both Fenix tab-counter handlers requested a screenshot and then
navigated to the tray *immediately*:

- `BaseBrowserFragment.onTabCounterClicked` (classic toolbar)
- `BrowserToolbarMiddleware` `TabCounterClicked` (redesigned toolbar)

```kotlin
thumbnailsFeature()?.requestScreenshot()   // async, not awaited
navController.nav(... tabs tray ...)        // runs now, reads the OLD thumbnail from disk
```

So the tray opens and reads the **previously** captured thumbnail from disk
before the fresh capture has been taken and stored — exactly "delayed, like it
was taken a few seconds before." The same is true after scrolling/interacting,
because no fresh capture has landed on disk by the time the tray reads it.

## The fix

Give `requestScreenshot` an optional completion callback that fires **after** the
capture completes and the store has been updated, and **gate the tab-tray
navigation on it** so the tray reads an up-to-date thumbnail.

Changed files (paths mirror `mozilla-unified`):

| File | Change |
| --- | --- |
| `…/browser/thumbnails/.../BrowserThumbnails.kt` | `requestScreenshot(onScreenshotResult: ((Bitmap?) -> Unit)? = null)`; the callback is always invoked — with the captured bitmap (after the store update) or `null` (low memory / no bitmap / no tab). |
| `…/fenix/.../browser/BaseBrowserFragment.kt` | `onTabCounterClicked` now navigates inside the screenshot callback (classic toolbar). |
| `…/fenix/.../components/toolbar/BrowserToolbarMiddleware.kt` | `TabCounterClicked` now navigates inside the screenshot callback (redesigned toolbar); `next(action)` is still dispatched synchronously so telemetry is unaffected. |
| `…/browser/thumbnails/.../BrowserThumbnailsTest.kt` | New unit tests for the callback contract. |
| `…/fenix/.../components/toolbar/BrowserToolbarMiddlewareTest.kt` | Updated the two tab-counter tests for the callback-gated navigation. |

The pre-existing no-argument call site (swipe-to-switch-tabs in
`BrowserFragment.setupToolbarSwipeBehavior`) keeps working via the default
`null` argument.

The complete change is also provided as [`fix.patch`](./fix.patch), which applies
cleanly on top of `mozilla-unified` revision
`cb02e3b15a8a302eb32ef040f152ebe72687cd2c`.

## Source

Firefox is no longer developed on GitHub. The fix was made against the live tree
at <https://hg-edge.mozilla.org/mozilla-unified/> (using the official Git mirror
`https://github.com/mozilla-firefox/firefox` for a blobless sparse checkout).

## Tests / verification

Two layers of tests:

1. **In-tree unit tests** (the ones that ship with Firefox) — added/updated in
   `BrowserThumbnailsTest.kt` and `BrowserToolbarMiddlewareTest.kt`. These run in
   CI with:

   ```sh
   # from mobile/android/android-components
   ./gradlew :browser-thumbnails:testDebugUnitTest
   # from mobile/android/fenix
   ./gradlew :app:testDebugUnitTest --tests "*BrowserToolbarMiddlewareTest*"
   ```

   Running these *here* is not practical: the in-tree Gradle build first requires
   `./mach configure` to produce `config.status.json` across the whole tree (see
   `mobile/android/gradle/mozconfig.gradle`), i.e. a full checkout plus a complete
   `mach` bootstrap. That is an environment/scale limitation, not a sandbox one.

2. **Standalone verification harness** (`verification/`) — so the fix can be run
   and proven *without* the full Mozilla build. It compiles the **real, modified
   `BrowserThumbnails.kt` verbatim** against tiny stand-ins for its dependencies
   and exercises the behaviour, including the new callback contract:

   ```sh
   cd verification && gradle test
   ```

   Result:

   ```
   BrowserThumbnailsFixVerificationTest > feature captures thumbnail when a site finishes loading and first paint PASSED
   BrowserThumbnailsFixVerificationTest > requestScreenshot invokes completion callback with captured bitmap after updating the store PASSED
   BrowserThumbnailsFixVerificationTest > requestScreenshot invokes completion callback with null when no bitmap is captured PASSED
   BrowserThumbnailsFixVerificationTest > requestScreenshot invokes completion callback with null and does not capture when low on memory PASSED
   BrowserThumbnailsFixVerificationTest > requestScreenshot works without a completion callback PASSED
   BrowserThumbnailsFixVerificationTest > feature does not capture after being stopped PASSED
   BUILD SUCCESSFUL
   ```

   > `verification/src/main/kotlin/mozilla/components/browser/thumbnails/BrowserThumbnails.kt`
   > is an exact copy of the patched production file used as the compilation target
   > for the harness.

## Layout of this repo

```
README.md          – this document
fix.patch          – the full change as a git diff (applies to mozilla-unified)
mobile/android/…   – the modified production + test files at their real upstream paths
verification/      – standalone Gradle/Kotlin harness that runs the fix logic green
```
