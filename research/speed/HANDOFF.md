# Speed research: handoff

Question (the owner, 2026-12-29): is there anything that legitimately and safely speeds up the Android 10 Go tablet (MT8168, 2 GB) and could go into Optimized?
**Research only.** Nothing here changes the app. This branch (`claude/speed-research`) holds only `research/speed/` and its own workflow `.github/workflows/speed-research.yml`; it is never merged by a session. The build thread owns `claude/build-v1` and `main`.

- **How the lab runs:** change `research/speed/lab/PARTS` and push; results land on branches `speed-results-<run>-<parts>`.
- **State:** see the log at the end of `FINDINGS.md`.
- **Resume:** read `FINDINGS.md`, then its "Next".
