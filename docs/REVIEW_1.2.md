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

### 1. MEDIUM. "Nothing can be pasted" is still not true, and it is known: an app's old web view pastes the last copy after the press
- **Where:** `app/src/main/res/values/strings.xml:110` (`set_clip_text`: "... Nothing can be pasted or seen."), `docs/release-notes.md` ("Now the clipboard is really empty after a press.", ""Emptied" is only said when it is true"), box "Emptied" (`Dash.cells`).
- **What goes wrong:** 1. text is copied, an app with a web view (Chromium 74, the tablet's own) shows it is aware of it (pasted once, or had the focus after the copy); 2. one press in Optimized 1.2: the box says "Emptied"; 3. back in that app, a paste **key** (or a keyboard's "Paste" button, Ctrl+V) in a text box of the page writes the old copy. Its press-and-hold menu has no "Paste".
- **How sure:** certain. Lab run 31 (`lab-results-31-browserspaste`, its report says "Optimized 1.2 ... Android nothing left, Swoop nothing left"): `web view, after the press: Android ('false', 'null', ''), a paste key writes 'web-copy'`. Cause read in Chromium 74: `Clipboard.onPrimaryClipTimestampInvalidated` returns when there is no clip description, so `ClipboardMap` stays `kUpToDate` with the old text. It is written in `docs/CLIPBOARD.md` ("A second hole", box 2 not ticked), but nowhere the owner reads it. Brave (new Chromium) and Kestrel paste nothing in the same run.
- **Smallest repair:** say it: take "Nothing can be pasted or seen." out of `set_clip_text` (or "... An app that shows web pages may still remember the last copy until it is closed."), and one line in the release notes. A real mend seems possible but needs its own lab run: Chromium 74 drops its memory when it finds a clip with a newer time stamp, so an empty text put on the clipboard (instead of no clip at all) would clear it; then `Clip.holds` has to count an empty text as nothing, and Android's text boxes would show a "Paste" that pastes nothing.
