# VS test flight dependency findings (2026-12-03)

## Verified sources

- EW baseline: `integrate-20261014@a26e75e6b3ab0937be37748824fd3b57ca472ced`; build declares VS `2.3.0-beta.10`, ControlCraft `2.24.13`. User's installed ControlCraft is recorded as 2.25.6 in the repository's development environment and jar research.
- VS exact release: [`release/2.3.0-beta.10`](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/tree/release/2.3.0-beta.10), resolved tree commit `a661b6337094333e9a4f5fbd2df31c612a61936b`. `gradle.properties` pins core `1.1.0+cf6990a85d`.
- ControlCraft 2.24.13 public upstream version bump: `87c7eb2f8cba5ccb676f211b9540f72ed930efb3`; public current 2.25.6 tree: `1aed9ccc8a5ebec2940e970324f35df9e8953d34` on `1.20.1-vs-2.3.0-beta5`.
- User's actual 2.25.6 jar decompilation: branch `research/taov-controlcraft-ai-20261025` (parent identified `36b8bfea`), under `docs/ai/reference/decompiled/controlcraft-2.25.6/src/`. Read its `README.md` provenance through the parent directory. Decompiled source is reference evidence, not an assertion that it recompiles.

## World look vector and mounted seats

Primary VS source: [MixinEntity.java](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/a661b6337094333e9a4f5fbd2df31c612a61936b/common/src/main/java/org/valkyrienskies/mod/mixin/entity/MixinEntity.java).

`preCalculateViewVector(float xRot, float yRot, CallbackInfoReturnable<Vec3>)` injects at `Entity.calculateViewVector` HEAD. For a mounted ship it computes the local yaw/pitch vector then rotates by `shipTransform.getShipCoordinatesToWorldCoordinatesRotation()`. On a server it uses the ship transform; on the client it uses the render transform. Thus `ServerPlayer.getLookAngle()` / `getViewVector(1)` already yields WORLD direction. Do not rotate it by the ship again.

Primary VS source: [VSGameUtils.kt](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/a661b6337094333e9a4f5fbd2df31c612a61936b/common/src/main/kotlin/org/valkyrienskies/mod/common/VSGameUtils.kt).

`getShipMountedTo(entity: Entity): LoadedShip?` calls `getShipMountedToData`: requires `passenger.vehicle`, first respects `ShipMountedToDataProvider`, else resolves the ship managing the vehicle's position (Create seats keep shipyard coordinates). EW `VsMountedShip.of` already provides this exact association via cached MethodHandle, avoiding dedicated-server resolution of all `VSGameUtilsKt` overloads. Position/AABB matching is not equivalent to a real mounted association.

Primary VS source: [MixinCamera.java](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/a661b6337094333e9a4f5fbd2df31c612a61936b/common/src/main/java/org/valkyrienskies/mod/mixin/client/MixinCamera.java).

VS cameras on seats are body-relative: world camera quaternion = ship rotation * local yaw/pitch quaternion. **Inference for the controller:** if every server tick both recomputes a world look target and rotates the hull toward it, a fixed off-center local look can remain a fixed attitude error and cause continuous turning. Capturing/holding initial hull attitude while moving along world look avoids this feedback and fulfills the requested simple flight testing. Nose-following would need a separate aim/camera design.

ControlCraft has a specialized `MixinLocalPlayerMouseLockView` and `TweakMouseLockState` overriding client `getViewXRot/getViewYRot` with locked local values. This is relevant only when using that specialized locked controller/camera: a server-only ordinary look-vector command cannot claim support for every alternate camera mod. Ordinary Create cushions / VS mounting path have the verified normal behavior above.

## VS forces and state

- Own transient `ShipForcesInducer` is the correct substep control path; public callback `applyForces(PhysShip)` and `PhysShip.applyInvariantForce(Vector3dc)`, `applyInvariantTorque(Vector3dc)`, `isStatic()`, `getTransform()` are used in existing EW control modules.
- Existing EW `VsWheelInducer.kinematics(PhysShip)` reflectively obtains `PhysShipImpl.getPoseVel()` then `PoseVel.getVel()` and `getOmega()`. Velocity is world blocks/s; omega is world rad/s.
- Existing EW `massOf` tries `getInertia().getShipMass()`. ControlCraft 2.24.13 and 2.25.6 `PhysShipWrapper` use `get_inertia().getShipMass()` and `getMomentOfInertiaTensor()`. A new compatibility accessor should support both inertia getter spellings and refuse invalid/unknown values rather than assume a fixed 100 t mass.
- Exact VS beta10 [GameTickForceApplier.kt](https://github.com/ValkyrienSkies/Valkyrien-Skies-2/blob/a661b6337094333e9a4f5fbd2df31c612a61936b/common/src/main/kotlin/org/valkyrienskies/mod/common/util/GameTickForceApplier.kt) shows historical queue mistakes (`applyInvariantTorque` and rotational dependent methods add to `invForces`). Do not build the new controller around that raw applier. Existing EW VsPhysics/ForceBus has its own compatibility handling.
- EW cruise and ControlCraft gravity compensation both use 10 m/s². Arbitrary customized dimension gravity is not confirmed by this research.
- For torque avoid multiplying all axes by max inertia diagonal: this can overdrive a thin aircraft's low-inertia axis. Transform desired world angular acceleration into the body frame, multiply by the full body inertia tensor, then transform back to world; use finite checks, bounded acceleration and gyro compensation as appropriate.

## Why a scoped ControlCraft force override is needed

Verified identical public wrapper shape in 2.24.13 and 2.25.6, and verified actual user jar's decompilation:

- [PhysShipWrapper (2.24.13)](https://github.com/Rew1nd-dev/Control-Craft/blob/87c7eb2f8cba5ccb676f211b9540f72ed930efb3/src/main/java/com/verr1/controlcraft/foundation/vsapi/PhysShipWrapper.java)
- [PhysShipWrapper (user 2.25.6 decompile)](https://github.com/shuixingyun806201590-collab/radaraddon/blob/research/taov-controlcraft-ai-20261025/docs/ai/reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/vsapi/PhysShipWrapper.java)
- [InducerControls (public 2.25.6)](https://github.com/Rew1nd-dev/Control-Craft/blob/1aed9ccc8a5ebec2940e970324f35df9e8953d34/src/main/java/com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.java)
- [InducerControls (user 2.25.6 decompile)](https://github.com/shuixingyun806201590-collab/radaraddon/blob/research/taov-controlcraft-ai-20261025/docs/ai/reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/valkyrienskies/controls/InducerControls.java)

The five wrapper entrypoints already intercepted by EW are:

1. `applyInvariantForce(Vector3dc)`
2. `applyInvariantTorque(Vector3dc)`
3. `applyInvariantForceToPos(Vector3dc, Vector3dc)`
4. `applyRotDependentInvariantForce(Vector3dc)` (upstream's actual unusual spelling)
5. `applyRotDependentForceToPos(Vector3dc, Vector3dc)`

`InducerControls.anchorTickControls` adds extra gravity, linear/quadratic drag and rotational damping through the wrapper. `spatialTickControls` applies position/attitude controller forces through it. `jetTickControls`, `propellerTickControls`, `flapTickControls`, dynamic motors and sliders also use these wrapper methods. Their settings remain active when a new EW controller merely adds its own forces, leading to competing commands; this is not solved by relying on a modest proportional gain.

Implemented minimal scoped gate in `src/main/java/com/yourname/radaraddon/mixin/controlcraft/MixinPhysShipWrapperForceScale.java`:

- Retain all existing modifiers/targets; no new external mixin entries.
- The existing shared `scale` path checks `radar$hasTestFlightLease(id)` after invalid-force checks and before wake/scaling; a valid lease produces zero for that controlled hull's ControlCraft force/torque.
- Private cached MethodHandle resolves `VsPhysics.testFlightActive(long): boolean` by class-name string; no new implementation-class constant-pool dependency in the transformed third-party class.
- Cache only the method lookup, **not the returned lease result**. Every force checks the current TTL-backed authority.
- `shipId <= 0`, a missing method, or lookup/invocation failure returns false (normal ControlCraft behavior), with a one-time warning containing the failure.
- No block settings, controller schedules, attachments, persistent NBT, static flags, constraints or poses are modified. Off, expiry, unload and control failure must revoke the lease in the owner component to restore standard behavior.

### Explicit limitations

`kinematicMotorTickControls` directly invokes `impl.setEnableKinematicVelocity(true)`, `impl.setStatic(true)` and `impl.setPoseVel(...)`; these are not wrapper force calls. The force override cannot make a kinematically constrained hull fly and must not attempt to rewrite its constraint or force it dynamic repeatedly. Refuse/report this state. Multibody controls can transmit indirect constraint forces from another ship; the command must avoid claiming complete override of such assemblies.

A lease is published only after the test inducer attaches and validates the command. Every physics callback validates real mass, kinematics, full inertia and output before either force submission. Any invalid state revokes the lease and restores the CC force path; all fields are transient. No live game verification is claimed.

## Targeted verification

- `git diff --check` passed for the mixin change. No actual Forge/VS runtime was available to this subtask; do not mark runtime verified.
- Bridge helper signature for focused harness: private static `boolean radar$hasTestFlightLease(long)`; reflected invocation can prove unknown ID, different hull, valid lease, revoked lease, TTL expiry, and failure-open cases. Lookup is cached via `radar$testFlightLookupDone`; the active boolean must change without resetting lookup.
- Verify all five existing modifier callbacks delegate to the gated common `scale` path; force-to-position modifiers still affect ordinal 0 only and do not alter the position argument.
- Flight math: zero/vertical/opposite aim, normalized speed, 100/1000 m/s target, speed=0 braking, finite bounded acceleration, quaternion sign equivalence, anisotropic tensor, held attitude with body-relative look, interruption/logout/dimension change, and cruise/test-pilot mutual exclusion.
- Real integration acceptance remains: ordinary Create cushion and VS seat, dedicated server, hover/descend/turn, original active CC anchor/jet autopilot being held, off restoring original behavior, and kinematic assembly refusal.
