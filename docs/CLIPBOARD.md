# The clipboard, completely (started 2026-12-31)

What the owner reported and asked, word for word (2026-12-31):
> The optimized app did not clear and delete my clipboard like it is supposed to. Maybe swoop keyboard keeps a different clipboard I don't know. But make it delete and clear swoop clipboard also. Sometimes android can still paste the last copied item even after clipboard clear. Delete all the clipboard, even the last item so nothing can paste

> To clarify, I pressed optimize and it didn't delete any of the clipboard at all. I want the clipboard completely erased

After the press, the Clipboard box in Optimized 1.1 said "Emptied".

The other half of this job is in repo `tjshea90/Keyboard` (Swoop), branch `claude/swoop-copies-erase`, `research/R68-erase-copies.md`. The owner named both repos for it, so the rule "only this repository" does not hold for this one job.

## Found so far (read in the code)
- Swoop keeps copies of its own: up to 30 for an hour, pinned ones until they are deleted, in memory and in its file; and it offers the newest one above the keys for five minutes. Emptying Android's clipboard changes none of that. (`docs/RESEARCH.md` said that Swoop keeps none: wrong, corrected.)
- `Run.clearClipboard` proves less than it seems: `hasPrimaryClip()` answers "false" to any app that is not in front with the focus, so "empty" can be said without having seen it.

## Where it stands
- [x] branches, notes
- [ ] 1. make it happen with the versions that are out: lab part `swoopold` (lab run 29)
- [ ] 2. other places that can still paste: web pages (`swoopold` tries the tablet's WebView 74), Kestrel, Brave, LinkMeter
- [ ] 3. Swoop: an order from Optimized erases every copy and answers truly
- [ ] 4. Optimized: gives that order, checks, and says only what it knows
- [ ] 5. lab part `swoop` with both new versions; unit tests in both repos
- [ ] 6. fresh review; release check; release both (Swoop first)
