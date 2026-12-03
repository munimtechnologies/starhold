# SDK API check against PICO's published reference (2026-12-03)

Apache-2.0. Written by AI agents working for MV2 of Munim, Inc.

The agents that write this app have no shell and, until a build runs, no compiler. Before the first build, they checked every
PICO Spatial SDK call in the app by hand against PICO's public API reference for **SDK 6.3.4**
(https://developer.picoxr.com/spatial-api/6.3.4/index.html). This is a static check only. It does not replace a real
compile, which is still pending. Its purpose is to catch wrong names, wrong parameter orders and wrong packages early,
so the first compile has fewer errors to fix. Quakesphere, the sibling app, got the same check
(https://github.com/munimtechnologies/quakesphere/blob/main/docs/sdk-api-check.md, with the full signature table).

## Result

No mismatch was found in the files checked: `scene/StarScene.kt`, `scene/InstancedDots.kt` and `ui/FieldScreen.kt`.
Starhold uses the same PICO calls as Quakesphere, and all of them match the 6.3.4 reference:

| Area | Calls checked | Status |
|---|---|---|
| GPU instancing | `MeshInstancesResource.create(name)`, `Instance(id, Transform(pos, Quat, scale))`, `add`, `update`, `remove`, `removeAll`, `close`; `ModelComponent(mesh, material).meshInstances` | matches |
| Entities | `Entity()`, `setName`, `getName`, `addChild`, `destroy()`, `enabled`, `selfEnabled`, `components.set`, `components[X::class.java]`, `ModelEntity(mesh, material)` | matches |
| Meshes and materials | `MeshResource.createSphere/createCylinder(height =, radius =)`, `PhysicallyBasedMaterial.create(BlendingMode.FADE)` and its six setters, `PolygonFillMode` | matches |
| Tapping | `CollisionComponent(collisionShape =, physicsMaterial =)`, `ShapeResource.createSphere/createBox`, `PhysicsMaterialResource()`, `InteractableComponent()`, `HoverEffectComponent()` | matches |
| Label | `attachmentPanelComponent(size = panelSize(400.dp, 120.dp)) { }`, `LookAtComponent` with `setViewerAsTarget()`, `alignLocalUpToWorldUp`, `LookAtForwardDirection.POSITIVE_Z` | matches |
| Sound | `AudioResource.load(name, uri, context)`, `ObjectAudioComponent(volume =)`, `entity.playAudio(res)` (AudioResource extends AudioAsset) | matches |
| Screen | `SpatialView(modifier =, initial = { content, _ -> content.addEntity(e) })`; `detectSpatialTapGesture(context, TargetEntity.any { })`, `detectSpatialDragGesture(context =, targetedToEntity = TargetEntity.hit(e), onDragStart =, onDrag =)`, `detectSpatialScaleGesture(context =, onScale =)`; `LocalSpatialNavigator.current.openWindowContainer(id)` | matches |
| Design components | `Subwindow { }`, `Toolbar(cornerSize = ToolbarDefaults.CornerRadius)`, `Button`, `Text`, `Slider(value =, onValueChange =, valueRange =, modifier =)`, `Switch`, `HorizontalDivider` | matches |

## Limits

- This checks names, parameter names and order, and packages against the published reference. It cannot catch type
  inference problems, Gradle or dependency problems, or behaviour on the headset. A real compile is still needed and is
  the next step.
- `Main.kt`, `app/StarApplication.kt` and `app/LaunchActivity.kt` follow Quakesphere's, which were checked there; they
  were not re-read line by line for Starhold.
- The app builds against 6.3.4 first and retries 6.2.8 (see `ci/build-headless.sh`); this check covers 6.3.4 only.
