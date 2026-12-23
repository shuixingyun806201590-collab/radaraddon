package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Link the cold serializer call sites once, before the server enters its tick loop.
 * No level, saved tag, onLoad, registration with a ship, or network traffic. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class AssemblyWarmup {
    private static boolean tried;
    private AssemblyWarmup() {}

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (tried || Boolean.getBoolean("radaraddon.skipAssemblyWarmup")) return;
        tried=true;
        long start=System.nanoTime();
        try {
            var block=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("taov_core","ai_weapon"));
            if (!(block instanceof EntityBlock factory) ||
                    !block.getClass().getName().equals("com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlock")) return;
            var device=factory.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());
            if (device!=null && !device.hasLevel()) {
                RadarAddonMod.LOGGER.info("[Assembly89] linked {} before first tick in {} us",
                        device.getClass().getSimpleName(),(System.nanoTime()-start)/1000);
            }
        } catch (RuntimeException | LinkageError err) {
            RadarAddonMod.LOGGER.warn("[Assembly89] cold device warmup skipped",err);
        }
    }
}
