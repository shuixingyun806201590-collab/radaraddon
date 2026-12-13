package com.yourname.radaraddon.ai.ground.debris;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/** One additive inert entity ID; no change to old wheel IDs, packets, items or existing save fields. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ThrownTurretContent {
    public static final ResourceLocation ID=new ResourceLocation("radaraddon","thrown_turret");
    public static EntityType<ThrownTurretEntity> TURRET;
    private ThrownTurretContent(){}
    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.ENTITY_TYPE,helper->{
            TURRET=EntityType.Builder.<ThrownTurretEntity>of(ThrownTurretEntity::new,MobCategory.MISC)
                    .sized(1,1).fireImmune().noSummon().clientTrackingRange(10).updateInterval(1).build(ID.toString());
            helper.register(ID,TURRET);
        });
    }
}
