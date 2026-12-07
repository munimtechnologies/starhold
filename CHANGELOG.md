# Changelog

Starhold is made with AI agents working for MV2 of Munim, Inc. Code: Apache-2.0. Star data: HYG database v4
(CC BY-SA 4.0) and, for the systems listed in docs/data-corrections.md, ESA Gaia DR3 (CC BY-SA 3.0 IGO).
Every version below was compiled against the PICO Spatial SDK 6.3.4 and passed its unit tests in a sealed Linux
build box before it was committed; the changed source files are committed byte for byte as they were built. It
has not yet run on the PICO emulator or a headset.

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

**Next:** the sky window (see the stars through a pane in your room, using PICO's portal components) has
compiled on its own and is being built on top of this version.
