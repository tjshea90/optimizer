# Handoff

**Before any audit, code change or build: read [`TABLET_SPEC.md`](TABLET_SPEC.md), the measured hardware and Android limits of the tablet.** This tablet is the only device the app is for.

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-31)

**In progress: version 1.3** (order from the owner's AI Hub, a list of 13 fixes F1 to F13; screens and their words stay as they are). Work branch
`claude/aihub-optimizer-review-es372x`, started from `claude/clipboard-swoop` at 42fc39f; it is merged back there and released from there.
Done so far: see the commits on the work branch ("F2: ..." and so on). Next step: the first F-number without a commit.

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

**Version 1.2** (2026-12-31, `main`, made on the branch `claude/clipboard-swoop`): one press also erases every copy in the Swoop keyboard, pinned ones included, a
blank clip takes the place of the last copy (Brave and old web pages remembered it otherwise), and "Emptied" is said
only when Swoop has answered that nothing is left. The owner's words, the cause, the design, the tests and what no app can reach: `docs/CLIPBOARD.md`. It needs Swoop 0.7.0-alpha44 or
newer (repo `tjshea90/Keyboard`, `research/R68-erase-copies.md`); with an older one the box says "Update Swoop". Files: `Clip` (new), `Run.emptyClipboard`, `Run.finishIfDone`,
`Run.lookAtClipboard`, `Now.readClip`, `MainActivity` (listens for copies only while it is open), `Dash`, `strings.xml`.

**Tested**: the whole lab on the final code with Swoop as released (run 37; before it runs 30 to 36, whose red checks are each explained in `docs/CLIPBOARD.md` or `docs/REVIEW_1.2.md`), an independent review
(`docs/REVIEW_1.2.md`: nothing serious, the small ones repaired), 1.2 over 1.1 (`update`), and against 1.1: as fast, nothing used at rest (`docs/MEASURED.md`). Not tested: the real tablet.

**Exact next step**: wait for what the owner sees on the tablet: is Swoop's clipboard empty after a press, and does the box say "Emptied". Only there can be seen how much faster its own apps open, how long a cleanup takes, and whether
MediaTek's own Settings pages match. The report in the app (gear, "Last cleanup") has a "Share" button; it says what Settings showed when a step failed.

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job (what else could speed the tablet up). Leave them.

**How to resume**: clone, a new `claude/...` branch from `main`, read the three files above. The signing key: `docs/BUILD.md`.
