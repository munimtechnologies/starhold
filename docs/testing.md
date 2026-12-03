# Testing Starhold

Status (2026-12-03, v0.5): this is a draft of the testing instructions for judges. The app has **not yet
compiled or run** on the PICO Emulator or a headset; its headless build is queued. Steps not yet checked on
a real emulator are marked *(unverified)*. This file will be updated after the first green build and the
first emulator run.

## What you need

- A PICO OS 6 headset or the PICO Emulator (PICO Developer Center), with `adb` on the PATH.
- The debug APK from the GitHub release, or build it yourself (below).
- No network: the star catalogue is bundled, and the app asks for no permissions.

## Install and start

    pico-cli app install starhold-debug.apk        # or: adb install -r starhold-debug.apk
    adb shell monkey -p com.munimtech.starhold 1   # or start it from the app library

A volume of stars opens with a side window on its left and a time-machine toolbar under it. *(unverified)*

## Two-minute walk-through (hands and eyes)

1. **Look** at a star: it lights up (system hover effect, eye or controller ray).
2. **Pinch** a star: a label floats above it, turned towards you, and the side window shows its card
   (distance, the year its light set out, type, brightness, speed, closest pass by the Sun).
3. **Grab the dark base** under the field and slide sideways to turn it. **Pinch with two hands** and pull
   apart to make it larger.
4. Press **Take the guided tour**. It runs by itself through eight stops in about 100 seconds; Back, Next and
   End work at any time, and tapping a star ends it.
5. Press **Future ▶** on the toolbar, or drag the slider: the stars move along their measured velocities, up
   to two million years either way. The toolbar names the nearest star at each moment. With sound on, each
   star that passes within 3 pc of the centre chimes from its own place as it does so: red dwarfs low,
   blue-white stars high, the closest passes loudest. *(unverified)*
6. Press **Close encounters with the Sun**: a second window lists the stars that pass closest to the Sun.
   **Show me** sends the field to that moment and draws the star's path; the glide ends on that star's chime.
7. Select a nearby star with a measured radial velocity (for example α Centauri A, which HYG names Rigil
   Kentaurus; the data report prints the exact names) and press **Stand here and look back at the Sun**. The
   field re-centres on that star. The Sun becomes a yellow dot among the others, and the side window gives
   its magnitude and place in that sky, with the brightest stars seen from there. **Back to the Sun**
   returns home.

## Scripted run (emulator)

Debug builds accept broadcasts, so every step above can be driven from a terminal with exact, repeatable
results. Keep the `-p com.munimtech.starhold`: since Android 8, a broadcast that names no package is not
delivered to a receiver declared in the manifest, so without it the commands are silently dropped. A star
name with a space needs the inner single quotes shown below, because `adb shell` passes the command through
the device's shell, which would otherwise split the name in two.

    A="adb shell am broadcast -p com.munimtech.starhold -a com.munimtech.starhold.DEBUG"
    $A --es cmd tour                               # start the guided tour
    $A --es cmd tour --es arg next                 # next stop (back, stop also work)
    $A --es cmd range --es arg 5                   # 5, 10 or 25 pc
    $A --es cmd encounters                         # open the close-encounters window
    $A --es cmd encounter --es arg 1               # go to the closest pass (ends on its chime)
    $A --es cmd future                             # play forward (past, pause, now)
    $A --es cmd sound --es arg off                 # silence the chimes (on puts them back)
    $A --es cmd stand --es arg "'Rigil Kentaurus'" # stand at a star; arg sun goes home
    $A --es cmd select --es arg Sirius

The full list is in the README. Release builds ignore these commands. PICO Emulator 6.3.0 and later can
also send real eye-hand input, for example a pinch at the middle of the view:

    pico-cli emulator input tap --source eye_hand --x 0.5 --y 0.5 --format json

PICO's own guidance is that a `completed` receipt only means the input was sent; check the side window (or
take a screenshot with `pico-cli capture screenshot --device <serial> --out view.png`) to see that it landed.
*(unverified)*

## Sound

The chimes are eight short WAV files the app synthesises into its cache at first start (one per temperature
band) and plays through the SDK's positional audio from an emitter moved to the star's place. The start-up
log line says whether they loaded: `scene ready: ...; sound on` or `sound unavailable`
(`adb logcat -s Starhold StarScene`). If the emulator has no audio output the app simply stays silent; if a
chime fails to play, the app logs `could not play a star chime; muting` and carries on without sound.
*(unverified)* The data report lists every cue the bundled catalogue produces, in time order, with its pitch
and volume, so what you hear during `future` can be checked line by line.

## Frame budget: compare the two render modes

From v0.4 the stars and the dotted decorations are GPU instances: about 30 draw calls for the full 25 pc
field instead of one per star (see the README, "Drawing thousands of stars inside PICO's frame budget").
The side window's last lines say which mode is in use, for example
`Drawing: GPU instances: <N> stars in <C> colour batches, 2 other batches, 150 tap targets`, and the same
line is logged at start (`adb logcat -s Starhold StarScene`). *(unverified)*

    pico-cli perf live                             # watch frame time while you switch
    $A --es cmd range --es arg 25
    $A --es cmd future                             # every star moves each frame
    $A --es cmd render --es arg entities           # one entity per dot, as in v0.3
    $A --es cmd render --es arg instanced          # back to GPU instances

If instancing is not available on a device, the app switches to one entity per dot by itself and logs
`GPU instancing failed (...)`. Things to watch on the first emulator run *(unverified)*: stars still move
smoothly with the time machine in instanced mode; the hover highlight appears when looking at a star (in
instanced mode it comes from an invisible tap target, which may or may not show the system highlight);
tapping a dim red dwarf at the 10 or 25 pc range may hit nothing, because only the 150 brightest-looking
stars on show carry a tap target (at 5 pc every star has one; the data report gives the counts).

## Demo video

The demo is recorded by a script that plays a timed shot list on the emulator: see
[demo-video.md](demo-video.md).

## Build it yourself

    BASE_SHA=<commit> ci/overlay-build.sh     # or, on a full checkout:
    SRC=. OUT=out ci/build-headless.sh

This needs only a JDK 17 and network access. The script installs the Android SDK and Gradle, downloads the
HYG database, cuts it to 25 pc, runs the unit tests and builds the APK. The unit tests also write
`starhold-data-report.txt`, which holds the catalogue counts, the encounter list, the nearest star over
time, the Sun as seen from the ten nearest stars you can stand at, the guided tour's narration, word for
word as the app shows it, the drawing cost of each range in both render modes, and the sound cues.

## Known limits

- Paths are straight lines at catalogue velocities, which ignores the Galaxy's gravity: good for a few
  hundred thousand years, rougher beyond.
- The catalogue holds the stars within 25 pc of the Sun, so around another star it is complete only to
  25 pc minus that star's distance. The app caps the range there and only offers "Stand here" where at
  least 5 pc is covered. Brightness seen from another star uses visual absolute magnitudes and ignores dust;
  bright stars beyond 25 pc (Canopus, Rigel) are not in the catalogue and are not ranked.
- Members of the same multiple system (closer than 0.02 pc in the catalogue) are not ranked in each
  other's skies, because their catalogue separations are not reliable at that scale.
- In instanced mode, when more than 150 stars are on show, only the 150 that look brightest from the
  centre can be tapped; switch to the 5 pc range to reach the faint ones nearby.
- Chimes sound only for stars with a measured radial velocity (the others' passes are unknown), only when
  the clock is playing or gliding (dragging the slider by hand is silent), and at most three in one frame.
- Made with AI agents working for MV2 of Munim, Inc. (see docs/agentic-workflow.md). No human has reviewed
  the code yet.
