# Handoff

**Before any audit, code change or build: read [`TABLET_SPEC.md`](TABLET_SPEC.md), the measured hardware and Android limits of the tablet.** This tablet is the only device the app is for.

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-30, 00:25Z)

**Released: version 1.0** (2026-12-29, `main`): everything about cleaning. All parts of the lab were green on it (runs 16 and 18); numbers in
`docs/MEASURED.md`. An independent review found nine things, all fixed. The hardest part, in case it comes back: Android brings a page that a service
presses to the front (`setFocusedActivity`), so a press just after Home undid Home. So Android is asked right before every press whose screen is up
(`MainActivity.away`, `Presser.away`).

**Released: version 1.1** (2026-12-30, `main`, made on the branch `claude/tune`): tuning (never browsers, an undo beside each app) and sleep hints, chosen by
the owner on 2026-12-29 from the speed research. The storage warning was not chosen: do not build it. `Tune`, `Use`, `Run.tune`, the third list in
`AppsActivity`, a row in Settings, the line and Stop below the result (`Dash.over`).

**Tested**: lab runs 21 to 28. The whole lab, tuning in four parts (`tune`, `tunestop`, `tuneagain`, `tunefull`), hints, and 1.1 over 1.0 (`update`) are green. An
independent review found twelve things in the new parts; all fixed. Two rare ones were older than 1.1 and are fixed too: Home in the milliseconds of a
press, and a Back lost on a late page. What is left of that gap is under "Known limits" in `docs/MEASURED.md` (lab part `calls` can hit it: another app
that comes up by itself in the few milliseconds before a press).

**In progress** (2026-12-31, branch `claude/clipboard-swoop`): the owner's order that one press also empties the copies in the Swoop keyboard, pinned ones
included, and that nothing copied before can be pasted. Read `docs/CLIPBOARD.md`: findings, design, what is done, the exact next step. The other half is
in repo `tjshea90/Keyboard`, branch `claude/swoop-copies-erase` (its `HANDOFF.md`, R68). Both are released together.

**Exact next step**: wait for what the owner sees on the tablet. Only there can be seen how much faster its own apps open, how long a cleanup takes, and whether
MediaTek's own Settings pages match. The report in the app (gear, "Last cleanup") has a "Share" button; it says what Settings showed when a step failed.

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job (what else could speed the tablet up). Leave them.

**How to resume**: clone, a new `claude/...` branch from `main`, read the three files above. The signing key: `docs/BUILD.md`.
