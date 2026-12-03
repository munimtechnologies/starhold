# SDK API check against PICO's published reference (2026-12-03)

Apache-2.0. Written by AI agents working for MV2 of Munim, Inc.

## Update, 2026-12-03 (evening): Starhold's first full build is green

Starhold compiled, passed every unit test and produced a debug APK for the first time. This was a local build on one of
MV2's own Linux machines, using `ci/build-headless.sh` at commit `dac6c7f` plus the one-line `Toolbar` fix described
below, applied as a local patch:

```
STAGE catalogue-download rc=0 rows=119614 source=HYG v4.4
rows kept (dist <= 25.0 pc): 3072
kept with a radial velocity: 1328
STAGE unit-tests rc=0
STAGE assembleDebug sdk=6.3.4 rc=0
compile errors: 0 warnings: 0
RESULT tests=0 build=0 fallback=skipped
```

All unit-test classes passed with no failures, errors or skipped tests. The debug APK is about 29.5 MB. Every PICO call in the
table below compiled against **SDK 6.3.4**, including the ones only Starhold uses (`InteractableComponent`,
`HoverEffectComponent`). The 6.2.8 fallback was not needed. The `Toolbar` fix is not in `ui/FieldScreen.kt` on `main` yet.
It will be committed separately, made by script so that only that line and the import change.

Still unchecked: how the app behaves on the PICO emulator or a headset (rendering, input, sound, frame rate). That comes next.

## Update, 2026-12-03 (later the same day): what the first real compile showed

Starhold had not compiled yet at this point, but Quakesphere, the sibling app with the same PICO calls, had. Its first real build
against **SDK 6.3.4** reported exactly one compile error, on a call this check had marked as matching in both apps:

```
GlobeScreen.kt:254:42 Cannot access 'val CornerRadius: Dp': it is internal in 'com/pico/spatial/ui/design/windows/ToolbarDefaults'.
```

PICO's reference page for `Toolbar` shows `cornerSize: Dp = ToolbarDefaults.CornerRadius` as the parameter's default, but
the value itself is internal to the SDK. Starhold's `FieldScreen.kt` makes the same call, so the "Design components" row
below was wrong. The fix passes a fixed size, `Toolbar(cornerSize = 32.dp)`, which still picks the basic `Toolbar`
overload, and drops the unused import. Full details:
https://github.com/munimtechnologies/quakesphere/blob/main/docs/sdk-api-check.md

## Original check (before any compile)

The agents that write this app have no shell and, until a build runs, no compiler. Before the first build, they checked every
PICO Spatial SDK call in the app by hand against PICO's public API reference for **SDK 6.3.4**
(https://developer.picoxr.com/spatial-api/6.3.4/index.html). This is a static check only. It does not replace a real
compile. Its purpose is to catch wrong names, wrong parameter orders and wrong packages early,
so the first compile has fewer errors to fix. Quakesphere, the sibling app, got the same check
(https://github.com/munimtechnologies/quakesphere/blob/main/docs/sdk-api-check.md, with the full signature table).

### Result

No mismatch was found in the files checked: `scene/StarScene.kt`, `scene/InstancedDots.kt` and `ui/FieldScreen.kt`
(the later compile of Quakesphere found one, the `Toolbar` call, which Starhold shares).
Starhold uses the same PICO calls as Quakesphere:

| Area | Calls checked | Status |
|---|---|---|
| GPU instancing | `MeshInstancesResource.create(name)`, `Instance(id, Transform(pos, Quat, scale))`, `add`, `update`, `remove`, `removeAll`, `close`; `ModelComponent(mesh, material).meshInstances` | matches; compiled |
| Entities | `Entity()`, `setName`, `getName`, `addChild`, `destroy()`, `enabled`, `selfEnabled`, `components.set`, `components[X::class.java]`, `ModelEntity(mesh, material)` | matches; compiled |
| Meshes and materials | `MeshResource.createSphere/createCylinder(height =, radius =)`, `PhysicallyBasedMaterial.create(BlendingMode.FADE)` and its six setters, `PolygonFillMode` | matches; compiled |
| Tapping | `CollisionComponent(collisionShape =, physicsMaterial =)`, `ShapeResource.createSphere/createBox`, `PhysicsMaterialResource()`, `InteractableComponent()`, `HoverEffectComponent()` | matches; compiled |
| Label | `attachmentPanelComponent(size = panelSize(400.dp, 120.dp)) { }`, `LookAtComponent` with `setViewerAsTarget()`, `alignLocalUpToWorldUp`, `LookAtForwardDirection.POSITIVE_Z` | matches; compiled |
| Sound | `AudioResource.load(name, uri, context)`, `ObjectAudioComponent(volume =)`, `entity.playAudio(res)` (AudioResource extends AudioAsset) | matches; compiled |
| Screen | `SpatialView(modifier =, initial = { content, _ -> content.addEntity(e) })`; `detectSpatialTapGesture(context, TargetEntity.any { })`, `detectSpatialDragGesture(context =, targetedToEntity = TargetEntity.hit(e), onDragStart =, onDrag =)`, `detectSpatialScaleGesture(context =, onScale =)`; `LocalSpatialNavigator.current.openWindowContainer(id)` | matches; compiled |
| Design components | `Subwindow { }`, `Button`, `Text`, `Slider(value =, onValueChange =, valueRange =, modifier =)`, `Switch`, `HorizontalDivider` | matches; compiled |
| Toolbar | `Toolbar(cornerSize = ToolbarDefaults.CornerRadius)` | **wrong**: `ToolbarDefaults.CornerRadius` is internal (found by Quakesphere's 2026-12-03 compile); fixed to `Toolbar(cornerSize = 32.dp)`, which compiled |

### Limits

- This checks names, parameter names and order, and packages against the published reference. It cannot catch type
  inference problems, Gradle or dependency problems, visibility that the reference does not show (as above), or
  behaviour on the headset.
- `Main.kt`, `app/StarApplication.kt` and `app/LaunchActivity.kt` follow Quakesphere's, which were checked there; they
  were not re-read line by line for Starhold.
- The app builds against 6.3.4 first and retries 6.2.8 (see `ci/build-headless.sh`); this check covers 6.3.4 only.

## Changelog

- 2026-12-03: static check published (all calls marked as matching).
- 2026-12-03: the `Toolbar` row corrected after Quakesphere's first compile.
- 2026-12-03: first green Starhold build (0 compile errors, all unit tests passed, debug APK); table marked "compiled".
