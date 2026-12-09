# Changelog

Starhold is made with AI agents working for MV2 of Munim, Inc. Code: Apache-2.0. Star data: HYG database v4
(CC BY-SA 4.0) and, for the systems listed in docs/data-corrections.md, ESA Gaia DR3 (CC BY-SA 3.0 IGO).
Every version below was compiled against the PICO Spatial SDK 6.3.4 and passed its unit tests on Linux (in a
sealed build box, or on MV2's own Ubuntu machine where noted) before it was committed; the changed source files
are committed byte for byte as they were built. It has not yet run on the PICO emulator or a headset.

## v0.7.0 (2026-12-08)

Built on MV2's own Ubuntu machine (thread "PICO overlay build 4") on base `d59b825` with the overlays
`starhold-wd` and `starhold-portal` from staging `99b1c2e`: 0 compile errors, 0 warnings, 10 test suites and
73 tests passed, debug APK 29.5 MB. The close-pass numbers are unchanged from v0.6.0.

**The sky window (experimental, off by default)**
- `scene/SkyWindow.kt`: the star field can sit behind a framed pane 0.66 m wide and 0.62 m tall, so you look
  *through* a window into the Sun's neighbourhood instead of seeing the stars float in the room. It uses PICO's
  portal components (`PortalMaterial`, `PortalComponent`); the stars behind the pane are drawn only through it.
- Grow the field with two hands and it fills the window and runs on past its edges, as the sky does.
- Switching moves the field between the room and the window, so nothing is rebuilt and it can always be undone.
- A "Sky window" switch in the side panel (shown only if the SDK could build the pane), and the debug command
  `window` (`on`/`off`) for emulator tests and the demo recording.
- Why it is still marked experimental: which way the pane faces and whether a pinch reaches a star seen through
  it can only be checked on the PICO emulator or a headset. Until then the room view stays the default.

**Version**
- The APK now reports version 0.7.0 (versionCode 7); it had said 0.5.0 since v0.5.

**How it was built.** The shared build queue had no free memory for a day, so the same build ran on MV2's idle
Ubuntu laptop: `ci/overlay-build.sh` laid both overlays from the public staging repo
[munimtechnologies/pico-contest-staging](https://github.com/munimtechnologies/pico-contest-staging) over the
published commit, every scripted edit was counted (each count 1), and the built files were copied back unchanged
and checked by SHA-256.

## v0.6.0 (2026-12-07)

Built as job `starhold-wd-build-v1` on base `d59b825`: 0 compile errors, 0 warnings, 10 test suites and
73 tests passed, debug APK 29.5 MB.

**Close passes you can trust**
- **Gaia DR3 motions for nine systems** whose close passes by the Sun the app talks about
  (`data/GaiaOverrides.kt`). The biggest change: **Gliese 710** now passes **0.051 pc (10,573 au)** from the
  Sun in 1.29 million years, deep inside the Oort cloud, instead of the 0.374 pc HYG's Hipparcos-era motion gave.
  GJ 2005 (a false 0.74 pc pass from a wrong radial velocity), Gl 358 and the Gl 620.1 pair no longer come
  close; GJ 2097 is 24.5 pc away, not 6.4 pc.
- **GJ 3106 removed**: HYG lists it at 13 pc, but Gaia DR3 shows a B5 star about 1,070 pc away.
- **White dwarfs** (`data/WhiteDwarfs.kt`): a white dwarf's measured line velocity includes the redshift of its
  own gravity (Sirius B: 80.7 km/s), so it is not its motion. Of the 155 white dwarfs within 25 pc, 14 now take
  the radial velocity of an ordinary companion star, and the other 141 keep only their motion across the sky.
- The encounter list (within 3 pc, +-2 million years) now has 40 passes; the closest are Gliese 710
  (0.051 pc), Alpha Centauri A and B (0.880 pc, in 27,600 years) and Ross 248 (0.933 pc). Rows corrected from
  Gaia are marked "(Gaia DR3)" in the app.
- The About text credits Gaia DR3.
- New tests: GaiaOverridesTest (11), WhiteDwarfsTest (7).

Details, sources and every changed number: [docs/data-corrections.md](docs/data-corrections.md).

**How it was built.** The change was laid over the published commit by `ci/overlay-build.sh` from the public
staging repo [munimtechnologies/pico-contest-staging](https://github.com/munimtechnologies/pico-contest-staging)
(`overlays/starhold-wd`), and the built files were copied back unchanged.
