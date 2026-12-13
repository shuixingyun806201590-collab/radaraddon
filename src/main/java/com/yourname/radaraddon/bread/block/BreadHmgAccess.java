package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.Supplier;

/** One HMG object, whether it is a world block or a captured block in a moving structure. */
public final class BreadHmgAccess {
    private BreadHmgAccess() {}
    public static BlockEntity block(Level level, BlockPos pos) { return ContraptionWeapons.blockEntity(level,pos); }
    public static BlockState state(Level level, BlockPos pos) { return ContraptionWeapons.state(level,pos); }
    public static Level level(BlockEntity block) {
        WeaponMount mount=ContraptionWeapons.byBE(block);
        return mount==null?block.getLevel():mount.level();
    }
    public static BlockPos position(BlockEntity block) {
        WeaponMount mount=ContraptionWeapons.byBE(block);
        return mount==null?block.getBlockPos():mount.original();
    }
    public static <T> T with(BlockEntity block,Supplier<T> action) {
        WeaponMount mount=ContraptionWeapons.byBE(block);
        return mount==null?action.get():ContraptionWeapons.call(mount,action);
    }
    public static void changed(BlockEntity block) {
        block.setChanged();
        if(ContraptionWeapons.changed(block)) return;
        Level level=block.getLevel();
        if(level!=null&&!level.isClientSide) level.sendBlockUpdated(block.getBlockPos(),block.getBlockState(),block.getBlockState(),3);
    }
}
