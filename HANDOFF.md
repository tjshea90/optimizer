# Handoff

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-29, 21:15Z)

**Version 1.0** is on `claude/build-v1` (its own `HANDOFF.md` says how far): everything about cleaning is tested there.

**Version 1.1, this branch (`claude/tune`)**, chosen by the owner on 2026-12-29 from the speed research: tuning (never browsers, an undo beside each app)
and sleep hints. The storage warning was not chosen: do not build it.

**Done**: `Tune`, `Use`, `Run.tune`, the third list in `AppsActivity`, a row in Settings, the line and Stop below the result (`Dash.over`), unit tests
(`TuneTest`, `UseTest`), the lab's parts `tune` (with Thunderbird and Brave) and `hints`, docs, release notes.

**In progress**: first run of those two parts (lab run 17).

**Exact next step**
1. Fix what they find. Then the whole lab once on this branch, because `Run`, `Dash` and `AppsActivity` changed (rule 3 of the standing rules).
2. When 1.0 is on `main`: merge `main` into this branch, bring it to `main`; `release.yml` publishes v1.1.
3. Report to the owner. Only the tablet can show how much faster its own apps open.

**Decided by the owner (2026-12-29)**: this repository is public, with the signing key inside. Never put anything private in it.

**Beside this**: branch `claude/speed-research` and the `speed-results-*` branches belong to another job. Leave them.

**How to resume**: clone, `git checkout claude/tune`, read the three files above. The signing key: `docs/BUILD.md`.
