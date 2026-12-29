# Handoff

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-29, 22:00Z)

**Done**
- The whole app, version 1.0, branch `claude/build-v1`: rules (`Visit`, `Leftovers`, `Keep`), the pressing part (`Presser`, `PressService`,
  `Run`), the screens (`Dash`, `SweepView`, `Cell`, `SettingsActivity`, `AppsActivity`, `ReportActivity`), the icon. 30 unit tests, `Build` green.
- The lab: eight runs, the last one all green. Whole cleanups, both browsers, the owner's launcher, the one-time set-up, a busy processor and memory at rest passed
  (`docs/MEASURED.md`). An independent review found nine things; all are fixed.
- Last found and fixed, all about leaving in an unlucky moment: Android brings the page that a service presses to the front
  (`setFocusedActivity`), so a press just after Home undid Home. Now Android is asked right before every press whose screen is up
  (`MainActivity.away`, `Presser.away`). Back while a page was still on its way is noticed too (`MainActivity.onResume`). While it waits, the service
  is not listed to other apps (`PressService.listen`), so browsers do no extra work because of it.

**In progress**: the whole lab once more on the commit to be released (run 16).

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it.

**Exact next step**
1. When the lab is green: bring `claude/build-v1` to `main`. `release.yml` then publishes v1.0. Check the release's APK and certificate.
2. Report to the owner: link, pictures, set-up steps in order, how long a cleanup takes, what each point does, what Android does not allow, what
   only the real tablet can show (MediaTek's Settings pages, the speed).
3. Then wait for what the owner sees on the tablet. The report in the app has a "Share" button; it says what Settings showed when a step failed.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job (what else could speed the tablet up). Leave them.

**How to resume**: clone, `git checkout claude/build-v1`, read the three files above. The signing key: `docs/BUILD.md`.
