Pictures of the screens without an emulator, for a container that cannot reach Google's servers: Robolectric with real drawing.
`tools/preview/run.sh` compiles the app with plain javac, runs `Pictures` and the unit tests, and writes PNGs to `$W/out`. It needs a folder
of Robolectric 4.14.1 jars and the two android-all jars for Android 10 (paths at the top of run.sh); the GitHub builds do not use it.
