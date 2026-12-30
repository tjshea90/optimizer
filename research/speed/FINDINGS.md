# Findings (working file, claims carry their source)

Source read: Android 10 `android-10.0.0_r47` (frameworks/base, build), LineageOS 17.1 for the later security patches.

## From the source
1. **Any app may ask Android 10 to compile any other app.** `PackageManagerService.performDexOptMode` has no permission check (only instant apps are refused), and `cmd package compile` calls it with the caller's identity. LineageOS 17.1 (security patches of later years) is the same. `bg-dexopt-job` and `forceDexOpt` are closed to apps. To be tested: does SELinux let an ordinary app do it for another package?
2. **When Android compiles by itself** (`BackgroundDexOptService`): once a day, only idle AND charging, from the profile the app collected in use. An installed update throws the code away. A sideloaded app has no profile at install, so it runs interpreted until that night.
3. **Storage steers compiling.** Low storage = min(5 %, 500 MB). Below it nothing is compiled. Below twice that (1 GB on a 32 GB tablet) the nightly job turns apps not used for 10 days back into uncompiled ones (`pm.dexopt.downgrade_after_inactive_days=10` in `go_defaults_common.prop`).
4. **Battery Saver switches the launch boost off** (`BatterySaverPolicy` default `disableLaunchBoost=true`, `PowerManagerService.powerHintInternal`).
5. **Trimming the storage (fstrim)** is done by Android: daily when idle and charging, and during a start of the tablet when the last one is over 3 days old (`performFstrimIfNeeded`). Apps may not ask for it (`MOUNT_FORMAT_FILESYSTEMS`).
6. **An accessibility service that is on makes other apps work harder**: apps ask `getEnabledAccessibilityServiceList`, which lists every bound service whose live `feedbackType` is not 0. A service that sets `feedbackType = 0` with `setServiceInfo` stays bound and is not listed.

7. **The tablet has no Play Store**, so no app arrives with Google's ready-made profile (Android 9+ compiles Play installs from it; Google measured cold starts 15 % faster on average, https://android-developers.googleblog.com/2019/04/improving-app-performance-with-art.html). Every app is installed by hand and starts uncompiled; an update throws the machine code and the profile away again (`clearAppProfilesLIF`).
8. **Compiling needs a profile first**: the app has to be opened a few times after its install or update. Asked again with nothing new, Android skips it by itself (without `-f`).
9. **Undo**: an ordinary app may not run `--reset` (`clearApplicationProfileData` is for the system), but may compile with `-m quicken -f`, which throws the machine code away. An update of the app does the same.
10. **"Background restriction"** (Settings > the app > Battery; app op RUN_ANY_IN_BACKGROUND): jobs, alarms and services from the background are held while the app is not in use, and stays so after the app was opened. By hand once per app; no app may set it for another.
11. **Battery Saver** also holds back all other apps, so it is mixed and no speed feature.
12. **Animations**: the tablet's launcher already holds them at 0; nothing left to gain.
13. **Settings an app could only reach with a cable or as root**: app compaction (`device_config`), process limits, processor and memory settings of the kernel. Either pointless or worse.
14. **Free storage and speed**: a fuller disk costs a phone about 20 % of its reading speed on ext4 and little else (HotStorage 2019, https://www.usenix.org/conference/hotstorage19); the two lines in point 3 matter more.
15. **Memory cleaners**: Android's own guide says that free memory is wasted memory and that apps are kept so that switching back is quick (https://developer.android.com/topic/performance/memory-overview). Measured below.

## Measured (Android 10 emulators, Go settings, 2 GB, four processors at 40 %; medians)
Raw numbers: `results/` (copied from the branches `speed-results-<run>-<index>-<part>`); the runs named here are the valid ones (runs 1 and 2 broke in the set-up; the compile parts of 3, 7 and 8 never compiled, because the test app was only brought to the front).

**An ordinary app compiles another app** (runs 11, 12; targetSdk 29, no permission): `cmd package compile -m speed-profile -f <pkg>` answers Success. Asked again without `-f` and with nothing new: 0.1 s. Afterwards the machine code file is private (mode 0640), so "exists but is not readable" means "tuned from a profile".

| app | start to screen | processor time in the first 5 s | memory | machine code | first compile, slowed |
| - | - | - | - | - | - |
| Thunderbird, as installed / tuned / whole | 1406 / 1192 / 1202 ms | 4156 / 2814 / 2789 ms | 42 / 53 / 78 MB | 12 / 27 / 62 MB | 14 s |
| Telegram | 6762 / 6369 / 6139 ms | 18267 / 16896 / 15669 ms | 74 / 71 / 153 MB | 27 / 32 / 129 MB | 24 s |
| YT Lite (24 starts) | 3111 / 2451 / 2646 ms | 3864 / 2672 / 2830 ms | 35 / 60 / 56 MB | 0.2 / 36 / 33 MB | 21 s |
| Settings (its profile stayed empty) | 2870 / 3056 / 2307 ms | 3221 / 3461 / 2925 ms | 38 / 39 / 48 MB | 0.2 / 0.2 / 17 MB | 12 s |
| **Brave** | **6441 / 15713 ms** | 11857 / 16354 ms | | 0.9 / 5.2 MB | 35 s |

Brave: the private file can't be read by its isolated processes; "only the shared compile will result in a world readable file" (https://groups.google.com/a/chromium.org/g/android-webview-dev/c/qAKVw5jpYvU). **Rule: never tune an app that declares a service with `isolatedProcess` (ServiceInfo.FLAG_ISOLATED_PROCESS).** Brave has 6, Telegram 2, Thunderbird and YT Lite 0.
Run 15 (18 starts per state, two machines): when Brave stays open, its own `DexFixer` ("Triggering dex compile. Reason=2") has Android compile the whole app again as a readable file; the starts until then took 7 to 12 s instead of 4.5 s, afterwards 3.7 to 4.7 s: as before, with 45 MB more memory and 66 MB of machine code. `compile -r shared` from the start: 4495 against 4543 ms, main thread 15 % less work, the same extra memory. Nothing to gain: leave browsers alone.

**Storage and Android's nightly compile** (run 10): plenty free: nothing changes. Under twice the low mark: apps not used for 12 days lose their machine code (35.3 -> 0.2 MB, 26.8 -> 11.5 MB), the used one keeps it. Under the low mark: nothing is compiled at all.

**RAM cleaner** (run 6, 6 rounds, 9 apps, 670 MB available): apps opened again in 6.4 s left alone, 27.5 s after the cleaning; processor time 14.2 against 32.1 s; the 260 MB it freed were in use again afterwards.

**Sleep** (runs 6 and 9; five stand-ins of 80 MB awake against force stopped; 27 switches between 9 apps, 6 rounds each): 480 MB available: 5.4 against 5.0 s and 13.6 against 12.1 s (two machines). 310 to 350 MB available: 14.6 against 5.7 s and 8.8 against 7.9 s; all twelve rounds together 10.4 against 7.0 s.

**Clear cache** (runs 7 and 4): no app started reliably faster. Brave's next start 1.42 -> 1.83 s, processor time 5.9 -> 8.1 s; a page seen before 4.4 -> 5.2 s, 2 -> 40 requests.

**An accessibility service that is on but listens to nothing** (runs 4 and 5; 12 paired rounds each): Brave opening a page of 3000 rows: +1.0 s processor time against a service with feedbackType 0, in 12 of 12 rounds; page complete 8.6 against 6.5 s on one machine, no difference on the other. Scrolling YT Lite's settings page and Android's Settings: no reliable difference.

**Force stop against Background restriction** (run 3): force stop: no process, no alarms until the app is opened, afterwards as before. RUN_ANY_IN_BACKGROUND=ignore: a stand-in with a service or an alarm every minute went on (Android applies it only once an app has been idle for a minute).

## Log
- 2026-12-29 lab written; runs 1 and 2 broke in the set-up; run 3 = trial of every part; run 4 = browser parts; run 5 = accessibility part; run 6 = memory and sleep with the memory filled up to the tablet's level.


## Battery Saver and the dark theme (Dec 30, lab parts `saver` and `look`)

Android 10's Battery Saver also forces the dark theme (`UiModeManagerService`: night mode while the `NIGHT_MODE` policy is on), so every switch of it is a
configuration change: each screen that does not handle `uiMode` is built again. Measured with processors at 40 %: 1.2 to 5 s of processor work after a switch
with Android's Settings in front, against 0.1 to 0.75 s when the theme is left alone; an app opened right after the switch reacts after 0.7 to 2.2 s instead of
0.3 to 0.4 s. The global setting `battery_saver_constants` = `enable_night_mode=false` leaves the theme alone and changes nothing else in the policy. Writing it
needs WRITE_SECURE_SETTINGS (a computer once), so it is not something for Optimized itself.
