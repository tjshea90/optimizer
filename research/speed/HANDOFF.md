# Speed research: handoff

Question (the owner, 2026-12-29): is there anything that legitimately and safely speeds up the Android 10 Go tablet (MT8168, 2 GB) and could go into Optimized?
**Research only.** Nothing here changes the app. This branch (`claude/speed-research`) holds only `research/speed/` and its own workflow `.github/workflows/speed-research.yml`; it is never merged by a session. The build thread owns `claude/build-v1` and `main`.

- **How the lab runs:** change `research/speed/lab/PARTS` and push; results land on branches `speed-results-<run>-<parts>`.
- **State (2026-12-29):** measured and written down in `FINDINGS.md`. Ranked: (1) tune the owner's chosen apps with `cmd package compile -m speed-profile <pkg>` (no permission needed), never an app with an isolated-process service; (2) a line with the free storage and a warning at 1 GB and 500 MB; (3) background time and last opening beside each app in the sleep list (UsageStats). Not worth it: RAM cleaning, clearing caches daily, animations, fstrim, process limits, boosters. A correction for 1.0: the accessibility service sets feedbackType 0 between cleanups.
- **Picked by the owner (2026-12-29):** numbers 1 (app tuning) and 3 (sleep hints), not the storage warning. The build thread builds them. This research is finished.
- **Resume:** read `FINDINGS.md`; the valid runs are named there.


**Dec 30**: a second question (does Battery Saver's theme switch cost anything?) was measured with runs 17 to 19 and is answered at the end of `FINDINGS.md`. Nothing is
running and nothing is open here.
