package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** 机炮吊舱。炮弹和重机炮同一套。激光按 IFF 引导友军的激光武器。 */
public class CannonTurretBlockEntity extends RcwsStationBlockEntity {

    public CannonTurretBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.CANNON_TURRET_BE.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, CannonTurretBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || be == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        be.sampleLockVel(sl);
        be.publishGunLaser(sl);
    }
}
