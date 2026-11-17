package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof GiantAmmoBoxBlockEntity box)) continue;
            ItemStack s = box.takeOne();
            if (!s.isEmpty()) return s;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean fire(Vec3 muzzle, Vec3 forward, ItemStack shell) {
        return GiantShells.fire(level, shell, muzzle, forward, GiantMaster.SPREAD);
    }

    @Override
    public void shot(int slot) {
        level.blockEvent(be.getBlockPos(), be.getBlockState().getBlock(), GiantCasingBlockEntity.EVENT_SHOT, slot);
    }

    @Override
    public void dry(Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, GiantRegistry.SND_DRY.get(), SoundSource.BLOCKS, 1f, 0.95f + level.random.nextFloat() * 0.1f);
    }
}
