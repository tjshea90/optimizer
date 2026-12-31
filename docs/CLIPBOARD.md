# The clipboard, completely (started 2026-12-31)

What the owner reported and asked, word for word (2026-12-31):
> The optimized app did not clear and delete my clipboard like it is supposed to. Maybe swoop keyboard keeps a different clipboard I don't know. But make it delete and clear swoop clipboard also. Sometimes android can still paste the last copied item even after clipboard clear. Delete all the clipboard, even the last item so nothing can paste

> To clarify, I pressed optimize and it didn't delete any of the clipboard at all. I want the clipboard completely erased

After the press, the Clipboard box in Optimized 1.1 said "Emptied".

The other half of this job is in repo `tjshea90/Keyboard` (Swoop), branch `claude/swoop-copies-erase`, `research/R68-erase-copies.md`. The owner named both repos for it, so the rule "only this repository" does not hold for this one job.

## Found so far (read in the code)
- Swoop keeps copies of its own: up to 30 for an hour, pinned ones until they are deleted, in memory and in its file; and it offers the newest one above the keys for five minutes. Emptying Android's clipboard changes none of that. (`docs/RESEARCH.md` said that Swoop keeps none: wrong, corrected.)
- `Run.clearClipboard` proves less than it seems: `hasPrimaryClip()` answers "false" to any app that is not in front with the focus, so "empty" can be said without having seen it.

## Made to happen (lab run 29, part `swoopold`: Android 10 Go emulator, Optimized 1.1 and Swoop alpha43 as released; results on branch `lab-results-29-swoopold`)
Four copies, one press, the box says "Emptied", the report says "clipboard: empty". After that:
- Android's own clipboard **is** empty: another app in front sees nothing, and pastes nothing. Version 1.1 did that part right.
- Swoop still has all four in its file and in its list; its first box above the keys pastes the last one. **This is what the owner saw.**
- **A second hole:** a text box in a web page (WebView 74, the one the tablet has for good) still pastes an old copy when a paste **key** is pressed, though Android's
  clipboard is empty. Why (Chromium 74, `Clipboard.java` and `clipboard_android.cc`): the page's app keeps the last copy it saw in its own memory. Android 10 tells an app in
  the background nothing of a change, so it looks at the time stamp of the clip when it gets the focus back, and with no clip there is no time stamp: it goes on with
  what it has. Its press-and-hold menu asks Android itself, so there is no "Paste" in it. Newer Chromium has this mended (`notifyPrimaryClipUnavailable`).

## What was read about others
- LinkMeter: `ClipShare` puts the phone's copy on the tablet's clipboard when the **phone's** clipboard changes while Run app or the Screen tab is open, or by its Copy paste button. It
  never puts the old one back by itself; the phone keeps its own copy, which this press cannot reach.
- Kestrel (GeckoView 162): asks Android each time (`widget.clipboard.use-cached-data.enabled` is on only for the Mac). Tried (run 33): "Paste" in its press-and-hold menu
  before, no "Paste" after, and nothing is written.
- **A third hole: Brave 1.103** (runs 33, 35, 36; the same will hold for Chrome). When a page in Brave has pasted the text once before the press, Brave keeps it in its own memory, like the old
  web view: a paste key goes on pasting it in the page, and the address bar goes on offering "Link you copied" for ten minutes and **opens the old link** (4 of 4 with the page loaded
  again, 0 of 4 when only gone back to). When nothing had been pasted in Brave, it was clean (4 of 4).

## Why a blank clip and not "no clip" (since run 37)
Chromium, old and new, looks at the time of Android's clip when its window comes to the front; with no clip there is no time, and it goes on with what it has. With a blank clip there is one:
in run 35 the old web view then pasted nothing, in run 36 Brave offered and pasted nothing. So `Clip.clear` puts a blank clip there (`application/x-nothing`, an empty text) instead of
calling `clearPrimaryClip()`. No app knows that kind, so none takes it for a text or a link (LinkMeter sends no empty text to the phone, read in its code; Swoop takes it as "emptied").
The price: a text box still shows Android's word "Paste", and pressing it pastes nothing.

- Gboard has a list of its own if the owner switched it on; it sees copies only while it is the keyboard in use, and no app can empty it.

## How it works now
- **Swoop** (`CopiesReceiver`): a door for one order, `ERASE_COPIES`, and one question, `LOOK_FOR_COPIES`. It hears only Optimized (Android vouches for the maker of the
  `PendingIntent` that comes with it) and answers with a number: nothing left, or something. It works when the keyboard is not running, asleep, or not the one in use.
- **Optimized** (`Clip`, `Run.emptyClipboard`): puts a blank clip on Android's clipboard and gives the order, at the start and at the end, and waits for the answer (8 s at most). When the owner
  has gone somewhere else at the end, a new copy made there is left alone, as before.
- With the result or the home screen open, the box follows: a new copy is named as new.
- Swoop also stops offering a copy above its keys once Android's clipboard was emptied by anybody; its list stays then, because a password manager that empties the clipboard
  must not wipe it.

## Tested in the lab (run 30: parts `swoop` and `swoopodd`, Android 10 Go emulator, both new versions)
Gone after one press, tried by the strip, the panel, a paste key, another app in front, and in the file: several copies, a pinned one, one that a password manager marked as
secret (it is only in memory). Again after a new start of the keyboard. With its process just ended, asleep (force-stopped), another keyboard in use, the history
switched off. An older Swoop: "Update Swoop"; after the update of Swoop, one press empties it. Without Swoop: as before. The next copies are kept and offered as always; a copy
that takes the place of another leaves the list alone; another app sending the same order gets no answer and changes nothing. (The one red check of run 30
was the check's own mistake: before the press, Android's clipboard held a copy as well, and the box rightly said so.)

## Where it stands
- [x] branches, notes
- [x] 1. made to happen with the versions that are out: lab part `swoopold` (lab run 29)
- [x] 2. other places that can still paste: web pages in other apps and Brave (both closed by the blank clip), Kestrel (clean), LinkMeter (puts nothing back by itself)
- [x] 3. Swoop: an order from Optimized erases every copy and answers truly
- [x] 4. Optimized: gives that order, checks, and says only what it knows
- [x] 5. lab parts `swoop`, `swoopodd` with both new versions (run 30); unit tests in both repos
- [x] 6. fresh review: `docs/REVIEW_1.2.md`, no serious finding, the small ones repaired
- [x] 7. the whole lab on the final code with Swoop as released (run 37, 13 groups): green. Brave's hard case (the page had pasted it before): 8 of 8 clean, where run 36 had 4 of 8.
  Release check against 1.1: `docs/MEASURED.md`. Swoop 0.7.0-alpha44 released first, then this app's 1.2.
- [ ] 8. the owner's own tablet (not tested by anybody here)
