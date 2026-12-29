# Building, testing, releasing

- **Build** (`.github/workflows/build.yml`): every push runs the unit tests, lint and the release build.
- **Lab** (`.github/workflows/lab.yml`, `lab/run.py`): an Android 10 emulator set up like the tablet runs real cleanups and checks what is gone and
  what is still there. Start it under Actions, or by a commit on a `claude/...` branch that changes `lab/PARTS`. Results, reports and pictures
  land on branches `lab-results-<run number>-<parts>`; delete them once they are read. The emulator's processor is far faster than the tablet's:
  what happens carries over, seconds do not.
- The repository is public because GitHub's own runners are free there.
- **Pictures without an emulator**: `tools/preview/` (only for a container with the Robolectric jars).
- **Signing**: updates only install over each other when they carry the same key. Optimized's key is in this repository (`signing/optimized.p12`), by
  its owner's choice (2026-12-29), so any checkout builds an APK that installs over the released one. It signs Optimized and nothing else. The other
  side of that: anyone can sign an APK that Android takes for an Optimized update, and this app may press buttons in Settings. Only install
  Optimized from this repository's releases. Never replace the key: installed copies would refuse every later update. Its certificate's SHA-256 is
  in `docs/CERTIFICATE.txt`, and the release workflow checks against it.
- **Release check first, every time** (rule 3 of "Standing rules for all work" in `CLAUDE.md`): before a new version goes to `main`, compare with the
  last released version. Nothing that worked may be broken, slower or gone, and no more battery, CPU or RAM than needed. Write what was tested, and
  what was not, into the handoff.
- **Release** (`.github/workflows/release.yml`): raise `versionCode` and `versionName` in `app/build.gradle`, write `docs/release-notes.md` anew, and
  bring both to `main`. Every push to `main` whose version has no release yet is tested, built, checked and published as `v<versionName>`.
