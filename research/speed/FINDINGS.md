# Findings (working file, claims carry their source)

Source read: Android 10 `android-10.0.0_r47` (frameworks/base, build), LineageOS 17.1 for the later security patches.

## From the source
1. **Any app may ask Android 10 to compile any other app.** `PackageManagerService.performDexOptMode` has no permission check (only instant apps are refused), and `cmd package compile` calls it with the caller's identity. LineageOS 17.1 (security patches of later years) is the same. `bg-dexopt-job` and `forceDexOpt` are closed to apps. To be tested: does SELinux let an ordinary app do it for another package?
2. **When Android compiles by itself** (`BackgroundDexOptService`): once a day, only idle AND charging, from the profile the app collected in use. An installed update throws the code away. A sideloaded app has no profile at install, so it runs interpreted until that night.
3. **Storage steers compiling.** Low storage = min(5 %, 500 MB). Below it nothing is compiled. Below twice that (1 GB on a 32 GB tablet) the nightly job turns apps not used for 10 days back into uncompiled ones (`pm.dexopt.downgrade_after_inactive_days=10` in `go_defaults_common.prop`).
4. **Battery Saver switches the launch boost off** (`BatterySaverPolicy` default `disableLaunchBoost=true`, `PowerManagerService.powerHintInternal`).
5. **Trimming the storage (fstrim)** is done by Android: daily when idle and charging, and during a start of the tablet when the last one is over 3 days old (`performFstrimIfNeeded`). Apps may not ask for it (`MOUNT_FORMAT_FILESYSTEMS`).
6. **An accessibility service that is on makes other apps work harder**: apps ask `getEnabledAccessibilityServiceList`, which lists every bound service whose live `feedbackType` is not 0. A service that sets `feedbackType = 0` with `setServiceInfo` stays bound and is not listed.

## Log
- 2026-12-29 19:20Z lab written, first run next.
