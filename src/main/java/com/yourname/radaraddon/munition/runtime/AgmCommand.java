package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.MunitionState;
import com.yourname.radaraddon.guidance.AgmSeaSkim;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Kind 6–9 AGM. Writes {@code command.guidance} only. Trail/{@code super.tick} must not run
 * after {@link MunitionRuntime#entityTick} returns true.
 */
public final class AgmCommand {
    public static final int KIND_AGM1 = 6;
    public static final int KIND_AGM2 = 7;
    public static final int KIND_AGM3 = 8;
    public static final int KIND_AGM4 = 9;
    private static final String LOCK_MODE = "\u9501\u5B9A\u6A21\u5F0F";
    private static final String COORD_MODE = "\u5750\u6807\u6A21\u5F0F";

    private AgmCommand() {}

    public static boolean isAgm(int kind) {
        return kind >= KIND_AGM1 && kind <= KIND_AGM4;
    }

    public static boolean owns(Entity missile) {
        MunitionRecord record = MunitionRuntime.live(missile);
        return record != null && isAgm(record.kind);
    }

    /** Latest seeker direction. Does not change velocity. */
    public static void offer(Entity missile, Vec3 desiredDirection) {
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(missile)) return;
        MunitionRecord record = MunitionRuntime.live(missile);
        if (record == null || !isAgm(record.kind) || record.representation != missile
                || !(missile.level() instanceof ServerLevel level)) return;
        if (desiredDirection == null || desiredDirection.lengthSqr() < 1e-12 || !Double.isFinite(desiredDirection.x)
                || !Double.isFinite(desiredDirection.y) || !Double.isFinite(desiredDirection.z)) {
            record.seekerObservation.clear();
            record.command.guidance.clear();
            record.seekerTick = Long.MIN_VALUE;
            return;
        }
        record.seekerObservation.set(desiredDirection.x, desiredDirection.y, desiredDirection.z, true, Math.PI, 0);
        record.seekerTick = level.getGameTime();
    }

    public static void arm(MunitionRecord record) {
        if (record == null || !isAgm(record.kind)) return;
        Entity entity = record.representation;
        boolean motor = entity == null || (!AamDropSafe.inFreefall(entity) && !AamDropSafe.isDud(entity));
        record.command.ignitionRequested = motor;
        record.command.throttle = motor ? 1.0 : 0.0;
        if (!motor) record.command.guidance.clear();
        record.command.bodyForceX = 0;
        record.command.bodyForceY = 0;
        record.command.bodyForceZ = 0;
        record.command.bodyTorqueX = 0;
        record.command.bodyTorqueY = 0;
        record.command.bodyTorqueZ = 0;
    }

    public static void observe(ServerLevel level, Entity entity, MunitionState state, FlightCommand command) {
        if (!owns(entity) || state == null || command == null) return;
        boolean motor = !AamDropSafe.inFreefall(entity) && !AamDropSafe.isDud(entity);
        if (!motor) {
            command.guidance.clear();
            return;
        }
        var tag = entity.getPersistentData();
        boolean lock = tag.getBoolean(LOCK_MODE);
        boolean coord = tag.getBoolean(COORD_MODE);
        if (!lock && coord && tag.contains("target_x") && tag.contains("target_y") && tag.contains("target_z")) {
            double x = tag.getDouble("target_x"), y = tag.getDouble("target_y"), z = tag.getDouble("target_z");
            if (Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
                Vec3 raw = new Vec3(x, y, z);
                double horiz = Math.hypot(x - entity.getX(), z - entity.getZ());
                Vec3 aim = raw;
                if (AgmSeaSkim.cruise(entity, horiz)) {
                    aim = AgmSeaSkim.cruiseAim(level, entity, new Vec3(entity.getX(), entity.getY(), entity.getZ()), raw);
                }
                if (aim != null && Double.isFinite(aim.x) && Double.isFinite(aim.y) && Double.isFinite(aim.z)) {
                    command.guidance.set(aim.x, aim.y, aim.z, false, Math.PI / 2, Double.MAX_VALUE);
                    return;
                }
            }
        }
        MunitionRecord record = MunitionRuntime.live(entity);
        if (record == null || !record.seekerObservation.active || record.seekerTick == Long.MIN_VALUE) return;
        long age = level.getGameTime() - record.seekerTick;
        if (age < 0 || age >= 5) return;
        var aim = record.seekerObservation;
        command.guidance.set(aim.x, aim.y, aim.z, true, Math.PI, state.elapsedSeconds + (5 - age) * .05);
    }
}
