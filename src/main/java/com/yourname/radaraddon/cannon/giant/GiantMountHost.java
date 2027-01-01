package com.yourname.radaraddon.cannon.giant;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * ROT-2b P2: a gun on a CBC mount. Shells come from the ammo boxes carried in the contraption (their block infos updated at
 * once); rounds leave from the muzzle as the contraption entity has it turned this tick, along the turned barrel; on a VS
 * ship the point and direction go to world space through {@link VsPhysics}. Top-level class.
 */
public final class GiantMountHost implements GiantHost {
    private final ServerLevel level;
    private final PitchOrientedContraptionEntity entity;
    private final MountedGiantContraption contraption;

    GiantMountHost(ServerLevel level, PitchOrientedContraptionEntity entity, MountedGiantContraption contraption) {
        this.level = level;
        this.entity = entity;
        this.contraption = contraption;
    }

    @Override
    public ItemStack takeShell() {
        for (BlockPos p : contraption.magazineLocal) {
            if (!(contraption.presentBlockEntities.get(p) instanceof GiantAmmoBoxBlockEntity box)) continue;
            ItemStack s = box.takeOne();
            if (s.isEmpty()) continue;
            contraption.sync(p, entity);
            return s;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean fire(Vec3 muzzle, Vec3 forward, ItemStack shell) {
        return GiantShells.fire(level, shell, GiantSpace.at(level, contraption.masterLocal, entity, 1f), muzzle, forward);
    }

    @Override
    public void shot(int slot) {
        // clients see the column's shell go (loaded mask in the synced master) and draw the round themselves
    }
}
