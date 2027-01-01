package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SoldierBlend;
import com.yourname.radaraddon.campaign.soldier.SoldierGait;
import com.yourname.radaraddon.campaign.soldier.SoldierFlourish;
import com.yourname.radaraddon.ai.coordination.DeckMotion;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierInertialBlend;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierPeekView;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import com.yourname.radaraddon.campaign.soldier.SoldierGrenadePose;
import com.yourname.radaraddon.campaign.soldier.SoldierRig;
import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;
import com.yourname.radaraddon.campaign.soldier.SoldierRigState;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * SOLDIER-ANIM2 (on unless -Dradaraddon.soldier.rig=false - only "false" turns it off; every kind, every pose): the layered rig.
 * The legs play the lower clip (stand / run / walk low / strafe / crouch) at the gait's phase from the movement in the legs'
 * frame (SoldierGait); the body from the spine up plays the upper clip (low ready / aim / reload / high ready / sign / throw;
 * SoldierRigPlan.upperPick) on its own clock; each layer blends from what was last drawn when its clip changes, over
 * SoldierRig.blendTicks or the clip pair's minimum (SoldierRigPlan.minBlend), into the aim with the MOUNT curve, from the aim to
 * high ready out-quad; the pelvis turns toward the aim while the upper layer aims (30 degrees a tick), the spine twists the rest
 * (+-60), leans in a peek and takes the recoil; PRONE / DOWNED lie the whole rig flat. A kind draws here only once all its clips
 * are parsed (the old drawing until then, never back after: no flicker between the two); its mesh is the kind's hold model
 * (the other clips carry tracks only). False: not drawn here - the caller draws the old way. Render thread. Top-level class.
 */
public final class SoldierRigRenderer {
    public static final boolean ON = !"false".equalsIgnoreCase(System.getProperty("radaraddon.soldier.rig", "true"));
    /** Per kind: all clip files present (checked at each resource reload); all parsed; failed (empty model). */
    private static final boolean[] PRESENT = new boolean[SoldierKind.COUNT], READY = new boolean[SoldierKind.COUNT],
            BROKEN = new boolean[SoldierKind.COUNT];

    private SoldierRigRenderer() {}

    /**
     * Each resource reload (SiegeSoldierRenderer's constructor): which kinds have every clip, and their parses (plus the old
     * drawing's own, given) started after the reload's FleetModels.reset - Minecraft.tell runs after the current reload task,
     * whose AddLayers event clears the parsed models.
     */
    static void reload(ResourceManager resources, List<String> also) {
        Arrays.fill(PRESENT, false);
        Arrays.fill(READY, false);
        Arrays.fill(BROKEN, false);
        List<String> parse = new ArrayList<>(also);
        for (int k = 0; k < SoldierKind.COUNT; k++) {
            List<String> missing = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (int c = 0; c < SoldierRigPlan.NAMES.length; c++) {
                if (!SoldierRigPlan.has(k, c)) continue;
                String id = SoldierRigPlan.model(k, c);
                ids.add(id);
                if (resources.getResource(new ResourceLocation("radaraddon", "sam_models/" + id + ".json")).isEmpty()) missing.add(id + " json");
                if (c == SoldierRigPlan.LOW_READY && resources.getResource(SamModels.texture(id)).isEmpty()) missing.add(id + " png");
            }
            PRESENT[k] = missing.isEmpty();
            if (PRESENT[k]) parse.addAll(ids);
            else com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Soldier] rig: {} missing {} - drawn the old way", SoldierKind.ART[k], missing);
        }
        if (ON) Minecraft.getInstance().tell(() -> { for (String id : parse) SamModels.ready(id); });
    }

    /** All the kind's clips parsed (each call re-issues a parse a reset cleared); logs once when it gets there. */
    static boolean kindReady(int k) {
        if (!PRESENT[k] || BROKEN[k]) return false;
        if (READY[k]) return true;
        boolean all = true;
        for (int c = 0; c < SoldierRigPlan.NAMES.length; c++)
            if (SoldierRigPlan.has(k, c) && !SamModels.ready(SoldierRigPlan.model(k, c))) all = false;
        if (all) {
            READY[k] = true;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] rig ready {}", SoldierKind.ART[k]);
        }
        return all;
    }

    static boolean render(SoldierMob s, float partial, float age, float dt, float kick, int level, PoseStack pose,
                          MultiBufferSource buffers, int light, int overlay) {
        if (!ON) return false;
        int kind = SoldierKind.clamp(s.kind());
        if (!kindReady(kind)) return false;
        String base = SoldierRigPlan.model(kind, SoldierRigPlan.LOW_READY);
        int n = SamModels.soldierNodes(base);
        if (n == 0) { broken(kind, base); return false; }
        if (n < 0) { READY[kind] = false; return false; }   // cleared by a reset after all: parse again (kindReady)
        SoldierRigState r = s.rig == null ? (s.rig = new SoldierRigState()) : s.rig;
        // review r4 S1: the first frame is the rig's own (no state yet, or a gap) - not the old path's array allocation
        // review S2: also when the rig did not draw the frame before (a kind not ready after F3+T, a failed sample): its state is stale
        boolean first = dt < 0 || s.rig != null && SoldierRig.resumed(s.rig.drawnAge, age, dt);
        int want = s.clientPose(), before = s.clientBefore();
        boolean grenade = !s.bleedingOut() && SoldierGrenadeRenderer.active(s);
        if (grenade && !SoldierGrenadeRenderer.ready(true)) return false;
        if (grenade) { want = SoldierPose.THROW; kick = 0; }
        if (r.isUpper == null || r.isUpper.length != n || r.kind != kind) {
            r.isUpper = SamModels.soldierLayer(base, "spine");
            r.rests = SamModels.soldierRests(base);
            if (r.isUpper == null || r.rests == null) return false;
            r.kind = kind;
            r.spine = SamModels.soldierNode(base, "spine");
            r.torso = SamModels.soldierNode(base, "torso");
            r.pelvis = SamModels.soldierNode(base, "pelvis");
            r.rightForearm = SamModels.soldierNode(base, "right_forearm");
            r.leftForearm = SamModels.soldierNode(base, "left_forearm");
            String[] nodes = {"right_leg", "left_leg", "right_shin", "left_shin", "right_arm", "left_arm", "weapon", "head"};
            for (int i = 0; i < nodes.length; i++) r.proneNodes[i] = SamModels.soldierNode(base, nodes[i]);
            r.lower = new float[n * 9];
            r.upper = new float[n * 9];
            r.frame = new float[n * 9];
            r.climbBase = null;
            r.inertia = SoldierInertialBlend.ENABLED
                    ? new SoldierInertialBlend(n,r.pelvis,r.proneNodes,r.leftForearm,r.rightForearm) : null;
            r.last = new float[n * 9];
            r.lowerFrom = r.upperFrom = null;
            r.lowerPrev = r.upperPrev = null;
            r.lowerClip = r.upperClip = SoldierRigPlan.NONE;
            r.carried = before;
            r.stanceChanged = s.clientChanged();
            first = true;
        }
        // SOLDIER-ANIM2: the stance under signs, throws and aim / reload (SoldierRigPlan.stance)
        if (s.clientChanged() != r.stanceChanged) {
            r.carried = SoldierRigPlan.stance(r.carried, want, before);
            r.stanceChanged = s.clientChanged();
        }
        // the gait: this frame's movement in the pelvis frame
        double x = Mth.lerp(partial, s.xo, s.getX()), z = Mth.lerp(partial, s.zo, s.getZ());
        boolean fresh = first || Double.isNaN(r.lastX) || Float.isNaN(r.pelvisYaw);
        double dx = fresh ? 0 : x - r.lastX, dz = fresh ? 0 : z - r.lastZ;
        r.lastX = x;
        r.lastZ = z;
        float bodyYaw = SoldierBlend.angle(s.yBodyRotO, s.yBodyRot, partial);
        float headYaw = SoldierBlend.angle(s.yHeadRotO, s.yHeadRot, partial);
        float since = s.tickCount - s.clientChanged() + partial;
        boolean moving = s.walkAnimation.speed() >= 0.01f;
        float[] f = SoldierPose.frame(want, before, since, age, s.walkAnimation.position(partial), !moving);
        float[] up = SoldierRigPlan.upperPick(kind, want, since, age, f[0], f[1]);
        int upperClip = (int) up[0];
        float upperTick = up[1];
        if (want == SoldierPose.PRONE && kind == SoldierKind.LMG) {
            upperClip = SoldierRigPlan.AIM;
            upperTick = SoldierPose.SHOULDERED;
        }
        if (grenade) upperTick = SoldierGrenadePose.clipTick(s.grenadeThrowAge(partial));
        r.flat = grenade ? first ? 0 : Math.max(0, r.flat - Math.max(0, dt) / SoldierGrenadePose.DRAW)
                : SoldierRig.flatStep(r.flat, want, dt, first);
        float target = SoldierRig.pelvisTarget(SoldierRigPlan.aims(upperClip), headYaw, bodyYaw);
        r.pelvisYaw = fresh ? target : SoldierBlend.approachYaw(r.pelvisYaw, target, dt, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        if (s.getVehicle() instanceof com.yourname.radaraddon.campaign.DeckSeat seat) {
            r.pelvisYaw = SoldierBlend.angle(seat.yRotO, seat.getYRot(), partial);
            r.legYaw = r.pelvisYaw;
            dx = dz = 0; // vehicle travel is not a stride
        }
        double[] fs = SoldierGait.local(dx, dz, r.pelvisYaw);
        r.gaitKind = SoldierGait.kind(r.gaitKind, fs[0], fs[1]);
        r.gaitClip = SoldierGait.clip(r.gaitKind, fs[1], r.gaitClip);
        // SOLDIER-ANIM-P: the peek from the pose and the sideways motion (SOLDIER-ANIM2: a hand sign over the peek's aim is the aim);
        // on the way back the muzzle up (high ready) until home
        int peekPose = want == SoldierPose.SIGNAL ? SoldierPose.AIM : want;
        SoldierPeekView pv = r.peek;
        if (dt > 0) pv.frame(peekPose, age, fs[1] / dt);   // review S2: a second pass in the same frame (shadows) does not count as standing still
        float sinceReturn = age - pv.returnAge;
        if (want == SoldierPose.CROUCH && SoldierRigPlan.has(kind, SoldierRigPlan.HIGH_READY) && !Float.isNaN(pv.returnAge)
                && (sinceReturn < SoldierPeekView.LEAN_IN || moving && sinceReturn < 20)) {   // review S1: launchers have no high ready
            upperClip = SoldierRigPlan.HIGH_READY;   // S3: the way back only
            upperTick = 0;
        }
        // Vanilla speed decays after a stop. Don't leave a running foot hanging during that tail.
        // Keep the tighter existing peek gate and the one-tick settle below for intermittent updates.
        double speed = dt > 0 ? Math.hypot(fs[0], fs[1]) / dt : 0;
        boolean stepping = fresh ? moving : dt > 0 ? speed > SoldierPeekView.SIDE_MOVE : r.stepping;
        r.stepping = stepping;
        if (s.isPassenger()) moving = false;
        else if (!fresh) moving = dt > 0 ? speed > .003 : r.groundStep;
        r.groundStep = moving;
        if (want == SoldierPose.CROUCH_WALK) peekPose = SoldierPose.CROUCH;
        int lowerClip = SoldierRigPlan.lowerPeek(peekPose, r.carried, pv.peek ? stepping : moving, r.gaitClip, pv.peek, pv.count);
        // Grenades use the server's standing release height. Keep carried so the previous crouch resumes afterwards.
        if (grenade) lowerClip = SoldierRigPlan.STAND;
        // SOLDIER-ANIM2 (review r4 S3): a peek's settled stand / kneel is the stance a reload from it keeps
        if (pv.peek && peekPose == SoldierPose.AIM && !stepping) r.carried = SoldierRigPlan.stanceOf(lowerClip);
        // r8 (card review M2): a loop goes to a standing / kneeling clip only once that has been wanted a tick (an AI soldier's
        // one-frame flick run -> stand -> run is not two blends)
        if (SoldierRigPlan.loops(lowerClip) || !SoldierRigPlan.loops(r.lowerClip)) r.staticSince = Float.NaN;
        else if (Float.isNaN(r.staticSince)) r.staticSince = age;
        if (!grenade) lowerClip = SoldierRigPlan.settle(r.lowerClip, lowerClip, Float.isNaN(r.staticSince) ? 0 : age - r.staticSince);
        // SOLDIER-ANIM-P (review: foot slip): the legs turn toward the movement (within +-55) so that it runs along the clip's
        // axis. Stopping targets the pelvis through the same rate-limited yaw follower. The gait's phase
        // then advances in the legs' own frame
        boolean steps = speed > SoldierPeekView.SIDE_MOVE;
        // SOLDIER-ANIM2: the legs' yaw is kept in the world (a body turning on the run does not swing the planted foot round)
        if (fresh || Float.isNaN(r.legYaw)) r.legYaw = r.pelvisYaw + r.legOffset;
        int legKind = SoldierRigPlan.legKind(lowerClip);   // r8: the drawn clip's axis, not the movement kind's hysteresis
        float legTarget = SoldierGait.legTarget(r.legYaw, r.pelvisYaw, steps, SoldierRigPlan.loops(lowerClip), r.flat, legKind, fs[0], fs[1]);
        r.legYaw = fresh ? legTarget : SoldierBlend.approachYaw(r.legYaw, legTarget, dt, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        r.legOffset = SoldierGait.legOffsetOf(r.legYaw, r.pelvisYaw);
        r.legYaw = r.pelvisYaw + r.legOffset;   // dragged along past +-55
        // SOLDIER-ANIM2: a loop started from standing starts with the left foot down (the transition simulation's start)
        double phaseBefore = r.phase;   // the source loop's phase when the lower clip changes (r8: its blend source keeps playing)
        r.phase = SoldierRigPlan.startPhase(r.lowerClip, SoldierRigPlan.clipFor(kind, lowerClip), r.phase);
        // r8 (battle2: walk low -> stand -> walk low within a blend): back to the loop a running blend still plays as its source -
        // its phase carries on
        if (r.lowerFrom != null) r.phase = SoldierRigPlan.backTo(r.lowerFromClip, SoldierRigPlan.clipFor(kind, lowerClip), r.lowerFromPhase, r.phase);
        double[] fl = SoldierGait.local(dx, dz, r.pelvisYaw + r.legOffset);
        if (SoldierRigPlan.loops(lowerClip)) r.phase = SoldierGait.advance(r.phase, legKind, fl[0], fl[1], SoldierRigPlan.STRIDE[lowerClip]);
        float lowerTick = SoldierRigPlan.loops(lowerClip) ? (float) (r.phase * SoldierRigPlan.CYCLE_TICKS) : 0;
        r.lastLowerTick = lowerTick;
        r.lastUpperTick = upperTick;
        // the clips drawn (a kind's missing clip is low ready); the mesh is always the kind's hold model
        int lowerDrawn = SoldierRigPlan.clipFor(kind, lowerClip), upperDrawn = SoldierRigPlan.clipFor(kind, upperClip);
        if (grenade) upperDrawn = SoldierGrenadeRenderer.RIG_BLEND_KEY;
        String upperModel = grenade ? SoldierGrenadeRenderer.RIG : SoldierRigPlan.model(kind, upperClip);
        if (grenade && SamModels.soldierNodes(upperModel) != n) return false;
        if (!SamModels.sampleSoldier(SoldierRigPlan.model(kind, lowerClip), lowerTick, r.lower)
                || !SamModels.sampleSoldier(upperModel, upperTick, r.upper)) { READY[kind] = false; return false; }
        // each layer blends from what was last drawn when its clip changes, over its own length (SOLDIER-ANIM2)
        if (lowerDrawn != r.lowerClip) {
            if (r.lowerPrev != null) System.arraycopy(r.lower, 0, r.lowerPrev, 0, r.lower.length);   // the new target's motion starts here
            // r8: a loop not itself mid-blend keeps playing under the blend (SoldierRigPlan.liveSource); else the frame drawn last
            r.lowerFromClip = SoldierRigPlan.liveSource(first, r.lowerFrom != null, r.lowerClip);
            r.lowerFromPhase = phaseBefore;
            r.lowerFrom = first ? null : r.last.clone();
            // card review S6: a live source starts from its own sample at the phase it was drawn at (a residue left by a time-out or
            // a gap in r.last goes through the slew, not past it as the source's own turn)
            if (r.lowerFromClip >= 0 && !SamModels.sampleSoldier(SoldierRigPlan.model(kind, r.lowerClip),
                    (float) (phaseBefore * SoldierRigPlan.CYCLE_TICKS), r.lowerFrom)) {
                r.lowerFrom = r.last.clone();
                r.lowerFromClip = -1;
            }
            r.lowerAt = age;
            r.lowerT = Math.min(SoldierRig.BLEND_CAP, Math.max(SoldierRig.blendTicks(r.lowerFrom, r.lower, r.isUpper, false, r.rests),
                    SoldierRigPlan.minBlend(kind, false, r.lowerClip, lowerDrawn)));
            if (grenade) r.lowerT = Math.min(r.lowerT, SoldierGrenadePose.DRAW);
            r.lowerClip = lowerDrawn;
        }
        if (upperDrawn != r.upperClip) {
            // SOLDIER-ANIM-P: up into the aim with the overshooting MOUNT curve; from the aim into high ready out-quad over 3 ticks
            r.upperCurve = upperDrawn == SoldierRigPlan.AIM && (r.upperClip == SoldierRigPlan.LOW_READY || r.upperClip == SoldierRigPlan.HIGH_READY) ? SoldierRig.MOUNT
                    : upperDrawn == SoldierRigPlan.HIGH_READY && r.upperClip == SoldierRigPlan.AIM ? SoldierRig.OUT_QUAD : -1;
            if (r.upperPrev != null) System.arraycopy(r.upper, 0, r.upperPrev, 0, r.upper.length);
            r.upperFrom = first ? null : r.last.clone();
            r.upperAt = age;
            int t = Math.min(SoldierRig.BLEND_CAP, Math.max(SoldierRig.blendTicks(r.upperFrom, r.upper, r.isUpper, true, r.rests),
                    SoldierRigPlan.minBlend(kind, true, r.upperClip, upperDrawn)));
            r.upperT = upperDrawn == SoldierRigPlan.SIGNAL ? Math.min(t, SoldierRigPlan.SIGNAL_BLEND_MAX) : t;   // the hand sign holds >= 4 ticks
            if (grenade) r.upperT = Math.min(r.upperT, SoldierGrenadePose.DRAW);   // hand reaches the belt before the item transfers
            r.upperClip = upperDrawn;
        }
        // review r8 S4 / card review M5: a gap (or a frame after one the rig did not draw) - drawn as it is, no blend carried over;
        // before the weights, so this frame is the target's and the next has nothing left to jump
        if (first) { r.lowerFrom = null; r.upperFrom = null; }
        if (r.lowerFrom != null && r.lowerFromClip >= 0) {
            int src = r.lowerFromClip;
            if (r.lowerFromPrev == null || r.lowerFromPrev.length != r.lowerFrom.length) r.lowerFromPrev = new float[r.lowerFrom.length];
            System.arraycopy(r.lowerFrom, 0, r.lowerFromPrev, 0, r.lowerFrom.length);
            r.lowerFromPhase = SoldierGait.advance(r.lowerFromPhase, SoldierRigPlan.legKind(src), fl[0], fl[1], SoldierRigPlan.STRIDE[src]);
            if (!SamModels.sampleSoldier(SoldierRigPlan.model(kind, src), (float) (r.lowerFromPhase * SoldierRigPlan.CYCLE_TICKS), r.lowerFrom)) {
                System.arraycopy(r.lowerFromPrev, 0, r.lowerFrom, 0, r.lowerFrom.length);   // frozen where it was
                r.lowerFromClip = -1;
            }
        }
        float wl = r.lowerFrom == null ? 1f : SoldierRig.weight(age - r.lowerAt, r.lowerT);
        float tu = age - r.upperAt;
        float wu = r.upperFrom == null ? 1f : r.upperCurve == SoldierRig.MOUNT ? SoldierRig.ease(SoldierRig.MOUNT, tu)
                : r.upperCurve == SoldierRig.OUT_QUAD ? SoldierRig.ease(SoldierRig.OUT_QUAD, tu / SoldierPeekView.LEAN_IN) : SoldierRig.weight(tu, r.upperT);
        boolean upperDone = r.upperCurve == SoldierRig.MOUNT ? tu >= SoldierRig.MOUNT_END : wu >= 1f;
        if (upperDone) wu = 1f;
        SoldierRig.blend(r.lowerFrom, r.lower, wl, r.isUpper, false, r.frame);
        SoldierRig.blend(r.upperFrom, r.upper, wu, r.isUpper, true, r.frame);
        // SOLDIER-ANIM2 (card r8): a blend's nodes turn at most the target's own turn + 30 (32 on the MOUNT / OUT_QUAD curves) a
        // tick beyond it; the blend ends at full weight once the drawn pose is on the target (or SLEW_TICKS past its length)
        r.lastFromClip = r.lowerFrom != null ? r.lowerFromClip : -1;   // harness read-back (r8: the reference rebuilt)
        r.lastFromTick = (float) (r.lowerFromPhase * SoldierRigPlan.CYCLE_TICKS);
        r.lastLowerW = r.lowerFrom == null ? 1f : wl;
        if (r.lowerFrom != null) {
            float[] refNow = r.lower, refPrev = r.lowerPrev == null ? r.lower : r.lowerPrev;
            if (r.lowerFromClip >= 0) {   // r8: a live source - the reference is both clips at this weight
                if (r.refNow == null || r.refNow.length != r.frame.length) { r.refNow = new float[r.frame.length]; r.refPrev = new float[r.frame.length]; }
                SoldierRig.liveRef(r.lowerFrom, r.lowerFromPrev, r.lower, refPrev, wl, r.isUpper, false, r.refNow, r.refPrev);
                refNow = r.refNow;
                refPrev = r.refPrev;
            }
            float left = SoldierRig.slew(r.last, r.frame, refNow, refPrev, r.isUpper, false, r.rests, dt, SoldierRig.SLEW_LIMIT);
            if (wl >= 1f && left <= SoldierRig.SLEW_DONE) r.lowerFrom = null;
            else if (age - r.lowerAt > r.lowerT + SoldierRig.SLEW_TICKS) { r.lowerFrom = null; r.slewTimeouts++; }
        }
        if (r.upperFrom != null) {
            float lim = r.upperCurve == SoldierRig.MOUNT || r.upperCurve == SoldierRig.OUT_QUAD ? SoldierRig.CURVE_LIMIT : SoldierRig.SLEW_LIMIT;
            float left = SoldierRig.slew(r.last, r.frame, r.upper, r.upperPrev == null ? r.upper : r.upperPrev, r.isUpper, true, r.rests, dt, lim);
            if (upperDone && left <= SoldierRig.SLEW_DONE) r.upperFrom = null;
            else if (tu > SoldierRig.upperSpan(r.upperCurve, r.upperT) + SoldierRig.SLEW_TICKS) { r.upperFrom = null; r.slewTimeouts++; }
        }
        if (r.lowerPrev == null || r.lowerPrev.length != r.lower.length) r.lowerPrev = new float[r.lower.length];
        if (r.upperPrev == null || r.upperPrev.length != r.upper.length) r.upperPrev = new float[r.upper.length];
        System.arraycopy(r.lower, 0, r.lowerPrev, 0, r.lower.length);
        System.arraycopy(r.upper, 0, r.upperPrev, 0, r.upper.length);
        System.arraycopy(r.frame, 0, r.last, 0, r.frame.length);   // the blend base: before twist, lean, kick and the legs' turn
        r.lastUpperW = r.upperFrom == null ? 1f : wu;
        boolean dead = s.deathTime > 0;
        // review r8 S3: the twist follows its target at 30 a tick (a flip from -60 to +60 when the aim passes behind swung the
        // chest 120 degrees in one frame)
        float twistTarget = SoldierRig.twist(headYaw, r.pelvisYaw);
        r.twist = first || Float.isNaN(r.twist) ? twistTarget : SoldierRig.approachTwist(r.twist, twistTarget, dt);
        float[] e = SoldierRig.extras(r.twist, pv.side * pv.lean(age), kick, r.flat, dead);
        r.lastTwist = e[0];
        r.lastLean = e[1];
        r.lastKick = e[2];
        r.proneKick = want == SoldierPose.PRONE ? kick : 0;
        SoldierRig.lean(r.frame, r.spine, -e[1]);   // + side = the soldier's right = model -Rz (model faces -z)
        SoldierRig.apply(r.frame, r.spine, r.torso, e[0], e[2]);
        float look = SoldierBlend.wrap(headYaw - bodyYaw);
        float motionDt = first ? -1 : dt;
        if (!dead) {
            SoldierFlourish.motion(r, want, motionDt, fs[0], fs[1], look,
                    SoldierBlend.angle(s.xRotO, s.getXRot(), partial), moving, s.isPassenger(), grenade);
        }
        float yaw=r.pelvisYaw;
        float climb=-1;
        int rope=0;
        if(!dead && s.getVehicle() instanceof com.yourname.radaraddon.campaign.DeckSeat seat){
            rope=seat.descent();
            // During exit, blend directly from the cabin seat instead of replaying the ladder backwards.
            climb=rope>0 ? 1 : seat.progress(partial);
            DeckMotion.pose(r.frame,r.pelvis,r.spine,r.proneNodes,climb);
            if (rope > 0) {
                SoldierFlourish.ropeClock(r, rope, partial, motionDt);
                DeckMotion.rappel(r.frame,r.pelvis,r.spine,r.proneNodes,
                        SoldierFlourish.line(r),r.brake,SoldierFlourish.swing(r));
            }
            r.flat=0;

        }
        if(!dead) SoldierFlourish.apply(r,s.outfit(),
                s.getUUID().hashCode(),want,moving,age,motionDt,grenade?s.grenadeThrowAge(partial):-1,
                climb,rope,partial);
        if(!dead)s.action.apply(r,want,age,motionDt,s.getHealth()/Math.max(1f,s.getMaxHealth()),
                grenade || s.isPassenger());
        s.fieldPose.casualty(s.bleedingOut(),look);
        s.fieldPose.flashClock(r,s.level().getGameTime(),s.dazeEnd(),partial,motionDt,want,
                dead || grenade || s.isPassenger());
        if(!dead){
            SoldierTerrain.sample(s,r,age,motionDt,level);
            s.fieldPose.apply(r,want,s.getUUID().hashCode(),age,motionDt,moving,
                    grenade || s.isPassenger(),s.action.busy(age) || want==SoldierPose.SIGNAL,
                    s.getHealth()/Math.max(1f,s.getMaxHealth()));
        }
        if (!dead && !s.isPassenger() && want == SoldierPose.CLIMB) {
            // Use the pull section only, never the seat transition. Settle the legs on the lip.
            float t = Mth.clamp(since / SoldierPose.CLIMB_TICKS, 0f, 1f);
            if (r.climbBase==null) r.climbBase=new float[r.frame.length];
            System.arraycopy(r.frame,0,r.climbBase,0,r.frame.length);
            DeckMotion.pose(r.frame,r.pelvis,r.spine,r.proneNodes,Math.min(.76f,t*.8f));
            float land = Math.max(0f,1f-Math.abs(t-.82f)*6f);
            if (r.pelvis >= 0) r.frame[r.pelvis*9+1] -= .12f*land;
            for (int i=0; i<4; i++) if (r.proneNodes[i]>=0)
                r.frame[r.proneNodes[i]*9+3] += (i<2?24:-48)*land;
            float blend=SoldierFlourish.smooth(t/.18f)*SoldierFlourish.smooth((1-t)/.16f);
            for (int i=0;i<r.frame.length;i++) {
                float delta=r.frame[i]-r.climbBase[i];
                if (i%9>=3 && i%9<=5) delta=SoldierBlend.wrap(delta);
                r.frame[i]=r.climbBase[i]+blend*delta;
            }
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180f - yaw));
        if (dead) {
            float d = Mth.sqrt((s.deathTime + partial - 1f) / 20f * 1.6f);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, d) * 90f));
        }
        if (r.flat > 0) {
            float drop = SoldierFlourish.fall(r.flat);
            // Rotate about the hips, moving their actual support point through
            // the knee, hand and chest contacts rather than orbiting the feet.
            boolean rolling=!dead && want==SoldierPose.PRONE;
            float restRoll=!dead && want==SoldierPose.DOWNED?s.fieldPose.casualtyRoll():0;
            float lift=rolling?s.fieldPose.rollLift(age):.045f*Math.abs(Mth.sin(restRoll*Mth.DEG_TO_RAD));
            pose.translate(0,SoldierFlourish.hipHeight(r.flat)+lift,SoldierFlourish.hipTravel(r.flat));
            pose.mulPose(Axis.XP.rotationDegrees(-90f * drop));
            if(rolling || restRoll!=0)pose.mulPose(Axis.YP.rotationDegrees(rolling?s.fieldPose.rollDegrees(age):restRoll));
            pose.translate(0,-.75f,0);
        }
        int kit=s.kit(),at=r.proneNodes[6]*SoldierRig.STRIDE;
        boolean replace=kit>0 && !grenade && !dead && !s.isPassenger() && (kit<4 || r.flat<.15)
                && at>=0 && KitRenderer.available(kit);
        // Hide the old mesh only for the body pass. Restore its real per-frame
        // scale before attaching the replacement and its independently animated magazine.
        float weaponScale=0;
        if(replace){
            weaponScale=r.frame[at+6];
            r.frame[at+6]=0;
            if(kit>=4)KitRenderer.pose(s,partial,r);
        }
        s.fieldPose.shieldEyes(r,age,s.getUUID().hashCode());
        if (r.inertia!=null) r.inertia.apply(r.frame,motionDt,want,r.lowerClip,r.upperClip,
                s.fieldPose.actionKey(age)*4+(replace?1:0)+(grenade?2:0));
        if(!dead && moving && !grenade && !s.isPassenger() && want==SoldierPose.RUSH && !s.action.busy(age) && r.flashWeight==0)
            SoldierFlourish.sprintLimit(r);
        // Compensate once, after every local layer and the inertial spring. A shadow pass reuses the same base.
        SoldierRig.turnLegs(r.frame, r.pelvis, r.spine, r.legOffset, r.turnScratch);
        boolean masked = SoldierWardrobe.masked(s, base, r.frame);
        boolean dressed = SoldierWardrobe.draw(s, base, r, level, pose, buffers, light, overlay, masked);
        boolean drawn = dressed || SamModels.drawSoldierRig(base, r.frame, level, SoldierLod.EDGE, pose, buffers, light, overlay, masked);
        if(replace){
            r.frame[at+6]=weaponScale;
            if(drawn)KitRenderer.draw(s,partial,base,r,level,pose,buffers,light,overlay);
        }
        if (drawn && !dressed) SiegeSoldierRenderer.uniform(s,true,r.frame,level,pose,buffers,light,overlay,masked);
        if (drawn && masked) SoldierWardrobe.mask(base,r.frame,level,pose,buffers,light,overlay);
        if (drawn) SoldierGrenadeRenderer.draw(s, base, r.frame, grenade, partial, level, pose, buffers, light, overlay);
        pose.popPose();
        if (drawn) r.drawnAge = age;
        return drawn;
    }

    private static void broken(int kind, String id) {
        if (!BROKEN[kind]) com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Soldier] rig: {} parsed empty - {} drawn the old way", id, SoldierKind.ART[kind]);
        BROKEN[kind] = true;
    }
}

