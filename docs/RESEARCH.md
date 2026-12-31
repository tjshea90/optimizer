# What Android 10 allows, and what it does

Read on 2026-12-29 from the sources of `android-10.0.0_r47` (the tablet is QP1A.190711.020), LineageOS 17.1 for installd and MediaProvider,
and the owner's own app repositories. `[tablet]` = seen in a report from the real tablet, `[source]` = read in the code, `[lab]` = measured in the emulator (`docs/MEASURED.md`).

## Clearing another app's cache
- `PackageManager.deleteApplicationCacheFiles` needs `INTERNAL_DELETE_CACHE_FILES`, which only Android itself gets [source]. `pm clear` wipes the whole app; `pm` on Android 10 has no cache-only option.
- `StorageManager.allocateBytes` lets an app make Android free caches, but Android picks which ones and keeps 10 % (or 5 GB) back. Not a choice of apps, so not used [source: StorageManagerService, installd freeCache].
- So: Settings > App info > Storage & cache > **Clear cache**, pressed by an accessibility service. No dialog follows it. The button stays grey while the size is computed, when the cache is 0, and after it was pressed [source: AppStorageSettings].
- **Clear storage sits beside it** (same row) and opens a dialog that wipes the app. Never pressed, and no dialog is ever confirmed on that page.
- What Clear cache removes [source: installd clearAppData with FLAG_CLEAR_CACHE_ONLY and FLAG_CLEAR_CODE_CACHE_ONLY]: the contents of the app's `cache` and `code_cache` folders and of `Android/data/<app>/cache`. Nothing else. Cookies, history, logins, open tabs and settings live in `files`, `databases`, `shared_prefs`, `app_*`.
- The app is not stopped by it ("we don't care if the app is unfrozen and still able to run"), and Android may do the same to a running app at any time when space is short, so apps have to cope.
- How big a cache is: `StorageStatsManager.queryStatsForPackage` needs Usage access (or `pm grant ... PACKAGE_USAGE_STATS`). The same figure greys the button in Settings. It counts blocks owned by the app's cache group; an empty cache still counts a few 4 KB folders. It can lag behind what an app wrote in the last half minute.

### Kestrel (`app.kestrel.browser.gecko`, repo Browser)
- `cache/`: the page cache (`cache2`), page previews (`thumbs`), engine scratch (`gecko_temp`, once 561 MB on the tablet), the engine's start-up cache. `files/mozilla/<profile>`: cookies, history, logins, site data. `files/tabstate`, `files/lastlook`: open tabs. So Clear cache keeps all of them [source: StorageMap.kt, StorageTidy.kt].
- The engine treats a vanished cache entry as a miss (Kestrel's own tidy deletes entries while it runs).
- Cost: the first start afterwards rebuilds the engine's start-up cache, and pages load from the network again.

### Brave (`com.brave.browser`)
- Chromium keeps `Cache` and `Code Cache` in `cache/`, and cookies, history, tabs and logins in `app_chrome/Default` and `app_tabs`.

## Putting an app to sleep
- What really stops an app: **Force stop**. Android then marks it "stopped": its alarms, jobs and services are gone and it gets no broadcasts until the owner opens it (or another app opens it). `ApplicationInfo.FLAG_STOPPED` shows the state and any app may read it.
- `killBackgroundProcesses` only ends processes; services and alarms bring them back. Standby buckets, app suspension and background restriction need system permissions. So: App info > **Force stop** > OK, as Launcher does it on this tablet.
- [tablet] Launcher's report of 2026-12-26: 3.4 s from opening a cold App info page to the press, 0.6 s to OK, 0.9 s until the dialog closed. Labels "Force stop" and "OK" are as in Android's source.
- Side effects that must not happen to the wrong app [source]: a force stop of an app with an **enabled accessibility service** switches that service off (AccessibilityManagerService.onHandleForceStop); of the **current keyboard** resets the keyboard to another one (InputMethodManagerService); of the **WebView provider** kills every app that shows a web page (pkgDeps); device admins have a grey button.

## The clipboard
- `ClipboardManager.clearPrimaryClip()` (API 28) sets the clip to nothing. Writing and clearing is allowed to any app; reading needs the focus or being the keyboard in use [source: ClipboardService]. Android 10 keeps one clip only, no history.
- Keyboards keep their own copies, and no other app can empty them unless the keyboard offers it. **Swoop** keeps up to 30 copies for an hour, pinned ones until they are deleted, and offers the newest one above the keys for five minutes (an earlier version of this line said that it keeps none; that was wrong and is why 1.1 left them: `docs/CLIPBOARD.md`). Android's own LatinIME keeps none. Gboard, also installed on the tablet, has a clipboard list if the owner switched it on; it only sees copies while it is the keyboard in use, and no other app can empty it.
- An app that shares a phone's clipboard can bring a new copy over later; that is a new copy, not the old one.

## Files
- An app that targets Android 10 with `requestLegacyExternalStorage` and the storage permission reads and writes the whole shared storage, `Android/data` of other apps included. `/data` (Android's own temp files, crash dumps, `/data/local/tmp`) stays out of reach; Android tidies that itself.
- On an uninstall Android deletes `Android/data/<app>`, `Android/media/<app>` and `Android/obb/<app>` [source: installd destroyAppData]. A folder there without its app is what that step would have removed.
- MediaProvider's nightly job deletes thumbnails in `{Music,Movies,Pictures}/.thumbnails` whose number no longer names a media file [source: pruneThumbnails], and Android 10's first start deletes `DCIM/.thumbnails/.thumbdata*` for good, because nothing reads them since Android 9 [source: deleteLegacyThumbnailData].
- MediaTek's loggers write to `/sdcard/mtklog` (`mobilelog`, `mdlog`, `netlog`, `aee_exp` = crash dumps); a public boot log of an MTK device shows its crash engine working in `/sdcard/mtklog/aee_exp`.
- With Android 10 MediaTek's logger became DebugLoggerUI (`com.debug.loggerui`, which is on this tablet: `TABLET_SPEC.md`, section 11). On Android 10 it writes to `/sdcard/debuglogger`,
  from Android 11 on to `/data/debuglogger` [developers' posts, blog.csdn.net 115798180, 116330274, 105617747; MediaTek's own source is not public]. Named there as log folders: `mobilelog`, `mdlog1`, `gpsdbglog`;
  `netlog` is the network log of the same logger (cpu52.com/archives/61.html). Its settings are not in there as far as those posts say, but nobody lists the whole folder, so only these four are cleaned.
  Not seen on the tablet itself: whether the folder exists.
- `.tmp` on shared storage: the owner's apps (YT Lite `.ytlite-*.tmp`) and most others write a new file under a `.tmp` name and rename it when it is complete, so an old one is a save that was cut off. YT Lite itself treats old ones as leftovers.

## Reaching the pages quickly and quietly
- App info may be opened by any app (`ACTION_APPLICATION_DETAILS_SETTINGS`). The storage page may not be opened directly: `AppStorageSettings` is not in `SettingsGateway.ENTRY_FRAGMENTS`.
- An accessibility service may start activities from the background, and its overlay windows are allowed on Go. Android ignores accessibility overlays when it works out which windows are covered (`AccessibilityController.updateUnaccountedSpace`), so the pages can be read and pressed under a cover. Launcher does this on the tablet.
- Launcher does not stop another app from opening Settings, and its own Force stop run needs its home screen in front, so the two can't run at the same moment.

## How CCleaner does it (the owner asked, 2026-12-29)
- CCleaner's Play listing says only that Accessibility is used to "stop all background apps with just one tap". Its forum was down.
- Avast Cleanup, from the same company, says in its FAQ (support.avast.com, Cleanup Premium FAQ): "Deep Clean and Sleep Mode navigate your device settings to clean cache and put apps to sleep. If this process is interrupted it may fail to complete", and that hidden cache cannot be removed "as a background process". So the pages of each app are opened, behind the cleaner's own screen (the last part is an inference).
- The route without pages, `allocateBytes`: Android keeps min(10 % of the storage, 5 GB) of caches back, so on this tablet it frees nothing until the caches together pass that, and it picks the apps itself. Not used.

## Tuning and sleep hints (version 1.1)
The full speed research with its measurements is on the branch `claude/speed-research` (`research/speed/FINDINGS.md`). What the app rests on:
- Any app may ask Android 10 to compile another one: `PackageManagerService.performDexOptMode` has no permission check, and an ordinary test app did it. Android skips the work when nothing is new (0.1 s). It never makes an app's machine code worse: a wholly compiled app stays as it is.
- Without the owner's use since the last install or update there is no profile, so there is nothing to compile. An update throws profile and machine code away.
- Every install writes a file whose head says `speed-profile` although nothing is compiled yet. It can be read by everybody; what was made from the owner's use cannot. That is how `Tune.state` tells them apart.
- Measured there, processor slowed to about the tablet's level: Thunderbird opened in 1.19 instead of 1.41 s, YT Lite in 2.45 instead of 3.11 s, Telegram in 6.4 instead of 6.8 s, Brave in 15.7 instead of 6.4 s.
- Why Brave: the machine code made from the owner's use is private to the app (file mode 0640), and isolated processes may not read it (a Chromium developer: only the shared compile gives a readable file, groups.google.com/a/chromium.org/g/android-webview-dev/c/qAKVw5jpYvU).
- Below twice the low-storage mark (1 GB here) Android's nightly job takes machine code away again from apps that are not used.
- "In the background" is what Android tells an app with Usage access: the time a foreground service ran, less the time the app's screen was up (`UsageStats.getTotalTimeForegroundServiceUsed`, `getTotalTimeVisible`) and the bytes sent and received while neither the app's screen nor such a service was there (`NetworkStatsManager`, state DEFAULT). What an app does without either is not visible to another app.
- Sleep helped only when little memory was left (about 330 MB free: 27 switches between nine apps in 7.0 instead of 10.4 s); with the usual 480 MB the difference was within chance.
