package com.verr1.taov;

import com.mojang.logging.LogUtils;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.verr1.taov.advancements.ShipDestroyedTrigger;
import com.verr1.taov.blocks.radar.IAntennaViewProvider;
import com.verr1.taov.compact.copycat.CopycatCompact;
import com.verr1.taov.compact.vmod.VModCompact;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import com.verr1.taov.foundation.data.battles.battle_consequences.TaovBattleConsequences;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetMissions;
import com.verr1.taov.index.TaovArmInteractionPoints;
import com.verr1.taov.index.TaovDataGen;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.TaovMenus;
import com.verr1.taov.index.TaovMissionRewards;
import com.verr1.taov.index.TaovMissionTasks;
import com.verr1.taov.index.TaovMovementChecks;
import com.verr1.taov.index.TaovRecipies;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.index.TaovStats;
import com.verr1.taov.index.TaovTabs;
import com.verr1.taov.index.TaovTechTypes;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import com.verr1.taov.index.blocks.TaovAIBlocks;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlockEntities;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlocks;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovEntityDataSerializers;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig.Type;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.shao.shaolib.test.TestGun;
import org.slf4j.Logger;

@Mod("taov_core")
public class TaovMod {
   public static final String MODID = "taov_core";
   public static final Logger LOGGER = LogUtils.getLogger();
   public static final CreateRegistrate REGISTRATE = CreateRegistrate.create("taov_core");
   public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZER_REGISTER = DeferredRegister.create(
      ForgeRegistries.RECIPE_SERIALIZERS, "taov_core"
   );
   public static final DeferredRegister<RecipeType<?>> RECIPE_TYPE_REGISTER = DeferredRegister.create(ForgeRegistries.RECIPE_TYPES, "taov_core");

   public TaovMod(FMLJavaModLoadingContext context) {
      IEventBus modEventBus = context.getModEventBus();
      TestGun.COMMON_SPEED = 9.0F;
      MinecraftForge.EVENT_BUS.register(this);
      REGISTRATE.registerEventListeners(modEventBus);
      modEventBus.addListener(this::commonSetup);
      RECIPE_SERIALIZER_REGISTER.register(modEventBus);
      RECIPE_TYPE_REGISTER.register(modEventBus);
      TaovTabs.register(modEventBus);
      TaovMainBlocks.register();
      TaovExperimentalIslandBlocks.register();
      TaovWeaponBlocks.register();
      TaovAIBlocks.register();
      TaovMainBlockEntities.register();
      TaovExperimentalIslandBlockEntities.register();
      TaovWeaponBlockEntities.register();
      TaovAIBlockEntities.register();
      TaovItems.register();
      TaovEntities.register();
      TaovNetworks.register();
      IAntennaViewProvider.register();
      TaovArmInteractionPoints.register();
      TaovMenus.register();
      TaovEffects.register();
      TaovSoundEvents.prepare();
      TaovRecipies.register();
      NetInfoGetter.register();
      TaovMovementChecks.register();
      TaovStats.register(modEventBus);
      TaovMissionTasks.bootstrap();
      TaovMissionRewards.bootstrap();
      TaovTechTypes.bootstrap();
      TaovFleetMissions.bootstrap();
      TaovBattleConsequences.bootstrap();
      TaovDataGen.registerEnumDescriptions();
      VModCompact.init();
      CopycatCompact.init();
      TaovEntityDataSerializers.register();
      modEventBus.addListener(EventPriority.LOWEST, TaovDataGen::gatherData);
      DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> TaovClient::init);
      context.registerConfig(Type.COMMON, Config.SPEC);
   }

   public static ResourceLocation asResource(String path) {
      return new ResourceLocation("taov_core", path);
   }

   private void commonSetup(FMLCommonSetupEvent event) {
      event.enqueueWork(() -> (ShipDestroyedTrigger)CriteriaTriggers.m_10595_(ShipDestroyedTrigger.INSTANCE));
   }

   public static void init(FMLCommonSetupEvent event) {
   }
}
