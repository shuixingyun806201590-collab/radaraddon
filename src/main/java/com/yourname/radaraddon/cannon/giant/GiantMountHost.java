package com.yourname.radaraddon.cannon.giant;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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
        Vec3 at = entity.toGlobalVector(muzzle, 1f);
        Vec3 dir = entity.toGlobalVector(muzzle.add(forward), 1f).subtract(at);
        Object ship = VsPhysics.shipAt(level, BlockPos.containing(at));
        if (ship != null) {
            at = VsPhysics.pointToWorld(ship, at, false);
            dir = VsPhysics.directionToWorld(ship, dir, false);
        }
        return dir.lengthSqr() > 1e-9 && GiantShells.fire(level, shell, at, dir.normalize(), GiantMaster.SPREAD);
    }

    @Override
    public void dry(Vec3 at) {
        Vec3 w = entity.toGlobalVector(at, 1f);
        Object ship = VsPhysics.shipAt(level, BlockPos.containing(w));
        if (ship != null) w = VsPhysics.pointToWorld(ship, w, false);
        level.playSound(null, w.x, w.y, w.z, GiantRegistry.SND_DRY.get(), SoundSource.BLOCKS, 1f, 0.95f + level.random.nextFloat() * 0.1f);
    }

    @Override
    public void shot(int slot) {
        // clients see the column's shell go (loaded mask in the synced master) and draw the round themselves
    }
}
