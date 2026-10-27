package com.yourname.radaraddon.probe;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import java.util.UUID;

/** Compile-only signature probe. Not registered, not a mod, not a physics adapter. */
public final class SableApiProbe {
    private SableApiProbe() {}

    public static UUID containingId(Level level, BlockPos plotPosition) {
        SubLevelAccess body = SableCompanion.INSTANCE.getContaining(level, plotPosition);
        return body == null ? null : body.getUniqueId();
    }

    public static Vec3 logicalWorldPoint(SubLevelAccess body, Vec3 plotPosition) {
        return body.logicalPose().transformPosition(plotPosition);
    }

    public static double worldDistanceSquared(Level level, Vec3 a, Vec3 b) {
        return SableCompanion.INSTANCE.distanceSquaredWithSubLevels(level, a, b);
    }

    /** Caller/thread/units are deliberately not claimed safe by this compile probe. */
    public static boolean impulseSignature(ServerSubLevel body, Vector3dc impulse) {
        RigidBodyHandle handle = RigidBodyHandle.of(body);
        if (handle == null || !handle.isValid()) return false;
        handle.applyLinearImpulse(impulse);
        return true;
    }
}
