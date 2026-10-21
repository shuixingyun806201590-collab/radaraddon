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

    public static final int FIRE = 0, TAKE = 1, RELEASE = 2, CRANE_INPUT = 3, HOOK = 4;
    /** Crane key bits (CRANE_INPUT arg): W, S, A, D, Space (hoist up), Ctrl (hoist down). */
    public static final int KEY_FWD = 1, KEY_BACK = 2, KEY_LEFT = 4, KEY_RIGHT = 8, KEY_UP = 16, KEY_DOWN = 32;
    /** Keys older than this (no keep-alive from the client) count as released: a lost packet stops the crane. */
    static final long INPUT_TIMEOUT = 15L;
    /** Re-command only past this change, at most every AIM_GAP ticks (each command sends the TEL packet). */
    static final float AIM_STEP_DEG = 0.25F;
    static final long AIM_GAP = 2L, FIRE_GAP = 4L;

    /** Players who let go of the turret (server; seated again -> TAKE clears it). */
    private static final Set<UUID> RELEASED = new HashSet<>();
    private static final Map<UUID, Long> LAST_FIRE = new java.util.HashMap<>();
    /** Crane keys per player: {mask, tick received}. */
    private static final Map<UUID, long[]> INPUT = new java.util.HashMap<>();
    /** Last direction each crane level / root was commanded with (-1, 0, 1): commands go out only when it changes. */
    private static final WeakHashMap<Object, Integer> CRANE_DIR = new WeakHashMap<>();
    /** Per TEL: last commanded yaw, pitch and the tick it was sent. */
    private static final WeakHashMap<OrdinanceTelBlockEntity, double[]> LAST_AIM = new WeakHashMap<>();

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
        ServerPlayer gunner = gunner(parent);
        long now = tel.getLevel().getGameTime();
        if (crane(parent)) {
            long[] in = gunner == null ? null : INPUT.get(gunner.getUUID());
            driveCrane(tel, parent, in == null || now - in[1] > INPUT_TIMEOUT || now < in[1] ? 0 : (int) in[0]);
            return;
        }
        if (gunner == null) {
            return;
        }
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

    /** A structure with a crane linear level is operated with keys instead of aimed with the view. Both sides. */
    public static boolean crane(@Nullable AbstractContraptionEntity root) {
        for (AbstractContraptionEntity n : OrdinanceTelNestOps.tree(root)) {
            if (OrdinanceTelNestOps.linearTravel(n) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Crane keys -> servo targets. A/D slew the root turret when it can turn, otherwise move the first horizontal linear
     * level (gantry bridge); W/S move the next horizontal linear level (trolley); Space/Ctrl the first vertical one
     * (hoist). Pressing sends the far limit as target, releasing sends the current position, so a key press costs two
     * commands, not one per tick.
     */
    static void driveCrane(OrdinanceTelBlockEntity tel, AbstractContraptionEntity root, int mask) {
        java.util.List<com.simibubi.create.content.contraptions.ControlledContraptionEntity> horiz = new java.util.ArrayList<>();
        com.simibubi.create.content.contraptions.ControlledContraptionEntity vert = null;
        for (AbstractContraptionEntity n : OrdinanceTelNestOps.tree(root)) {
            net.minecraft.core.Direction t = OrdinanceTelNestOps.linearTravel(n);
            if (t == null || !(n instanceof com.simibubi.create.content.contraptions.ControlledContraptionEntity c)) {
                continue;
            }
            if (t.getAxis().isHorizontal()) {
                horiz.add(c);
            } else if (vert == null) {
                vert = c;
            }
        }
        int lat = axis(mask, KEY_LEFT, KEY_RIGHT), lon = axis(mask, KEY_FWD, KEY_BACK), up = axis(mask, KEY_UP, KEY_DOWN);
        int next = 0;
        if (tel.yawAxis() && tel.maxAngle() - tel.minAngle() > 0.5F) {
            slewRoot(tel, lat);
        } else if (!horiz.isEmpty()) {
            driveLevel(horiz.get(next++), lat);
        }
        if (next < horiz.size()) {
            driveLevel(horiz.get(next), lon);
        }
        if (vert != null) {
            net.minecraft.core.Direction t = OrdinanceTelNestOps.linearTravel(vert);
            driveLevel(vert, t == net.minecraft.core.Direction.DOWN ? -up : up);
        }
    }

    private static int axis(int mask, int plus, int minus) {
        return (mask & plus) != 0 && (mask & minus) == 0 ? 1 : (mask & minus) != 0 && (mask & plus) == 0 ? -1 : 0;
    }

    private static void driveLevel(com.simibubi.create.content.contraptions.ControlledContraptionEntity node, int dir) {
        OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.control(node);
        Integer last = CRANE_DIR.get(node);
        if (ctrl == null || (last != null && last == dir) || (last == null && dir == 0)) {
            return;
        }
        CRANE_DIR.put(node, dir);
        ctrl.setTarget(dir > 0 ? ctrl.max() : dir < 0 ? ctrl.min() : ctrl.angle());
    }

    private static void slewRoot(OrdinanceTelBlockEntity tel, int dir) {
        Integer last = CRANE_DIR.get(tel);
        boolean limited = tel.maxAngle() - tel.minAngle() < 359.0F;
        boolean renew = dir != 0 && !limited
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(tel.targetAngle() - tel.currentAngle())) < 90.0F;
        if (!renew && ((last != null && last == dir) || (last == null && dir == 0))) {
            return;
        }
        CRANE_DIR.put(tel, dir);
        if (dir == 0) {
            tel.setTargetAngle(tel.currentAngle());
        } else if (limited) {
            tel.setTargetAngle(dir > 0 ? tel.maxAngle() : tel.minAngle());
        } else {
            tel.setTargetAngle(tel.currentAngle() + dir * 170.0F);
        }
    }

    /** C2S action from a seated player (TelGunnerActionPacket). */
    public static void action(ServerPlayer p, int action) {
        action(p, action, 0);
    }

    public static void action(ServerPlayer p, int action, int arg) {
        if (p == null) {
            return;
        }
        if (action == HOOK) {
            AbstractContraptionEntity root = root(p.getVehicle());
            if (root != null && !RELEASED.contains(p.getUUID()) && crane(root)) {
                OrdinanceTelCargoOps.toggle(root, p);
            }
            return;
        }
        if (action == CRANE_INPUT) {
            if (root(p.getVehicle()) != null && !RELEASED.contains(p.getUUID())) {
                INPUT.put(p.getUUID(), new long[] {arg & 63, p.level().getGameTime()});
            } else {
                INPUT.remove(p.getUUID());
            }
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
