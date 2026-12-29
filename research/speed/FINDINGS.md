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

## Log
- 2026-12-29 lab written; runs 1 and 2 broke in the set-up; run 3 = trial of every part; run 4 = browser parts; run 5 = accessibility part; run 6 = memory and sleep with the memory filled up to the tablet's level.
