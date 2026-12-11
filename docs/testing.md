# Testing Starhold

Status (2026-12-11, v0.7.0): the app compiles against the PICO Spatial SDK 6.3.4 and builds a debug APK
(every version since 2026-12-03); v0.7.0 passed 10 unit-test suites, 73 tests, with 0 compile errors and
0 warnings. It has **not yet run on the PICO Emulator or a headset**, so every step below that needs one is
marked *(unverified)*. This file is updated after each build, and will say when the first emulator run has
happened and what it showed.

## What you need

- A PICO OS 6 headset or the PICO Emulator (PICO Developer Center) with `pico-cli` and `adb` on the PATH.
  PICO's own setup notes say the emulator host should be a Windows PC with 8 GB of GPU memory or an
  Apple-silicon Mac, that their reference workflow was verified on macOS, and that Windows is untested until
  a Windows run completes the same smoke test. Please record the host you used.
- The debug APK from the GitHub release (`app-debug.apk`), or build it yourself (below). Only debug builds
  accept the scripted commands.
- No network: the star catalogue is bundled, and the app asks for no permissions.

## Install and start

    pico-cli app install app-debug.apk               # or: adb install -r app-debug.apk
    adb shell monkey -p com.munimtech.starhold 1     # or start it from the app library
    adb logcat -s Starhold StarScene StarholdDebug

A volume of stars opens with a side window on its left and a time-machine toolbar under it. The log shows a
line beginning `scene ready` once the field is built (it also says whether the chimes loaded); the demo
script waits for the same line. *(unverified)*

## The smoke test PICO's setup prompt asks for, applied to this app

PICO's agent setup prompt (picospaceprogram.com/setup/native-kotlin.md) runs a fixed smoke test on its sample
app. The same checks, for Starhold, in one terminal:

    P=com.munimtech.starhold
    A="adb shell am broadcast -p $P -a $P.DEBUG"
    pico-cli app install app-debug.apk               # 1. installs; the declared activity launches:
    adb shell monkey -p $P 1
    adb shell pidof $P; sleep 60; adb shell pidof $P # 2. same PID 60 s after `scene ready`; and
    adb logcat -d -s AndroidRuntime                  #    no fatal exception
    pico-cli capture screenshot --out shot1.png      # 3. a fresh frame: stars, light-year rings, the
    $A --es cmd future; sleep 10                     #    galactic-plane ring, side window, toolbar (a
    pico-cli capture screenshot --out shot2.png      #    room-only frame fails); two captures 10 s apart
                                                     #    differ (the stars moved with the clock)
    $A --es cmd select --es arg Sirius               # 4. two different selections: the side window's card
    $A --es cmd select --es arg Procyon              #    and the floating label change each time
    $A --es cmd future; sleep 5; $A --es cmd pause   # 5. pause stops the clock; `future` starts it again;
    $A --es cmd clear                                #    clear removes the selection and the path

PICO's prompt warns that shell taps (`adb shell input tap`) do not reliably test spatial rays or windows. The
broadcasts above drive the app's state, not the input path, so one real pinch belongs in every run as well:

    pico-cli emulator input tap --source eye_hand --x 0.5 --y 0.5 --format json

A `completed` receipt only means the input was sent; check that a star lit up or a card changed (or take a
screenshot) to see that it landed. Record any route you could not test.

## Two-minute walk-through (hands and eyes) *(unverified)*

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
   blue-white stars high, the closest passes loudest.
6. Press **Close encounters with the Sun**: a second window lists the 40 stars that pass within 3 pc of the
   Sun in the two million years either way, nearest first (Gliese 710 at 0.051 pc in 1.29 million years,
   from Gaia DR3). **Show me** sends the field to that moment and draws the star's path; the glide ends on
   that star's chime.
7. Select a nearby star with a measured radial velocity (for example α Centauri A, which HYG names Rigil
   Kentaurus; the data report prints the exact names) and press **Stand here and look back at the Sun**. The
   field re-centres on that star. The Sun becomes a yellow dot among the others, and the side window gives
   its magnitude and place in that sky, with the brightest stars seen from there. **Back to the Sun**
   returns home.
8. **Sky window (experimental, off by default).** The side panel's **Sky window** switch (shown only if the
   SDK could build the pane) moves the whole field behind a framed pane 0.66 m wide and 0.62 m tall, built
   with PICO's portal components, so you look *through* a window into the Sun's neighbourhood instead of
   seeing the stars float in the room. Grow the field with two hands and it runs on past the pane's edges.
   Things to check first time, because they cannot be known without an emulator: which way the pane faces,
   whether a pinch reaches a star seen through it, and whether the hover highlight shows through it.
   Switching it off returns the field to the room.

## Scripted run (emulator)

Debug builds accept broadcasts, so every step above can be driven from a terminal with exact, repeatable
results. Keep the `-p com.munimtech.starhold`: since Android 8, a broadcast that names no package is not
delivered to a receiver declared in the manifest, so without it the commands are silently dropped. A star
name with a space needs the inner single quotes shown below, because `adb shell` passes the command through
the device's shell, which would otherwise split the name in two.

    A="adb shell am broadcast -p com.munimtech.starhold -a com.munimtech.starhold.DEBUG"
    $A --es cmd tour                               # start the guided tour
    $A --es cmd tour --es arg next                 # next stop (back, stop also work)
    $A --es cmd select --es arg Sirius             # select a star by name
    $A --es cmd range --es arg 5                   # 5, 10 or 25 pc
    $A --es cmd encounters                         # open the close-encounters window
    $A --es cmd encounter --es arg 1               # go to the closest pass (ends on its chime)
    $A --es cmd years --es arg 1290000             # jump the clock (negative for the past)
    $A --es cmd future                             # play forward (past, pause, now also work)
    $A --es cmd path --es arg on                   # draw the selected star's path (off hides it)
    $A --es cmd unknown --es arg on                # keep stars with no radial velocity when off the present
    $A --es cmd spin --es arg on                   # slow auto-turn (off stops it)
    $A --es cmd sound --es arg off                 # silence the chimes (on puts them back)
    $A --es cmd scale --es arg 1.4                 # field size (0.5 to 1.8)
    $A --es cmd stand --es arg "'Rigil Kentaurus'" # stand at a star; arg sun goes home
    $A --es cmd window --es arg on                 # the sky window (off: back to the room)
    $A --es cmd clear                              # drop the selection and the path
    $A --es cmd render --es arg entities           # one entity per dot (instanced: back to GPU instances)

Every command is logged as `command <cmd> <arg>` under the tag `StarholdDebug`, so a run can be checked
against its log. Release builds ignore these commands.

## Sound *(unverified)*

The chimes are eight short WAV files the app synthesises into its cache at first start (one per temperature
band) and plays through the SDK's positional audio from an emitter moved to the star's place. The start-up
log line says whether they loaded: `scene ready: ...; sound on` or `sound unavailable`. If the emulator has
no audio output the app simply stays silent; if a chime fails to play, the app logs `could not play a star
chime; muting` and carries on without sound. The data report lists every cue the bundled catalogue produces,
in time order, with its pitch and volume, so what you hear during `future` can be checked line by line.

## Frame budget: compare the two render modes *(unverified)*

From v0.4 the stars and the dotted decorations are GPU instances: about 30 draw calls for the full 25 pc
field instead of one per star (see the README, "Drawing thousands of stars inside PICO's frame budget").
The side window's last lines say which mode is in use, for example
`Drawing: GPU instances: <N> stars in <C> colour batches, 2 other batches, 150 tap targets`, and the same
line is logged at start.

    pico-cli perf live                             # watch frame time while you switch
    $A --es cmd range --es arg 25
    $A --es cmd future                             # every star moves each frame
    $A --es cmd render --es arg entities           # one entity per dot, as in v0.3
    $A --es cmd render --es arg instanced          # back to GPU instances
    $A --es cmd window --es arg on                 # the same field seen through the portal pane

If instancing is not available on a device, the app switches to one entity per dot by itself and logs
`GPU instancing failed (...)`. Things to watch on the first emulator run: stars still move smoothly with the
time machine in instanced mode; the hover highlight appears when looking at a star (in instanced mode it
comes from an invisible tap target, which may or may not show the system highlight); tapping a dim red dwarf
at the 10 or 25 pc range may hit nothing, because only the 150 brightest-looking stars on show carry a tap
target (at 5 pc every star has one; the data report gives the counts).

## Demo video

The demo is recorded by a script that plays a timed shot list on the emulator: see
[demo-video.md](demo-video.md). Its syntax and timing are checked in every build (`demo-dryrun.txt`), but
it has not been run against an emulator yet.

## Build it yourself

    BASE_SHA=<commit> ci/overlay-build.sh     # or, on a full checkout:
    SRC=. OUT=out ci/build-headless.sh

This needs only a JDK 17 and network access. The script installs the Android SDK and Gradle, downloads the
HYG database, cuts it to 25 pc, runs the unit tests and builds the APK. The unit tests also write
`starhold-data-report.txt`, which holds the catalogue counts, the encounter list, the nearest star over
time, the Sun as seen from the ten nearest stars you can stand at, the guided tour's narration, word for
word as the app shows it, the drawing cost of each range in both render modes, and the sound cues. Every
release on GitHub names the build it came from and its test counts; the changed source files are committed
byte for byte as they were built (CHANGELOG.md).

## Known limits

- Paths are straight lines at catalogue velocities, which ignores the Galaxy's gravity: good for a few
  hundred thousand years, rougher beyond.
- Motions come from the HYG database (Hipparcos era) except for the nine close-passing systems and the
  white dwarfs corrected from Gaia DR3 in v0.6.0 (docs/data-corrections.md); other stars' close passes may
  still carry Hipparcos-era errors.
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
- The sky window is experimental: it is off by default and hidden if the SDK cannot build the pane.
- Made with AI agents working for MV2 of Munim, Inc. (see docs/agentic-workflow.md). No human has reviewed
  the code yet, and nothing above has been checked on an emulator or a headset.
