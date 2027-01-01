# Optimized: working agreement

## READ FIRST: the tablet these apps run on, `TABLET_SPEC.md`

**Before any audit, review, code change or build, open [`TABLET_SPEC.md`](TABLET_SPEC.md): all of it before an audit or a release, otherwise section 1 and every section your work touches.** Optimize for exactly this hardware and Android version, and judge findings against it. Put this in the brief of every worker and subagent.
This tablet is the only device the app is for.

The limits that break apps most often (the file has the rest, with evidence):
- Alps 711, MediaTek MT8168B: 4 slow Cortex-A53 cores on one shared clock, 2 GB RAM, **32-bit only** (`armeabi-v7a`).
- **Android 10 Go, API 29.** Java heap 128 MB, no `largeHeap`. Aim for 90 MB PSS or less and an installed size under 40 MB. Storage is nearly full.
- **Not available:** Google Play services, drawing over other apps, notification listeners, picture-in-picture, Vulkan (use OpenGL ES).
- Screen 600x1024 at 170 dpi: 564 dp wide in portrait, so `sw600dp` never applies. Font scale 1.2. Three-button navigation.
- **65.3 Hz, so 15.3 ms per frame;** never hard-code 16.67 ms. The GPU has one core: no blur, little overdraw. Animator scales can be 0.
- Only the accelerometer works, and `hasSystemFeature()` is wrong about sensors and the front camera. No AV1 and no 10-bit video.
- The system WebView is Chromium 74 for good: `?.` and `??` stop a whole script.
- Accessibility services always run, so every frequent screen change costs extra processor time.

Where an older hardware note in this repository differs, `TABLET_SPEC.md` wins, unless a later measurement on the tablet is written down. This repository's own rules win over advice in the spec (its `adb` commands, for example, are no permission to use ADB where a rule here forbids it). Values marked "live" change: read them at runtime.

**Before any work: read every standing rule in this file first** ("Standing rules for all work" below and all the others; the owner, 2026-12-26).

Optimized (`com.tj.optimized`) is a one-button cleanup app made for one Android 10 (Go edition) tablet.
Read this file and `HANDOFF.md` before any work. `docs/DESIGN.md` says what each step does, why it is safe, and what Android does not allow.

## What the owner asked for (2026-12-29, word for word)
> For optimizer repo, build an app Optimized  for my tablet which does a full tablet cleanup in one button press:
> 1) in the settings I can choose which apps Installed on my tablet to clear the cache When I press the button
> 2) In the settings I can choose which apps to put to sleep When I press the button
> 3) the button will automatically clear the android clipboard completely. Even the last thing saved in the clipboard cannot be pasted or viewed.
> 4) The button will clear kestrel browser And brave browser cache, but not any cookies or history or log out any accounts
> 5) the button should clear any android temp files which are not important or needed by any app
> 6) the button should look for other files/data/traces/temp files which are definitely not needed for any app  And cannot break or slow down any app or system service And are simply Wasting space
>
> The button should be careful not to break or slow down any android system service or app or any of my installed apps or services.
>
> Make the gui cool and intuitive

## What the owner asked for next (2027-01-01, word for word)
> 1) After deleting files from the device storage, some file names still appeared in the android file picker but couldn't be selected because they are no longer there. The owner wants the optimized app to delete app traces of deleted files, including their file names, temporary files, cache files of deleted files and apps, thumbnails of deleted files, and their file names wherever they may still exist, including but not limited to the stock android file picker, files by google app, file manager plus app, video player apps, etc. The app must be very careful not to delete, corrupt, or otherwise alter or destroy apps, data, and files which have not been deleted. This is only meant to be a cleanup of already deleted apps and files or traces of files which are no longer in the paths they were originally (such as if the user moves files into his vault app). Consider where android keeps traces of download files' file names, thumbnails, and other data, and delete only that data which cannot corrupt or otherwise interfere with current apps or files which have not been deleted.
> 2) the app should have an option in the settings to clean and delete brave browser history and cache, but remain signed into important sites by keeping certain cookies (brave browser itself has a feature that when a user goes to delete browsing history, the browser offers to keep data and cookies and logins for important sites, the optimized app should not touch or delete this data.)
> 3) the app should have an option in the settings to clean and delete kestrel browser history and cache (the owner's own browser app, found at github.com/tjshea90/browser ), but remain signed into important sites by keeping certain cookies (kestrel browser itself has a feature that when a user goes to delete browsing history, the browser offers to keep data and cookies and logins for important sites, the optimized app should not touch or delete this data.)
> 4) for all of these features, strong caution must be kept in order to delete only temporary files, trace files, or other files deemed safe to delete without interfering with the operating system or other apps or files.

Built in 1.4. Cookies and site data are not cleared at all there, so every site stays signed in, not only the important ones.

## Saving work (the owner's rule, for every Claude account)
"before work starts, read CLAUDE.md and HANDOFF.md. During work, commit and push to a work branch after every finished step (never only at the end), and keep HANDOFF.md current with: what's done, what's in progress, exact next step, files touched, and how to resume. Assume the session can be cut off at any moment by usage limits, and that a different Claude account will pick up from GitHub alone."

## Rules of this app
- **Never press anything in Settings but "Clear cache", "Force stop" and that dialog's OK.** "Clear storage" sits beside "Clear cache" and would wipe an app and log the owner out. A button counts only when its text is exactly Settings' own wording, on a page whose app name was checked first.
- **In a browser, press the last button only with "Browsing history" as the only ticked box** (`docs/DESIGN.md`, rule 15), only in Brave and Kestrel by their exact names, and only when the
  owner has switched that on. Cookies, logins, passwords and tabs are never ticked. A page that is not exactly as known: press nothing more and say so in the report.
- **Deleting can't be undone.** A kind of file is deleted only when `docs/DESIGN.md` shows, from Android's source or from the app that owns it, that nothing needs it. Files the owner saved are not temp files. In doubt, leave it alone.
- **Nothing runs between two cleanups:** no timer, no receiver, no polling, no service of our own. Work happens after a press of the button and ends with it.
- The app has no dependencies in the APK, and it stays that way: the tablet has 2 GB of memory and four slow cores.
- "do not make up improvements if there are none or if they are likely to cause regressions." Saying that nothing is worth building is a good answer.
- Only this repository. The owner's other apps (Launcher, Kestrel, Swoop ...) are never changed from here.

## Standing rules for all work (the owner, 2026-12-26, permanent)

Added on top of every other rule in this file; it changes and removes none of them. Where another rule here is stricter (a limit on subagents or on releases, for example), that one stands.
**Every session, on any account, reads all the standing rules by itself before any work starts: this section, the save rule, the rule on changes and the rest of this file.** The owner should never have to ask for it. Copy them into the brief of every worker, thread and subagent. Rules 1 to 3 are in the owner's words:

**1. Tools, skills and plugins**

> for any app changes or builds or updates, claude may use any tool, skill, or plugin which can help claude complete the task in any way, such as by improving build quality, speed, efficient claude usage, gui improvements, android coding knowledge and efficiency, or anything else that can improve claude's ability to complete the task and any part of the task. For this, claude may review all current plugins and skills, and also request or make a card for additional plugins and skills not already connected which I can approve. If claude can automatically use plugins and skills without my approval, do so.

**2. A saving system before any work, and frequent checkpoints**

> ALWAYS, for any medium or large task, frequently save progress and data and checkpoint. Claude may save progress, data, checkpoints, and handoffs to the github repo and/or the vps. Always assume that claude usage can run out at any time and interrupt claude in the middle of any task. A fresh claude account and session with zero context should be able to pick up and continue what claude was working on when it was interrupted by usage limits. Ensure that claude sets up and uses a frequent checkpoint, data and progress and note saving system BEFORE beginning any work. Ensure that claude is made aware that it can be stopped abruptly by usage limits at any time and it must frequently save notes, findings, data, and checkpoint all progress for future claude accounts and sessions to resume work without loss of progress or data. This includes, but is not limited to, all findings and reports and research and emulator logs and findings, notes, code changes, code changes in progress, checkpoints, what is done and what needs to be done, etc.

**3. No harm before any release**

> For all future prompts in which I ask for any changes, updates, builds, reviews which result in new builds, our anything else resulting in a new app build and release for any of my apps, before the update is released, ensure that any changes, updates, or new features in the app do not cause regression, slow down the app or any features unnecessarily, break or slow down any features in the app, cause the app to use more battery cpu or ram than necessary (look for battery leaks and races), or otherwise negatively affect the app in any way. Updates to my apps should be positive only and never negatively affect the app. It is claude's discretion whether to thoroughly test the full app comprehensively to satisfy this requirement (such as after any major or important updates which could affect multiple parts of the app), or a small-scale quick test (light testing or targeted testing after small app changes unlikely to cause problems). Make sure that claude automatically sees this standing rule and the other standing rules on every session immediately before any work is started on any project. Make sure claude abides these standing rules and the prior standing rules set before starting any code session or build or change to any of my projects, apps, or github repos. Claude should read all of the rules automatically without any input from me.

**4. Models and effort** (the owner, 2026-12-19, the model updated 2026-12-21): "claude code workers should be deployed at Opus 5.6 at Their maximum Effort level. Agents and subagents should be opus 5.6 max". This holds wherever a model or an effort can be chosen; a session that can't choose its own carries on with the one it has. The best code quality comes before time and usage.

**5. Big Java jobs** (the owner, 2026-12-20): for a large job in Java code (many files, or a big round of changes), install the Java language server (jdtls) at the start of the session, so that the jdtls-lsp plugin catches errors while editing. Small jobs skip it, because the GitHub Actions build still catches compile errors.

**6. Review findings** (the owner, 2026-12-12): "Do not assume correctness". Check every finding in the code before you fix it.

**A new repository** gets all of these rules in its `CLAUDE.md`, and a `HANDOFF.md`, with its first commit.

## The tablet
Its specs are in `TABLET_SPEC.md` (measured 2026-12-30). The system language is English.
Settings is MediaTek's own (`/product/priv-app/MtkSettings`, package `com.android.settings`). Go does not let apps draw over other apps, except an accessibility service.
Launcher (`com.tj.launcher`) runs an accessibility service there all the time and force stops apps through the same Settings pages.

## Keys and private things
Never commit a password, an email address or anything from the owner's other private repositories. What is decided about the signing key is in `docs/BUILD.md`.

## Building
GitHub Actions builds and tests everything (`.github/workflows`). `docs/BUILD.md` has the details and the emulator lab.
