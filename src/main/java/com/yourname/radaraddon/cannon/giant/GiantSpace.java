package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One sample of a gun's frame. Resolve ownership at the loader, even when a barrel extends over an empty chunk. */
@FunctionalInterface
public interface GiantSpace {
    GiantSpace WORLD = p -> p;

    @Nullable
    Vec3 point(Vec3 local);

    @Nullable
    static GiantSpace at(Level level, BlockPos master, @Nullable AbstractContraptionEntity host, float partial) {
        if (!VsPhysics.isLiveLevel(level)) return null;
        GiantSpace frame = host == null ? WORLD : p -> host.toGlobalVector(p, partial);
        Vec3 anchor = frame.point(master.getCenter());
        if (!valid(anchor)) return null;
        BlockPos cell = host == null ? master : BlockPos.containing(anchor);
        boolean render = level.isClientSide;
        // A moving structure can already return world coordinates. Only a shipyard frame needs the second transform.
        if (!(render ? VsPhysics.clientShipyard(level, anchor) : VsPhysics.isShipyardBlock(level, cell))) return frame;
        Object ship = render ? VsPhysics.clientShipAt(level, cell) : VsPhysics.shipAt(level, cell);
        if (ship == null) return null;
        return p -> VsPhysics.pointToWorld(ship, frame.point(p), render);
    }

    /** Transform the tip with the same frame as its world-space base. Translation cancels and scale cannot change speed. */
    @Nullable
    default Vec3 direction(@Nullable Vec3 worldBase, Vec3 localTip) {
        if (!valid(worldBase)) return null;
        Vec3 tip = point(localTip);
        if (!valid(tip)) return null;
        Vec3 delta = tip.subtract(worldBase);
        return valid(delta) && delta.lengthSqr() > 1e-9 ? delta.normalize() : null;
    }

    static boolean valid(@Nullable Vec3 p) {
        return p != null && Double.isFinite(p.lengthSqr());
    }
}
