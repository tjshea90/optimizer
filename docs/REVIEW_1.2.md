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
- **How sure:** certain. Lab run 31 (`lab-results-31-browserspaste`, its report says "Optimized 1.2 ... Android nothing left, Swoop nothing left"): `web view, after the press: Android ('false', 'null', ''), a paste key writes 'web-copy'`. Cause read in Chromium 74: `Clipboard.onPrimaryClipTimestampInvalidated` returns when there is no clip description, so `ClipboardMap` stays `kUpToDate` with the old text. It is written in `docs/CLIPBOARD.md` ("A second hole", box 2 not ticked), but nowhere the owner reads it. Brave (new Chromium) pastes the link before the press and nothing after it. Kestrel proves nothing in that run: its paste key wrote nothing before the press either; Gecko's code (`GeckoClipboard.java`: `hasPrimaryClip()` each time, `widget.clipboard.use-cached-data.enabled` only on the Mac) says that it asks Android every time.
- **Smallest repair:** say it: take "Nothing can be pasted or seen." out of `set_clip_text` (or "... An app that shows web pages may still remember the last copy until it is closed."), and one line in the release notes. A real mend seems possible but needs its own lab run: Chromium 74 drops its memory when it finds a clip with a newer time stamp, so an empty text put on the clipboard (instead of no clip at all) would clear it; then `Clip.holds` has to count an empty text as nothing, and Android's text boxes would show a "Paste" that pastes nothing.
- **The same sentence and Gboard:** `TABLET_SPEC.md` (section 12) says that Gboard is enabled on the tablet as well. If its own clipboard list is on and it was the keyboard in use when something was copied, that list survives the press, and the box says "Emptied" and Settings "Nothing can be pasted or seen". Known too (`docs/CLIPBOARD.md`, `docs/RESEARCH.md`), told nowhere. The same line of text mends it.

### 2. MEDIUM (to be cleared up before Swoop is released). The only Android 16 run of the new Swoop is red, and no note mentions it
- **Where:** repo Keyboard, run 53021446494 ("Emulator smoke test", api 36, commit 54bddfaa, the reviewed code). The Android 10 run of the same commit (53021444216) is green.
- **What it shows:** 15 failures, all from one cause: Swoop is chosen, its service started, the text field was found, but the keyboard never came on the screen in two minutes and five separate tries (`the keyboard did not show (mInputShown)`, window height 0, no layout line of the keyboard's own window in the trace, "no crash in logcat"). The same test was green for alpha43 (52872610717) and in the two rounds before. Older red Android 16 runs look different: there the text field itself was not found (a dialog of the emulator's launcher was in front), or single keys were lost.
- **How sure:** that it is red: certain. That the change causes it: nothing in the diff explains it (one assignment in `onCreate`, one receiver, `capture`), so a slow emulator is more likely. The run's pictures could not be opened from here. But Swoop also runs on the owner's phone, and a keyboard that doesn't come up is the worst fault it can have.
- **Smallest repair:** none in the code; look at that run's `keyboard-shown.png` and `logcat`, run the api 36 smoke test again on the final commit (twice), and write down what it was. No release on one red run.

### 3. SMALL. A sleeping Swoop is never asked, but the box says "Empty", and after a press it can turn "Update Swoop" into "Emptied"
- **Where:** `Clip.java:78` (`if (swoop(c) == null || !erase && asleep(c)) { told.swoop(GONE); ...`), used by `Now.readClip` and `Run.lookAtClipboard`.
- **What goes wrong (a):** Swoop holds copies in its file (pinned ones for ever) and was put to sleep (force stop: its page in Settings, or another app that does it). Optimized is opened: the box says "Empty", and with nothing else to clean the big line says "All clean". As soon as Swoop is chosen again, its list has everything. Nobody asked it, so "Empty" is a guess (`docs/DESIGN.md` rule 12 says the opposite: "says only what is known"). The press itself is right: the order wakes it.
- **What goes wrong (b):** the same with an **older** Swoop: the press ends with "Update Swoop" (`erase` skips the sleep question). The next time the window gets the focus (it can be the one right after the result), `lookAtClipboard` asks with `erase == false`, meets the sleep question before the version question, gets GONE, and the box turns to "Emptied" and the amber line goes. The same after "No answer from Swoop", if it was put to sleep since.
- **How sure:** read in the code, certain; rare on this tablet, because Swoop is the keyboard in use and a force stop makes Android choose another one.
- **Smallest repair:** answer GONE for a sleeping Swoop only when it is known: in `Run.lookAtClipboard` keep the last answer (`swoop`) while it sleeps, and in `Now` show something that is no claim (for example HERE, "Holds a copy", or the state of the last cleanup). And ask for the receiver (OLD) before asking whether it sleeps.

### 4. SMALL. Before a press the big line can say "All clean" while the box says "Update Swoop" or "No answer from Swoop"
- **Where:** `Dash.java:184`: the condition for "Ready" asks `n.clip == Clip.HERE`; OLD and SILENT fall through to `R.string.tidy` ("All clean", "Hardly anything to clear right now").
- **Sequence:** Swoop alpha43 with copies in it, Android's clipboard empty, caches empty and apps asleep (= right after a cleanup, back Home, Optimized opened again). Big line "All clean, Last cleaned 1 minute ago"; below it, small, "Update Swoop". The larger of the two says that nothing is left.
- **How sure:** certain, read in the code. The lab never saw this state: its check "an older Swoop: the box does not say that all is well" has a copy on Android's clipboard at that moment, so the box says "Holds a copy" there.
- **Smallest repair:** `n.clip != Clip.GONE` instead of `n.clip == Clip.HERE` (it is only reached when `complete()`, so ASKING can't be meant).

### 5. SMALL. Swoop: an `Error` is not contained in the new door, only a `RuntimeException`
- **Where:** `CopiesReceiver.kt:21` (`catch (_: RuntimeException)` around `getParcelableExtra`), `ClipboardHost.kt:96` and `:106` (`catch (_: Exception)` in the background part).
- **What goes wrong (a):** any app on the device, without a permission and from the background, can send a broadcast to `CopiesReceiver` with the right action and an extra that says "a list with 2147483647 entries". Android 10 makes room first (`Parcel.readArrayList`: `new ArrayList(N)`), which is an `OutOfMemoryError`; it happens while the extras are unpacked, before the sender is known, on the main thread, and nothing catches it: the keyboard's process ends. Three times within a minute and Swoop starts in safe mode. No copy is lost and none gets out. The comment there ("whatever a stranger packed in there") promises more.
- **What goes wrong (b):** if `readText` or the delete fails with an `Error` (the heap is full), `Io.exec` writes it down but nobody answers: `finish()` is never called, and after ten seconds Android ends the keyboard's process ("bg anr"). `preload` handles exactly this case since R66.
- **How sure:** (a) read in Android 10's `Parcel` and `BaseBundle`, not tried; (b) read in the code, very rare.
- **Smallest repair:** `Throwable` in all three places.

### 6. SMALL. A copy that another app replaces by an empty text is still offered above the keys
- **Where:** `ClipboardHost.kt:134` (`if (text.isBlank()) return false`): the newest copy is kept, unlike for "no clip" (line 125) and "a file" (line 132), where it is forgotten.
- **Sequence:** an app that does not use `clearPrimaryClip()` empties the clipboard with an empty or blank text (many password managers and older Chromium do: `ClipData.newPlainText("", "")`, `newPlainText(null, null)`); Android's clipboard then holds nothing to paste, but Swoop goes on offering the old copy for the rest of its five minutes, also a hidden one. The notes (R68-3, `docs/CLIPBOARD.md`) say that the strip stops offering "once Android's clipboard was emptied by anybody". Optimized itself is not touched by it: its order erases the copy.
- **How sure:** certain, read in the code; it was so before too, but the new rule leaves this way out.
- **Smallest repair:** `if (text.isBlank()) { forgetNewest(); return false }` (the test `blankCopiesAreIgnored` stays green).

### 7. SMALL (lab, before the release). Run 32 is red in two parts; both reds come from the lab, but the proof for 1.2 is missing until they are green
- **`launcher`: "its accessibility service is on and was connected all along", `fb056d2 -> bb3135c`** (green in every run from 8 to 24). `part_launcher` notes the number of the service (`helper_bound()`), then `clean()` looks for the button with `uiautomator dump` ("button at (300, 293)" stands right there), and that dump makes Android unbind and bind again every accessibility service (`UiAutomationManager.suppressingAccessibilityServicesLocked`, `updateServicesLocked`; the comment at `ui()` says so itself). Before run 32 the part always shared its emulator with `clean`, where the button had been found already; now it stands alone. **Repair:** call `button()` before the first `helper_bound()` in `part_launcher`.
- **`update`: "the service is on and connected"**: looked at 3 s after the install; Android binds the service again when its "package replaced" message has gone round. The next check in the same run ("a cleanup works") is green, so it was connected a moment later. **Repair:** `until(...)` with 20 s instead of one look.
- **How sure:** the first certain (read in the lab and in Android 10), the second very likely. Nothing in 1.2 touches `PressService` or the list of services.

### 8. MEDIUM (open question before the release). "Swoop's start is no slower" is not proven: the check passes, but its own numbers lean the other way
- **Where:** `lab/run.py`, `part_swoopcost` (lines 1548 to 1612), result `lab-results-32-swoopcost`.
- **What the numbers say (ms from the text box to the keyboard, process killed 2 s before):** out 150 201 201 215 234 255 283 294 **945**, new 227 229 232 287 399 **953 991 1022 1030**. Slow starts: 1 of 9 against 4 of 9; middle 234 against 399 (a rank test gives about 1 in 40 that this is chance). Processor time until the keys stand still: every value of the sorted new list is higher than its neighbour in the old one, middle 1800 against 1930 ms (about 1 in 13). The check allows +250 ms and +150 ms, so it says "PASS no more than before".
- **Why it can't tell:** two different things are mixed. Android starts a killed keyboard again after one second, and that start takes about another second, so the 2 s wait ends right at the edge: whoever is back in time shows "250", who isn't shows "1000". At that edge a start that is only a little slower, or a busier machine, flips the result. Also the old Swoop is the released APK, the new one is built inside the lab.
- **How sure:** the numbers are certain, a real slowdown is not: nothing in the diff costs measurable time at the start (one assignment, one line in the manifest), and there is less to read after a cleanup. But the owner's rule asks for proof that the start did not get slower, and this isn't it.
- **Smallest repair (lab only):** measure the two cases apart: start the text box right after the kill (always cold), and once `pidof` shows the process back for 5 s (always warm); 15 or more of each, in turns; build alpha43 (b77ae161) in the same way as the new one; compare the middle values with a few percent of allowance.

### 9. REMARKS (no repair needed for 1.2, or a single line)
- **Swoop, `ClipboardHost.copyTime`:** what the new forgetting does when the clipboard is only unreadable for a moment (screen locked with a secure lock): the same copy comes back at the next look, with its own age, and a dismissed one stays dismissed. That holds for a copy up to a day old. An older one gets "now" as its time (last line of `copyTime`), so it is offered as if just copied for five minutes, also if it had been used. It was so before at every new start of the keyboard; the forgetting adds the lock screen. Only a device with a secure lock and a day-old copy sees it.
- **Optimized, `Run.stop`:** during the last wait (at most 8 s, only when Swoop is silent) Stop changes the text to "Stopping..." but does not end the wait. Home and Back are fine.
- **Optimized, `Clip.swoop(Context)`:** a switched-off Swoop (`enabled == false`) counts as "nothing left" though its file may hold copies until it is switched on again. Can't be done from the tablet's own Settings for an installed app, so only named here.
- **Swoop's version:** the branch still says 0.7.0-alpha43, code 54, while the release notes of Optimized tell the owner to install alpha44 first. To be raised at the release (box R68-5 is open).
