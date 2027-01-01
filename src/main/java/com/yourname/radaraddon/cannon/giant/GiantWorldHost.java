package com.yourname.radaraddon.cannon.giant;

import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** ROT-2b: a gun standing as placed blocks; shells from the ammo boxes around the feeder, rounds fired in the world. */
public final class GiantWorldHost implements GiantHost {
    private final ServerLevel level;
    private final GiantCasingBlockEntity be;

    GiantWorldHost(ServerLevel level, GiantCasingBlockEntity be) {
        this.level = level;
        this.be = be;
    }

    @Override
    public ItemStack takeShell() {
        for (BlockPos p : be.magazine) {
            if (!(ExistingBlockEntities.get(level, p) instanceof GiantAmmoBoxBlockEntity box)) continue;
            ItemStack s = box.takeOne();
            if (!s.isEmpty()) return s;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean fire(Vec3 muzzle, Vec3 forward, ItemStack shell) {
        return GiantShells.fire(level, shell, GiantSpace.at(level, be.getBlockPos(), null, 1f), muzzle, forward);
    }

    @Override
    public void shot(int slot) {
        level.blockEvent(be.getBlockPos(), be.getBlockState().getBlock(), GiantCasingBlockEntity.EVENT_SHOT, slot);
    }
}
