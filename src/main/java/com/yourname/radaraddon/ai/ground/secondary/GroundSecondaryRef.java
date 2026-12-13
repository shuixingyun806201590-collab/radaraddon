package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.contraption.weapon.WeaponAddress;
import java.lang.ref.WeakReference;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Per-tank reference. No global ship-ID cache or copied ammunition. */
public final class GroundSecondaryRef {
    final WeakReference<BlockEntity> block;
    final WeaponAddress address;
    boolean controlled;
    java.util.UUID supportNpc;
    GroundSecondaryRef(BlockEntity block, WeaponAddress address) {
        this.block = new WeakReference<>(block);
        this.address = address;
    }
}
