# Data corrections in Starhold (v0.6.0)

Starhold reads the HYG database v4 (Hipparcos, Yale Bright Star and Gliese catalogues combined; CC BY-SA 4.0)
for the 3,072 catalogue rows within 25 pc. For most stars its positions and motions are fine at this scale.
A *close pass* by the Sun is different: it depends on the tiny sideways motion of a star coming almost straight
at us and on a single radial velocity, so one bad number can put a star in the "close encounters" list that
never comes near us, or hide one that does. So every star HYG put within 2.3 pc of the Sun within +-2 million
years was checked against Gaia DR3 on 2026-12-04, and white dwarfs' radial velocities were handled separately.

These corrections are applied once, while the catalogue is read (`StarCsv.parse` returns
`GaiaOverrides.apply(WhiteDwarfs.apply(out))`), so the scene, the encounter list, the tour and the data report
all see the same numbers. Both steps are pure Kotlin and unit tested. Stars still move in straight lines, which
ignores the Galaxy's pull: good for a few hundred thousand years, rougher beyond.

## 1. Gaia DR3 motions (`app/src/main/java/com/munimtech/starhold/data/GaiaOverrides.kt`)

| System | What HYG said | With Gaia DR3 (as the app now computes it) |
|---|---|---|
| Gliese 710 (HIP 89825) | closest pass 0.374 pc (Hipparcos proper motion) | **0.0513 pc (10,573 au) at +1.29 Myr**, 19.09 pc away now, rv -14.42 km/s |
| GJ 2005 (LHS 1070) | rv -220 km/s, pass at 0.74 pc | rv -28.98 km/s; closest 5.14 pc at +146 kyr |
| Gliese 358 | rv +142 km/s, pass at 1.87 pc | rv +18.06 km/s; closest 8.15 pc at -145 kyr |
| Gl 620.1 A (HD 147513) and its white dwarf B | B at +52 km/s (a line velocity), pass at 1.19 pc | both share A's motion, rv +12.85 km/s; closest about 4.3 pc, 870,000-890,000 years ago |
| GJ 2097 | 6.41 pc away (old photometric distance) | 24.47 pc (Gaia parallax); never within 18 pc |
| HD 63433 (HIP 38228) | rv -18.7 km/s, pass at 1.84 pc at +1.14 Myr | rv -16.07 km/s; closest 2.23 pc at +1.35 Myr |
| Ross 248 (Gl 905) | | 0.9335 pc at +36,485 yr (little change) |
| Gliese 445 | | 1.024 pc at +44,322 yr (little change) |
| Barnard's Star (Gl 699) | | 1.155 pc at +9,720 yr (little change) |
| GJ 3106 | listed at 13 pc (Gliese parallax 76.7 mas) | **removed**: a B5 star; Gaia DR3 512859059822896000 has a parallax of 0.937 mas, about 1,070 pc |

Checked and left as HYG has them, because Gaia DR3 agrees: Gl 208 (1.63 pc, -515 kyr), Kapteyn's Star
(2.16 pc, -11 kyr), Gl 783 AB (2.05 pc, +40 kyr).

Matching: a catalogue row is matched on its Gliese/GJ designation (with or without a component letter) or its HIP
number. The primary gets Gaia's position, distance and motion; a companion (B, C, ...) gets the system's motion
and keeps its own position.

## 2. White dwarfs (`app/src/main/java/com/munimtech/starhold/data/WhiteDwarfs.kt`)

A white dwarf packs about half the Sun's mass into a ball the size of the Earth, so light climbing out of it is
shifted to the red by its own gravity, typically by 20-80 km/s (Sirius B: 80.7 km/s). A catalogue "radial
velocity" for a white dwarf is that shift plus its real motion, and the two cannot be told apart without its
mass and radius. HYG carries such line velocities for some white dwarfs (GJ 3121: +64 km/s, GJ 2092: +55 km/s),
which put them on false close passes. So:

- a white dwarf in a multiple system whose companion is an ordinary star with a measured radial velocity takes
  the companion's radial velocity (orbital motion in these wide pairs is a few km/s at most) and keeps its own
  proper motion;
- every other white dwarf keeps only its motion across the sky, and its radial velocity counts as unknown.

With the bundled catalogue: **155 white dwarfs within 25 pc; 14 take a companion's radial velocity; 141 are
unknown.** The 14: Gl 244B (Sirius B), Gl 280B (Procyon B), Gl 166B, Gl 169.1B, Gl 754.1A, Gl 401B, Gl 620.1B,
Gl 630.1B, Gl 599B, Gl 841B, Gl 905.2B, Gl 812B, Gl 171.2B, GJ 1155B. This runs before the Gaia step, so a
system the Gaia table covers (Gl 620.1) still ends with Gaia's numbers.

## 3. The result

The encounter list (passes within 3 pc, +-2 million years) has 40 entries. The twelve closest, as the app shows
them:

| # | Star | Closest | When |
|---|---|---|---|
| 1 | Gliese 710 (Gaia DR3) | 0.0513 pc (10,573 au) | +1,294,129 yr |
| 2 | Rigil Kentaurus (Alpha Cen A) | 0.8803 pc | +27,603 yr |
| 3 | Toliman (Alpha Cen B) | 0.8803 pc | +27,602 yr |
| 4 | Ross 248 (Gaia DR3) | 0.9335 pc | +36,485 yr |
| 5 | Gliese 445 (Gaia DR3) | 1.0240 pc | +44,322 yr |
| 6 | Proxima Centauri | 1.0736 pc | +24,836 yr |
| 7 | Barnard's Star (Gaia DR3) | 1.1553 pc | +9,720 yr |
| 8 | Lalande 21185 | 1.4432 pc | +20,047 yr |
| 9 | Gl 208 | 1.6127 pc | -507,657 yr |
| 10 | Ross 154 | 1.8184 pc | +149,938 yr |
| 11 | Ross 128 | 1.9172 pc | +71,044 yr |
| 12 | Kruger 60 | 1.9640 pc | +89,158 yr |

These come from the unit tests' printed report on the bundled catalogue (build `starhold-wd-build-v1`,
2026-12-06). They are straight-line passes; published studies that include the Galaxy's pull differ a little
(for Gliese 710, Bailer-Jones 2022 gives 0.0636 pc).

## Sources

- Gaia Collaboration, Vallenari et al. 2023, *Gaia Data Release 3: Summary of the content and survey
  properties*, A&A 674, A1; gaia_source queried from the ESA Gaia archive on 2026-12-04 (ESA/Gaia/DPAC,
  CC BY-SA 3.0 IGO). Epoch J2016.0; the 16 years to the catalogue's epoch move none of these stars by more than
  0.002 pc.
- Golovin et al. 2023, *The Fifth Catalogue of Nearby Stars (CNS5)*, A&A 670, A19: Gaia DR3 source ids for the
  Gliese names.
- Bailer-Jones 2022, ApJL 935, L9 (arXiv:2207.06258), and de la Fuente Marcos & de la Fuente Marcos 2022,
  RNAAS 6, 136: Gliese 710's pass.
- Basri & Marcy 1995: GJ 2005's radial velocity (-36 km/s), agreeing with Gaia's -29 km/s.
- Joyce et al. 2018, MNRAS 481, 2361: Sirius B's gravitational redshift (80.7 km/s).
- HYG database v4.4, https://codeberg.org/astronexus/hyg (CC BY-SA 4.0).

Made with AI agents working for MV2, Munim, Inc. No professional astronomer has checked these corrections yet.
Text: CC BY 4.0. Code: Apache-2.0.
