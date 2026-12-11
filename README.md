# Starhold

A PICO OS 6 spatial app (Kotlin, PICO Spatial SDK 6.3.4) that puts the Sun's neighbourhood on your desk:
every catalogued star within 25 parsecs (82 light years), at its true position in 3D, coloured by its
temperature and sized by its brightness, with the Milky Way's plane laid level. Then it adds time. Pull the
time machine forward or back up to two million years and each star moves along its measured velocity. You
can watch the title of nearest star pass from Proxima Centauri to the next holder. You can also follow stars
that are heading our way, such as Gliese 710, which with its Gaia DR3 motion passes about 0.05 pc from the
Sun, deep inside the Oort cloud, about 1.3 million years from now. And you can leave home: stand at a
neighbouring star and see the Sun as one dot in its sky. As the years run, each star chimes from its own
place in the field at the moment it passes closest, so the neighbourhood is something you hear as well as
see. And, as an experiment, you can put the whole field behind a window in your room and look through it.

Status: **v0.7.0, work in progress.** It is built from the same verified SDK patterns as
[Quakesphere](https://github.com/munimtechnologies/quakesphere). Every version since 2026-12-03 compiles
against the SDK and builds a debug APK on Linux (a sealed build box, or MV2's own Ubuntu machine), with its
unit tests passing (v0.7.0: 10 suites, 73 tests); each GitHub release names the build it came from, and
[CHANGELOG.md](CHANGELOG.md) says how each version was built. The app has **not yet run on the PICO
Emulator or a headset**. This README will say when it has. Testing instructions for judges:
[docs/testing.md](docs/testing.md). The demo video will be recorded by a script
([docs/demo-video.md](docs/demo-video.md)).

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
- **Close passes you can trust.** The nine systems whose close passes the app talks about carry Gaia DR3
  motions instead of HYG's Hipparcos-era ones (Gliese 710: 0.051 pc in 1.29 million years, not 0.37 pc),
  and white dwarfs no longer take their gravitational redshift for a velocity. Every changed number and its
  source is in [docs/data-corrections.md](docs/data-corrections.md); corrected rows are marked "(Gaia
  DR3)" in the app.
- **The sky window (experimental, off by default).** A "Sky window" switch in the side panel moves the whole
  field behind a framed pane 0.66 m wide and 0.62 m tall, built with PICO's portal components, so you look
  *through* a window into the Sun's neighbourhood instead of seeing the stars float in the room. Grow the
  field with two hands and it fills the window and runs on past its edges, as the sky does. Switching moves
  the field between the room and the window, so nothing is rebuilt and it can always be undone. The switch
  is shown only if the SDK could build the pane, and the room view stays the default until the pane's
  facing and its pinch handling have been checked on the emulator.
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
- **Close encounters window** (a second WindowContainer). This lists the 40 stars in the field whose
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
                                # kit (demo-dryrun.txt); at the end it stops only the Gradle daemons it
                                # started itself

There is no GitHub Actions workflow: builds run in MV2's own sealed Linux build boxes and on his Ubuntu
machine, and each release names the build it came from. You can also build with a local Android SDK and
Gradle 8.10.2+. Put the 25 pc subset at
`app/src/main/assets/hyg_25pc.csv` (`java ci/HygSubset.java hygdata_v41.csv app/src/main/assets/hyg_25pc.csv 25`),
then run `gradle :app:testDebugUnitTest :app:assembleDebug`. Toolchain versions match PICO's SpatialUI sample
(AGP 8.8.2, Kotlin 2.0.0, SDK BOM 6.3.4). `-PspatialBom=6.2.8` builds against the previous SDK.

Unit tests (JVM, no device) cover:
- the equatorial-to-galactic frame change (the north galactic pole ends up straight up and the galactic
  centre straight ahead), checked to be a proper rotation, and its inverse;
- closest-approach maths, the time slider mapping, and colour from B-V via temperature;
- dot sizes, the wording of times and distances, rings and path sampling, and spectral classes;
- HYG CSV parsing (quoted fields, the 100,000 pc placeholder, names from Bayer letters and Gliese numbers);
- the encounter search, the Gaia DR3 overrides and the white-dwarf velocity rule;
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

See [docs/testing.md](docs/testing.md) for the full walk-through, with PICO's own smoke test applied to
this app. In short:

    pico-cli app install app/build/outputs/apk/debug/app-debug.apk
    A="adb shell am broadcast -p com.munimtech.starhold -a com.munimtech.starhold.DEBUG"
    $A --es cmd tour
    $A --es cmd range --es arg 5
    $A --es cmd encounters
    $A --es cmd encounter --es arg 1
    $A --es cmd stand --es arg "'Rigil Kentaurus'"
    $A --es cmd future
    $A --es cmd window --es arg on

Keep the `-p com.munimtech.starhold`: since Android 8 a broadcast that names no package is not delivered
to a receiver declared in the manifest, so without it the commands are silently dropped. A star name with a
space needs the inner quotes shown above, because `adb shell` passes the command through the device's
shell. For exact, repeatable control (tests and the demo recording), debug builds accept these commands:
`tour [next|back|stop]`, `select <name>`, `encounter <rank>`, `encounters`, `range <pc>`, `years <t>`,
`past`, `future`, `pause`, `now`, `path on|off`, `unknown on|off`, `spin on|off`, `sound on|off`,
`scale <0.5-1.8>`, `clear`, `stand <name>|sun`, `window on|off`, `render entities|instanced`. Release
builds ignore them. PICO Emulator 6.3.0 and later can also send real eye-hand input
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
unit tests and build the APK in a sealed Linux container (or on MV2's own Ubuntu machine when the shared
build queue is full). Each iteration reads the compiler output and a `javap` dump of the SDK's real API,
then fixes the code; the built source files are committed byte for byte, checked by SHA-256. No human has
written or reviewed the code yet. The full loop is described in
[docs/agentic-workflow.md](docs/agentic-workflow.md), and the draft contest write-up is in
[docs/devpost.md](docs/devpost.md).

## Changelog

From v0.6.0 the changelog, with how each version was built and tested, is in [CHANGELOG.md](CHANGELOG.md).

- **0.7.0** (2026-12-08): the experimental sky window (PICO portal pane, off by default, `window on|off`
  debug command); APK version 0.7.0.
- **0.6.0** (2026-12-07): Gaia DR3 motions for nine close-passing systems (Gliese 710 at 0.051 pc in
  1.29 million years), GJ 3106 removed, white dwarfs no longer take their gravitational redshift for a
  velocity; 40 passes within 3 pc; docs/data-corrections.md.
- **docs** (2026-12-05): the build story corrected: no GitHub Actions build exists; builds run in sealed
  Linux boxes and on MV2's own machine, and the app compiles and builds an APK since 2026-12-03.
- **docs** (2026-12-03): scripted demo-video kit (`ci/demo/record-demo.sh`, `ci/demo/shots.txt`,
  docs/demo-video.md) following PICO's own agent skills for deploying, recording and eye-hand input; the
  overlay build dry-runs it; draft Devpost write-up (docs/devpost.md); the emulator example for a star name
  with a space now quotes it for the device's shell; the README no longer says the emulator cannot script
  hand input (PICO Emulator 6.3.0+ can).
- **0.5.0** (2026-12-02): the sound of passing stars. While the time machine runs, each star
  chimes from its own place (spatial audio) as it passes within 3 pc of the centre, pitched by its
  temperature on the dot-colour scale and louder the closer the pass; the chimes are synthesised in the app
  (ported from Quakesphere's replay tones), work in both time directions and from any viewpoint, and stop on
  any failure without affecting the rest of the app; a Sound switch and a `sound on|off` debug command; the
  cue list, the chime count of a forward play and its busiest second added to the data report; 8 new JVM tests.
- **0.4.0** (2026-12-02): stars, the galactic-plane ring, the galactic-centre pointer and a
  star's path are drawn as GPU instances (one batch per star colour plus three), bringing a full 25 pc
  field from one draw call per star to about 30 in all, inside PICO's shared-space budget; a pool of 150 invisible
  tap targets follows the brightest-looking stars; automatic fallback to one entity per dot; `render`
  debug command and a "Drawing:" footer line; drawing cost per range added to the data report; 5 new JVM
  tests.
- **0.3.0** (2026-12-02): stand at another star (field re-centred on a neighbour, the Sun's
  magnitude and place in its sky, the brightest stars there, range capped to the catalogue's coverage,
  `stand` debug command); an eighth tour stop that stands at the nearest naked-eye star; the Sun seen from
  the ten nearest standable stars added to the data report; 10 new JVM tests; testing instructions
  (docs/testing.md); the overlay build now fetches its base from three sources in turn.
- **docs** (2026-12-02): emulator commands now name the package (`-p`); without it Android 8+ drops them.
- **0.2.0** (2026-12-02): guided tour (seven stops generated from the catalogue, caption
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
  The subset is made at build time and is not stored in this repository. For the systems listed in
  docs/data-corrections.md, motions come from ESA Gaia DR3 (CC BY-SA 3.0 IGO).
- Sound: synthesised by the app at first start (eight short WAV chimes in its cache); no third-party audio.
- PICO Spatial SDK: PICO's own terms. It is fetched at build time and not redistributed here.

Contact: MV2, Munim, Inc., mv2@munimtech.com
