# Handoff

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-29, 21:05Z)

**Done**
- The whole app, version 1.0, branch `claude/build-v1`: rules (`Visit`, `Leftovers`, `Keep`), the pressing part (`Presser`, `PressService`,
  `Run`), the screens (`Dash`, `SweepView`, `Cell`, `SettingsActivity`, `AppsActivity`, `ReportActivity`), the icon. 30 unit tests, `Build` green.
- The lab: eighteen runs, the last ones all green. Whole cleanups, both browsers, the owner's launcher, the one-time set-up, a busy processor and memory at rest passed
  (`docs/MEASURED.md`). An independent review found nine things; all are fixed.
- Last found and fixed, all about leaving in an unlucky moment: Android brings the page that a service presses to the front
  (`setFocusedActivity`), so a press just after Home undid Home. Now Android is asked right before every press whose screen is up
  (`MainActivity.away`, `Presser.away`). Back while a page was still on its way is noticed too (`MainActivity.onResume`). While it waits, the service
  is not listed to other apps (`PressService.listen`), so browsers do no extra work because of it.

**Released**: version 1.0, 2026-12-29. Every part of the lab was green on this code (runs 16 and 18).

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it. Version 1.1 gets two
additions from the speed research: tuning apps (never browsers, with an undo) and hints on which apps are worth putting to sleep. Not the storage warning.

**Exact next step**
1. Version 1.1 is on the branch `claude/tune`, made from this one: see its own `HANDOFF.md`.
2. Then wait for what the owner sees on the tablet: only there can MediaTek's own Settings pages and the real speed be seen. The report in the app
   has a "Share" button; it says what Settings showed when a step failed.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job (what else could speed the tablet up). Leave them.

**How to resume**: clone, for 1.1 `git checkout claude/tune`, read the three files above. The signing key: `docs/BUILD.md`.
