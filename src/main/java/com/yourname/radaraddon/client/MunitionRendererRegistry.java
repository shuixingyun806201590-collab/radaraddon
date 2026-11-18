package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/**
 * 炮弹客户端渲染器注册。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class MunitionRendererRegistry {

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // Illumination uses dedicated flare renderer (visible glow + client particles)
        event.registerEntityRenderer(RadarAddonMod.ILLUMINATION_SHELL_ENTITY.get(),
                IlluminationShellRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.GUIDED_SHELL_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.CANNON_MISSILE_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.CLUSTER_MUNITION_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.EMP_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.GAS_SHELL_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.RAP_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.NAVAL_AP_SHELL_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.NAVAL_HE_SHELL_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.NAVAL_NUKE_SHELL_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.NAVAL_AP_SHOT_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        // GRP-1: CBC draws the flying hook with its block model along its flight
        event.registerEntityRenderer(RadarAddonMod.GRAPPLE_HOOK_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));
        event.registerEntityRenderer(RadarAddonMod.NAVAL_LANDING_POD_ENTITY.get(),
                NavalLandingPodRenderer::new);
        event.registerEntityRenderer(RadarAddonMod.HEAVY_ROCKET_ENTITY.get(),
                ctx -> new BigCannonProjectileRenderer(ctx));

        // 子炸弹 — TNT 小块 + 发光标记
        event.registerEntityRenderer(RadarAddonMod.CLUSTER_SUB_ENTITY.get(),
                ClusterSubRenderer::new);
    }
}
