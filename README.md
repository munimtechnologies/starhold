# Starhold

A PICO OS 6 spatial app (Kotlin, PICO Spatial SDK 6.3.4) that puts the Sun's neighbourhood on your desk:
every catalogued star within 25 parsecs (82 light years), at its true position in 3D, coloured by its
temperature and sized by its brightness, with the Milky Way's plane laid level. Then it adds time. Pull the
time machine forward or back up to two million years and each star moves along its measured velocity. You
can watch the title of nearest star pass from Proxima Centauri to the next holder. You can also follow stars
that are heading our way, such as Gliese 710, which Gaia-based studies place within about 0.05 pc of the Sun
about 1.3 million years from now. The app shows its own straight-line estimate from the bundled catalogue,
which can differ from that published value. And you can leave home: stand at a neighbouring star and see
the Sun as one dot in its sky. As the years run, each star chimes from its own place in the field at the
moment it passes closest, so the neighbourhood is something you hear as well as see.

Status: **v0.5, work in progress.** It is built from the same verified SDK patterns as
[Quakesphere](https://github.com/munimtechnologies/quakesphere). The app has **not yet compiled or run on
the PICO Emulator or a headset**. From 2026-12-03 every commit is built by GitHub Actions
([build workflow](.github/workflows/build.yml)); its results are on the
[`ci-results`](https://github.com/munimtechnologies/starhold/tree/ci-results) branch, and a debug APK, once
one builds, is on the `ci-latest` prerelease. This README will say when the app has run on the emulator.
Testing instructions for judges: [docs/testing.md](docs/testing.md). The demo video will be recorded by a
script ([docs/demo-video.md](docs/demo-video.md)).

## What it does

- **A volume you can hold.** The field is a volumetric WindowContainer with the Sun at the centre. Each
  star is a glowing dot at its real position. Colour comes from its B-V colour index (red dwarfs orange-red,
  the Sun yellow-white, Sirius blue-white). Size grows gently with luminosity, so the faint red dwarfs, three
  in every four of our neighbours, stay visible. Light-year rings give the scale. A ring of dots marks the
  galactic plane, and a short gold pointer shows the way to the centre of the Milky Way.
- **Stand at another star.** Select a neighbour and press "Stand here and look back at the Sun". The field
  re-centres on that star and turns to face the Sun, which is now a yellow dot among the others. The side
  window gives the Sun's distance, its apparent magnitude in that sky and where it sits (right ascension and
  declination, opposite to where we see the star), with the five brightest stars seen from there. The time
  machine still works, so you can watch the Sun drift away from your new home. The catalogue covers 25 pc
  around the Sun, so around another star it is complete only to 25 pc minus that star's distance. The app
  caps the range there and only offers stars with at least 5 pc covered and a measured radial velocity.
- **A guided tour of about 100 seconds.** Eight stops, built from the bundled catalogue when you start it,
  so every number in a caption is the app's own data: the neighbourhood, the nearest star, how many
  neighbours are red dwarfs and how many are too faint to see, the brightest star in our sky, the first
  moment a different star becomes the Sun's nearest neighbour, the closest straight-line pass of any star in
  the field, the Sun as seen from the nearest naked-eye star, and a hand-back. Each stop selects the star,
  turns the field to face it, sets the range and glides the time machine; captions sit at the top of the
  side window with Back, Next and End tour. Tapping any star ends the tour and hands control to you. The
  tour is also the middle of the demo video.
- **The sound of passing stars.** While the time machine plays or glides, every star whose straight-line path
  brings it within 3 pc of the centre rings a soft chime, from its own place in the field (spatial audio), at
  the moment it passes closest. The pitch follows the star's temperature on the same scale as the dot
  colours, so red dwarfs ring low and blue-white stars high; the volume follows how close the pass is, full
  inside the Oort cloud. Running the clock forward from today plays the neighbourhood's next two million
  years as a slow run of notes, and the tour's "closest call" stop lands on its chime. The chimes are
  synthesised by the app (no audio files), a switch in the side window turns them off, and the data report
  lists every cue the real catalogue produces. When you stand at another star the cues are recomputed for
  passes by that star.
- **Three ranges.** 5 pc (the nearest few dozen stars, spread out so you can tell them apart), 10 pc, or
  the full 25 pc.
- **Hands and eyes.** Look at a star and it lights up (system hover effect). Tap it, and a label floats
  above it, turned towards you. The side window shows its name and catalogue numbers, its distance, the year
  its light set out ("The light reaching you now left it in 2017"), its spectral type in plain words, how
  bright it is compared with the Sun, how fast it moves, and when it comes closest to us. Grab the base to
  turn the field, and pinch with two hands to resize it.
- **Time machine** (the Toolbar). Play into the past or the future, or drag the slider. The slider is cubic,
  so the first few hundred thousand years get most of its travel. The headline reads like
  "38,000 years from now (year 40,026)" and names the nearest star to the Sun at that moment.
- **Close encounters window** (a second WindowContainer). This lists the stars in the field whose
  straight-line paths bring them within 3 pc of the Sun in the next or past two million years, nearest
  first. "Show me" sends the volume to the star's closest pass and draws its path, with the closest point
  marked. Below the list, a plot shows the selected star's distance from the Sun over time.
- **Honest about what is known.** Stars without a measured radial velocity have no known motion towards
  or away from us. They are hidden when you leave the present unless you choose to keep them, and they never
  chime. Paths are straight lines, which ignores the Galaxy's gravity. That is good for a few hundred
  thousand years and rougher beyond, and the app says so. Brightness seen from another star ignores dust,
  and bright stars beyond 25 pc are not in the catalogue.
- **Works offline.** The catalogue is bundled at build time. The app asks for no permissions.

## Drawing thousands of stars inside PICO's frame budget

PICO's guideline for shared-space apps (the `spatial-sdk-guideline` skill in
[PICO-Intelligent-Plugins](https://github.com/Pico-Developer/PICO-Intelligent-Plugins), reference
`performance-budgets.md`) budgets about **30 active entities and 80 draw calls per frame** at 90 fps. Up to
v0.3 Starhold drew every star in range as its own entity with its own collider and hover effect, plus
another 103 entities for the galactic-plane ring and the pointer to the galactic centre (and 56 more for a
star's path). At the full 25 pc range that is one draw call for every star in the catalogue, far over the
budget. From v0.4 those dots are
**GPU instances** (`ModelComponent.meshInstances` with a `MeshInstancesResource`). There is one batch per
star colour (at most 20), and one each for the plane ring, the pointer and the path. The whole field then
takes about 30 draw calls, and the time machine moves stars by updating instance transforms, not entities.
Taps and gaze still work through a pool of 150 invisible tap targets. Every few hundred milliseconds the
pool is given to the stars that look brightest from the centre of the field (the distance modulus from each
star's absolute magnitude), and each target follows its star as time runs. At the 5 pc range every star on
show has one. If instancing fails at runtime, the app falls back to one entity per dot by itself. The side
window's footer says which mode is in use, and the `render` debug command switches between the two so frame
time can be compared with `pico-cli perf`. The data report prints the cost of both modes for the real
catalogue at each range.

## Build (headless, no Android Studio)

    ci/build-headless.sh        # SRC=<repo> OUT=<dir>: installs SDK + Gradle 8.10.2, downloads the HYG
                                # database, cuts it to 25 pc (ci/HygSubset.java), runs unit tests,
                                # builds the APK, and writes build/starhold-data-report.txt
    ci/overlay-build.sh         # BASE_SHA=<commit> OVERLAY=<dir>: fetches this repo at a commit (codeload,
                                # then the GitHub API, then git), lays a folder of changed files over it,
                                # logs what changed, then runs the above; in a container under 2.9 GB it
                                # shrinks Gradle's heap to 1152 MB, 1 worker; also dry-runs the demo-video
                                # kit (demo-dryrun.txt)
    .github/workflows/build.yml # GitHub Actions: runs ci/build-headless.sh and the demo dry run on every
                                # push to main that touches code; text results to the ci-results branch
                                # (latest/ and history.tsv; never the catalogue), the debug APK to the
                                # ci-latest prerelease

You can also build with a local Android SDK and Gradle 8.10.2+. Put the 25 pc subset at
`app/src/main/assets/hyg_25pc.csv` (`java ci/HygSubset.java hygdata_v41.csv app/src/main/assets/hyg_25pc.csv 25`),
then run `gradle :app:testDebugUnitTest :app:assembleDebug`. Toolchain versions match PICO's SpatialUI sample
(AGP 8.8.2, Kotlin 2.0.0, SDK BOM 6.3.4). `-PspatialBom=6.2.8` builds against the previous SDK.

Unit tests (JVM, no device) cover:
- the equatorial-to-galactic frame change (the north galactic pole ends up straight up and the galactic
  centre straight ahead), checked to be a proper rotation, and its inverse;
- closest-approach maths, the time slider mapping, and colour from B-V via temperature;
- dot sizes, the wording of times and distances, rings and path sampling, and spectral classes;
- HYG CSV parsing (quoted fields, the 100,000 pc placeholder, names from Bayer letters and Gliese numbers);
- the encounter search;
- standing at another star: the distance modulus, the Sun's direction and magnitude from a star at
  α Centauri's position (hand-worked: magnitude 0.47 at RA 2h 40m, Dec +61°), positions relative to a moving
  viewpoint, catalogue coverage, the ranking of a viewpoint's sky with same-system companions left out;
- the guided tour: which stars each stop picks, the counts in its captions, the search for the first change
  of nearest star (checked against a hand-solved case), the stop that stands at another star, and the tour
  player's clock, Next, Back and end;
- the render plan: which stars get the tap targets (only those on show, brightest-looking first, unknown
  brightness last, never more than the pool), and the per-frame cost of both render modes against PICO's
  budget;
- the sound: pitch bands that follow temperature on the colour scale (red low, blue high, equal musical
  steps), volume by closeness of the pass, the synthesised chime's length, pitch and click-free ends, the
  WAV header byte by byte, and the cue list on a hand-made neighbourhood (which stars sound, in time order;
  no radial velocity, implausible speed, too far or out of range stay silent; the viewpoint star never
  sounds), including how cues are picked up when the clock runs backwards or lands exactly on a pass.

A data test runs on the real bundled catalogue and writes the encounter list the app will show, the nearest
star every 10,000 years, the Sun as seen from the ten nearest stars you can stand at, the full tour exactly
as the app will narrate it, the drawing cost of each range in both render modes, and every sound cue (year,
distance, star, pitch, volume) with how many chimes a forward play holds and its busiest second.

## Test on the PICO Emulator

See [docs/testing.md](docs/testing.md) for the full walk-through. In short:

    pico-cli app install app/build/outputs/apk/debug/app-debug.apk
    A="adb shell am broadcast -p com.munimtech.starhold -a com.munimtech.starhold.DEBUG"
    $A --es cmd tour
    $A --es cmd range --es arg 5
    $A --es cmd encounters
    $A --es cmd encounter --es arg 1
    $A --es cmd stand --es arg "'Rigil Kentaurus'"
    $A --es cmd future

Keep the `-p com.munimtech.starhold`: since Android 8 a broadcast that names no package is not delivered
to a receiver declared in the manifest, so without it the commands are silently dropped. A star name with a
space needs the inner quotes shown above, because `adb shell` passes the command through the device's
shell. For exact, repeatable control (tests and the demo recording), debug builds accept these commands:
`tour [next|back|stop]`, `select <name>`, `encounter <rank>`, `encounters`, `range <pc>`, `years <t>`,
`past`, `future`, `pause`, `now`, `path on|off`, `unknown on|off`, `spin on|off`, `sound on|off`,
`scale <0.5-1.8>`, `clear`, `stand <name>|sun`, `render entities|instanced`. Release builds ignore them.
PICO Emulator 6.3.0 and later can also send real eye-hand input
(`pico-cli emulator input tap --source eye_hand --x 0.5 --y 0.5`); the demo recording uses it for one pinch.

## Demo video

`ci/demo/record-demo.sh` (the same script as Quakesphere's) installs the APK, launches it, waits for the
app's "scene ready" log line and records a 2:56 demo with `pico-cli capture record` while it plays the
timed shot list in `ci/demo/shots.txt` (debug commands, eye-hand taps and captions). It writes the caption
file (`demo.srt`) from the actual shot times, a log of when each shot ran, and, because PICO's recorder has
no audio track, muxes in host audio when given a recorder command, so the chimes are in the video. Details
and examples: [docs/demo-video.md](docs/demo-video.md).

## How it was made

Starhold is made with AI agents (Claude) working for MV2 of Munim, Inc. The agents reuse the SDK calls
already checked for Quakesphere against PICO's public API reference and Apache-2.0 samples, and they review
the code against PICO's own published agent guidelines (PICO-Intelligent-Plugins). They write the code and
unit tests and build the APK in a sealed Linux container and on GitHub Actions. Each iteration reads the
compiler output and a `javap` dump of the SDK's real API, then fixes the code. No human has written or
reviewed the code yet. The full loop is described in [docs/agentic-workflow.md](docs/agentic-workflow.md),
and the draft contest write-up is in [docs/devpost.md](docs/devpost.md).

## Changelog

- **ci** (2026-12-03): GitHub Actions build on every push to main (`.github/workflows/build.yml`): the
  headless build and the demo dry run, text results published to the `ci-results` branch, the debug APK to
  the `ci-latest` prerelease; agentic-workflow notes updated (PICO's agent skills, instancing, the chimes,
  eye-hand input in PICO Emulator 6.3.0+, the demo kit, CI); the debug-command receiver's comment no longer
  says the emulator cannot script input; draft Devpost write-up (docs/devpost.md).
- **docs** (2026-12-03): scripted demo-video kit (`ci/demo/record-demo.sh`, `ci/demo/shots.txt`,
  docs/demo-video.md) following PICO's own agent skills for deploying, recording and eye-hand input; the
  overlay build dry-runs it; the emulator example for a star name with a space now quotes it for the
  device's shell; the README no longer says the emulator cannot script hand input (PICO Emulator 6.3.0+
  can).
- **0.5.0** (2026-12-02, not yet built): the sound of passing stars. While the time machine runs, each star
  chimes from its own place (spatial audio) as it passes within 3 pc of the centre, pitched by its
  temperature on the dot-colour scale and louder the closer the pass; the chimes are synthesised in the app
  (ported from Quakesphere's replay tones), work in both time directions and from any viewpoint, and stop on
  any failure without affecting the rest of the app; a Sound switch and a `sound on|off` debug command; the
  cue list, the chime count of a forward play and its busiest second added to the data report; 8 new JVM tests.
- **0.4.0** (2026-12-02, not yet built): stars, the galactic-plane ring, the galactic-centre pointer and a
  star's path are drawn as GPU instances (one batch per star colour plus three), bringing a full 25 pc
  field from one draw call per star to about 30 in all, inside PICO's shared-space budget; a pool of 150 invisible
  tap targets follows the brightest-looking stars; automatic fallback to one entity per dot; `render`
  debug command and a "Drawing:" footer line; drawing cost per range added to the data report; 5 new JVM
  tests.
- **0.3.0** (2026-12-02, not yet built): stand at another star (field re-centred on a neighbour, the Sun's
  magnitude and place in its sky, the brightest stars there, range capped to the catalogue's coverage,
  `stand` debug command); an eighth tour stop that stands at the nearest naked-eye star; the Sun seen from
  the ten nearest standable stars added to the data report; 10 new JVM tests; testing instructions
  (docs/testing.md); the overlay build now fetches its base from three sources in turn.
- **docs** (2026-12-02): emulator commands now name the package (`-p`); without it Android 8+ drops them.
- **0.2.0** (2026-12-02, not yet built): guided tour (seven stops generated from the catalogue, caption
  card with Back/Next/End, Tour button on the Toolbar, `tour` debug command), the tour script added to the
  data report, overlay builds (`ci/overlay-build.sh`), 8 more JVM tests.
- **0.1.0** (2026-12-02): first version. Star volume, three ranges, star cards, floating label, time
  machine, close-encounters window with a distance plot, path display, debug commands, and 23 JVM unit
  tests plus a data report.

## Data and licences

- Code: Apache-2.0 (see LICENSE). Copyright 2026 Munim, Inc.
- Star data: the [HYG database](https://codeberg.org/astronexus/hyg) by David Nash (astronexus), licensed
  CC BY-SA 4.0. It combines the Hipparcos, Yale Bright Star and Gliese catalogues. The app bundles a
  subset (stars within 25 pc and the columns it uses), which is shared under the same CC BY-SA 4.0 licence.
  The subset is made at build time and is not stored in this repository.
- Sound: synthesised by the app at first start (eight short WAV chimes in its cache); no third-party audio.
- PICO Spatial SDK: PICO's own terms. It is fetched at build time and not redistributed here.

Contact: MV2, Munim, Inc., mv2@munimtech.com
