# Independent review of the clipboard change (Optimized 1.2, and Swoop's part of it)

A fresh reviewer, who wrote none of this code. Nothing in the apps is changed here; this file only holds findings.
Reviewed: Optimized `origin/main...HEAD` (base cedc890, head e7a9e85) and Swoop `b77ae161..HEAD` (head c82b93fc), folders `ime core input`.

State of this review: STARTED. Every finding is added and pushed as soon as it is found.

## Areas to check (ticked when read to the end)

- [ ] 1. Swoop: CopiesReceiver (who is heard, malformed extras, goAsync finished once, result, ten seconds)
- [ ] 2. Swoop: KeysService.eraseCopies / holdsCopies / `running` (recreated, destroyed, two instances, safe mode, first unlock)
- [ ] 3. Swoop: ClipboardHost.eraseAll / holdsAny / capture / forgetNewest against preload, applyLoad, pending, save() (order, races, late read, .tmp file)
- [ ] 4. Swoop: panel and strip (open menu, pressed card, undo, drag, masked copy)
- [ ] 5. Swoop: other places that hold copied text
- [ ] 6. Swoop: forgetting the newest copy when the clip is only unreadable for a moment
- [ ] 7. Optimized: Clip (one answer, timeout, late answer, flags, visibility, disabled package, leaks)
- [ ] 8. Optimized: Run.emptyClipboard / finishIfDone / lookAtClipboard (hang, twice, early, wrong word)
- [ ] 9. Optimized: Now.readClip / complete, MainActivity (listener pairs, focus, rotation, process death), Dash
- [ ] 10. Truthfulness: each state that says "Emptied" or "Empty"
- [ ] 11. Security: can others wipe, read or drain
- [ ] 12. Tests: what they prove, what is missing
- [ ] 13. docs/release-notes.md: is every sentence true

## Findings

(none yet)
