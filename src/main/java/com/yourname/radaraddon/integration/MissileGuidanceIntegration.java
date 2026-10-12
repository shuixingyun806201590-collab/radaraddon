package com.yourname.radaraddon.integration;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class MissileGuidanceIntegration {

    private static final Set<String> VLS_MISSILES = Set.of(
            "radaraddon:groundmissiletanshe",
            "radaraddon:groundmissile_2tanshe",
            "radaraddon:groundmissile_3tanshe",
            "radaraddon:groundnuclearcruisemissiletanshe"
    );

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        Entity entity = event.getEntity();
        String rawId = entity.getType().toString().replace("entity.", "");
        if (!VLS_MISSILES.contains(rawId)) return;

        ServerLevel level = (ServerLevel) event.getLevel();
        BlockPos missilePos = entity.blockPosition();

        CoordinateDesignatorBlockEntity designator = findActiveDesignator(level, missilePos, 20);
        if (designator == null || designator.getDesignatedPos() == null) return;

        Vec3 target = designator.getDesignatedPos();

        entity.getPersistentData().putDouble("x_target", target.x);
        entity.getPersistentData().putDouble("y_target", target.y);
        entity.getPersistentData().putDouble("z_target", target.z);
        entity.getPersistentData().putDouble("target_x", target.x);
        entity.getPersistentData().putDouble("target_y", target.y);
        entity.getPersistentData().putDouble("target_z", target.z);
        entity.getPersistentData().putBoolean("\u5750\u6807\u6A21\u5F0F", true);
        entity.getPersistentData().putBoolean("\u9501\u5B9A\u6A21\u5F0F", false);
    }

    private static CoordinateDesignatorBlockEntity findActiveDesignator(ServerLevel level, BlockPos center, int radius) {
        for (int r = 0; r <= radius; r++) {
            for (int x = -r; x <= r; x++) {
                for (int y = -3; y <= 3; y++) {
                    for (int z = -r; z <= r; z++) {
                        if (r > 0 && Math.abs(x) != r && Math.abs(z) != r) continue;
                        BlockPos check = center.offset(x, y, z);
                        if (!level.isLoaded(check)) continue;
                        BlockEntity be = level.getBlockEntity(check);
                        if (be instanceof CoordinateDesignatorBlockEntity d) {
                            if (d.isPowered() && d.getDesignatedPos() != null) return d;
                        }
                    }
                }
            }
        }
        return null;
    }
}