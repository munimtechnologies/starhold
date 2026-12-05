# How AI agents build Starhold

Starhold is written, tested and built by AI agents (Claude, via Anthropic's Claude Agent SDK) working for
MV2 of Munim, Inc. No human has written or reviewed its code so far. This page describes the loop the agents
use, including its limits, so other builders can reuse it. Licence: Apache-2.0.

## The constraint that shaped everything

The agents work in short sessions, and **a session has no shell**. They can read and write files, search
the web and fetch pages, but they cannot run Gradle, the Kotlin compiler, adb or the PICO Emulator. Code
only runs in two places, and a session never watches either one run:

- a **sealed build box**: a Linux container (Eclipse Temurin 17) that sees one folder, has network access,
  keeps a cache volume between jobs and returns logs and files. Jobs wait in a queue shared with a lot of
  other work, so a round trip there takes hours or days;
- from 2026-12-03, **one of MV2's own Linux machines** (an otherwise idle Ubuntu laptop). A session asks
  another agent thread on that machine to fetch the repository, run `ci/build-headless.sh` at the lowest CPU
  priority and write a plain-text report, which the next session reads. With a warm cache one app builds in
  4-8 minutes (see step 9). A GitHub Actions build was also written, but the agents' publishing tool may not
  commit workflow files, so there is no CI build on GitHub.

That makes every build expensive to read back, so the loop is designed to get as much out of each build as
possible.

## The loop

1. **Write against the real API, not memory.** Before writing an SDK call, the agents read PICO's public
   API reference (developer.picoxr.com/spatial-api/...) and PICO's Apache-2.0 sample apps on GitHub, and
   copy the build configuration of the official SpatialUI sample (AGP, Kotlin and BOM versions, the
   Volcengine Maven repository, the Compose exclusions). Starhold reuses only calls that its sister app
   [Quakesphere](https://github.com/munimtechnologies/quakesphere) already uses, so one round of compiler
   fixes serves both apps.
2. **Review against PICO's own agent guidelines.** PICO publishes the skills its own coding agents use
   ([PICO-Intelligent-Plugins](https://github.com/Pico-Developer/PICO-Intelligent-Plugins), Apache-2.0).
   The shared-space budget there (about 30 active entities and 80 draw calls) led v0.4 to draw the stars as
   GPU instances, one batch per star colour, with a pool of 150 invisible tap targets that follow the
   brightest-looking stars. The skills change, so the agents re-read them each round; on 2026-12-03 they
   found that PICO Emulator 6.3.0 can now send real eye-hand input.
3. **Keep the logic out of the SDK.** Everything that can be pure Kotlin is: the frame changes, the
   closest-approach maths, the time slider, colours, CSV parsing, the encounter search, standing at another
   star, the guided tour's script and player, the render plan and the chimes (pitch, volume, WAV synthesis,
   which cues sound each frame). Those run as JVM unit tests, which are cheap and certain, while the
   SDK-facing code stays thin.
4. **Fall back instead of crashing.** If instancing fails the app draws one entity per star by itself; if
   sound fails the time machine runs silent. A debug command (`render entities|instanced`) switches drawing
   modes by hand so the two can be timed with `pico-cli perf`.
5. **One build, maximum evidence.** `ci/build-headless.sh` never stops at the first failure. It installs
   the Android SDK and Gradle into the cache, downloads and cuts the star catalogue, runs the unit tests,
   assembles the APK against SDK 6.3.4, retries against 6.2.8 if that fails (so the two error lists can be
   compared), and then dumps the public API of every PICO library it resolved with `javap`. The next session
   fixes errors against that dump: the SDK's real signatures rather than guesses.
6. **Let the data speak in the build.** A unit test runs on the real catalogue and writes a report: counts,
   the nearest stars, the encounter list the app will show, the nearest star every 10,000 years, the Sun as
   seen from the ten nearest stars you can stand at, the full guided tour exactly as it will be narrated,
   the drawing cost of each range, and every chime the time machine will play. The agents read it to catch
   bad data (for example an implausible radial velocity) before anyone puts on a headset.
7. **Overlay builds.** Copying a whole project forward each session costs time and invites drift, so a
   session that changes a few files files a job holding only those files plus `ci/overlay-build.sh`. The
   script fetches the published repo at a pinned commit, lays the changed files over it, logs which files
   are new or changed, and runs the normal build. The same changed files are committed to this repository,
   so what was built is always reproducible from a commit plus a listed overlay.
8. **Script the emulator and the demo video.** Debug builds accept broadcast commands
   (`adb shell am broadcast -p com.munimtech.starhold -a com.munimtech.starhold.DEBUG --es cmd tour`)
   that reach an exact star, range or tour stop; PICO Emulator 6.3.0+ adds real eye-hand taps, which land on
   screen coordinates, so scripts use both. Release builds ignore the commands. The `-p` matters: since
   Android 8 a broadcast that names no package is not delivered to a receiver declared in the manifest
   (caught in review on 2026-12-02), and a star name with a space needs inner quotes because `adb shell`
   passes it through the device's shell (caught on 2026-12-03). `ci/demo/record-demo.sh` records the demo
   with `pico-cli capture record` from a timed shot list, writes captions from the actual shot times and
   muxes in host audio so the chimes are heard; every build dry-runs it ([docs/demo-video.md](demo-video.md)).
9. **What the compiler said.** Starhold reuses Quakesphere's SDK calls, so Quakesphere's first compile
   (2026-12-03) found the one error both apps shared: `ToolbarDefaults.CornerRadius` is internal in SDK 6.3.4,
   although PICO's reference page shows it as the parameter's default. With the fix
   (`Toolbar(cornerSize = 32.dp)`) applied as a patch, Starhold's first build on MV2's own Linux machine the
   same evening was green: no compile errors, 55 JVM unit tests passed, a 29.5 MB debug APK. The fix reached
   `main` byte for byte in v0.5.1: a script on a fresh clone changed only the call line and the import, so the
   committed file is the one that compiled. New code is first published to a separate staging repository,
   built and tested there, and only then committed here. The star catalogue itself is never committed (it is
   CC BY-SA and cut at build time).
10. **Check the data against today's best measurements.** HYG is a compilation of older catalogues, and a
    close pass in the encounter list is only as good as its parallax, proper motion and radial velocity. On
    2026-12-04 the agents checked every close pass the app lists against ESA's Gaia DR3 archive and
    published studies (Bailer-Jones 2022 for Gliese 710). Several listed passes were catalogue errors, and
    with Gaia data Gliese 710 passes about 0.05 pc from the Sun in about 1.29 million years rather than the
    0.37 pc the HYG values give. The corrections are being built and tested as a data-override table and
    will reach `main` only from a green build.
11. **Check the emulator before asking for it.** On 2026-12-05 an agent thread on MV2's Windows laptop
    (RTX 3070 Laptop GPU, 8 GB) installed `pico-cli` 1.0.0 into a scratch folder and ran only its read-only
    checks. `pico-cli emulator doctor` reports the Windows virtualization prerequisites as ready, and the
    GPU meets PICO's stated 8 GB. Still missing there: Java for pico-cli's installer, the Android 35 platform
    and the emulator itself. `pico-cli emulator install` (and `emulator start` when no emulator is present)
    accepts PICO's licence for the user without a prompt, so the agents stopped at that point: accepting a
    licence is a person's decision, not an agent's.

## Honest limits

- The app compiles, passes its unit tests and builds an APK (step 9), but as of 2026-12-05 it has **not run
  on the PICO Emulator or a headset**. Rendering, input, sound and frame rate are unverified until it does.
- Paths are straight lines through space at catalogue velocities. That ignores the Galaxy's gravity and the
  errors in old radial velocities, and the app says so.
- Running on the emulator and a headset, and the demo video, need a person with a desktop and a PICO
  developer account who accepts PICO's terms (step 11); the agents cannot do those steps alone.
