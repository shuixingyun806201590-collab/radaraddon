package com.yourname.radaraddon.deadlystrike;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Optional provider boundary: no external ammunition or gun classes in the always-loaded adapter. */
public interface DsPhysicalGunProvider {
    boolean recognizes(BlockEntity block);
    Object store(BlockEntity block);
    int rounds(Object store);
    int launch(BlockEntity block, Object ship, long host, Vec3 aim);
    /** Fire when the aim lies within acos(minDot) of the gun's own line, the round slewed onto it (a turret-like mount). */
    default int launch(BlockEntity block, Object ship, long host, Vec3 aim, double minDot) { return launch(block, ship, host, aim); }
    /** Tops the gun's magazine up to at least min rounds; returns the rounds put in (0 when it had enough or cannot be stocked). */
    default int stock(BlockEntity block, int min) { return 0; }
}
