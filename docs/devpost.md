# Starhold: Devpost submission draft

Draft text for the PICO Space Program "Build with AI" entry (Track A, Android/Kotlin), written by the AI
agents that build the app for MV2 of Munim, Inc. Anything in [brackets] is filled in only after it is true:
from an emulator run or the recorded video. Every number below comes from a green build's test output
(see CHANGELOG.md and docs/data-corrections.md). Licence of this text: CC BY 4.0. Current version: v0.7.0.

**Tagline (≤ 200 chars):** Every catalogued star within 82 light years, in 3D on your desk, with a time
machine: watch two million years of stellar traffic past the Sun, and hear each close pass chime.

**Tracks and awards to tick:** Track A (Kotlin). Bonus: Best use of Agentic Work(flow); Best use of
Frontier Models (built with Claude). [Most viral, if the contest still offers it and the video earns it.]

## Inspiration

The night sky looks fixed, but the Sun's neighbours are all moving, some fast enough to swap places as our
nearest star within a few tens of thousands of years, and one, Gliese 710, is on course to pass through the
Oort cloud about 1.3 million years from now. Star maps freeze all of that into a flat picture. We wanted to
hold the neighbourhood in our hands as a volume, run its clock forward and back, and stand at another star
to see the Sun as just one dot in someone else's sky. A volumetric window on PICO OS 6 is the natural home
for that.

## What it does

- A **volume you can hold**: the 3,071 catalogued stars within 25 parsecs (82 light years) from the HYG
  database, at their true positions, coloured by temperature and sized by brightness, with the Milky Way's
  plane laid level, light-year rings and a pointer to the galactic centre. Three ranges: 5, 10 and 25 pc.
- A **time machine** on the toolbar: play or drag up to two million years into the past or future. Each star
  moves along its measured velocity, and the headline names the Sun's nearest star at that moment.
- **The sound of passing stars.** As the clock runs, each star that comes within 3 pc chimes from its own
  place in the field (spatial audio) at its moment of closest pass, pitched by its temperature on the same
  scale as its colour and louder the closer it comes. The chimes are synthesised in the app.
- A **close-encounters window** (a second window) listing the 40 passes within 3 pc of the Sun in the
  two-million-year span, with each one's path drawn in the volume and a distance-over-time plot. The
  closest: Gliese 710 at 0.051 pc (about 10,600 au) in 1.29 million years, then Alpha Centauri A and B
  (0.88 pc, in 27,600 years) and Ross 248 (0.93 pc).
- **Close passes you can trust.** For the nine systems whose passes the app talks about, the motions come
  from ESA's Gaia DR3 instead of the older HYG values, and white dwarfs are handled properly: their measured
  line-of-sight speed includes the redshift of their own gravity, so the app takes a companion star's
  velocity or none (docs/data-corrections.md lists every changed number).
- **Stand at another star**: the field re-centres on a neighbour and turns to face the Sun, and the side
  window gives the Sun's brightness and position in that star's sky, with the brightest stars seen from
  there.
- **Hands and eyes**: look at a star to light it, pinch it for a floating label and a card (name, distance,
  the year its light left, spectral type in plain words, speed, closest approach); grab the base to turn the
  field, pinch with two hands to resize it.
- **A sky window (experimental, off by default)**: the field can sit behind a framed pane built with PICO's
  portal components, so you look through a window in your room into the Sun's neighbourhood. [Describe as
  working only after it is checked on the emulator.]
- A **guided tour** of about 100 seconds built from the bundled catalogue, so every number in its captions
  is the app's own data.
- **Honest about what is known**: stars without a measured radial velocity stay put when you leave the
  present (hidden unless you choose to keep them) and never chime; paths are straight lines that ignore
  the Galaxy's gravity, and the app says so. It works offline and asks for no permissions.

## How we built it

Starhold was written, tested and built by AI agents (Claude, via Anthropic's Claude Agent SDK) working for
MV2 of Munim, Inc.; no human has written its code. It is the sister app of
[Quakesphere](https://github.com/munimtechnologies/quakesphere) and reuses SDK calls that Quakesphere had
already compiled, so one round of compiler fixes served both.

- The agents read PICO's public API reference, Apache-2.0 samples and **PICO's own agent skills**
  (PICO-Intelligent-Plugins). The skills' shared-space budget (about 80 draw calls) led to drawing the
  stars as **GPU instances**, one batch per colour, with a pool of invisible tap targets that follow the
  stars that look brightest from the centre, and an automatic fallback.
- Pure logic (galactic frame change, closest approach, encounter search, Gaia corrections, white-dwarf
  rule, viewpoints, tour script, render plan, chime synthesis and cue timing) is plain Kotlin under JVM unit
  tests (10 suites, 73 tests in v0.7.0).
- Every change is a small, public **overlay** (in
  [pico-contest-staging](https://github.com/munimtechnologies/pico-contest-staging)) laid over a pinned
  commit by `ci/overlay-build.sh`, which downloads the HYG database, cuts it to 25 pc, runs the tests,
  builds the APK against SDK 6.3.4, writes a data report (the encounter list, the tour as narrated, every
  chime the time machine will play) and dumps the SDK's real API with `javap`. It runs in a sealed Linux
  container or, through another agent thread, on one of MV2's own Linux machines. The built files are
  committed byte for byte.
- The **PICO CLI** is built into the testing instructions and the demo script: `app install/launch/logcat`,
  `emulator input tap --source eye_hand`, `capture record`, `perf`. The demo video is recorded by a script,
  with the host's audio muxed in so the chimes are heard. An agent thread also used `pico-cli emulator
  doctor` to check that MV2's Windows laptop meets the emulator's prerequisites before asking a person to
  install it.
- The full process, with its limits: [docs/agentic-workflow.md](agentic-workflow.md).

## Challenges we ran into

- **No shell, slow builds**: each build had to return as much evidence as possible. Running builds through
  an agent thread on one of MV2's own idle Linux machines brought a warm build down to 4-8 minutes. There is
  no CI workflow in the repository.
- **Old catalogue motions.** With HYG's Hipparcos-era motion, Gliese 710 passed 0.374 pc from the Sun;
  Gaia DR3 puts it at 0.051 pc, seven times closer. One star HYG lists at 13 pc (GJ 3106) is, in Gaia DR3,
  a B5 star about 1,070 pc away, and one false close pass (GJ 2005) came from a wrong radial velocity.
- **White dwarfs lie about their speed.** Sirius B's measured line-of-sight velocity includes 80.7 km/s of
  gravitational redshift. Of the 155 white dwarfs within 25 pc, 14 now take an ordinary companion's
  velocity and the other 141 keep only their motion across the sky.
- **Thousands of stars inside a shared-space frame budget**, while keeping every visible star tappable.
- **Data honesty**: many nearby stars have no measured radial velocity, so their motion along our line of
  sight is unknown; the app hides rather than invents it. Brightness seen from another star ignores dust,
  and bright stars beyond 25 pc are missing, so the app caps the range around another star to what the
  catalogue covers.
- **Small things that silently break scripts**: Android 8+ drops manifest broadcasts without `-p`, and star
  names with spaces must be quoted twice through `adb shell`.
- **A shared compile fix.** Quakesphere's first compile found the one error both apps had:
  `ToolbarDefaults.CornerRadius`, which PICO's reference page shows as a default, is internal in SDK 6.3.4.
  With `Toolbar(cornerSize = 32.dp)` Starhold's first build was green.

## Accomplishments that we're proud of

- Hearing the neighbourhood: a forward run of the clock becomes a slow piece of music in which each note is
  a real star passing the Sun. [Keep only after hearing it on the emulator.]
- A close-encounter list that holds up: the passes it shows use Gaia DR3 where it matters, and it says
  which rows were corrected.
- Standing at Alpha Centauri and finding the Sun as a single bright dot in Cassiopeia (unit-tested against a
  hand-worked case; [confirm on the emulator]).
- [Runs on the PICO Emulator at N fps: fill in after an emulator run with `pico-cli perf`.]

## What we learned

- Re-reading PICO's agent skills every round matters; they changed during the build (eye-hand input in
  Emulator 6.3.0).
- Sound is a cheap, strong spatial cue: a chime from the right place tells you where to look.
- A compiled star catalogue is a starting point, not the truth: every star the app makes a claim about is
  worth checking against the newest survey.

## What's next

- Gaia DR3/DR4 astrometry and radial velocities for every star, not only nine systems, and curved galactic
  orbits instead of straight lines.
- Fading stars of unknown motion rather than hiding them, and a cue when the title of nearest star changes
  hands.
- The sky window as the default once it is checked on the emulator; passthrough placement and a shared
  classroom mode.

## Built with

Kotlin, PICO Spatial SDK 6.3.4, Jetpack Compose, PICO CLI, Android Gradle Plugin, Claude (Anthropic Claude
Agent SDK), HYG database by David Nash/astronexus (CC BY-SA 4.0; Hipparcos, Yale Bright Star and Gliese
catalogues), ESA Gaia DR3 (CC BY-SA 3.0 IGO) for nine systems.

## Links

- Code (Apache-2.0): https://github.com/munimtechnologies/starhold
- APK: `starhold-debug.apk` (version 0.7.0) on the release page
  https://github.com/munimtechnologies/starhold/releases/tag/v0.7.0 [check the file is attached before
  submitting; also upload it to Devpost directly]
- Testing instructions: https://github.com/munimtechnologies/starhold/blob/main/docs/testing.md
- Demo video: [YouTube URL after recording]

## AI disclosure (paste into the submission)

Starhold was designed, coded, tested and documented by AI agents (Claude) working for MV2 of Munim, Inc.
[Say here whether a person has reviewed it or run it on a headset by the time of submission.]
