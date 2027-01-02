# Handoff

**Before any audit, code change or build: read [`TABLET_SPEC.md`](TABLET_SPEC.md), the measured hardware and Android limits of the tablet.** This tablet is the only device the app is for.

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Version 1.4 (2027-01-01)

Work order from the owner's AI Hub: F1 to F24 and his wishes W1 to W4 (word for word in `CLAUDE.md`). Made on `claude/aihub-optimizer-audit-kynvsn` from `claude/clipboard-swoop` at 3c0ce45, merged into and
released from `claude/clipboard-swoop` (Release workflow by hand on that branch). `main`, the default branch, still holds 1.3: moving it needs the owner's yes.

- **New for the owner**: names of files that are gone leave Android's list (`Ghosts`, `Tablet.forget`; rule 14 in `docs/DESIGN.md`); two switches, off from the start, that erase the history of Brave and
  Kestrel through their own pages with only "Browsing history" ticked (`Wipe`, `Browser`, `Presser.wiping`; rule 15); the caches of four file and video apps ticked from the start (`Keep.isClearedFromStart`).
- **Repairs**: F1 to F16, each in the commit that names it. Found in the lab and repaired on the way: a question of the browser's own held the cleanup for 20 s; Back on a browser's page did not stop; a browser
  left open on its clearing page was not understood; Kestrel, just started, wrote its last page down again after the erase; Home in the milliseconds of a press left the browser in front.
- **Tested**: unit tests, lint, the lab (runs 46 to 55; numbers in `docs/MEASURED.md`), 1.4 over 1.3 (`update`). Two checks of `leave` were red once in eight and nine rounds: a page of Settings still on
  Android's list six seconds after Home (the home screen was in front), and a Back that Android lost between two pages (the known limit). That code is as in 1.3.
- **Not tested on a device**: everything in 1.4. To be seen only on the tablet: that MediaTek's list of files behaves like Android's (`traces:` in the report), the pages of the Brave installed there (`history:`
  lines in the report name the step where it ended), and how long both take.
- **Left for later, needs more than this repository or a screen change**: choosing the important sites and clearing the other cookies (now no cookie is touched at all); a direct way into Kestrel (an intent there);
  a seventh line for the names in the settings; "None found" after a deletion that failed; saying on the screen that a search was cut short.
- **Exact next step**: nothing is in progress. Wait for what the owner sees on the tablet.
- **How to resume**: a new `claude/...` branch from `claude/clipboard-swoop` (or `main`, once it holds 1.4), then the files above.

## Where it stood with 1.3 (2026-12-31)

**Version 1.3** (2026-12-31, made on `claude/aihub-optimizer-review-es372x`, merged into and released from `claude/clipboard-swoop`): 13 items from the owner's AI Hub (F1 to F13 in the commits).
New for the owner: the report names the biggest files, downloads never finished and large apps not opened for 60 days (`Leftovers.big`, `Apps.idle`, `Run.nameBigFiles`, `Run.nameIdleApps`; rule 13 in
`docs/DESIGN.md`), and the log folders of the newer MediaTek logger are cleaned (`Leftovers.logFolders`, only four known names). Repairs: the result survives battery saver's night mode, the app list after a quick tap,
no false "empty", a removed app is asked for again right before its folder goes. No screen looks or reads differently, on purpose: the owner had switched that off for this round.

**Tested on 1.3**: unit tests, lint, and the lab: runs 38, 39 and 42 (every part that touches the changes; what was red came from the lab's own checks, see the commits), F1 shown with and without its repair (run 40),
1.3 over 1.2 (`update`). **Not tested on a device**: everything in 1.3; above all whether the tablet has `/sdcard/debuglogger`, what the report will name there and how long it takes, and that MediaTek sends night mode with battery saver.

**Waits for the owner's yes** (needs a screen): a "What takes room" screen with these finds, a tap to uninstall or delete, and a search for duplicates. A lasting background restriction would need a change of the rule
which buttons may be pressed.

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

**Open since 1.3**: wait for what the owner sees on the tablet: what the report of 1.3 names and how long "looked at ... entries" took there; is Swoop's clipboard empty after a press, and does the box say "Emptied". Only there can be seen how much faster its own apps open, how long a cleanup takes, and whether
MediaTek's own Settings pages match. The report in the app (gear, "Last cleanup") has a "Share" button; it says what Settings showed when a step failed.

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job (what else could speed the tablet up). Leave them.

**Branches**: 1.3 was released from `claude/clipboard-swoop` by starting the Release workflow by hand on that branch. `main`, the default branch, was
fast-forwarded to it afterwards, with the owner's yes. `claude/f1-check` is a throwaway that shows faults on purpose (3 s pause, 1.2 as a control): never merge it.

**How to resume**: clone, a new `claude/...` branch from `main`, read the three files above. The signing key: `docs/BUILD.md`.
