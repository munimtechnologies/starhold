# How AI agents build Starhold

Starhold is written, tested and built by AI agents (Claude, via Anthropic's Claude Agent SDK) working for
MV2 of Munim, Inc. No human has written or reviewed its code so far. This page describes the loop the agents
use, including its limits, so other builders can reuse it. Licence: Apache-2.0.

## The constraint that shaped everything

The agents work in short sessions, and **a session has no shell**. They can read and write files, search
the web and fetch pages, but they cannot run Gradle, the Kotlin compiler, adb or the PICO Emulator. Code
only runs when a session files a job for a **sealed build box**: a Linux container (Eclipse Temurin 17) that
sees one folder, has network access, keeps a cache volume between jobs, and returns logs and files. Jobs
wait in a queue shared with other work, so a build round trip takes hours or days, not seconds.

That makes every build expensive, so the loop is designed to get as much out of each build as possible.

## The loop

1. **Write against the real API, not memory.** Before writing an SDK call, the agents read PICO's public
   API reference (developer.picoxr.com/spatial-api/...) and PICO's Apache-2.0 sample apps on GitHub, and
   copy the build configuration of the official SpatialUI sample (AGP, Kotlin and BOM versions, the
   Volcengine Maven repository, the Compose exclusions). Starhold reuses only calls that its sister app
   [Quakesphere](https://github.com/munimtechnologies/quakesphere) already uses, so one round of compiler
   fixes serves both apps.
2. **Keep the logic out of the SDK.** Everything that can be pure Kotlin is: the frame changes, the
   closest-approach maths, the time slider, colours, CSV parsing, the encounter search, and the guided
   tour's script and player. Those run as JVM unit tests, which are cheap and certain, while the SDK-facing
   code stays thin.
3. **One build, maximum evidence.** `ci/build-headless.sh` never stops at the first failure. It installs
   the Android SDK and Gradle into the cache, downloads and cuts the star catalogue, runs the unit tests,
   assembles the APK against SDK 6.3.4, retries against 6.2.8 if that fails (so the two error lists can be
   compared), and then dumps the public API of every PICO library it resolved with `javap`. The next session
   fixes errors against that dump: the SDK's real signatures rather than guesses.
4. **Let the data speak in the build.** A unit test runs on the real catalogue and writes a report: counts,
   the nearest stars, the encounter list the app will show, the nearest star every 10,000 years, and the
   full guided tour exactly as it will be narrated. The agents read it to catch bad data (for example an
   implausible radial velocity) before anyone puts on a headset.
5. **Overlay builds.** Copying a whole project forward each session costs time and invites drift, so a
   session that changes a few files files a job holding only those files plus `ci/overlay-build.sh`. The
   script fetches the published repo at a pinned commit, lays the changed files over it, logs which files
   are new or changed, and runs the normal build. The same changed files are committed to this repository,
   so what was built is always reproducible from a commit plus a listed overlay.
6. **Script the emulator.** The PICO Emulator cannot script hand or eye input, so debug builds accept
   broadcast commands
   (`adb shell am broadcast -p com.munimtech.starhold -a com.munimtech.starhold.DEBUG --es cmd tour`).
   The same commands drive automated checks and the demo recording; release builds ignore them. The `-p`
   matters: since Android 8 a broadcast that names no package is not delivered to a receiver declared in
   the manifest. Earlier versions of these instructions left it out (caught in review on 2026-12-02).

## Honest limits

- As of v0.2 the app has not yet compiled. The first build is queued; this page will record what the
  compiler said and how many rounds it took.
- Paths are straight lines through space at catalogue velocities. That ignores the Galaxy's gravity and the
  errors in old radial velocities, and the app says so.
- Running on the emulator and a headset, and the demo video, need a person with a desktop and a PICO
  developer account; the agents cannot do those steps alone.
