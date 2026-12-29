# Handoff

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-29, 23:59Z)

**Released: version 1.0** (2026-12-29, `main`): everything about cleaning. All parts of the lab were green on it (runs 16 and 18); numbers in
`docs/MEASURED.md`. An independent review found nine things, all fixed. The hardest part, in case it comes back: Android brings a page that a service
presses to the front (`setFocusedActivity`), so a press just after Home undid Home. So Android is asked right before every press whose screen is up
(`MainActivity.away`, `Presser.away`).

**Version 1.1, branch `claude/tune`**, chosen by the owner on 2026-12-29 from the speed research: tuning (never browsers, an undo beside each app)
and sleep hints. The storage warning was not chosen: do not build it.

**Done on it**: `Tune`, `Use`, `Run.tune`, the third list in `AppsActivity`, a row in Settings, the line and Stop below the result (`Dash.over`), unit
tests (`TuneTest`, `UseTest`), the lab's parts `tune` (with Thunderbird and Brave) and `hints`, docs, release notes.

**In progress**: first runs of those two parts (lab runs 17, 19 and 20). An independent review found twelve things (wrong "Tuned" words after an install, undoing what Android itself had tuned, a cache clear that waits while Android tunes, ...); all are fixed in the code, Lab run 21 (the whole lab on that code) found two rare ones, both older than 1.1: Home in the milliseconds of a press, and a Back lost on a late page. Both fixed; lab run 22 looks at everything they touch.

**Exact next step**
1. Fix what they find. Then the whole lab once on this branch, because `Run`, `Dash` and `AppsActivity` changed (rule 3 of the standing rules).
2. Bring this branch to `main`; `release.yml` publishes v1.1.
3. Report to the owner. Only the tablet can show how much faster its own apps open, and whether MediaTek's own Settings pages match. The report in
   the app has a "Share" button; it says what Settings showed when a step failed.

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job (what else could speed the tablet up). Leave them.

**How to resume**: clone, `git checkout claude/tune`, read the three files above. The signing key: `docs/BUILD.md`.
