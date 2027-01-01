# What was measured

On the lab's emulator (`docs/BUILD.md`): Android 10 with the Go switch on, 2 GB, four cores, 600 x 1024 at 170 dpi, font 1.2. Its processor is many
times faster than the tablet's. What happens carries over; seconds do not. Nothing here was measured on the real tablet yet.

| | On the emulator |
| :- | :- |
| Size of the app | 202 KB (1.3: 180 KB) |
| Cold start to the home screen drawn | about 1 s |
| Memory, service on, app never opened, settled | 6 to 8 MB |
| Memory, home screen open or just closed | 18 to 22 MB (an app with one bare screen: 23 MB) |
| Tablet lying there for half a minute, service on | not one wake-up of its own |
| Thirty changes of the screen, service on | about 50 ms of processor time: Android tells every accessibility service, whether it listens or not |
| Timers, wake locks, notifications | none |
| Other apps asking which accessibility services are on, between cleanups | Optimized is not listed |
| Cache of one browser, asleep | 2.5 to 4 s |
| Six to nine apps, sleep and cache | 8 to 29 s, depending on the machine; 16 to 60 s with every core kept busy |
| Second cleanup right after | under 1 s for what is done already: it is not visited again |

**On the tablet, expected:** the launcher's own measurements there say about 3.4 s until App info can be pressed the first time and 1.5 s for the
two presses and the wait, so roughly 4 to 6 s for each app that is really visited. The report in the app (gear, "Last cleanup") says how long it took.

**What came through unchanged:** every file of the test apps, Kestrel and Brave outside their caches (compared by checksum), a cookie login, a
site's own storage, another app's accessibility service, the owner's launcher as the home screen with its service on.

**Leaving in the middle:** Home was pressed at 14 moments of a cleanup with Android's own home screen, at 14 with the owner's launcher, and another app came
up at 14: every time the cleanup ended there and nothing came up over the new screen. Android brings the page that a service presses to the front, so
before every press the app asks Android which screen is up.

**Tuning (1.1), two mail apps:** 3 to 4 s each with the processor free, 8 to 17 s with three of four cores busy. Android does it at background
priority, so whatever is in front goes first. Thunderbird, start to screen, middle of six: 733 instead of 759 ms, in another run 647 instead of 770; the research
with a processor slowed to the tablet's level found 1.19 instead of 1.41 s. A cleanup pressed meanwhile waits with "Clear cache" until the app in hand is
through (16 and 18 s there), says so, and can be stopped. The cleanup before it waits for nothing.

**The clipboard (1.2), against 1.1, in turns on the same emulator (lab run 37, part `swoopcostme`, middle values; run 33 in brackets):** opening the app 1214 instead of 1248 ms (1246, 1292), a
cleanup with nothing ticked 399 instead of 344 ms (402, 364): it now waits for Swoop's answer. Two apps, sleep and cache: 7.0 instead of 6.7 s (6.6, 7.0). Nothing used in half a minute of rest.
When Swoop hangs, the end comes after 8 s and says so.

**Version 1.3 against 1.2, both beside the same Swoop** (lab run 39, `swoopcostme`, middle values): opening the app 1124 instead of 1128 ms, a cleanup with nothing ticked 246 instead of 335 ms, two apps
with sleep and cache 4.87 instead of 4.84 s, nothing used in half a minute of rest. Memory with the home screen open 17.8 MB, closed 19.6 MB (run 38). The APK is 5 KB bigger. The large apps nobody opens
are named 0.2 to 0.6 s after the result, on a thread beside the tuning. Night mode switched on and off (what battery saver does): 1.2 loses the result, 1.3 keeps it. A quick tap on "Tune", with the loading of the list
held back for 3 s: without the repair the list stays empty, with it the apps are there (run 40).

**Version 1.4 against 1.3, both beside the same Swoop** (`swoopcostme`, middle values of lab run 52, two emulators; run 49 in brackets): opening the app 1238 and 864 instead of 1234 and 886 ms (1317
instead of 1260), a cleanup with nothing ticked 417 and 247 instead of 382 and 281 ms, two apps with sleep and cache 7.1 and 4.6 instead of 7.2 and 4.8 s. The APK is 23 KB bigger. In the first half minute after a
cleanup Android can still wake the app two to four times, while it lets go of what it was asked; from then on not once (runs 51 and 52).

**The history of a browser (1.4)**: Brave 4 to 7 s when it is running, 9 to 21 s when it has to start; Kestrel 3 to 5 s, and 18 s when it has to start, because the last press waits until its last page has
loaded. Brave 1.104 and a Kestrel from some days before, cookie login and site storage checked after every round. **Names of files that are gone**: 43 names looked at and 11 taken off in 0.3 s.

**Known limits**
- Between that question and the press or the opening of a page lie a few milliseconds (3, 15 and 16 in the three cases out of about 200 where it was hit). An owner's
  Home in that gap is noticed at the next press, from the time Android wrote on the home screen, where Android writes one (it does with the owner's
  launcher). Another app that comes up by itself in that gap is covered until the cleanup is over or stopped.
- A Back that falls exactly between two of Android's pages is lost by Android; the next one counts, and so does Stop.
- Brave keeps about 72 MB that Android counts as cache and "Clear cache" does not remove. The app notes what is left and does not promise it again.
- A cleanup that is left with Home, Back, another app or the power button ends there; what was done until then stays done.
