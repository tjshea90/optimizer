# How Optimized works, and why

One button. The owner's six points, and what each really does on Android 10:

| Point | What the button does | Who makes sure |
|---|---|---|
| 1 Cache of chosen apps | Opens the app's page in Android's Settings and presses "Clear cache" there | `Presser`, `Visit` |
| 2 Sleep for chosen apps | On the same page "Force stop" and its OK. The app does nothing until it is opened again | `Presser`, `Visit`, `Keep` |
| 3 Clipboard | At the start and again at the end: a blank clip takes the place of the last copy, and an order to the Swoop keyboard to erase every copy it keeps, pinned ones too. Says "Emptied" only when Android's clipboard is empty and Swoop has answered that nothing is left (1.2) | `Clip`, `Run` |
| 4 Kestrel and Brave | The same "Clear cache", ticked from the start. Cookies, history, logins and tabs lie outside the cache | `Keep.isBrowserToClear` |
| 5 Temp files | `.tmp`/`.temp` files nobody wrote to for a week, MediaTek's debug logs older than a day (`mtklog`, and `mobilelog`, `mdlog…`, `netlog`, `gpsdbglog` in `debuglogger`) | `Leftovers` |
| 6 Other waste | Folders of removed apps, previews of deleted pictures, folder notes of Windows and macOS, and (off until switched on) used installers | `Leftovers` |

Since version 1.1 (chosen by the owner on 2026-12-29 from the speed research):

| Addition | What it does | Who makes sure |
|---|---|---|
| Tuning | After a cleanup, Android is asked to turn the used parts of the ticked apps into machine code (`cmd package compile -m speed-profile`) | `Tune`, `Run.tune` |
| Sleep hints | Beside each app in the sleep list: when it was opened last, and what it did in the background in the last seven days. Busy apps that were not opened for a week stand on top | `Use`, `AppsActivity` |

Since version 1.4 (the owner's wishes of 2027-01-01, in his words in `CLAUDE.md`):

| Addition | What it does | Who makes sure |
|---|---|---|
| Names of files that are gone | They leave Android's own list of files, which the file picker and other apps show; the previews of those files go in the same cleanup | `Ghosts`, `Tablet.forget`, `Leftovers` |
| Caches of file and video apps | Files by Google, File Manager Plus, VLC and MX Player are ticked for "Clear cache" from the start, like the browsers | `Keep.FILE_APPS` |
| History of Brave and Kestrel | Two switches, off from the start. The browser is opened under the cover and its own "Clear browsing data" page is worked, with only "Browsing history" ticked. Before its sleep and its cache. Skipped when Android's usage record shows that the browser was not used since | `Wipe`, `Browser`, `Presser.wiping` |

The research behind it, with sources: `docs/RESEARCH.md`.

## The parts

- `Visit`: one app's visit as a state machine without Android in it. It is asked every 150 ms, or right after something changed, what to do
  next. Every wait has an end.
- `Presser`: looks at Settings through the accessibility service and does what `Visit` says. It finds buttons by Settings' own wording (read
  from Settings' resources), on a page whose title is the right app. It presses three things: Force stop, the OK of "Force stop?", Clear cache.
  "Clear storage" is never pressed: nothing in the code looks for it. In a browser it presses what `Wipe` says, and only when a switch is on.
- `Wipe`: the way through a browser's pages as a state machine without Android in it, like `Visit`; `Browser`: its eyes and hands in one browser. The names of
  Brave's buttons and boxes were read from the real Brave 1.104 in the lab (part `browserspages` prints them), Kestrel's also from its source.
- `Ghosts`: which paths Android may be asked about so that it drops a name, from nothing but the sorted list and the question "is it there".
- `PressService`: Android's permission for that. It hears nothing between two cleanups.
- `Dash`: the home screen, and at the same time the cover that lies over Settings while it is worked. Both draw from the same `Run`.
- `Run`: one cleanup from press to result, on the main thread. `Leftovers`, `Apps`, `Tablet` do their work on threads that end with it.
- `Keep`: which apps are never put to sleep. Asked for the list, and again right before each press.

## Rules that must stay

1. **Nothing runs between two cleanups.** No timer, no receiver, no notification, no event types on the service. (Android's "a copy was made" is listened to
   only while Optimized's own screen is open, so that "Empty" does not stay there when it is no longer true.)
2. **The cover always goes**: at the end, on Stop, Home, Back, when the screen goes off, when the service or the app ends (Android removes the
   window with the process). `MainActivity.whenBack` waits for the home screen at most 2.5 s. After three failed apps in a row the run ends.
3. **When the owner goes somewhere else, nothing more is pressed.** `Presser.left`.
4. **Never put to sleep**: Optimized itself, home screens (the owner's launcher by name), keyboards that are switched on, apps with an
   accessibility service that is on (a force stop switches it off for good), device admins, the WebView, parts of Android. If Android does not
   answer one of these questions, nothing is put to sleep.
5. **Other entries of the accessibility list are never touched.** The own entry is appended (`Access.switchOn`) and taken out by Android itself
   (`disableSelf`).
6. **Files: only what is on the list above**, never through a link, each one checked again (size, time) right before it is deleted.
   The app of a removed app's folder is asked for again right before its files go: it can have been installed since.
   A folder goes only when it is empty at that moment, innermost first. One search looks at 300,000 entries and takes 50,000 at most; the rest waits for the next one.
   `Android/media` is never touched. A folder of a removed app that may hold the owner's own files is left alone and named in Settings.
7. **Every deletion rule has a test** in `LeftoversTest`, with the things that only look like rubbish beside it.

8. **Tuning never stands in the way.** It starts when the result is on the screen and the cover has gone. Stop, another cleanup or leaving ends it
   after the app in hand (that one Android finishes by itself, in the background). The screen stays on only while it runs.
9. **Never tuned**: browsers, every app with an isolated helper process (`ServiceInfo.FLAG_ISOLATED_PROCESS`), Android's own apps. Checked when the
   list is shown and again before each request, so a tick from before does not count. Brave opened more than twice as slowly after it.
10. **Tuning only** what the owner ticked, with more than 1 GB free, once the app has been opened since its install or update, and at most once a day
   for each app. Unticking takes it back (`-m quicken -f`), but only what this app has had done (`Choice.ours`, written before the request): what
   Android tuned by itself stays. Android holds one lock for a compile and for clearing a cache, so a cache that waits for a tuning in hand is not
   given up (`Screen.held`), and an undo that would meet a cleanup is left for the next time the list is opened.
11. **A hint is only a hint.** Nothing is ticked by itself, and what Android did not write down is not guessed.
12. **The Clipboard box says only what is known.** Nobody can look into another app's copies, so Swoop is asked and has to answer: an older Swoop is named ("Update
   Swoop"), and so is silence. No copied text ever goes from one app to the other. A blank clip, never `clearPrimaryClip()` alone: Brave and old web pages would go on
   pasting what they remember. `docs/CLIPBOARD.md` has the reasons and what no app can reach.
13. **What only the owner can decide is named in the report, never deleted**: the ten biggest files of 50 MB or more (and downloads of 1 MB or more that were never finished, after 30 days),
   and up to ten apps of 50 MB or more that were not opened for 60 days (`Leftovers.big`, `Apps.idle`). None of it is ticked, counted as freed or shown elsewhere. The files are
   those the search passes anyway; the apps are looked up beside the tuning, which does not wait for them, and that ends when the owner leaves.
14. **Names leave Android's list only by a second look, never by a delete.** Deleting the line would delete a file of that name as well. Android is asked to look again at a path that
   is surely missing, and only when no live name begins the same: the look also drops every line that begins with that path (`LIKE 'path%'` in Android's scanner). Asked again on the
   storage right before. Lines younger than ten minutes, files still being written and playlists are left alone; at most 500 paths and 20 s in one cleanup. When not one listed file is
   there, the storage is not trusted and nothing is asked. The report says how many, never which.
15. **In a browser the last button is pressed only when "Browsing history" was just read as the only ticked box of the whole page**, with the time range at "All time". Cookies, logins,
   passwords and tabs are never ticked, so nobody is signed out and the browser's question about important sites never comes up. In Kestrel the button has to read exactly "Clear data"
   ("..., keep 2 sites" means that cookies would go), and its list "Stay signed in to these sites" is never read or pressed. Before every press the window in front has to be exactly
   that browser. Anything unknown, unreadable or too slow: nothing more is pressed, back to Optimized, the next app. The report names the step, never a word of what the browser showed.
   A question of the browser's own (an update, say) is never answered: after 4 s the same. Back, Home and Stop end the cleanup there, as over Settings.
   Kestrel, when it was just started, loads its last page and notes it as visited at the end of that: the last press waits for it, 8 s at most.

## What no app can reach

- The private lists of other apps: a player's history, a file manager's "recent", the picker's list of apps used last. Android shows them to nobody without root. "Clear storage" would
  take them, with all settings and logins, so it is not pressed.
- Names in the list of Android's download manager that belong to other apps.

## Decisions

- **targetSdk 29, on purpose.** With 30 or more an app can no longer see `Android/data` or other apps' files on the shared storage, so points 5
  and 6 would be gone. The tablet is Android 10 and stays there; the app is not in a store.
- **No "free up space" call.** `StorageManager.allocateBytes` can make Android delete caches, but it chooses the apps itself and keeps a tenth of
  the storage back. The owner wants to choose.
- **Plain Java, no libraries**: the tablet has 2 GB and slow storage.
- **The look**: night ground, sand for what lies around, mint for what is clean. The dust around the button is as much as there is to clear; the arm
  is the real progress. The screen stands still while nothing runs.
