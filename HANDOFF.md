# Handoff

Read `CLAUDE.md` first (the owner's request and every standing rule), then this, then `docs/DESIGN.md`.

## Where it stands (2026-12-29, 18:00Z)

**Done**
- The whole app is written, version 1.0, branch `claude/build-v1`: rules (`Visit`, `Leftovers`, `Keep`), the pressing part (`Presser`,
  `PressService`, `Run`), the screens (`Dash`, `SweepView`, `Cell`, `SettingsActivity`, `AppsActivity`, `ReportActivity`), the icon.
- It compiles with plain javac against Android 10; 28 unit tests pass; pictures of every screen were looked at (`tools/preview`).
- The lab (`lab/run.py`, `lab.yml`) and the release workflow are written, never run yet.

**Decided by the owner (2026-12-29)**: this repository becomes public (the owner switches it), with the signing key inside.

**Exact next step**
1. Once the repository is public (free runners): push, see that `Build` is green (lint included), then the lab (change `lab/PARTS`), fix what it finds.
2. Write `docs/MEASURED.md`; an independent review; the release check; `docs/release-notes.md`; then `main`, which releases v1.0.
3. Report to the owner: link, pictures, set-up steps in order, how long a cleanup takes, what each point does, what Android does not allow, what
   only the real tablet can show (MediaTek's Settings pages, the speed).

**How to resume**: clone, `git checkout claude/build-v1`, read the three files above. The signing key: `docs/BUILD.md`.
