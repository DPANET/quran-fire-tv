# Fire TV tests

| Command | What it does |
|---|---|
| `./gradlew :app:testMadaniTvDebugUnitTest --tests '*.tv.*'` | Remote-control tests that need no device |
| `fire-tv-tests/run-tests.sh` | The same behaviour on a connected Fire TV, virtual or real, with timings |
| `fire-tv-tests/check-original-files.sh` | Fails if an original file was edited without being on the allowed list |
| `fire-tv-tests/check-reciters.py` | Asks the audio servers for random ayahs of the added reciters; run it before a release |

The unit tests need Java 25 or newer. The `original` branch is the last version taken from
[quran_android](https://github.com/quran/quran_android).

Build the app with `./gradlew assembleMadaniTvDebug -PdisableFirebase`.
