# What was measured

On the lab's emulator (`docs/BUILD.md`): Android 10 with the Go switch on, 2 GB, four cores, 600 x 1024 at 170 dpi, font 1.2. Its processor is many
times faster than the tablet's. What happens carries over; seconds do not. Nothing here was measured on the real tablet yet.

| | On the emulator |
| :- | :- |
| Size of the app | 150 KB |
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

**Known limits**
- Between that question and the press or the opening of a page lie a few milliseconds (3, 15 and 16 in the three cases out of about 200 where it was hit). An owner's
  Home in that gap is noticed at the next press, from the time Android wrote on the home screen, where Android writes one (it does with the owner's
  launcher). Another app that comes up by itself in that gap is covered until the cleanup is over or stopped.
- A Back that falls exactly between two of Android's pages is lost by Android; the next one counts, and so does Stop.
- Brave keeps about 72 MB that Android counts as cache and "Clear cache" does not remove. The app notes what is left and does not promise it again.
- A cleanup that is left with Home, Back, another app or the power button ends there; what was done until then stays done.
