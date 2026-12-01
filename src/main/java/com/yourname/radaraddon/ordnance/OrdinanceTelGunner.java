package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Gunner seat on a turret structure (user 10-21): a player on any Create seat of the TEL's own contraption or of a
 * nested level riding it (up to OrdinanceTelNestOps.MAX_LEVELS) aims with their view - yaw turns the first level, pitch the second - and
 * fires every weapon on every level (taov$fire -> fireAllOn + fireRiders). Same commands as a linked TAOV cannon
 * controller, so the turret behaves identically from outside and from on board. Bearing contraptions do not turn a
 * seated player's view, so aiming with it never feeds back into the turret.
 */
public final class OrdinanceTelGunner {
    private OrdinanceTelGunner() {}

    public static final int FIRE = 0, TAKE = 1, RELEASE = 2;
    /** Telescopic booms of the seated player's turret (PL-011, ext protocol 11): extend / retract while held, stop. */
    public static final int BOOM_OUT = 3, BOOM_IN = 4, BOOM_HOLD = 5;
    /** Boom luff hinges of the seated player's turret (PL-011, ext protocol 12): raise / lower while held, stop. */
    public static final int LUFF_UP = 6, LUFF_DOWN = 7, LUFF_HOLD = 8;
    /** Crane hooks of the seated player's turret (BOOM-3, ext protocol 13): haul in / pay out while held, stop. */
    public static final int HOIST_UP = 9, HOIST_DOWN = 10, HOIST_HOLD = 11;
    /** Crane hook grab / release (BOOM-3 stage C2): the first hook of the sender's turret tree. */
    public static final int HOOK_TOGGLE = 12;
    /** No refresh from the held key for this long (lost packet, player gone): the booms stop. */
    static final long BOOM_TIMEOUT = 15L;
    /** Re-command only past this change, at most every AIM_GAP ticks (each command sends the TEL packet). */
    static final float AIM_STEP_DEG = 0.25F;
    static final long AIM_GAP = 2L, FIRE_GAP = 4L;

    /** Players who let go of the turret (server; seated again -> TAKE clears it). */
    private static final Set<UUID> RELEASED = new HashSet<>();
    private static final Map<UUID, Long> LAST_FIRE = new java.util.HashMap<>();
    /** Per TEL: last commanded yaw, pitch and the tick it was sent. */
    private static final WeakHashMap<OrdinanceTelBlockEntity, double[]> LAST_AIM = new WeakHashMap<>();
    /** Per TEL: tick of the last boom key command while the booms run on keys; absent when they are not. */
    private static final WeakHashMap<OrdinanceTelBlockEntity, Long> BOOM_KEY = new WeakHashMap<>();
    /** Per TEL: tick of the last luff key command while the hinges run on keys. */
    private static final WeakHashMap<OrdinanceTelBlockEntity, Long> LUFF_KEY = new WeakHashMap<>();
    /** Per TEL: tick of the last hoist key command while the hooks run on keys. */
    private static final WeakHashMap<OrdinanceTelBlockEntity, Long> HOIST_KEY = new WeakHashMap<>();
    /** Per player: tick of the last hook grab / release (a held or repeated key must not grab and drop at once). */
    private static final java.util.Map<java.util.UUID, Long> LAST_HOOK = new java.util.concurrent.ConcurrentHashMap<>();
    static final long HOOK_GAP = 10L;

    /** The TEL's own contraption for a player's vehicle: the TEL itself or any level riding it. Both sides. */
    @Nullable
    public static AbstractContraptionEntity root(@Nullable Entity vehicle) {
        if (!(vehicle instanceof AbstractContraptionEntity ace) || ace.getContraption() == null) {
            return null;
        }
        AbstractContraptionEntity root = OrdinanceTelNestOps.rootOf(ace);
        return root != null && root.getContraption() instanceof OrdinanceTelContraption ? root : null;
    }

    public static boolean seated(Player p) {
        return p != null && root(p.getVehicle()) != null;
    }

    /** Server, from the TEL tick: the first seated player who has not released it aims the turret. */
    public static void tick(OrdinanceTelBlockEntity tel) {
        AbstractContraptionEntity parent = tel == null ? null : tel.moved();
        if (parent == null || !parent.isAlive() || tel.getLevel() == null) {
            return;
        }
        Long boomAt = BOOM_KEY.get(tel);
        if (boomAt != null && tel.getLevel().getGameTime() - boomAt > BOOM_TIMEOUT) {
            BOOM_KEY.remove(tel);
            OrdinanceTelNestOps.driveBooms(parent, 0);
        }
        Long luffAt = LUFF_KEY.get(tel);
        if (luffAt != null && tel.getLevel().getGameTime() - luffAt > BOOM_TIMEOUT) {
            LUFF_KEY.remove(tel);
            OrdinanceTelNestOps.driveLuffs(parent, 0);
        }
        Long hoistAt = HOIST_KEY.get(tel);
        if (hoistAt != null && tel.getLevel().getGameTime() - hoistAt > BOOM_TIMEOUT) {
            HOIST_KEY.remove(tel);
            OrdinanceTelNestOps.driveHoists(parent, 0);
        }
        ServerPlayer gunner = gunner(parent);
        if (gunner == null) {
            return;
        }
        long now = tel.getLevel().getGameTime();
        double[] last = LAST_AIM.computeIfAbsent(tel, t -> new double[] {Double.NaN, Double.NaN, Double.NaN});
        if (!Double.isNaN(last[2]) && now - last[2] < AIM_GAP) {
            return;
        }
        double[] aim = aim(tel, gunner.getLookAngle());
        float yaw = (float) aim[0], pitch = (float) aim[1];
        if (!Double.isNaN(last[0]) && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - (float) last[0])) < AIM_STEP_DEG
                && Math.abs(pitch - last[1]) < AIM_STEP_DEG) {
            return;
        }
        last[0] = yaw;
        last[1] = pitch;
        last[2] = now;
        tel.taov$setYaw(yaw);
        tel.taov$setPitch(pitch);
    }

    @Nullable
    private static ServerPlayer gunner(AbstractContraptionEntity parent) {
        for (Entity p : parent.getPassengers()) {
            if (p instanceof ServerPlayer sp && !RELEASED.contains(sp.getUUID())) {
                return sp;
            }
        }
        for (AbstractContraptionEntity level : OrdinanceTelNestOps.tree(parent)) {
            for (Entity p : level.getPassengers()) {
                if (p instanceof ServerPlayer sp && !RELEASED.contains(sp.getUUID())) {
                    return sp;
                }
            }
        }
        return null;
    }

    public static boolean hasGunner(AbstractContraptionEntity parent) { return parent!=null && gunner(parent)!=null; }

    /**
     * World look -> TAOV yaw/pitch in the TEL's own frame (ship frame when the TEL is on a VS ship), with the same
     * conversion the linked cannon controllers use (FcrAaSlewBridgeInner), so all control paths agree.
     */
    static double[] aim(OrdinanceTelBlockEntity tel, Vec3 look) {
        Vec3 dir = look;
        Object ship = VsPhysics.shipAt(tel.getLevel(), tel.getBlockPos());
        if (ship != null) {
            Vec3 local = VsPhysics.directionToLocal(ship, look, false);
            if (local != null) {
                dir = local;
            }
        }
        Vector3d v = new Vector3d(dir.x, dir.y, dir.z);
        return new double[] {PlayerCannonControllerBlockEntity.yawDeg(v), PlayerCannonControllerBlockEntity.pitchDeg(v)};
    }

    /** C2S action from a seated player (TelGunnerActionPacket). */
    public static void action(ServerPlayer p, int action) {
        if (p == null) {
            return;
        }
        if (action == RELEASE) {
            RELEASED.add(p.getUUID());
            return;
        }
        if (action == TAKE) {
            RELEASED.remove(p.getUUID());
            return;
        }
        if (action == BOOM_OUT || action == BOOM_IN || action == BOOM_HOLD) {
            // booms do not take the aim, so they work released too; only the structure the sender rides
            AbstractContraptionEntity root = root(p.getVehicle());
            OrdinanceTelBlockEntity tel = root == null ? null : OrdinanceTelNestOps.primaryOf(root);
            if (tel == null || !tel.taov$isAssembled()) {
                return;
            }
            int dir = action == BOOM_OUT ? 1 : action == BOOM_IN ? -1 : 0;
            OrdinanceTelNestOps.driveBooms(root, dir);
            if (dir == 0) {
                BOOM_KEY.remove(tel);
            } else {
                BOOM_KEY.put(tel, p.level().getGameTime());
            }
            return;
        }
        if (action == LUFF_UP || action == LUFF_DOWN || action == LUFF_HOLD) {
            // like the boom keys: not the aim, works released too, only the structure the sender rides
            AbstractContraptionEntity root = root(p.getVehicle());
            OrdinanceTelBlockEntity tel = root == null ? null : OrdinanceTelNestOps.primaryOf(root);
            if (tel == null || !tel.taov$isAssembled()) {
                return;
            }
            int dir = action == LUFF_UP ? 1 : action == LUFF_DOWN ? -1 : 0;
            OrdinanceTelNestOps.driveLuffs(root, dir);
            if (dir == 0) {
                LUFF_KEY.remove(tel);
            } else {
                LUFF_KEY.put(tel, p.level().getGameTime());
            }
            return;
        }
        if (action == HOIST_UP || action == HOIST_DOWN || action == HOIST_HOLD) {
            // like the boom keys: not the aim, works released too, only the structure the sender rides
            AbstractContraptionEntity root = root(p.getVehicle());
            OrdinanceTelBlockEntity tel = root == null ? null : OrdinanceTelNestOps.primaryOf(root);
            if (tel == null || !tel.taov$isAssembled()) {
                return;
            }
            int dir = action == HOIST_UP ? 1 : action == HOIST_DOWN ? -1 : 0;
            OrdinanceTelNestOps.driveHoists(root, dir);
            if (dir == 0) {
                HOIST_KEY.remove(tel);
            } else {
                HOIST_KEY.put(tel, p.level().getGameTime());
            }
            return;
        }
        if (action == HOOK_TOGGLE) {
            // like the boom keys: works released too, only the structure the sender rides; one press, one toggle
            AbstractContraptionEntity root = root(p.getVehicle());
            OrdinanceTelBlockEntity tel = root == null ? null : OrdinanceTelNestOps.primaryOf(root);
            if (tel == null || !tel.taov$isAssembled()) {
                return;
            }
            long now = p.level().getGameTime();
            Long last = LAST_HOOK.get(p.getUUID());
            if (last != null && now - last < HOOK_GAP && now >= last) {
                return;
            }
            LAST_HOOK.put(p.getUUID(), now);
            // LIFT: ropes on a VS craft are let go first; with none, the C2 grab / release of blocks
            if (!com.yourname.radaraddon.crane.CraneRopeOps.releaseAll(root, p)) {
                OrdinanceTelCargoOps.toggle(root, p);
            }
            return;
        }
        if (action != FIRE || RELEASED.contains(p.getUUID())) {
            return;
        }
        AbstractContraptionEntity root = root(p.getVehicle());
        OrdinanceTelBlockEntity tel = root == null ? null : OrdinanceTelNestOps.primaryOf(root);
        if (tel == null || !tel.taov$isAssembled()) {
            return;
        }
        long now = p.level().getGameTime();
        Long last = LAST_FIRE.get(p.getUUID());
        if (last != null && now - last < FIRE_GAP && now >= last) {
            return;
        }
        LAST_FIRE.put(p.getUUID(), now);
        tel.taov$fire(15, true);
        tel.taov$fire(0, true);
    }
}
