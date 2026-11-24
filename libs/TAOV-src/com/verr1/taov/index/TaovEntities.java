package com.verr1.taov.index;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity.Render;
import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.simibubi.create.foundation.data.CreateEntityBuilder;
import com.simibubi.create.foundation.utility.Lang;
import com.tterrag.registrate.builders.EntityBuilder;
import com.tterrag.registrate.util.entry.EntityEntry;
import com.tterrag.registrate.util.nullness.NonNullConsumer;
import com.tterrag.registrate.util.nullness.NonNullFunction;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_companion.CannonCompanionContraptionEntity;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireProjectile;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketProjectile;
import com.verr1.taov.blocks.rocket_rack.tau.TauProjectile;
import com.verr1.taov.entities.bed_seat.BedSeatEntity;
import com.verr1.taov.entities.fake_npc.FakeNpc;
import com.verr1.taov.entities.fake_npc.FakeNpcRenderer;
import com.verr1.taov.entities.forbes_aa.ForbesAASeatEntity;
import com.verr1.taov.entities.forbes_aa.ForbesAASeatRenderer;
import com.verr1.taov.entities.loot_eneity.LootEntity;
import com.verr1.taov.entities.loot_eneity.LootEntityRenderer;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpcRenderer;
import com.verr1.taov.entities.npcs.mission_npc.MissionNpc;
import com.verr1.taov.entities.npcs.mission_npc.MissionNpcRenderer;
import com.verr1.taov.entities.npcs.trade_npc.TradeNpc;
import com.verr1.taov.entities.npcs.trade_npc.TradeNpcRenderer;
import com.verr1.taov.foundation.debug.DebugHEProjectile;
import com.verr1.taov.misc.track.ShipProjectileOwner;
import java.util.function.Consumer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.entity.EntityType.EntityFactory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import rbasamoyai.createbigcannons.multiloader.EntityTypeConfigurator;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;
import rbasamoyai.createbigcannons.munitions.config.MunitionPropertiesHandler;

public class TaovEntities {
   public static final EntityEntry<DebugHEProjectile> DEBUG_HE = TaovMod.REGISTRATE
      .entity("debug_he", DebugHEProjectile::new, MobCategory.MISC)
      .properties(cannonProperties())
      .renderer(() -> BigCannonProjectileRenderer::new)
      .register();
   public static final EntityEntry<TauProjectile> TAU = ((EntityBuilder)TaovMod.REGISTRATE
         .entity("tau_missile", TauProjectile::new, MobCategory.MISC)
         .properties(cannonProperties())
         .onRegister(type -> MunitionPropertiesHandler.registerProjectileHandler(type, TaovMunitionPropertiesHandlers.TAU)))
      .renderer(() -> BigCannonProjectileRenderer::new)
      .register();
   public static final EntityEntry<HellFireProjectile> HELLFIRE = ((EntityBuilder)TaovMod.REGISTRATE
         .entity("hellfire_missile", HellFireProjectile::new, MobCategory.MISC)
         .properties(cannonProperties())
         .onRegister(type -> MunitionPropertiesHandler.registerProjectileHandler(type, TaovMunitionPropertiesHandlers.HELLFIRE)))
      .renderer(() -> BigCannonProjectileRenderer::new)
      .register();
   public static final EntityEntry<HiSpeedRocketProjectile> HISPEED_ROCKET = ((EntityBuilder)TaovMod.REGISTRATE
         .entity("hispeed_missile", HiSpeedRocketProjectile::new, MobCategory.MISC)
         .properties(cannonProperties())
         .onRegister(type -> MunitionPropertiesHandler.registerProjectileHandler(type, TaovMunitionPropertiesHandlers.HISPEED)))
      .renderer(() -> BigCannonProjectileRenderer::new)
      .register();
   public static final EntityEntry<ShipProjectileOwner> PROJECTILE_TRACK = TaovMod.REGISTRATE
      .entity("projectile_tracker", ShipProjectileOwner::new, MobCategory.MISC)
      .register();
   public static final EntityEntry<BedSeatEntity> BED_SEAT = TaovMod.REGISTRATE
      .entity("bed_seat", BedSeatEntity::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(0.25F, 0.35F).setTrackingRange(64).setUpdateInterval(1).setShouldReceiveVelocityUpdates(false))
      .renderer(() -> Render::new)
      .register();
   public static final EntityEntry<ForbesAASeatEntity> FORBES_AA_SEAT = TaovMod.REGISTRATE
      .entity("forbes_aa_seat", ForbesAASeatEntity::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(0.01F, 0.01F).setTrackingRange(64).setUpdateInterval(1).setShouldReceiveVelocityUpdates(false))
      .renderer(() -> ForbesAASeatRenderer::new)
      .register();
   public static final EntityEntry<LootEntity> LOOT_ENTITY = TaovMod.REGISTRATE
      .entity("loot_entity", LootEntity::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(2.0F, 2.0F).setTrackingRange(350))
      .renderer(() -> LootEntityRenderer::new)
      .register();
   public static final EntityEntry<MissionNpc> MISSION_NPC = TaovMod.REGISTRATE
      .entity("mission_npc", MissionNpc::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(1.0F, 1.8F))
      .renderer(() -> MissionNpcRenderer::new)
      .register();
   public static final EntityEntry<TradeNpc> TRADE_NPC = TaovMod.REGISTRATE
      .entity("trade_npc", TradeNpc::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(1.0F, 1.8F))
      .renderer(() -> TradeNpcRenderer::new)
      .register();
   public static final EntityEntry<FakeNpc> FAKE_NPC = TaovMod.REGISTRATE
      .entity("fake_npc", FakeNpc::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(0.6F, 1.8F).setTrackingRange(64).setUpdateInterval(3).setShouldReceiveVelocityUpdates(false))
      .renderer(() -> FakeNpcRenderer::new)
      .attributes(FakeNpc::createAttributes)
      .register();
   public static final EntityEntry<BaseCrewNpc> CREW_NPC = TaovMod.REGISTRATE
      .entity("crew", BaseCrewNpc::new, MobCategory.MISC)
      .properties(p -> p.m_20699_(0.8F, 1.8F))
      .renderer(() -> BaseCrewNpcRenderer::new)
      .attributes(BaseCrewNpc::createAttributes)
      .register();
   public static final EntityEntry<CannonCompanionContraptionEntity> CANNON_COMP = contraption(
         "cannon_comp_contraption", CannonCompanionContraptionEntity::new, () -> ContraptionEntityRenderer::new, 50, 3, true
      )
      .register();

   private static <T> NonNullConsumer<T> cannonProperties() {
      return configure(c -> c.size(0.8F, 0.8F).fireImmune().updateInterval(1).updateVelocity(false).trackingRange(16));
   }

   private static <T> NonNullConsumer<T> configure(Consumer<EntityTypeConfigurator> cons) {
      return b -> cons.accept(EntityTypeConfigurator.of(b));
   }

   public static void register() {
   }

   private static <T extends Entity> CreateEntityBuilder<T, ?> contraption(
      String name,
      EntityFactory<T> factory,
      NonNullSupplier<NonNullFunction<Context, EntityRenderer<? super T>>> renderer,
      int range,
      int updateFrequency,
      boolean sendVelocity
   ) {
      return register(name, factory, renderer, MobCategory.MISC, range, updateFrequency, sendVelocity, true, AbstractContraptionEntity::build);
   }

   private static <T extends Entity> CreateEntityBuilder<T, ?> register(
      String name,
      EntityFactory<T> factory,
      NonNullSupplier<NonNullFunction<Context, EntityRenderer<? super T>>> renderer,
      MobCategory group,
      int range,
      int updateFrequency,
      boolean sendVelocity,
      boolean immuneToFire,
      NonNullConsumer<Builder<T>> propertyBuilder
   ) {
      String id = Lang.asId(name);
      return (CreateEntityBuilder<T, ?>)TaovMod.REGISTRATE
         .entity(id, factory, group)
         .properties(b -> b.setTrackingRange(range).setUpdateInterval(updateFrequency).setShouldReceiveVelocityUpdates(sendVelocity))
         .properties(propertyBuilder)
         .properties(b -> {
            if (immuneToFire) {
               b.m_20719_();
            }
         })
         .renderer(renderer);
   }

   public static void registerAttributes(EntityAttributeCreationEvent event) {
      event.put((EntityType)MISSION_NPC.get(), MissionNpc.createAttributes().m_22265_());
      event.put((EntityType)TRADE_NPC.get(), TradeNpc.createAttributes().m_22265_());
   }
}
