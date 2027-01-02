package com.yourname.radaraddon;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.yourname.radaraddon.block.AiDenyZoneBlock;
import com.yourname.radaraddon.block.AIArtilleryBlock;
import com.yourname.radaraddon.block.AIESMBlock;
import com.yourname.radaraddon.block.AIMissileBlock;
import com.yourname.radaraddon.block.BvrAirBrainBlock;
import com.yourname.radaraddon.block.FighterAirBrainBlock;
import com.yourname.radaraddon.block.AISmokeBlock;
import com.yourname.radaraddon.block.AirStrikeControllerBlock;
import com.yourname.radaraddon.block.AirborneFcrBlock;
import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.AircraftBayBlock;
import com.yourname.radaraddon.wingman.DroneStationBlock;
import com.yourname.radaraddon.wingman.DroneStationBlockEntity;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.LoyalWingmanRackBlock;
import com.yourname.radaraddon.wingman.LoyalWingmanRackBlockEntity;
import com.yourname.radaraddon.block.AirshipBallastBlock;
import com.yourname.radaraddon.block.AirshipDriveCouplerBlock;
import com.yourname.radaraddon.block.AirshipGasbagBlock;
import com.yourname.radaraddon.block.AirshipHelmConsoleBlock;
import com.yourname.radaraddon.block.BallisticAssistBlock;
import com.yourname.radaraddon.block.CarrierBlock;
import com.yourname.radaraddon.block.CarrierDeckBlock;
import com.yourname.radaraddon.block.AiCiwsBlock;
import com.yourname.radaraddon.block.AiGroundEwBlock;
import com.yourname.radaraddon.block.CiwsBlock;
import com.yourname.radaraddon.block.CoordinateDesignatorBlock;
import com.yourname.radaraddon.block.ESMBlock;
import com.yourname.radaraddon.block.EngineTelegraphBlock;
import com.yourname.radaraddon.block.FireBlock;
import com.yourname.radaraddon.block.HangarBlock;
import com.yourname.radaraddon.block.HudDisplayBlock;
import com.yourname.radaraddon.block.HoverYawBlock;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.block.EwPodBlock;
import com.yourname.radaraddon.block.GroundEwBlock;
import com.yourname.radaraddon.block.TargetPointerBlock;
import com.yourname.radaraddon.block.DsConsoleBlock;
import com.yourname.radaraddon.block.entity.EwPodBlockEntity;
import com.yourname.radaraddon.block.entity.GroundEwBlockEntity;
import com.yourname.radaraddon.block.entity.TargetPointerBlockEntity;
import com.yourname.radaraddon.block.entity.DsConsoleBlockEntity;
import com.yourname.radaraddon.block.CannonScope1Block;
import com.yourname.radaraddon.block.MagazineBlock;
import com.yourname.radaraddon.block.MissileFuelerBlock;
import com.yourname.radaraddon.block.MissileWarningBlock;
import com.yourname.radaraddon.block.TorpedoNetBlock;
import com.yourname.radaraddon.block.CannonScopeBlock;
import com.yourname.radaraddon.block.PeriscopeBlock;
import com.yourname.radaraddon.block.AesaArrayBlock;
import com.yourname.radaraddon.block.Sapfir23Block;
import com.yourname.radaraddon.block.N001Block;
import com.yourname.radaraddon.block.AirborneRadarHardware;
import com.yourname.radaraddon.block.TieredAirborneRadarBlock;
import com.yourname.radaraddon.block.entity.TieredAirborneRadarBlockEntity;
import com.yourname.radaraddon.block.RadarAntennaBlock;
import com.yourname.radaraddon.block.RadarFeedBlock;
import com.yourname.radaraddon.block.RouteBoardBlock;
import com.yourname.radaraddon.block.CompanyHallBlock;
import com.yourname.radaraddon.block.TacticalRadioBlock;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import com.yourname.radaraddon.block.IndustryGateBlock;
import com.yourname.radaraddon.block.RunwayBlock;
import com.yourname.radaraddon.block.SearchRadarBlock;
import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.ShipRecycleBinBlock;
import com.yourname.radaraddon.block.SonarBlock;
import com.yourname.radaraddon.block.SteeringGearBlock;
import com.yourname.radaraddon.block.SubmersibleControllerBlock;
import com.yourname.radaraddon.block.TrackingRadarBlock;
import com.yourname.radaraddon.block.NavalFireComputerBlock;
import com.yourname.radaraddon.block.CounterBatteryRadarBlock;
import com.yourname.radaraddon.block.entity.AiDenyZoneBlockEntity;
import com.yourname.radaraddon.block.entity.AIArtilleryBlockEntity;
import com.yourname.radaraddon.block.entity.AIESMBlockEntity;
import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.FighterAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.AISmokeBlockEntity;
import com.yourname.radaraddon.block.entity.AirStrikeControllerBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AircraftBayBlockEntity;
import com.yourname.radaraddon.block.entity.AirshipBallastBlockEntity;
import com.yourname.radaraddon.block.entity.AirshipDriveCouplerBlockEntity;
import com.yourname.radaraddon.block.entity.AirshipGasbagBlockEntity;
import com.yourname.radaraddon.block.entity.AirshipHelmConsoleBlockEntity;
import com.yourname.radaraddon.block.entity.BallisticAssistBlockEntity;
import com.yourname.radaraddon.block.entity.NavalFireComputerBlockEntity;
import com.yourname.radaraddon.block.entity.CounterBatteryRadarBlockEntity;
import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.block.entity.AiCiwsBlockEntity;
import com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import com.yourname.radaraddon.block.entity.EngineTelegraphBlockEntity;
import com.yourname.radaraddon.block.entity.FireBlockEntity;
import com.yourname.radaraddon.block.entity.HangarBlockEntity;
import com.yourname.radaraddon.block.entity.HoverYawBlockEntity;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.block.entity.MissileFuelerBlockEntity;
import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import com.yourname.radaraddon.block.entity.CannonScopeBlockEntity;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.Sapfir23BlockEntity;
import com.yourname.radaraddon.block.entity.N001BlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.RunwayBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SteeringGearBlockEntity;
import com.yourname.radaraddon.block.entity.SubmersibleControllerBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.blocks.rocket.HeavyRocketItem;
import com.yourname.radaraddon.blocks.rocket.RocketFuelTankBlock;
import com.yourname.radaraddon.blocks.rocket.RocketThrusterBlock;
import com.yourname.radaraddon.blocks.rocket.RocketWarheadBlock;
import com.yourname.radaraddon.ordnance.OrdinanceCoreBlock;
import com.yourname.radaraddon.ordnance.OrdinanceCoreBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceEngineBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticPylonBlock;
import com.yourname.radaraddon.ordnance.OrdinancePartBlock;
import com.yourname.radaraddon.ordnance.OrdinanceRailBlock;
import com.yourname.radaraddon.ordnance.OrdinanceSeekerBlock;
import com.yourname.radaraddon.ordnance.OrdinanceTankBlock;
import com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlock;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceThrusterBlock;
import com.yourname.radaraddon.blocks.rocket_rack.RocketRackArmInteractionPointType;
import com.yourname.radaraddon.blocks.rocket_rack.RocketRackBlock;
import com.yourname.radaraddon.blocks.rocket_rack.RocketRackBlockEntity;
import com.yourname.radaraddon.blocks.rocket_rack.RocketRackBlockItem;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.WariumFragEntity;
import com.yourname.radaraddon.item.BridgeGeoBlockItem;
import com.yourname.radaraddon.item.CiwsBlockItem;
import com.yourname.radaraddon.menu.AiDenyZoneMenu;
import com.yourname.radaraddon.menu.AIArtilleryMenu;
import com.yourname.radaraddon.menu.AIESMMenu;
import com.yourname.radaraddon.menu.AIMissileMenu;
import com.yourname.radaraddon.menu.AirStrikeControllerMenu;
import com.yourname.radaraddon.menu.AirborneFcrMenu;
import com.yourname.radaraddon.menu.AirborneRadarMenu;
import com.yourname.radaraddon.menu.AircraftBayMenu;
import com.yourname.radaraddon.menu.AirshipHelmMenu;
import com.yourname.radaraddon.menu.CarrierMenu;
import com.yourname.radaraddon.menu.CiwsMenu;
import com.yourname.radaraddon.menu.CoordinateDesignatorMenu;
import com.yourname.radaraddon.menu.ESMMenu;
import com.yourname.radaraddon.menu.HangarMenu;
import com.yourname.radaraddon.menu.HeliRotorMenu;
import com.yourname.radaraddon.menu.MagazineMenu;
import com.yourname.radaraddon.menu.NavalFireComputerMenu;
import com.yourname.radaraddon.menu.CounterBatteryRadarMenu;
import com.yourname.radaraddon.menu.MissileFuelerMenu;
import com.yourname.radaraddon.menu.MissileWarningMenu;
import com.yourname.radaraddon.menu.OrdinanceEngineMenu;
import com.yourname.radaraddon.menu.OrdinanceTankMenu;
import com.yourname.radaraddon.menu.OrdinanceTelMenu;
import com.yourname.radaraddon.menu.SearchRadarMenu;
import com.yourname.radaraddon.menu.SonarMenu;
import com.yourname.radaraddon.menu.SubmersibleControllerMenu;
import com.yourname.radaraddon.menu.TrackingRadarMenu;
import com.yourname.radaraddon.munitions.big_cannon.CannonMissileBlock;
import com.yourname.radaraddon.munitions.big_cannon.CannonMissileBlockItem;
import com.yourname.radaraddon.munitions.big_cannon.CannonMissileProjectile;
import com.yourname.radaraddon.munitions.big_cannon.ClusterMunitionBlock;
import com.yourname.radaraddon.munitions.big_cannon.ClusterMunitionBlockItem;
import com.yourname.radaraddon.munitions.big_cannon.ClusterMunitionProjectile;
import com.yourname.radaraddon.munitions.big_cannon.ClusterSubProjectile;
import com.yourname.radaraddon.munitions.big_cannon.EMPBlock;
import com.yourname.radaraddon.munitions.big_cannon.EMPBlockItem;
import com.yourname.radaraddon.munitions.big_cannon.EMPProjectile;
import com.yourname.radaraddon.munitions.big_cannon.GasShellBlock;
import com.yourname.radaraddon.munitions.big_cannon.GasShellProjectile;
import com.yourname.radaraddon.munitions.big_cannon.GuidedShellBlock;
import com.yourname.radaraddon.munitions.big_cannon.GuidedShellProjectile;
import com.yourname.radaraddon.munitions.big_cannon.IlluminationShellBlock;
import com.yourname.radaraddon.munitions.big_cannon.IlluminationShellProjectile;
import com.yourname.radaraddon.cannon.naval.NavalCannonBlockEntity;
import com.yourname.radaraddon.cannon.naval.NavalCannonTubeBlock;
import com.yourname.radaraddon.cannon.naval.NavalScrewBreechBlock;
import com.yourname.radaraddon.cannon.naval.NavalScrewBreechBlockEntity;
import com.yourname.radaraddon.munitions.big_cannon.NavalApShellBlock;
import com.yourname.radaraddon.munitions.big_cannon.NavalApShellProjectile;
import com.yourname.radaraddon.munitions.big_cannon.NavalApShotBlock;
import com.yourname.radaraddon.munitions.big_cannon.NavalApShotProjectile;
import com.yourname.radaraddon.munitions.big_cannon.NavalFuzedBlockEntity;
import com.yourname.radaraddon.munitions.big_cannon.NavalHeShellBlock;
import com.yourname.radaraddon.munitions.big_cannon.NavalHeShellProjectile;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodBlock;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodBlockEntity;
import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import com.yourname.radaraddon.munitions.big_cannon.NavalNukeShellBlock;
import com.yourname.radaraddon.munitions.big_cannon.NavalNukeShellProjectile;
import com.yourname.radaraddon.munitions.big_cannon.NavalPowderChargeBlock;
import com.yourname.radaraddon.munitions.big_cannon.RAPBlock;
import com.yourname.radaraddon.munitions.big_cannon.RAPBlockItem;
import com.yourname.radaraddon.munitions.big_cannon.RAPProjectile;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockItem;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.FuzedProjectileBlockItem;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlockItem;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.PowderChargeItem;
import com.yourname.radaraddon.munitions.rocket.HeavyRocketProjectile;
import com.yourname.radaraddon.item.NewsPaperItem;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.rotor.RotorKind;
import com.yourname.radaraddon.rotor.RotorRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityType.BlockEntitySupplier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.config.MunitionPropertiesHandler;

@Mod("radaraddon")
public class RadarAddonMod {
   public static final String MOD_ID = "radaraddon";
   public static final Logger LOGGER = LoggerFactory.getLogger("radaraddon");
   public static java.util.Properties BUILD;
   public static String BUILD_LINE = "Early Warning " + BuildIdentity.FALLBACK_VERSION + " build=unknown dirty=true";

   public static String buildVersion() {
      if (BUILD == null) {
         BUILD = loadBuildProps();
      }
      return BUILD.getProperty("version", BuildIdentity.FALLBACK_VERSION);
   }

   public static String buildCommit() {
      if (BUILD == null) {
         BUILD = loadBuildProps();
      }
      return BUILD.getProperty("commit", "unknown");
   }

   static java.util.Properties loadBuildProps() {
      try (java.io.InputStream in = RadarAddonMod.class.getResourceAsStream("/radaraddon/build.properties")) {
         return BuildIdentity.load(in);
      } catch (Exception ignored) {
         return BuildIdentity.load(null);
      }
   }

   static void installBuildIdentity() {
      BUILD = loadBuildProps();
      java.util.LinkedHashMap<String, String> protocols = new java.util.LinkedHashMap<>();
      protocols.put("main", RadarAddonNetwork.protocol());
      protocols.put("eo", com.yourname.radaraddon.eo.net.EoNetwork.VERSION);
      protocols.put("munition", com.yourname.radaraddon.munition.runtime.net.MunitionNetwork.protocol());
      protocols.put("ext", com.yourname.radaraddon.network.ExtNetwork.protocol());
      protocols.put("rcws", com.yourname.radaraddon.network.RcwsNetwork.protocol());
      protocols.put("dsAsset", com.yourname.radaraddon.deadlystrike.DsAssetChannel.protocol());
      protocols.put("dsFigurine", com.yourname.radaraddon.deadlystrike.DsFigurineChannel.protocol());
      protocols.put("dsPolicy", com.yourname.radaraddon.deadlystrike.DsPolicyChannel.protocol());
      protocols.put("bombsight", com.yourname.radaraddon.bombsight.net.NordenNetwork.protocol());
      protocols.put("radionet", com.yourname.radaraddon.network.RadioNetChannel.protocol());
      protocols.put("bread", MianbaosModernwarfareMod.protocol());
      BUILD_LINE = BuildIdentity.line(BUILD, protocols);
      LOGGER.info(BUILD_LINE);
      com.yourname.radaraddon.debug.AgentDebugLog.event(
            com.yourname.radaraddon.debug.AgentDebugLog.CAT_NET, "INFO", "OK", "BuildIdentity", BUILD_LINE, "{}", null);
      net.minecraftforge.fml.CrashReportCallables.registerCrashCallable("Early Warning build", () -> BUILD_LINE);
   }
   public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
   public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
   public static final RegistryObject<Item> RAM_SPRAY_ITEM = ITEMS.register(
      "ram_spray", com.yourname.radaraddon.radar.RamSprayItem::new);
   public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
   public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, "radaraddon");
   public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
   public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(
      new ResourceLocation("minecraft", "creative_mode_tab"), "radaraddon"
   );
   public static final RegistryObject<Block> HELI_SLOT = BLOCKS.register("weapon_hardpoint_placeholder",
         com.yourname.radaraddon.ai.tac.HeliHardpointBlock::new);
   public static final RegistryObject<Item> HELI_SLOT_ITEM = ITEMS.register("weapon_hardpoint_placeholder",
         () -> new BlockItem(HELI_SLOT.get(), new Item.Properties()));
   public static final RegistryObject<Block> GUIDED_SHELL_BLOCK = BLOCKS.register(
      "guided_shell", () -> new GuidedShellBlock(Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> GUIDED_SHELL_ITEM = ITEMS.register(
      "guided_shell", () -> new BlockItem((Block)GUIDED_SHELL_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<GuidedShellProjectile>> GUIDED_SHELL_ENTITY = ENTITIES.register(
      "guided_shell",
      () -> Builder.of(GuidedShellProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(16).build("guided_shell")
   );
   public static final RegistryObject<Block> CANNON_MISSILE_BLOCK = BLOCKS.register(
      "cannon_missile", () -> new CannonMissileBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> CANNON_MISSILE_ITEM = ITEMS.register(
      "cannon_missile", () -> new CannonMissileBlockItem((Block)CANNON_MISSILE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<CannonMissileProjectile>> CANNON_MISSILE_ENTITY = ENTITIES.register(
      "cannon_missile",
      () -> Builder.of(CannonMissileProjectile::new, MobCategory.MISC)
            .sized(0.6F, 0.6F)
            .fireImmune()
            .updateInterval(1)
            .clientTrackingRange(16)
            .build("cannon_missile")
   );
   public static final RegistryObject<Block> CLUSTER_MUNITION_BLOCK = BLOCKS.register(
      "cluster_munition", () -> new ClusterMunitionBlock(Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> CLUSTER_MUNITION_ITEM = ITEMS.register(
      "cluster_munition", () -> new ClusterMunitionBlockItem((Block)CLUSTER_MUNITION_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<ClusterMunitionProjectile>> CLUSTER_MUNITION_ENTITY = ENTITIES.register(
      "cluster_munition",
      () -> Builder.of(ClusterMunitionProjectile::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .fireImmune()
            .updateInterval(1)
            .clientTrackingRange(16)
            .build("cluster_munition")
   );
   public static final RegistryObject<EntityType<ClusterSubProjectile>> CLUSTER_SUB_ENTITY = ENTITIES.register(
      "cluster_sub",
      () -> Builder.of(ClusterSubProjectile::new, MobCategory.MISC).sized(0.4F, 0.4F).fireImmune().updateInterval(1).clientTrackingRange(64).build("cluster_sub")
   );
   public static final RegistryObject<Block> EMP_BLOCK = BLOCKS.register(
      "emp_shell", () -> new EMPBlock(Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> EMP_ITEM = ITEMS.register(
      "emp_shell", () -> new EMPBlockItem((Block)EMP_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<EMPProjectile>> EMP_ENTITY = ENTITIES.register(
      "emp_shell", () -> Builder.of(EMPProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(16).build("emp_shell")
   );
   public static final RegistryObject<Block> GAS_SHELL_BLOCK = BLOCKS.register(
      "gas_shell", () -> new GasShellBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> GAS_SHELL_ITEM = ITEMS.register(
      "gas_shell", () -> new BlockItem((Block)GAS_SHELL_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<GasShellProjectile>> GAS_SHELL_ENTITY = ENTITIES.register(
      "gas_shell",
      () -> Builder.of(GasShellProjectile::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .fireImmune()
            .updateInterval(1)
            .clientTrackingRange(16)
            .build("gas_shell")
   );
   public static final RegistryObject<Block> ILLUMINATION_SHELL_BLOCK = BLOCKS.register(
      "illumination_shell", () -> new IlluminationShellBlock(Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> ILLUMINATION_SHELL_ITEM = ITEMS.register(
      "illumination_shell", () -> new BlockItem((Block)ILLUMINATION_SHELL_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<IlluminationShellProjectile>> ILLUMINATION_SHELL_ENTITY = ENTITIES.register(
      "illumination_shell",
      () -> Builder.of(IlluminationShellProjectile::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .fireImmune()
            .updateInterval(1)
            .clientTrackingRange(32)
            .build("illumination_shell")
   );
   public static final RegistryObject<Block> RAP_BLOCK = BLOCKS.register(
      "rap_shell", () -> new RAPBlock(Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> RAP_ITEM = ITEMS.register(
      "rap_shell", () -> new RAPBlockItem((Block)RAP_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<RAPProjectile>> RAP_ENTITY = ENTITIES.register(
      "rap_shell", () -> Builder.of(RAPProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(16).build("rap_shell")
   );
   private static Properties navalCannonProps() {
      return Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F)
            .sound(SoundType.NETHERITE_BLOCK).requiresCorrectToolForDrops().noOcclusion();
   }
   public static final RegistryObject<Block> NAVAL_CANNON_BARREL_BLOCK = BLOCKS.register(
      "naval_cannon_barrel", () -> NavalCannonTubeBlock.barrel(navalCannonProps())
   );
   public static final RegistryObject<Item> NAVAL_CANNON_BARREL_ITEM = ITEMS.register(
      "naval_cannon_barrel", () -> new BigCannonBlockItem<>((NavalCannonTubeBlock) NAVAL_CANNON_BARREL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<Block> NAVAL_BUILT_UP_BARREL_BLOCK = BLOCKS.register(
      "naval_built_up_barrel", () -> NavalCannonTubeBlock.builtUpBarrel(navalCannonProps())
   );
   public static final RegistryObject<Item> NAVAL_BUILT_UP_BARREL_ITEM = ITEMS.register(
      "naval_built_up_barrel", () -> new BigCannonBlockItem<>((NavalCannonTubeBlock) NAVAL_BUILT_UP_BARREL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<Block> NAVAL_BUILT_UP_CHAMBER_BLOCK = BLOCKS.register(
      "naval_built_up_chamber", () -> NavalCannonTubeBlock.builtUpChamber(navalCannonProps())
   );
   public static final RegistryObject<Item> NAVAL_BUILT_UP_CHAMBER_ITEM = ITEMS.register(
      "naval_built_up_chamber", () -> new BigCannonBlockItem<>((NavalCannonTubeBlock) NAVAL_BUILT_UP_CHAMBER_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<Block> NAVAL_SCREW_BREECH_BLOCK = BLOCKS.register(
      "naval_screw_breech", () -> new NavalScrewBreechBlock(navalCannonProps())
   );
   public static final RegistryObject<Item> NAVAL_SCREW_BREECH_ITEM = ITEMS.register(
      "naval_screw_breech", () -> new BigCannonBlockItem<>((NavalScrewBreechBlock) NAVAL_SCREW_BREECH_BLOCK.get(), new Item.Properties())
   );
   /** NG-P0/N4：巨炮 3×3 截面不可见占位（新 ID，无物品、无掉落）。 */
   public static final RegistryObject<Block> NAVAL_CANNON_HULL_BLOCK = BLOCKS.register(
      "naval_cannon_hull", () -> new com.yourname.radaraddon.cannon.naval.NavalCannonHullBlock(
            Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F).sound(SoundType.NETHERITE_BLOCK)
                  .noOcclusion().noLootTable().isViewBlocking((st, lv, ps) -> false).isSuffocating((st, lv, ps) -> false))
   );
   public static final RegistryObject<BlockEntityType<BigCannonBlockEntity>> NAVAL_CANNON_BE = BLOCK_ENTITIES.register(
      "naval_cannon",
      () -> {
         BlockEntityType<BigCannonBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<BigCannonBlockEntity> type = BlockEntityType.Builder.<BigCannonBlockEntity>of(
               (pos, state) -> new NavalCannonBlockEntity(box[0], pos, state),
               NAVAL_CANNON_BARREL_BLOCK.get(), NAVAL_BUILT_UP_BARREL_BLOCK.get(), NAVAL_BUILT_UP_CHAMBER_BLOCK.get())
               .build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<BlockEntityType<ScrewBreechBlockEntity>> NAVAL_SCREW_BREECH_BE = BLOCK_ENTITIES.register(
      "naval_screw_breech",
      () -> {
         BlockEntityType<ScrewBreechBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<ScrewBreechBlockEntity> type = BlockEntityType.Builder.<ScrewBreechBlockEntity>of(
               (pos, state) -> new NavalScrewBreechBlockEntity(box[0], pos, state),
               NAVAL_SCREW_BREECH_BLOCK.get()).build(null);
         box[0] = type;
         return type;
      }
   );
   // GRP-1 grapple cannon (docs/ai/tasks/2026-11-17-grp1-grapple-cannon.md 3.2): its own CBC material, block entity
   // types in the box pattern, the hook shell; GrappleMaterial is first touched in these suppliers (review r1 item 21).
   public static final RegistryObject<Block> GRAPPLE_BARREL_BLOCK = BLOCKS.register(
      "grapple_barrel", () -> new com.yourname.radaraddon.grapple.GrappleBarrelBlock(
            Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F).sound(SoundType.NETHERITE_BLOCK).noOcclusion())
   );
   public static final RegistryObject<Item> GRAPPLE_BARREL_ITEM = ITEMS.register(
      "grapple_barrel", () -> new BigCannonBlockItem<>((com.yourname.radaraddon.grapple.GrappleBarrelBlock) GRAPPLE_BARREL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<Block> GRAPPLE_BREECH_BLOCK = BLOCKS.register(
      "grapple_breech", () -> new com.yourname.radaraddon.grapple.GrappleBreechBlock(
            Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F).sound(SoundType.NETHERITE_BLOCK).noOcclusion())
   );
   public static final RegistryObject<Item> GRAPPLE_BREECH_ITEM = ITEMS.register(
      "grapple_breech", () -> new BigCannonBlockItem<>((com.yourname.radaraddon.grapple.GrappleBreechBlock) GRAPPLE_BREECH_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<BigCannonBlockEntity>> GRAPPLE_BARREL_BE = BLOCK_ENTITIES.register(
      "grapple_barrel",
      () -> {
         BlockEntityType<BigCannonBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<BigCannonBlockEntity> type = BlockEntityType.Builder.<BigCannonBlockEntity>of(
               (pos, state) -> new com.yourname.radaraddon.grapple.GrappleBarrelBlockEntity(box[0], pos, state),
               GRAPPLE_BARREL_BLOCK.get()).build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<BlockEntityType<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity>> GRAPPLE_BREECH_BE = BLOCK_ENTITIES.register(
      "grapple_breech",
      () -> {
         BlockEntityType<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity> type =
               BlockEntityType.Builder.<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity>of(
               (pos, state) -> new com.yourname.radaraddon.grapple.GrappleBreechBlockEntity(box[0], pos, state),
               GRAPPLE_BREECH_BLOCK.get()).build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<Block> GRAPPLE_HOOK_BLOCK = BLOCKS.register(
      "grapple_hook", () -> new com.yourname.radaraddon.grapple.GrappleHookBlock(
            Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion())
   );
   public static final RegistryObject<Item> GRAPPLE_HOOK_ITEM = ITEMS.register(
      "grapple_hook", () -> new ProjectileBlockItem(GRAPPLE_HOOK_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<EntityType<com.yourname.radaraddon.grapple.GrappleHookProjectile>> GRAPPLE_HOOK_ENTITY = ENTITIES.register(
      "grapple_hook",
      () -> Builder.of(com.yourname.radaraddon.grapple.GrappleHookProjectile::new, MobCategory.MISC).sized(0.6F, 0.6F).fireImmune()
            .updateInterval(1).clientTrackingRange(32).build("grapple_hook")
   );
   // TKG-1 tank gun (docs/ai/tasks/2026-11-24-tkg1-tank-gun-first-round.md 3.2): its own CBC material (first touched in
   // these suppliers, as GRP-1), barrel + quick-firing breech block entity types in the box pattern, the unitary APFSDS round.
   public static final RegistryObject<Block> TANK_GUN_BARREL_BLOCK = BLOCKS.register(
      "tank_gun_barrel", () -> new com.yourname.radaraddon.tankgun.TankGunBarrelBlock(
            Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F).sound(SoundType.NETHERITE_BLOCK).noOcclusion())
   );
   public static final RegistryObject<Item> TANK_GUN_BARREL_ITEM = ITEMS.register(
      "tank_gun_barrel", () -> new BigCannonBlockItem<>((com.yourname.radaraddon.tankgun.TankGunBarrelBlock) TANK_GUN_BARREL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<Block> TANK_GUN_BREECH_BLOCK = BLOCKS.register(
      "tank_gun_breech", () -> new com.yourname.radaraddon.tankgun.TankGunBreechBlock(
            Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F).sound(SoundType.NETHERITE_BLOCK).noOcclusion())
   );
   public static final RegistryObject<Item> TANK_GUN_BREECH_ITEM = ITEMS.register(
      "tank_gun_breech", () -> new BigCannonBlockItem<>((com.yourname.radaraddon.tankgun.TankGunBreechBlock) TANK_GUN_BREECH_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<BigCannonBlockEntity>> TANK_GUN_BARREL_BE = BLOCK_ENTITIES.register(
      "tank_gun_barrel",
      () -> {
         BlockEntityType<BigCannonBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<BigCannonBlockEntity> type = BlockEntityType.Builder.<BigCannonBlockEntity>of(
               (pos, state) -> new com.yourname.radaraddon.tankgun.TankGunBarrelBlockEntity(box[0], pos, state),
               TANK_GUN_BARREL_BLOCK.get()).build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<BlockEntityType<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity>> TANK_GUN_BREECH_BE = BLOCK_ENTITIES.register(
      "tank_gun_breech",
      () -> {
         BlockEntityType<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity> type =
               BlockEntityType.Builder.<rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity>of(
               (pos, state) -> new com.yourname.radaraddon.tankgun.TankGunBreechBlockEntity(box[0], pos, state),
               TANK_GUN_BREECH_BLOCK.get()).build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<Block> TANK_APFSDS_BLOCK = BLOCKS.register(
      "tank_apfsds_round", () -> new com.yourname.radaraddon.tankgun.TankApfsdsBlock(
            Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0F).sound(SoundType.METAL).noOcclusion())
   );
   public static final RegistryObject<Item> TANK_APFSDS_ITEM = ITEMS.register(
      "tank_apfsds_round", () -> new ProjectileBlockItem(TANK_APFSDS_BLOCK.get(), new Item.Properties())
   );
   // as CBC's own shells (CBCEntityTypes.cannonProperties): 0.8 box, every tick, no vanilla velocity packets (TK-017:
   // they clamp each axis to 3.9 blocks a tick; CBC sends the exact motion itself)
   public static final RegistryObject<EntityType<com.yourname.radaraddon.tankgun.TankApfsdsProjectile>> TANK_APFSDS_ENTITY = ENTITIES.register(
      "tank_apfsds_round",
      () -> Builder.<com.yourname.radaraddon.tankgun.TankApfsdsProjectile>of(com.yourname.radaraddon.tankgun.TankApfsdsProjectile::new, MobCategory.MISC)
            .sized(0.8F, 0.8F).fireImmune().updateInterval(1).setShouldReceiveVelocityUpdates(false).clientTrackingRange(16)
            .build("tank_apfsds_round")
   );
   public static final RegistryObject<Block> NAVAL_AP_SHELL_BLOCK = BLOCKS.register(
      "naval_ap_shell", () -> new NavalApShellBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> NAVAL_AP_SHELL_ITEM = ITEMS.register(
      "naval_ap_shell", () -> new FuzedProjectileBlockItem(NAVAL_AP_SHELL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<EntityType<NavalApShellProjectile>> NAVAL_AP_SHELL_ENTITY = ENTITIES.register(
      "naval_ap_shell",
      () -> Builder.of(NavalApShellProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(32).build("naval_ap_shell")
   );
   public static final RegistryObject<Block> NAVAL_HE_SHELL_BLOCK = BLOCKS.register(
      "naval_he_shell", () -> new NavalHeShellBlock(Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> NAVAL_HE_SHELL_ITEM = ITEMS.register(
      "naval_he_shell", () -> new FuzedProjectileBlockItem(NAVAL_HE_SHELL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<EntityType<NavalHeShellProjectile>> NAVAL_HE_SHELL_ENTITY = ENTITIES.register(
      "naval_he_shell",
      () -> Builder.of(NavalHeShellProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(32).build("naval_he_shell")
   );
   public static final RegistryObject<Block> NAVAL_NUKE_SHELL_BLOCK = BLOCKS.register(
      "naval_nuke_shell", () -> new NavalNukeShellBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> NAVAL_NUKE_SHELL_ITEM = ITEMS.register(
      "naval_nuke_shell", () -> new FuzedProjectileBlockItem(NAVAL_NUKE_SHELL_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<EntityType<NavalNukeShellProjectile>> NAVAL_NUKE_SHELL_ENTITY = ENTITIES.register(
      "naval_nuke_shell",
      () -> Builder.of(NavalNukeShellProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(32).build("naval_nuke_shell")
   );
   public static final RegistryObject<BlockEntityType<NavalFuzedBlockEntity>> NAVAL_FUZED_SHELL_BE = BLOCK_ENTITIES.register(
      "naval_fuzed_shell",
      () -> {
         BlockEntityType<NavalFuzedBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<NavalFuzedBlockEntity> type = BlockEntityType.Builder.<NavalFuzedBlockEntity>of(
               (pos, state) -> new NavalFuzedBlockEntity(box[0], pos, state),
               NAVAL_AP_SHELL_BLOCK.get(), NAVAL_HE_SHELL_BLOCK.get(), NAVAL_NUKE_SHELL_BLOCK.get())
               .build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<Block> NAVAL_AP_SHOT_BLOCK = BLOCKS.register(
      "naval_ap_shot", () -> new NavalApShotBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> NAVAL_AP_SHOT_ITEM = ITEMS.register(
      "naval_ap_shot", () -> new ProjectileBlockItem(NAVAL_AP_SHOT_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<EntityType<NavalApShotProjectile>> NAVAL_AP_SHOT_ENTITY = ENTITIES.register(
      "naval_ap_shot",
      () -> Builder.of(NavalApShotProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(32).build("naval_ap_shot")
   );
   public static final RegistryObject<Block> NAVAL_LANDING_POD_BLOCK = BLOCKS.register(
      "naval_landing_pod", () -> new NavalLandingPodBlock(Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(2.0F).sound(SoundType.METAL)
            .noOcclusion().isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false))
   );
   public static final RegistryObject<Item> NAVAL_LANDING_POD_ITEM = ITEMS.register(
      "naval_landing_pod", () -> new ProjectileBlockItem(NAVAL_LANDING_POD_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<EntityType<NavalLandingPodProjectile>> NAVAL_LANDING_POD_ENTITY = ENTITIES.register(
      "naval_landing_pod",
      () -> Builder.of(NavalLandingPodProjectile::new, MobCategory.MISC).sized(0.8F, 0.8F).fireImmune().updateInterval(1).clientTrackingRange(32).build("naval_landing_pod")
   );
   public static final RegistryObject<BlockEntityType<NavalLandingPodBlockEntity>> NAVAL_LANDING_POD_BE = BLOCK_ENTITIES.register(
      "naval_landing_pod",
      () -> {
         BlockEntityType<NavalLandingPodBlockEntity>[] box = new BlockEntityType[1];
         BlockEntityType<NavalLandingPodBlockEntity> type = BlockEntityType.Builder.<NavalLandingPodBlockEntity>of(
               (pos, state) -> new NavalLandingPodBlockEntity(box[0], pos, state),
               NAVAL_LANDING_POD_BLOCK.get()).build(null);
         box[0] = type;
         return type;
      }
   );
   public static final RegistryObject<Block> NAVAL_POWDER_CHARGE_BLOCK = BLOCKS.register(
      "naval_powder_charge", () -> new NavalPowderChargeBlock(Properties.of().mapColor(MapColor.COLOR_BROWN).strength(0.5F).sound(SoundType.WOOL))
   );
   public static final RegistryObject<Item> NAVAL_POWDER_CHARGE_ITEM = ITEMS.register(
      "naval_powder_charge", () -> new PowderChargeItem(NAVAL_POWDER_CHARGE_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<Block> ROCKET_RACK_BLOCK = BLOCKS.register(
      "rocket_rack", () -> new RocketRackBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> ROCKET_RACK_ITEM = ITEMS.register(
      "rocket_rack", () -> new RocketRackBlockItem((Block)ROCKET_RACK_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<RocketRackBlockEntity>> ROCKET_RACK_ENTITY = BLOCK_ENTITIES.register(
      "rocket_rack",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(RocketRackBlockEntity::new, new Block[]{(Block)ROCKET_RACK_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<Block> ROCKET_THRUSTER_BLOCK = BLOCKS.register(
      "rocket_thruster", () -> new RocketThrusterBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> ROCKET_THRUSTER_ITEM = ITEMS.register(
      "rocket_thruster", () -> new BlockItem((Block)ROCKET_THRUSTER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ROCKET_FUEL_TANK_BLOCK = BLOCKS.register(
      "rocket_fuel_tank", () -> new RocketFuelTankBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> ROCKET_FUEL_TANK_ITEM = ITEMS.register(
      "rocket_fuel_tank", () -> new BlockItem((Block)ROCKET_FUEL_TANK_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ROCKET_WARHEAD_BLOCK = BLOCKS.register(
      "rocket_warhead", () -> new RocketWarheadBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.METAL))
   );
   public static final RegistryObject<Item> ROCKET_WARHEAD_ITEM = ITEMS.register(
      "rocket_warhead", () -> new BlockItem((Block)ROCKET_WARHEAD_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> HEAVY_ROCKET_ITEM = ITEMS.register(
      "heavy_rocket", () -> new HeavyRocketItem(new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<EntityType<HeavyRocketProjectile>> HEAVY_ROCKET_ENTITY = ENTITIES.register(
      "heavy_rocket",
      () -> Builder.of(HeavyRocketProjectile::new, MobCategory.MISC).sized(0.6F, 2.4F).fireImmune().updateInterval(1).clientTrackingRange(16).build("heavy_rocket")
   );
   public static final RegistryObject<Block> ORDINANCE_CORE = BLOCKS.register("ordinance_core", OrdinanceCoreBlock::new);
   public static final RegistryObject<Item> ORDINANCE_CORE_ITEM = ITEMS.register(
      "ordinance_core", () -> new BlockItem((Block)ORDINANCE_CORE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<OrdinanceCoreBlockEntity>> ORDINANCE_CORE_BE = BLOCK_ENTITIES.register(
      "ordinance_core",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               OrdinanceCoreBlockEntity::new, ordinanceSeekerBlocks()
            )
            .build(null)
   );
   public static final RegistryObject<Block> ORDINANCE_HEAVY_WARHEAD = BLOCKS.register(
      "ordinance_heavy_warhead", () -> new OrdinancePartBlock(OrdinanceKind.NOSE)
   );
   public static final RegistryObject<Item> ORDINANCE_HEAVY_WARHEAD_ITEM = ITEMS.register(
      "ordinance_heavy_warhead", () -> new BlockItem((Block)ORDINANCE_HEAVY_WARHEAD.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_INLINE_WARHEAD = BLOCKS.register(
      "ordinance_inline_warhead", OrdinanceTankBlock::new
   );
   public static final RegistryObject<Item> ORDINANCE_INLINE_WARHEAD_ITEM = ITEMS.register(
      "ordinance_inline_warhead", () -> new BlockItem((Block)ORDINANCE_INLINE_WARHEAD.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<OrdinanceTankBlockEntity>> ORDINANCE_TANK_BE = BLOCK_ENTITIES.register(
      "ordinance_tank",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               OrdinanceTankBlockEntity::new, new Block[]{(Block)ORDINANCE_INLINE_WARHEAD.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> ORDINANCE_THRUSTER = BLOCKS.register(
      "ordinance_thruster", OrdinanceThrusterBlock::new
   );
   public static final RegistryObject<Item> ORDINANCE_THRUSTER_ITEM = ITEMS.register(
      "ordinance_thruster", () -> new BlockItem((Block)ORDINANCE_THRUSTER.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<OrdinanceEngineBlockEntity>> ORDINANCE_ENGINE_BE = BLOCK_ENTITIES.register(
      "ordinance_engine",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               OrdinanceEngineBlockEntity::new, new Block[]{(Block)ORDINANCE_THRUSTER.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> ORDINANCE_WARHEAD_AP = BLOCKS.register(
      "ordinance_warhead_ap", () -> new OrdinancePartBlock(OrdinanceKind.NOSE_AP)
   );
   public static final RegistryObject<Item> ORDINANCE_WARHEAD_AP_ITEM = ITEMS.register(
      "ordinance_warhead_ap", () -> new BlockItem((Block)ORDINANCE_WARHEAD_AP.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_WARHEAD_GAS = BLOCKS.register(
      "ordinance_warhead_gas", () -> new OrdinancePartBlock(OrdinanceKind.NOSE_GAS)
   );
   public static final RegistryObject<Item> ORDINANCE_WARHEAD_GAS_ITEM = ITEMS.register(
      "ordinance_warhead_gas", () -> new BlockItem((Block)ORDINANCE_WARHEAD_GAS.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_WARHEAD_NUKE = BLOCKS.register(
      "ordinance_warhead_nuke", () -> new OrdinancePartBlock(OrdinanceKind.NOSE_NUKE)
   );
   public static final RegistryObject<Item> ORDINANCE_WARHEAD_NUKE_ITEM = ITEMS.register(
      "ordinance_warhead_nuke", () -> new BlockItem((Block)ORDINANCE_WARHEAD_NUKE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_WARHEAD_CLUSTER = BLOCKS.register(
      "ordinance_warhead_cluster", () -> new OrdinancePartBlock(OrdinanceKind.NOSE_CLUSTER)
   );
   public static final RegistryObject<Item> ORDINANCE_WARHEAD_CLUSTER_ITEM = ITEMS.register(
      "ordinance_warhead_cluster", () -> new BlockItem((Block)ORDINANCE_WARHEAD_CLUSTER.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_WARHEAD_NAPALM = BLOCKS.register(
      "ordinance_warhead_napalm", () -> new OrdinancePartBlock(OrdinanceKind.NOSE_NAPALM)
   );
   public static final RegistryObject<Item> ORDINANCE_WARHEAD_NAPALM_ITEM = ITEMS.register(
      "ordinance_warhead_napalm", () -> new BlockItem((Block)ORDINANCE_WARHEAD_NAPALM.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_GUIDE_SARH = BLOCKS.register(
      "ordinance_guide_sarh", () -> new OrdinanceSeekerBlock(OrdinanceKind.GUIDE_SARH)
   );
   public static final RegistryObject<Item> ORDINANCE_GUIDE_SARH_ITEM = ITEMS.register(
      "ordinance_guide_sarh", () -> new BlockItem((Block)ORDINANCE_GUIDE_SARH.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_GUIDE_ARH = BLOCKS.register(
      "ordinance_guide_arh", () -> new OrdinanceSeekerBlock(OrdinanceKind.GUIDE_ARH)
   );
   public static final RegistryObject<Item> ORDINANCE_GUIDE_ARH_ITEM = ITEMS.register(
      "ordinance_guide_arh", () -> new BlockItem((Block)ORDINANCE_GUIDE_ARH.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_GUIDE_LASER = BLOCKS.register(
      "ordinance_guide_laser", () -> new OrdinanceSeekerBlock(OrdinanceKind.GUIDE_LASER)
   );
   public static final RegistryObject<Item> ORDINANCE_GUIDE_LASER_ITEM = ITEMS.register(
      "ordinance_guide_laser", () -> new BlockItem((Block)ORDINANCE_GUIDE_LASER.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_ECM = BLOCKS.register(
      "ordinance_ecm", () -> new OrdinanceSeekerBlock(OrdinanceKind.ECM)
   );
   public static final RegistryObject<Item> ORDINANCE_ECM_ITEM = ITEMS.register(
      "ordinance_ecm", () -> new BlockItem((Block)ORDINANCE_ECM.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_CHARGE = BLOCKS.register(
      "ordinance_charge", () -> new OrdinancePartBlock(OrdinanceKind.FILLER)
   );
   public static final RegistryObject<Item> ORDINANCE_CHARGE_ITEM = ITEMS.register(
      "ordinance_charge", () -> new BlockItem((Block)ORDINANCE_CHARGE.get(), new net.minecraft.world.item.Item.Properties())
   );

   /** 药心=主动制导；半主动/主动/激光/对抗各自成弹。运行时再取，避免静态向前引用。 */
   private static Block[] ordinanceSeekerBlocks() {
      return new Block[]{
            (Block)ORDINANCE_CORE.get(),
            (Block)ORDINANCE_GUIDE_SARH.get(),
            (Block)ORDINANCE_GUIDE_ARH.get(),
            (Block)ORDINANCE_GUIDE_LASER.get(),
            (Block)ORDINANCE_ECM.get()
      };
   }
   public static final RegistryObject<Block> ORDINANCE_RAIL = BLOCKS.register("ordinance_rail", OrdinanceRailBlock::new);
   public static final RegistryObject<Item> ORDINANCE_RAIL_ITEM = ITEMS.register(
      "ordinance_rail", () -> new BlockItem((Block)ORDINANCE_RAIL.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_BALLISTIC_PYLON = BLOCKS.register(
      "ordinance_ballistic_pylon", () -> new OrdinanceBallisticPylonBlock(false)
   );
   public static final RegistryObject<Item> ORDINANCE_BALLISTIC_PYLON_ITEM = ITEMS.register(
      "ordinance_ballistic_pylon", () -> new BlockItem((Block)ORDINANCE_BALLISTIC_PYLON.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_BALLISTIC_PYLON_TAIL = BLOCKS.register(
      "ordinance_ballistic_pylon_tail", () -> new OrdinanceBallisticPylonBlock(true)
   );
   public static final RegistryObject<Item> ORDINANCE_BALLISTIC_PYLON_TAIL_ITEM = ITEMS.register(
      "ordinance_ballistic_pylon_tail", () -> new BlockItem((Block)ORDINANCE_BALLISTIC_PYLON_TAIL.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ORDINANCE_TEL = BLOCKS.register("ordinance_tel", OrdinanceTelBlock::new);
   public static final RegistryObject<Item> ORDINANCE_TEL_ITEM = ITEMS.register(
      "ordinance_tel", () -> new BlockItem((Block)ORDINANCE_TEL.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<OrdinanceTelBlockEntity>> ORDINANCE_TEL_BE = BLOCK_ENTITIES.register(
      "ordinance_tel",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               OrdinanceTelBlockEntity::new, new Block[]{(Block)ORDINANCE_TEL.get()}
            )
            .build(null)
   );
   /** PL-011 (11-03): telescopic steel boom; a row of N extends to 2N as a linear level of the turret tree. */
   public static final RegistryObject<Block> TELESCOPIC_BOOM = BLOCKS.register(
      "telescopic_boom", com.yourname.radaraddon.crane.TelescopicBoomBlock::new
   );
   public static final RegistryObject<Item> TELESCOPIC_BOOM_ITEM = ITEMS.register(
      "telescopic_boom", () -> new BlockItem((Block)TELESCOPIC_BOOM.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** PL-011 (11-03): crane boom head (吊臂头) - the boom's front block, also a cable sheave. */
   public static final RegistryObject<Block> CRANE_BOOM_HEAD = BLOCKS.register(
      "crane_boom_head", com.yourname.radaraddon.crane.CraneBoomHeadBlock::new
   );
   public static final RegistryObject<Item> CRANE_BOOM_HEAD_ITEM = ITEMS.register(
      "crane_boom_head", () -> new BlockItem((Block)CRANE_BOOM_HEAD.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** BOOM-3 (11-03): crane hook (吊钩) - hung plumb under a boom head on the hoist rope as its own level. */
   public static final RegistryObject<Block> CRANE_HOOK = BLOCKS.register(
      "crane_hook", com.yourname.radaraddon.crane.CraneHookBlock::new
   );
   public static final RegistryObject<Item> CRANE_HOOK_ITEM = ITEMS.register(
      "crane_hook", () -> new BlockItem((Block)CRANE_HOOK.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** PL-011 (11-03): crane cable sheave (拉索滑轮) - mast top / boom front; cables link themselves in a structure. */
   public static final RegistryObject<Block> CRANE_CABLE_SHEAVE = BLOCKS.register(
      "crane_cable_sheave", com.yourname.radaraddon.crane.CraneCableSheaveBlock::new
   );
   public static final RegistryObject<Item> CRANE_CABLE_SHEAVE_ITEM = ITEMS.register(
      "crane_cable_sheave", () -> new BlockItem((Block)CRANE_CABLE_SHEAVE.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** PL-011 (11-03): boom luff hinge (变幅铰座) - raises / lowers a boom as a turning level that the aim never drives. */
   public static final RegistryObject<Block> BOOM_LUFF_HINGE = BLOCKS.register(
      "boom_luff_hinge", com.yourname.radaraddon.crane.BoomLuffHingeBlock::new
   );
   public static final RegistryObject<Item> BOOM_LUFF_HINGE_ITEM = ITEMS.register(
      "boom_luff_hinge", () -> new BlockItem((Block)BOOM_LUFF_HINGE.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** Same settings holder as the boom (TelTarget / TelSlew / TelMin / TelMax), its own type. */
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.crane.TelescopicBoomBlockEntity>> BOOM_LUFF_HINGE_BE = BLOCK_ENTITIES.register(
      "boom_luff_hinge",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.crane.TelescopicBoomBlockEntity(RadarAddonMod.BOOM_LUFF_HINGE_BE.get(), pos, state),
               new Block[]{(Block)BOOM_LUFF_HINGE.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.crane.TelescopicBoomBlockEntity>> TELESCOPIC_BOOM_BE = BLOCK_ENTITIES.register(
      "telescopic_boom",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.crane.TelescopicBoomBlockEntity(RadarAddonMod.TELESCOPIC_BOOM_BE.get(), pos, state),
               new Block[]{(Block)TELESCOPIC_BOOM.get()}
            )
            .build(null)
   );
   /** KD-1 (11-03): turret drive (传动控制座) - Create rotation drives one channel of a turret tree (luff/boom/hook/turret). */
   public static final RegistryObject<Block> CRANE_DRIVE = BLOCKS.register(
      "crane_drive", com.yourname.radaraddon.crane.CraneDriveBlock::new
   );
   public static final RegistryObject<Item> CRANE_DRIVE_ITEM = ITEMS.register(
      "crane_drive", () -> new BlockItem((Block)CRANE_DRIVE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.crane.CraneDriveBlockEntity>> CRANE_DRIVE_BE = BLOCK_ENTITIES.register(
      "crane_drive",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.crane.CraneDriveBlockEntity(RadarAddonMod.CRANE_DRIVE_BE.get(), pos, state),
               new Block[]{(Block)CRANE_DRIVE.get()}
            )
            .build(null)
   );
   /** RIG-1 (PL-013 flat crane): crane base (吊机回转座) - assembles a freely built crane into parts. */
   public static final RegistryObject<Block> CRANE_BASE = BLOCKS.register(
      "crane_base", com.yourname.radaraddon.crane.rig.CraneBaseBlock::new
   );
   public static final RegistryObject<Item> CRANE_BASE_ITEM = ITEMS.register(
      "crane_base", () -> new BlockItem((Block)CRANE_BASE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity>> CRANE_BASE_BE = BLOCK_ENTITIES.register(
      "crane_base",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity(RadarAddonMod.CRANE_BASE_BE.get(), pos, state),
               new Block[]{(Block)CRANE_BASE.get()}
            )
            .build(null)
   );
   /** GAN-1 (PL-015 gantry crane): trolley block (龙门吊小车座) - a trolley joint of the flat crane, no block entity. */
   public static final RegistryObject<Block> CRANE_TROLLEY = BLOCKS.register(
      "crane_trolley", com.yourname.radaraddon.crane.rig.CraneTrolleyBlock::new
   );
   public static final RegistryObject<Item> CRANE_TROLLEY_ITEM = ITEMS.register(
      "crane_trolley", () -> new BlockItem((Block)CRANE_TROLLEY.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** GAN-2 (PL-015 gantry crane): gantry base (龙门吊行走座) - the crane base's block entity, its root travels along the rail. */
   public static final RegistryObject<Block> CRANE_GANTRY_BASE = BLOCKS.register(
      "crane_gantry_base", com.yourname.radaraddon.crane.rig.CraneGantryBaseBlock::new
   );
   public static final RegistryObject<Item> CRANE_GANTRY_BASE_ITEM = ITEMS.register(
      "crane_gantry_base", () -> new BlockItem((Block)CRANE_GANTRY_BASE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity>> CRANE_GANTRY_BASE_BE = BLOCK_ENTITIES.register(
      "crane_gantry_base",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity(RadarAddonMod.CRANE_GANTRY_BASE_BE.get(), pos, state),
               new Block[]{(Block)CRANE_GANTRY_BASE.get()}
            )
            .build(null)
   );
   /** GAN-2: heavy rail (龙门吊重轨) - a gantry travels along a line of it. */
   public static final RegistryObject<Block> CRANE_RAIL = BLOCKS.register(
      "crane_rail", com.yourname.radaraddon.crane.rig.CraneRailBlock::new
   );
   public static final RegistryObject<Item> CRANE_RAIL_ITEM = ITEMS.register(
      "crane_rail", () -> new BlockItem((Block)CRANE_RAIL.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** GAN-A v3: travel bogie (龙门吊行走台车) - the wheeled foot of a gantry leg on the rail; looks only, no logic. */
   public static final RegistryObject<Block> CRANE_GANTRY_BOGIE = BLOCKS.register(
      "crane_gantry_bogie", com.yourname.radaraddon.crane.rig.CraneBogieBlock::new
   );
   public static final RegistryObject<Item> CRANE_GANTRY_BOGIE_ITEM = ITEMS.register(
      "crane_gantry_bogie", () -> new BlockItem((Block)CRANE_GANTRY_BOGIE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<MenuType<OrdinanceTankMenu>> ORDINANCE_TANK_MENU = MENUS.register(
      "ordinance_tank", () -> IForgeMenuType.create((windowId, inv, data) -> new OrdinanceTankMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<MenuType<OrdinanceEngineMenu>> ORDINANCE_ENGINE_MENU = MENUS.register(
      "ordinance_engine", () -> IForgeMenuType.create((windowId, inv, data) -> new OrdinanceEngineMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<MenuType<OrdinanceTelMenu>> ORDINANCE_TEL_MENU = MENUS.register(
      "ordinance_tel", () -> IForgeMenuType.create((windowId, inv, data) -> {
         net.minecraft.core.BlockPos pos = data.readBlockPos();
         net.minecraft.core.BlockPos nest = null;
         if (data.readableBytes() > 0 && data.readBoolean()) {
            nest = data.readBlockPos();
         }
         return new OrdinanceTelMenu(windowId, inv, pos, nest);
      })
   );
   public static final RegistryObject<MenuType<com.yourname.radaraddon.menu.ShipCoreMenu>> SHIP_AI_CORE_MENU = MENUS.register(
      "ship_ai_core", () -> IForgeMenuType.create((windowId, inv, data) -> new com.yourname.radaraddon.menu.ShipCoreMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<EntityType<OrdinanceMissileEntity>> ORDINANCE_MISSILE = ENTITIES.register(
      "ordinance_missile",
      () -> Builder.<OrdinanceMissileEntity>of(OrdinanceMissileEntity::new, MobCategory.MISC)
            .sized(0.8F, 0.8F)
            .fireImmune()
            .setShouldReceiveVelocityUpdates(true)
            .setTrackingRange(512)
            .setUpdateInterval(1)
            .setCustomClientFactory((pkt, level) -> new OrdinanceMissileEntity(pkt, level))
            .clientTrackingRange(512)
            .updateInterval(1)
            .build("ordinance_missile")
   );
   public static final RegistryObject<EntityType<LoyalWingmanEntity>> LOYAL_WINGMAN = ENTITIES.register(
      "loyal_wingman",
      () -> Builder.<LoyalWingmanEntity>of(LoyalWingmanEntity::new, MobCategory.MISC)
            .sized(1.0F, 1.0F)
            .fireImmune()
            .setShouldReceiveVelocityUpdates(true)
            .setTrackingRange(256)
            .setUpdateInterval(1)
            .setCustomClientFactory((pkt, level) -> new LoyalWingmanEntity(pkt, level))
            .clientTrackingRange(256)
            .updateInterval(1)
            .build("loyal_wingman")
   );
   /** RIG-0 (PL-013 flat crane): a crane part in any orientation, posed by its owner every tick. */
   public static final RegistryObject<EntityType<com.yourname.radaraddon.crane.rig.CranePartEntity>> CRANE_PART = ENTITIES.register(
      "crane_part",
      () -> Builder.<com.yourname.radaraddon.crane.rig.CranePartEntity>of(com.yourname.radaraddon.crane.rig.CranePartEntity::new, MobCategory.MISC)
            .sized(1.0F, 1.0F)
            .fireImmune()
            .setShouldReceiveVelocityUpdates(false)
            .setTrackingRange(160)
            .setUpdateInterval(20)
            .setCustomClientFactory((pkt, level) -> new com.yourname.radaraddon.crane.rig.CranePartEntity(pkt, level))
            .clientTrackingRange(160)
            .updateInterval(20)
            .build("crane_part")
   );
   /** CVBG-RAIL-1: slide rail (滑轨) - a VS ship's slide rail installs onto a ground line of them as a Create structure. */
   public static final RegistryObject<Block> SLIDE_RAIL = BLOCKS.register(
      "slide_rail", com.yourname.radaraddon.transition.rail.SlideRailBlock::new
   );
   public static final RegistryObject<Item> SLIDE_RAIL_ITEM = ITEMS.register(
      "slide_rail", () -> new BlockItem((Block)SLIDE_RAIL.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** CVBG-RAIL-1: drive slide rail (驱动滑轨) - a slide rail whose touching shaft sets the carriage's speed. */
   public static final RegistryObject<Block> SLIDE_RAIL_DRIVE = BLOCKS.register(
      "slide_rail_drive", com.yourname.radaraddon.transition.rail.SlideRailDriveBlock::new
   );
   public static final RegistryObject<Item> SLIDE_RAIL_DRIVE_ITEM = ITEMS.register(
      "slide_rail_drive", () -> new BlockItem((Block)SLIDE_RAIL_DRIVE.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** CVBG-RAIL-1: a ship riding a slide rail as a Create structure; poses itself every tick from its synced state. */
   public static final RegistryObject<EntityType<com.yourname.radaraddon.transition.rail.RailCarriageEntity>> RAIL_CARRIAGE = ENTITIES.register(
      "rail_carriage",
      () -> Builder.<com.yourname.radaraddon.transition.rail.RailCarriageEntity>of(com.yourname.radaraddon.transition.rail.RailCarriageEntity::new, MobCategory.MISC)
            .sized(1.0F, 1.0F)
            .fireImmune()
            .setShouldReceiveVelocityUpdates(false)
            .setTrackingRange(160)
            .setUpdateInterval(1)
            .setCustomClientFactory((pkt, level) -> new com.yourname.radaraddon.transition.rail.RailCarriageEntity(pkt, level))
            .clientTrackingRange(160)
            .updateInterval(1)
            .build("rail_carriage")
   );
   public static final RegistryObject<Block> AIRBORNE_RADAR_BLOCK = BLOCKS.register(
      "airborne_radar", () -> new AirborneRadarBlock(Properties.of().mapColor(MapColor.COLOR_BLUE).strength(2.0F).sound(SoundType.METAL)
              .noOcclusion().isRedstoneConductor((s, g, p) -> false).isSuffocating((s, g, p) -> false)
              .isViewBlocking((s, g, p) -> false).lightLevel(s -> s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED) ? 8 : 0))
   );
   public static final RegistryObject<Item> AIRBORNE_RADAR_ITEM = ITEMS.register(
      "airborne_radar", () -> new BlockItem((Block)AIRBORNE_RADAR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirborneRadarBlockEntity>> AIRBORNE_RADAR_ENTITY = BLOCK_ENTITIES.register(
      "airborne_radar",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirborneRadarBlockEntity::new, new Block[]{(Block)AIRBORNE_RADAR_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<AirborneRadarMenu>> AIRBORNE_RADAR_MENU = MENUS.register(
      "airborne_radar", () -> IForgeMenuType.create((windowId, inv, data) -> new AirborneRadarMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> AIRBORNE_FCR_BLOCK = BLOCKS.register(
      "airborne_fcr", () -> new AirborneFcrBlock(Properties.of().mapColor(MapColor.COLOR_BLUE).strength(2.0F).sound(SoundType.METAL)
              .noOcclusion().isRedstoneConductor((s, g, p) -> false).isSuffocating((s, g, p) -> false)
              .isViewBlocking((s, g, p) -> false).lightLevel(s -> s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED) ? 8 : 0))
   );
   public static final RegistryObject<Item> AIRBORNE_FCR_ITEM = ITEMS.register(
      "airborne_fcr", () -> new BlockItem((Block)AIRBORNE_FCR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirborneFcrBlockEntity>> AIRBORNE_FCR_ENTITY = BLOCK_ENTITIES.register(
      "airborne_fcr",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirborneFcrBlockEntity::new, new Block[]{(Block)AIRBORNE_FCR_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<AirborneFcrMenu>> AIRBORNE_FCR_MENU = MENUS.register(
      "airborne_fcr", () -> IForgeMenuType.create((windowId, inv, data) -> new AirborneFcrMenu(windowId, data.readBlockPos()))
   );
   // VW-0 标准车轮（ID 不变）：VS 物理线程悬挂 + 轮胎；VW-1 起为 Create 动能方块（转速驱动、红石刹车/转向），见 docs/ai/tasks/2026-10-26-landing-gear.md
   public static final RegistryObject<Block> STANDARD_WHEEL_BLOCK = BLOCKS.register(
      "standard_wheel", () -> new com.yourname.radaraddon.vehicle.wheel.StandardWheelBlock(
         Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.0F).sound(SoundType.METAL).noOcclusion()
      )
   );
   public static final RegistryObject<Item> STANDARD_WHEEL_ITEM = ITEMS.register(
      "standard_wheel", () -> new BlockItem((Block)STANDARD_WHEEL_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.StandardWheelBlockEntity>> STANDARD_WHEEL_BE = BLOCK_ENTITIES.register(
      "standard_wheel",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.wheel.StandardWheelBlockEntity::new, new Block[]{(Block)STANDARD_WHEEL_BLOCK.get()}
            )
            .build(null)
   );
   // VW-1 起落架（新增 ID）：前/主/尾三种方块共用一个方块实体；Create 动能方块，见 docs/ai/tasks/2026-10-26-landing-gear.md
   public static final RegistryObject<Block> LANDING_GEAR_NOSE_BLOCK = BLOCKS.register(
      "landing_gear_nose", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.NOSE_GEAR
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_MAIN_BLOCK = BLOCKS.register(
      "landing_gear_main", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.MAIN_GEAR
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_TAIL_BLOCK = BLOCKS.register(
      "landing_gear_tail", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TAIL_WHEEL
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_FLAT_BLOCK = BLOCKS.register(
      "landing_gear_flat", () -> new com.yourname.radaraddon.vehicle.wheel.FlatLandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion()
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_TANDEM_BLOCK = BLOCKS.register(
      "landing_gear_tandem", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.5F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TANDEM_GEAR
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_POD_BLOCK = BLOCKS.register(
      "landing_gear_pod", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.5F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.POD_GEAR
      )
   );
   // VW-2 大轮起落架三件套（新增 ID）：摇臂减震、向前半埋收起；见 docs/ai/tasks/2026-10-27-big-wheel-gear.md
   public static final RegistryObject<Block> LANDING_GEAR_NOSE_BIG_BLOCK = BLOCKS.register(
      "landing_gear_nose_big", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.NOSE_BIG
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_MAIN_BIG_BLOCK = BLOCKS.register(
      "landing_gear_main_big", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.MAIN_BIG
      )
   );
   public static final RegistryObject<Block> LANDING_GEAR_TAIL_BIG_BLOCK = BLOCKS.register(
      "landing_gear_tail_big", () -> new com.yourname.radaraddon.vehicle.wheel.LandingGearBlock(
         Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TAIL_BIG
      )
   );
   public static final RegistryObject<Item> LANDING_GEAR_NOSE_ITEM = ITEMS.register(
      "landing_gear_nose", () -> new BlockItem((Block)LANDING_GEAR_NOSE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_MAIN_ITEM = ITEMS.register(
      "landing_gear_main", () -> new BlockItem((Block)LANDING_GEAR_MAIN_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_TAIL_ITEM = ITEMS.register(
      "landing_gear_tail", () -> new BlockItem((Block)LANDING_GEAR_TAIL_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_FLAT_ITEM = ITEMS.register(
      "landing_gear_flat", () -> new BlockItem((Block)LANDING_GEAR_FLAT_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_TANDEM_ITEM = ITEMS.register(
      "landing_gear_tandem", () -> new BlockItem((Block)LANDING_GEAR_TANDEM_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_POD_ITEM = ITEMS.register(
      "landing_gear_pod", () -> new BlockItem((Block)LANDING_GEAR_POD_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_NOSE_BIG_ITEM = ITEMS.register(
      "landing_gear_nose_big", () -> new BlockItem((Block)LANDING_GEAR_NOSE_BIG_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_MAIN_BIG_ITEM = ITEMS.register(
      "landing_gear_main_big", () -> new BlockItem((Block)LANDING_GEAR_MAIN_BIG_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_GEAR_TAIL_BIG_ITEM = ITEMS.register(
      "landing_gear_tail_big", () -> new BlockItem((Block)LANDING_GEAR_TAIL_BIG_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.LandingGearBlockEntity>> LANDING_GEAR_BE = BLOCK_ENTITIES.register(
      "landing_gear",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.wheel.LandingGearBlockEntity::new,
               new Block[]{(Block)LANDING_GEAR_NOSE_BLOCK.get(), (Block)LANDING_GEAR_MAIN_BLOCK.get(), (Block)LANDING_GEAR_TAIL_BLOCK.get(),
                  (Block)LANDING_GEAR_FLAT_BLOCK.get(), (Block)LANDING_GEAR_TANDEM_BLOCK.get(), (Block)LANDING_GEAR_POD_BLOCK.get(),
                  (Block)LANDING_GEAR_NOSE_BIG_BLOCK.get(), (Block)LANDING_GEAR_MAIN_BIG_BLOCK.get(), (Block)LANDING_GEAR_TAIL_BIG_BLOCK.get()}
            )
            .build(null)
   );
   // CT-1 汽车轮胎三件套（新增 ID）：一格 Create 机壳驱动单元 + 外侧轮胎（r 0.7 / 1.0 / 1.5），内侧接传动杆；见 docs/ai/tasks/2026-10-28-car-tires.md
   public static final RegistryObject<Block> CAR_TIRE_SMALL_BLOCK = BLOCKS.register(
      "car_tire_small", () -> new com.yourname.radaraddon.vehicle.wheel.CarTireBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TIRE_SMALL
      )
   );
   public static final RegistryObject<Block> CAR_TIRE_MEDIUM_BLOCK = BLOCKS.register(
      "car_tire_medium", () -> new com.yourname.radaraddon.vehicle.wheel.CarTireBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TIRE_MEDIUM
      )
   );
   public static final RegistryObject<Block> CAR_TIRE_LARGE_BLOCK = BLOCKS.register(
      "car_tire_large", () -> new com.yourname.radaraddon.vehicle.wheel.CarTireBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TIRE_LARGE
      )
   );
   public static final RegistryObject<Item> CAR_TIRE_SMALL_ITEM = ITEMS.register(
      "car_tire_small", () -> new BlockItem((Block)CAR_TIRE_SMALL_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> CAR_TIRE_MEDIUM_ITEM = ITEMS.register(
      "car_tire_medium", () -> new BlockItem((Block)CAR_TIRE_MEDIUM_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> CAR_TIRE_LARGE_ITEM = ITEMS.register(
      "car_tire_large", () -> new BlockItem((Block)CAR_TIRE_LARGE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.CarTireBlockEntity>> CAR_TIRE_BE = BLOCK_ENTITIES.register(
      "car_tire",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.wheel.CarTireBlockEntity::new,
               new Block[]{(Block)CAR_TIRE_SMALL_BLOCK.get(), (Block)CAR_TIRE_MEDIUM_BLOCK.get(), (Block)CAR_TIRE_LARGE_BLOCK.get()}
            )
            .build(null)
   );
   // TR-1 履带（新增 ID）：模块式，一格一个负重轮，同朝向同侧排成一排自动连成履带，内侧接传动杆（整排共用转速）；见 docs/ai/tasks/2026-10-28-tracks.md
   public static final RegistryObject<Block> TRACK_LIGHT_BLOCK = BLOCKS.register(
      "track_light", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_LIGHT
      )
   );
   public static final RegistryObject<Block> TRACK_HEAVY_BLOCK = BLOCKS.register(
      "track_heavy", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_HEAVY
      )
   );
   // IL-1 重型交错负重轮履带（新增 ID）：种类同重型履带，负重轮画成交错的两只单片轮；见 docs/ai/tasks/2026-11-02-track-interleave.md
   public static final RegistryObject<Block> TRACK_HEAVY_INTERLEAVE_BLOCK = BLOCKS.register(
      "track_heavy_interleave", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_HEAVY, com.yourname.radaraddon.vehicle.wheel.TrackStyle.INTERLEAVE
      )
   );
   // CH-1 克里斯蒂悬挂履带（新增 ID，轻 / 重各一）：种类同轻 / 重型履带，履带断了 / 甩掉后负重轮直接驱动；见 docs/ai/tasks/2026-11-02-track-christie.md
   public static final RegistryObject<Block> TRACK_LIGHT_CHRISTIE_BLOCK = BLOCKS.register(
      "track_light_christie", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_LIGHT, com.yourname.radaraddon.vehicle.wheel.TrackStyle.CHRISTIE
      )
   );
   public static final RegistryObject<Block> TRACK_HEAVY_CHRISTIE_BLOCK = BLOCKS.register(
      "track_heavy_christie", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_HEAVY, com.yourname.radaraddon.vehicle.wheel.TrackStyle.CHRISTIE
      )
   );
   // VV-1 谢尔曼 VVSS 重型履带（新增 ID）：种类同重型履带，整排强制平衡肘、画成大支架 + 竖蜗卷弹簧；见 docs/ai/tasks/2026-11-10-track-vvss.md
   public static final RegistryObject<Block> TRACK_HEAVY_VVSS_BLOCK = BLOCKS.register(
      "track_heavy_vvss", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_HEAVY, com.yourname.radaraddon.vehicle.wheel.TrackStyle.VVSS
      )
   );
   // VB-1 大号谢尔曼 VVSS（新增 ID）：物理同 VVSS，画面一组跨 4 格、负重轮半径 0.6 格，配 0.75 半径大端轮；见 docs/ai/tasks/2026-11-11-track-vvss-big.md
   public static final RegistryObject<Block> TRACK_HEAVY_VVSS_BIG_BLOCK = BLOCKS.register(
      "track_heavy_vvss_big", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_HEAVY, com.yourname.radaraddon.vehicle.wheel.TrackStyle.VVSS_BIG
      )
   );
   // IB-1 大号交错负重轮（新增 ID）：虎式大胶胎负重轮，方块状态 layers 1–4（拿同一个方块点一下加一层，越多阻尼越大、越重）；见 docs/ai/tasks/2026-11-12-track-interleave-big.md
   public static final RegistryObject<Block> TRACK_HEAVY_INTERLEAVE_BIG_BLOCK = BLOCKS.register(
      "track_heavy_interleave_big", () -> new com.yourname.radaraddon.vehicle.wheel.TrackIbBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.WheelKind.TRACK_HEAVY
      )
   );
   // BE-1 大诱导轮 / 大主动轮（新增 ID）：放在重型履带排车头格前面 / 车尾格后面，那一头换成大端轮；见 docs/ai/tasks/2026-11-10-track-big-end.md
   public static final RegistryObject<Block> TRACK_BIG_IDLER_BLOCK = BLOCKS.register(
      "track_big_idler", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.TrackBigEnd.IDLER
      )
   );
   public static final RegistryObject<Block> TRACK_BIG_SPROCKET_BLOCK = BLOCKS.register(
      "track_big_sprocket", () -> new com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.TrackBigEnd.SPROCKET
      )
   );
   public static final RegistryObject<Item> TRACK_LIGHT_ITEM = ITEMS.register(
      "track_light", () -> new BlockItem((Block)TRACK_LIGHT_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_HEAVY_ITEM = ITEMS.register(
      "track_heavy", () -> new BlockItem((Block)TRACK_HEAVY_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_HEAVY_INTERLEAVE_ITEM = ITEMS.register(
      "track_heavy_interleave", () -> new BlockItem((Block)TRACK_HEAVY_INTERLEAVE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_LIGHT_CHRISTIE_ITEM = ITEMS.register(
      "track_light_christie", () -> new BlockItem((Block)TRACK_LIGHT_CHRISTIE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_HEAVY_CHRISTIE_ITEM = ITEMS.register(
      "track_heavy_christie", () -> new BlockItem((Block)TRACK_HEAVY_CHRISTIE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_HEAVY_VVSS_ITEM = ITEMS.register(
      "track_heavy_vvss", () -> new BlockItem((Block)TRACK_HEAVY_VVSS_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_HEAVY_VVSS_BIG_ITEM = ITEMS.register(
      "track_heavy_vvss_big", () -> new BlockItem((Block)TRACK_HEAVY_VVSS_BIG_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_HEAVY_INTERLEAVE_BIG_ITEM = ITEMS.register(
      "track_heavy_interleave_big", () -> new BlockItem((Block)TRACK_HEAVY_INTERLEAVE_BIG_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_BIG_IDLER_ITEM = ITEMS.register(
      "track_big_idler", () -> new BlockItem((Block)TRACK_BIG_IDLER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_BIG_SPROCKET_ITEM = ITEMS.register(
      "track_big_sprocket", () -> new BlockItem((Block)TRACK_BIG_SPROCKET_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlockEntity>> TRACK_BIG_END_BE = BLOCK_ENTITIES.register(
      "track_big_end",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlockEntity(RadarAddonMod.TRACK_BIG_END_BE.get(), pos, state),
               new Block[]{(Block)TRACK_BIG_IDLER_BLOCK.get(), (Block)TRACK_BIG_SPROCKET_BLOCK.get()}
            )
            .build(null)
   );
   // GT-1 巨型履带（模块化，新增 ID）：主动轮 / 诱导轮 3×3×4、负重轮 2×2×4、悬挂 2×1×4，一个物品放下占满；摆在同一竖直面里自动识别连履带。
   // 见 docs/ai/tasks/2026-11-12-track-giant.md
   public static final RegistryObject<Block> TRACK_GIANT_SPROCKET_BLOCK = BLOCKS.register(
      "track_giant_sprocket", () -> new com.yourname.radaraddon.vehicle.wheel.GiantKineticPartBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(5.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.GiantKind.SPROCKET
      )
   );
   public static final RegistryObject<Block> TRACK_GIANT_IDLER_BLOCK = BLOCKS.register(
      "track_giant_idler", () -> new com.yourname.radaraddon.vehicle.wheel.GiantPartBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(5.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.GiantKind.IDLER
      )
   );
   public static final RegistryObject<Block> TRACK_GIANT_ROAD_BLOCK = BLOCKS.register(
      "track_giant_road", () -> new com.yourname.radaraddon.vehicle.wheel.GiantKineticPartBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(5.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.GiantKind.ROAD
      )
   );
   public static final RegistryObject<Block> TRACK_GIANT_SUSPENSION_BLOCK = BLOCKS.register(
      "track_giant_suspension", () -> new com.yourname.radaraddon.vehicle.wheel.GiantPartBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(5.0F).sound(SoundType.METAL).noOcclusion(),
         com.yourname.radaraddon.vehicle.wheel.GiantKind.SUSP
      )
   );
   public static final RegistryObject<Item> TRACK_GIANT_SPROCKET_ITEM = ITEMS.register(
      "track_giant_sprocket", () -> new com.yourname.radaraddon.vehicle.wheel.GiantPartItem((Block)TRACK_GIANT_SPROCKET_BLOCK.get(), com.yourname.radaraddon.vehicle.wheel.GiantKind.SPROCKET, new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_GIANT_IDLER_ITEM = ITEMS.register(
      "track_giant_idler", () -> new com.yourname.radaraddon.vehicle.wheel.GiantPartItem((Block)TRACK_GIANT_IDLER_BLOCK.get(), com.yourname.radaraddon.vehicle.wheel.GiantKind.IDLER, new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_GIANT_ROAD_ITEM = ITEMS.register(
      "track_giant_road", () -> new com.yourname.radaraddon.vehicle.wheel.GiantPartItem((Block)TRACK_GIANT_ROAD_BLOCK.get(), com.yourname.radaraddon.vehicle.wheel.GiantKind.ROAD, new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TRACK_GIANT_SUSPENSION_ITEM = ITEMS.register(
      "track_giant_suspension", () -> new com.yourname.radaraddon.vehicle.wheel.GiantPartItem((Block)TRACK_GIANT_SUSPENSION_BLOCK.get(), com.yourname.radaraddon.vehicle.wheel.GiantKind.SUSP, new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity>> TRACK_GIANT_SPROCKET_BE = BLOCK_ENTITIES.register(
      "track_giant_sprocket",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity(RadarAddonMod.TRACK_GIANT_SPROCKET_BE.get(), pos, state),
               new Block[]{(Block)TRACK_GIANT_SPROCKET_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.GiantRoadBlockEntity>> TRACK_GIANT_ROAD_BE = BLOCK_ENTITIES.register(
      "track_giant_road",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new com.yourname.radaraddon.vehicle.wheel.GiantRoadBlockEntity(RadarAddonMod.TRACK_GIANT_ROAD_BE.get(), pos, state),
               new Block[]{(Block)TRACK_GIANT_ROAD_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.GiantPartBlockEntity>> TRACK_GIANT_PART_BE = BLOCK_ENTITIES.register(
      "track_giant_part",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.wheel.GiantPartBlockEntity::new,
               new Block[]{(Block)TRACK_GIANT_IDLER_BLOCK.get(), (Block)TRACK_GIANT_SUSPENSION_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity>> TRACK_BE = BLOCK_ENTITIES.register(
      "track",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity::new,
               new Block[]{(Block)TRACK_LIGHT_BLOCK.get(), (Block)TRACK_HEAVY_BLOCK.get(), (Block)TRACK_HEAVY_INTERLEAVE_BLOCK.get(),
                  (Block)TRACK_LIGHT_CHRISTIE_BLOCK.get(), (Block)TRACK_HEAVY_CHRISTIE_BLOCK.get(), (Block)TRACK_HEAVY_VVSS_BLOCK.get(),
                  (Block)TRACK_HEAVY_VVSS_BIG_BLOCK.get(), (Block)TRACK_HEAVY_INTERLEAVE_BIG_BLOCK.get()}
            )
            .build(null)
   );
   // TR-4 甩掉的履带（新增实体 ID radaraddon:thrown_track）：断带后车一开从车上滑下来平铺在地上，扳手接回去前一直留着
   public static final RegistryObject<EntityType<com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity>> THROWN_TRACK = ENTITIES.register(
      "thrown_track",
      () -> Builder.<com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity>of(com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity::new, MobCategory.MISC)
            .sized(0.6F, 0.2F).fireImmune().noSummon().clientTrackingRange(10).updateInterval(200).build("thrown_track")
   );
   // TR-6 H 打掉的端轮（新增实体 ID radaraddon:thrown_wheel）：诱导轮 / 主动轮耐久打到 0 掉下车，自己的刚体物理落地滚倒睡下，扳手修时捡回去
   public static final RegistryObject<EntityType<com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity>> THROWN_WHEEL = ENTITIES.register(
      "thrown_wheel",
      () -> Builder.<com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity>of(com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity::new, MobCategory.MISC)
            .sized(0.9F, 0.9F).fireImmune().noSummon().clientTrackingRange(10).updateInterval(1).build("thrown_wheel")
   );
   // GT-1 R1 甩到地上的巨型履带（新增实体 ID radaraddon:giant_thrown_track）：断带后车再走 3 m 整条掉到地上平铺，扳手接回去或 20 分钟后消失
   public static final RegistryObject<EntityType<com.yourname.radaraddon.vehicle.wheel.GiantThrownTrackEntity>> GIANT_THROWN_TRACK = ENTITIES.register(
      "giant_thrown_track",
      () -> Builder.<com.yourname.radaraddon.vehicle.wheel.GiantThrownTrackEntity>of(com.yourname.radaraddon.vehicle.wheel.GiantThrownTrackEntity::new, MobCategory.MISC)
            .sized(1.0F, 0.3F).fireImmune().noSummon().clientTrackingRange(10).updateInterval(200).build("giant_thrown_track")
   );
   // EM-1 电磁弹射器（新增 ID）：轨道段（起点段带方块实体 = 弹射器本体）/ 控制台（遥控面板），见 docs/ai/tasks/2026-10-27-emals-deck.md
   public static final RegistryObject<Block> EMALS_TRACK_BLOCK = BLOCKS.register(
      "emals_track", () -> new com.yourname.radaraddon.vehicle.catapult.EmalsTrackBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F, 6.0F).sound(SoundType.METAL)
      )
   );
   public static final RegistryObject<Block> EMALS_CONTROLLER_BLOCK = BLOCKS.register(
      "emals_controller", () -> new com.yourname.radaraddon.vehicle.catapult.EmalsControllerBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F).sound(SoundType.METAL).noOcclusion()
      )
   );
   public static final RegistryObject<Item> EMALS_TRACK_ITEM = ITEMS.register(
      "emals_track", () -> new BlockItem((Block)EMALS_TRACK_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> EMALS_CONTROLLER_ITEM = ITEMS.register(
      "emals_controller", () -> new BlockItem((Block)EMALS_CONTROLLER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.catapult.EmalsControllerBlockEntity>> EMALS_CONTROLLER_BE = BLOCK_ENTITIES.register(
      "emals_controller",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.catapult.EmalsControllerBlockEntity::new, new Block[]{(Block)EMALS_CONTROLLER_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.catapult.EmalsTrackBlockEntity>> EMALS_TRACK_BE = BLOCK_ENTITIES.register(
      "emals_track",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.catapult.EmalsTrackBlockEntity::new, new Block[]{(Block)EMALS_TRACK_BLOCK.get()}
            )
            .build(null)
   );
   // AG-1 舰载阻拦索（新增 ID）：滑轮座（主机带方块实体 = 阻拦机）/ 尾钩 / 菲涅尔透镜，见 docs/ai/tasks/2026-10-27-arresting-gear.md
   public static final RegistryObject<Block> ARREST_SHEAVE_BLOCK = BLOCKS.register(
      "arrest_sheave", () -> new com.yourname.radaraddon.vehicle.arrest.ArrestSheaveBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F, 6.0F).sound(SoundType.METAL)
      )
   );
   public static final RegistryObject<Block> TAILHOOK_BLOCK = BLOCKS.register(
      "tailhook", () -> new com.yourname.radaraddon.vehicle.arrest.TailhookBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F, 6.0F).sound(SoundType.METAL).noOcclusion()
      )
   );
   public static final RegistryObject<Block> LANDING_LENS_BLOCK = BLOCKS.register(
      "landing_lens", () -> new com.yourname.radaraddon.vehicle.arrest.LandingLensBlock(
         Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion()
      )
   );
   public static final RegistryObject<Item> ARREST_SHEAVE_ITEM = ITEMS.register(
      "arrest_sheave", () -> new BlockItem((Block)ARREST_SHEAVE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> TAILHOOK_ITEM = ITEMS.register(
      "tailhook", () -> new BlockItem((Block)TAILHOOK_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Item> LANDING_LENS_ITEM = ITEMS.register(
      "landing_lens", () -> new BlockItem((Block)LANDING_LENS_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.arrest.ArrestSheaveBlockEntity>> ARREST_SHEAVE_BE = BLOCK_ENTITIES.register(
      "arrest_sheave",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.arrest.ArrestSheaveBlockEntity::new, new Block[]{(Block)ARREST_SHEAVE_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity>> TAILHOOK_BE = BLOCK_ENTITIES.register(
      "tailhook",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity::new, new Block[]{(Block)TAILHOOK_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.vehicle.arrest.LandingLensBlockEntity>> LANDING_LENS_BE = BLOCK_ENTITIES.register(
      "landing_lens",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.vehicle.arrest.LandingLensBlockEntity::new, new Block[]{(Block)LANDING_LENS_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> SEARCH_RADAR_BLOCK = BLOCKS.register(
      "search_radar", () -> new SearchRadarBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> SEARCH_RADAR_ITEM = ITEMS.register(
      "search_radar", () -> new BlockItem((Block)SEARCH_RADAR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<SearchRadarBlockEntity>> SEARCH_RADAR_ENTITY = BLOCK_ENTITIES.register(
      "search_radar",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(SearchRadarBlockEntity::new, new Block[]{(Block)SEARCH_RADAR_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<SearchRadarMenu>> SEARCH_RADAR_MENU = MENUS.register(
      "search_radar", () -> IForgeMenuType.create((windowId, inv, data) -> new SearchRadarMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> RADAR_ANTENNA_BLOCK = BLOCKS.register(
      "radar_antenna",
      () -> new RadarAntennaBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> RADAR_ANTENNA_ITEM = ITEMS.register(
      "radar_antenna", () -> new BlockItem((Block)RADAR_ANTENNA_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<RadarAntennaBlockEntity>> RADAR_ANTENNA_ENTITY = BLOCK_ENTITIES.register(
      "radar_antenna",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               RadarAntennaBlockEntity::new, new Block[]{(Block)RADAR_ANTENNA_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> RADAR_FEED_BLOCK = BLOCKS.register(
      "radar_feed",
      () -> new RadarFeedBlock(Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(2.0F).sound(SoundType.METAL)
            .noOcclusion().lightLevel(s -> 6).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> RADAR_FEED_ITEM = ITEMS.register(
      "radar_feed", () -> new BlockItem((Block)RADAR_FEED_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.block.entity.RadarFeedBlockEntity>> RADAR_FEED_ENTITY = BLOCK_ENTITIES.register(
      "radar_feed",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.block.entity.RadarFeedBlockEntity::new, new Block[]{(Block)RADAR_FEED_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> AESA_ARRAY_BLOCK = BLOCKS.register(
      "aesa_array",
      () -> new AesaArrayBlock(Properties.of().mapColor(MapColor.COLOR_CYAN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().lightLevel(s -> 4).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> AESA_ARRAY_ITEM = ITEMS.register(
      "aesa_array", () -> new BridgeGeoBlockItem((Block)AESA_ARRAY_BLOCK.get(), new net.minecraft.world.item.Item.Properties(), "aesa_array")
   );
   public static final RegistryObject<BlockEntityType<AesaArrayBlockEntity>> AESA_ARRAY_ENTITY = BLOCK_ENTITIES.register(
      "aesa_array",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AesaArrayBlockEntity::new, new Block[]{(Block)AESA_ARRAY_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> SAPFIR_23_BLOCK = BLOCKS.register(
      "sapfir_23",
      () -> new Sapfir23Block(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> SAPFIR_23_ITEM = ITEMS.register(
      "sapfir_23", () -> new com.yourname.radaraddon.item.Sapfir23BlockItem((Block)SAPFIR_23_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<Sapfir23BlockEntity>> SAPFIR_23_ENTITY = BLOCK_ENTITIES.register(
      "sapfir_23",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               Sapfir23BlockEntity::new, new Block[]{(Block)SAPFIR_23_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> N001_BLOCK = BLOCKS.register(
      "n001",
      () -> new N001Block(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> N001_ITEM = ITEMS.register(
      "n001", () -> new com.yourname.radaraddon.item.N001BlockItem((Block)N001_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<N001BlockEntity>> N001_ENTITY = BLOCK_ENTITIES.register(
      "n001",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               N001BlockEntity::new, new Block[]{(Block)N001_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> ZHUK_ME_BLOCK = BLOCKS.register(
      "zhuk_me",
      () -> new TieredAirborneRadarBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().requiresCorrectToolForDrops(), AirborneRadarHardware.ZHUK_ME, () -> RadarAddonMod.ZHUK_ME_ENTITY.get())
   );
   public static final RegistryObject<Item> ZHUK_ME_ITEM = ITEMS.register(
      "zhuk_me", () -> new com.yourname.radaraddon.item.TieredAirborneRadarBlockItem((Block)ZHUK_ME_BLOCK.get(),
            new net.minecraft.world.item.Item.Properties(), AirborneRadarHardware.ZHUK_ME)
   );
   public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> ZHUK_ME_ENTITY = BLOCK_ENTITIES.register(
      "zhuk_me",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new TieredAirborneRadarBlockEntity(RadarAddonMod.ZHUK_ME_ENTITY.get(), pos, state, AirborneRadarHardware.ZHUK_ME),
               new Block[]{(Block)ZHUK_ME_BLOCK.get()}
            ).build(null)
   );
   public static final RegistryObject<Block> N011M_BARS_BLOCK = BLOCKS.register(
      "n011m_bars",
      () -> new TieredAirborneRadarBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().requiresCorrectToolForDrops(), AirborneRadarHardware.N011M_BARS, () -> RadarAddonMod.N011M_BARS_ENTITY.get())
   );
   public static final RegistryObject<Item> N011M_BARS_ITEM = ITEMS.register(
      "n011m_bars", () -> new com.yourname.radaraddon.item.TieredAirborneRadarBlockItem((Block)N011M_BARS_BLOCK.get(),
            new net.minecraft.world.item.Item.Properties(), AirborneRadarHardware.N011M_BARS)
   );
   public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> N011M_BARS_ENTITY = BLOCK_ENTITIES.register(
      "n011m_bars",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new TieredAirborneRadarBlockEntity(RadarAddonMod.N011M_BARS_ENTITY.get(), pos, state, AirborneRadarHardware.N011M_BARS),
               new Block[]{(Block)N011M_BARS_BLOCK.get()}
            ).build(null)
   );
   public static final RegistryObject<Block> N035_IRBIS_BLOCK = BLOCKS.register(
      "n035_irbis",
      () -> new TieredAirborneRadarBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().requiresCorrectToolForDrops(), AirborneRadarHardware.N035_IRBIS, () -> RadarAddonMod.N035_IRBIS_ENTITY.get())
   );
   public static final RegistryObject<Item> N035_IRBIS_ITEM = ITEMS.register(
      "n035_irbis", () -> new com.yourname.radaraddon.item.TieredAirborneRadarBlockItem((Block)N035_IRBIS_BLOCK.get(),
            new net.minecraft.world.item.Item.Properties(), AirborneRadarHardware.N035_IRBIS)
   );
   public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> N035_IRBIS_ENTITY = BLOCK_ENTITIES.register(
      "n035_irbis",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new TieredAirborneRadarBlockEntity(RadarAddonMod.N035_IRBIS_ENTITY.get(), pos, state, AirborneRadarHardware.N035_IRBIS),
               new Block[]{(Block)N035_IRBIS_BLOCK.get()}
            ).build(null)
   );
   public static final RegistryObject<Block> N036_BYELKA_BLOCK = BLOCKS.register(
      "n036_byelka",
      () -> new TieredAirborneRadarBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F).sound(SoundType.METAL)
            .noOcclusion().requiresCorrectToolForDrops(), AirborneRadarHardware.N036_BYELKA, () -> RadarAddonMod.N036_BYELKA_ENTITY.get())
   );
   public static final RegistryObject<Item> N036_BYELKA_ITEM = ITEMS.register(
      "n036_byelka", () -> new com.yourname.radaraddon.item.TieredAirborneRadarBlockItem((Block)N036_BYELKA_BLOCK.get(),
            new net.minecraft.world.item.Item.Properties(), AirborneRadarHardware.N036_BYELKA)
   );
   public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> N036_BYELKA_ENTITY = BLOCK_ENTITIES.register(
      "n036_byelka",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               (pos, state) -> new TieredAirborneRadarBlockEntity(RadarAddonMod.N036_BYELKA_ENTITY.get(), pos, state, AirborneRadarHardware.N036_BYELKA),
               new Block[]{(Block)N036_BYELKA_BLOCK.get()}
            ).build(null)
   );
   public static final RegistryObject<Block> SONAR_BLOCK = BLOCKS.register(
      "sonar", () -> new SonarBlock(Properties.of().mapColor(MapColor.COLOR_CYAN).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> SONAR_ITEM = ITEMS.register(
      "sonar", () -> new BlockItem((Block)SONAR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<SonarBlockEntity>> SONAR_ENTITY = BLOCK_ENTITIES.register(
      "sonar",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(SonarBlockEntity::new, new Block[]{(Block)SONAR_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<SonarMenu>> SONAR_MENU = MENUS.register(
      "sonar", () -> IForgeMenuType.create((windowId, inv, data) -> new SonarMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> COORDINATE_DESIGNATOR_BLOCK = BLOCKS.register(
      "coordinate_designator",
      () -> new CoordinateDesignatorBlock(Properties.of().mapColor(MapColor.COLOR_BLUE).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> COORDINATE_DESIGNATOR_ITEM = ITEMS.register(
      "coordinate_designator", () -> new BlockItem((Block)COORDINATE_DESIGNATOR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<CoordinateDesignatorBlockEntity>> COORDINATE_DESIGNATOR_ENTITY = BLOCK_ENTITIES.register(
      "coordinate_designator",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               CoordinateDesignatorBlockEntity::new, new Block[]{(Block)COORDINATE_DESIGNATOR_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<CoordinateDesignatorMenu>> COORDINATE_DESIGNATOR_MENU = MENUS.register(
      "coordinate_designator", () -> IForgeMenuType.create((windowId, inv, data) -> new CoordinateDesignatorMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> TRACKING_RADAR_BLOCK = BLOCKS.register(
      "tracking_radar",
      () -> new TrackingRadarBlock(Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> TRACKING_RADAR_ITEM = ITEMS.register(
      "tracking_radar", () -> new BlockItem((Block)TRACKING_RADAR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<TrackingRadarBlockEntity>> TRACKING_RADAR_ENTITY = BLOCK_ENTITIES.register(
      "tracking_radar",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               TrackingRadarBlockEntity::new, new Block[]{(Block)TRACKING_RADAR_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<TrackingRadarMenu>> TRACKING_RADAR_MENU = MENUS.register(
      "tracking_radar", () -> IForgeMenuType.create((windowId, inv, data) -> new TrackingRadarMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> NAVAL_FIRE_COMPUTER_BLOCK = BLOCKS.register(
      "naval_fire_computer", () -> new NavalFireComputerBlock()
   );
   public static final RegistryObject<Block> NAVAL_FIRE_COMPUTER = NAVAL_FIRE_COMPUTER_BLOCK;
   public static final RegistryObject<Item> NAVAL_FIRE_COMPUTER_ITEM = ITEMS.register(
      "naval_fire_computer", () -> new BlockItem((Block)NAVAL_FIRE_COMPUTER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<NavalFireComputerBlockEntity>> NAVAL_FIRE_COMPUTER_BE = BLOCK_ENTITIES.register(
      "naval_fire_computer",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               NavalFireComputerBlockEntity::new, new Block[]{(Block)NAVAL_FIRE_COMPUTER_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<NavalFireComputerMenu>> NAVAL_FIRE_COMPUTER_MENU = MENUS.register(
      "naval_fire_computer", () -> IForgeMenuType.create((windowId, inv, data) -> new NavalFireComputerMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> COUNTER_BATTERY_RADAR_BLOCK = BLOCKS.register(
      "counter_battery_radar",
      () -> new CounterBatteryRadarBlock(Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> COUNTER_BATTERY_RADAR_ITEM = ITEMS.register(
      "counter_battery_radar", () -> new BlockItem((Block)COUNTER_BATTERY_RADAR_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<CounterBatteryRadarBlockEntity>> COUNTER_BATTERY_RADAR_BE = BLOCK_ENTITIES.register(
      "counter_battery_radar",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               CounterBatteryRadarBlockEntity::new, new Block[]{(Block)COUNTER_BATTERY_RADAR_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<CounterBatteryRadarMenu>> COUNTER_BATTERY_RADAR_MENU = MENUS.register(
      "counter_battery_radar", () -> IForgeMenuType.create((windowId, inv, data) -> new CounterBatteryRadarMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> ESM_BLOCK = BLOCKS.register(
      "esm", () -> new ESMBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> ESM_ITEM = ITEMS.register(
      "esm", () -> new BlockItem((Block)ESM_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<ESMBlockEntity>> ESM_ENTITY = BLOCK_ENTITIES.register(
      "esm",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(ESMBlockEntity::new, new Block[]{(Block)ESM_BLOCK.get()}).build(null)
   );
   public static final RegistryObject<MenuType<ESMMenu>> ESM_MENU = MENUS.register(
      "esm", () -> IForgeMenuType.create((windowId, inv, data) -> new ESMMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> MISSILE_WARNING_BLOCK = BLOCKS.register(
      "missile_warning",
      () -> new MissileWarningBlock(Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> MISSILE_WARNING_ITEM = ITEMS.register(
      "missile_warning", () -> new BlockItem((Block)MISSILE_WARNING_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<MissileWarningBlockEntity>> MISSILE_WARNING_ENTITY = BLOCK_ENTITIES.register(
      "missile_warning",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               MissileWarningBlockEntity::new, new Block[]{(Block)MISSILE_WARNING_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<MissileWarningMenu>> MISSILE_WARNING_MENU = MENUS.register(
      "missile_warning", () -> IForgeMenuType.create((windowId, inv, data) -> new MissileWarningMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> CIWS_BLOCK = BLOCKS.register(
      "ciws",
      () -> new CiwsBlock(
            Properties.of().mapColor(MapColor.COLOR_GRAY).strength(4.0F, 8.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> CIWS_ITEM = ITEMS.register(
      "ciws", () -> new CiwsBlockItem((Block)CIWS_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<CiwsBlockEntity>> CIWS_ENTITY = BLOCK_ENTITIES.register(
      "ciws",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               CiwsBlockEntity::new, new Block[]{(Block)CIWS_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<CiwsMenu>> CIWS_MENU = MENUS.register(
      "ciws", () -> IForgeMenuType.create((windowId, inv, data) -> new CiwsMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> AI_CIWS_BLOCK = BLOCKS.register(
      "ai_ciws",
      () -> new AiCiwsBlock(
            Properties.of().mapColor(MapColor.COLOR_GRAY).strength(4.0F, 8.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> AI_CIWS_ITEM = ITEMS.register(
      "ai_ciws", () -> new CiwsBlockItem((Block)AI_CIWS_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AiCiwsBlockEntity>> AI_CIWS_ENTITY = BLOCK_ENTITIES.register(
      "ai_ciws",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AiCiwsBlockEntity::new, new Block[]{(Block)AI_CIWS_BLOCK.get()}
            )
            .build(null)
   );
   /** Campaign node vehicles (10-21): no item, placed and protected by the campaign; WRECK state after destruction. */
   public static final RegistryObject<Block> CAMPAIGN_TOR = BLOCKS.register("campaign_tor", () -> new com.yourname.radaraddon.campaign.CampaignVehicleBlock(
         com.yourname.radaraddon.campaign.CampaignKind.TOR, Properties.of().mapColor(MapColor.COLOR_GREEN).strength(5.0F, 6.0F).sound(SoundType.METAL).noOcclusion()));
   public static final RegistryObject<Block> CAMPAIGN_GEPARD = BLOCKS.register("campaign_gepard", () -> new com.yourname.radaraddon.campaign.CampaignVehicleBlock(
         com.yourname.radaraddon.campaign.CampaignKind.GEPARD, Properties.of().mapColor(MapColor.COLOR_GREEN).strength(5.0F, 6.0F).sound(SoundType.METAL).noOcclusion()));
   public static final RegistryObject<Block> CAMPAIGN_T72 = BLOCKS.register("campaign_t72", () -> new com.yourname.radaraddon.campaign.CampaignVehicleBlock(
         com.yourname.radaraddon.campaign.CampaignKind.T72, Properties.of().mapColor(MapColor.COLOR_GREEN).strength(5.0F, 6.0F).sound(SoundType.METAL).noOcclusion()));
   public static final RegistryObject<Block> CAMPAIGN_SMERCH = BLOCKS.register("campaign_smerch", () -> new com.yourname.radaraddon.campaign.CampaignVehicleBlock(
         com.yourname.radaraddon.campaign.CampaignKind.SMERCH, Properties.of().mapColor(MapColor.COLOR_GREEN).strength(5.0F, 6.0F).sound(SoundType.METAL).noOcclusion()));
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.campaign.CampaignVehicleBlockEntity>> CAMPAIGN_VEHICLE_BE = BLOCK_ENTITIES.register(
      "campaign_vehicle",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.campaign.CampaignVehicleBlockEntity::new, new Block[]{CAMPAIGN_TOR.get(), CAMPAIGN_GEPARD.get(), CAMPAIGN_T72.get(), CAMPAIGN_SMERCH.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> AI_ESM_BLOCK = BLOCKS.register(
      "ai_esm", () -> new AIESMBlock(Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> AI_ESM_ITEM = ITEMS.register(
      "ai_esm", () -> new BlockItem((Block)AI_ESM_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AIESMBlockEntity>> AI_ESM_ENTITY = BLOCK_ENTITIES.register(
      "ai_esm",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(AIESMBlockEntity::new, new Block[]{(Block)AI_ESM_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<AIESMMenu>> AI_ESM_MENU = MENUS.register(
      "ai_esm", () -> IForgeMenuType.create((windowId, inv, data) -> new AIESMMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> AI_ARTILLERY_BLOCK = BLOCKS.register(
      "ai_artillery", () -> new AIArtilleryBlock(Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> AI_ARTILLERY_ITEM = ITEMS.register(
      "ai_artillery", () -> new BlockItem((Block)AI_ARTILLERY_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AIArtilleryBlockEntity>> AI_ARTILLERY_ENTITY = BLOCK_ENTITIES.register(
      "ai_artillery",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(AIArtilleryBlockEntity::new, new Block[]{(Block)AI_ARTILLERY_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<AIArtilleryMenu>> AI_ARTILLERY_MENU = MENUS.register(
      "ai_artillery", () -> IForgeMenuType.create((windowId, inv, data) -> new AIArtilleryMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> AI_DENY_ZONE_BLOCK = BLOCKS.register("ai_deny_zone", AiDenyZoneBlock::new);
   public static final RegistryObject<Item> AI_DENY_ZONE_ITEM = ITEMS.register(
      "ai_deny_zone", () -> new BlockItem((Block)AI_DENY_ZONE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AiDenyZoneBlockEntity>> AI_DENY_ZONE_ENTITY = BLOCK_ENTITIES.register(
      "ai_deny_zone",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(AiDenyZoneBlockEntity::new, new Block[]{(Block)AI_DENY_ZONE_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<AiDenyZoneMenu>> AI_DENY_ZONE_MENU = MENUS.register(
      "ai_deny_zone",
      () -> IForgeMenuType.create((windowId, inv, data) -> new AiDenyZoneMenu(
            windowId, data.readBlockPos(), data.readVarInt(), data.readBoolean()))
   );
   public static final RegistryObject<Block> AI_MISSILE_BLOCK = BLOCKS.register(
      "ai_missile", () -> new AIMissileBlock(Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> AI_MISSILE_ITEM = ITEMS.register(
      "ai_missile", () -> new BlockItem((Block)AI_MISSILE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AIMissileBlockEntity>> AI_MISSILE_ENTITY = BLOCK_ENTITIES.register(
      "ai_missile",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(AIMissileBlockEntity::new, new Block[]{(Block)AI_MISSILE_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<AIMissileMenu>> AI_MISSILE_MENU = MENUS.register(
      "ai_missile", () -> IForgeMenuType.create((windowId, inv, data) -> new AIMissileMenu(windowId, data.readBlockPos()))
   );
   public static final RegistryObject<Block> BVR_AIR_BRAIN_BLOCK = BLOCKS.register(
      "bvr_air_brain", () -> new BvrAirBrainBlock(Properties.of().mapColor(MapColor.COLOR_CYAN).strength(2.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> BVR_AIR_BRAIN_ITEM = ITEMS.register(
      "bvr_air_brain", () -> new BlockItem((Block)BVR_AIR_BRAIN_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<BvrAirBrainBlockEntity>> BVR_AIR_BRAIN_ENTITY = BLOCK_ENTITIES.register(
      "bvr_air_brain",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(BvrAirBrainBlockEntity::new, new Block[]{(Block)BVR_AIR_BRAIN_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<Block> FIGHTER_AIR_BRAIN_BLOCK = BLOCKS.register(
      "bvr_fighter_brain", () -> new FighterAirBrainBlock(Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(2.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> FIGHTER_AIR_BRAIN_ITEM = ITEMS.register(
      "bvr_fighter_brain", () -> new BlockItem((Block)FIGHTER_AIR_BRAIN_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<FighterAirBrainBlockEntity>> FIGHTER_AIR_BRAIN_ENTITY = BLOCK_ENTITIES.register(
      "bvr_fighter_brain",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(FighterAirBrainBlockEntity::new, new Block[]{(Block)FIGHTER_AIR_BRAIN_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<Block> AI_SMOKE_BLOCK = BLOCKS.register(
      "ai_smoke", () -> new AISmokeBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> AI_SMOKE_ITEM = ITEMS.register(
      "ai_smoke", () -> new BlockItem((Block)AI_SMOKE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AISmokeBlockEntity>> AI_SMOKE_ENTITY = BLOCK_ENTITIES.register(
      "ai_smoke",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(AISmokeBlockEntity::new, new Block[]{(Block)AI_SMOKE_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<Block> AIR_STRIKE_CONTROLLER = BLOCKS.register("air_strike_controller", AirStrikeControllerBlock::new);
   public static final RegistryObject<Item> AIR_STRIKE_CONTROLLER_ITEM = ITEMS.register(
      "air_strike_controller", () -> new BlockItem((Block)AIR_STRIKE_CONTROLLER.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirStrikeControllerBlockEntity>> AIR_STRIKE_CONTROLLER_BE = BLOCK_ENTITIES.register(
      "air_strike_controller",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirStrikeControllerBlockEntity::new, new Block[]{(Block)AIR_STRIKE_CONTROLLER.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<AirStrikeControllerMenu>> AIR_STRIKE_CONTROLLER_MENU = MENUS.register(
      "air_strike_controller", () -> IForgeMenuType.create((windowId, inv, data) -> new AirStrikeControllerMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> HANGAR = BLOCKS.register("hangar", HangarBlock::new);
   public static final RegistryObject<Item> HANGAR_ITEM = ITEMS.register(
      "hangar", () -> new BlockItem((Block)HANGAR.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<HangarBlockEntity>> HANGAR_BE = BLOCK_ENTITIES.register(
      "hangar",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(HangarBlockEntity::new, new Block[]{(Block)HANGAR.get()}).build(null)
   );
   public static final RegistryObject<MenuType<HangarMenu>> HANGAR_MENU = MENUS.register(
      "hangar", () -> IForgeMenuType.create((windowId, inv, data) -> new HangarMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> CARRIER = BLOCKS.register("carrier", CarrierBlock::new);
   public static final RegistryObject<Item> CARRIER_ITEM = ITEMS.register(
      "carrier", () -> new BlockItem((Block)CARRIER.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<CarrierBlockEntity>> CARRIER_BE = BLOCK_ENTITIES.register(
      "carrier",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(CarrierBlockEntity::new, new Block[]{(Block)CARRIER.get()}).build(null)
   );
   public static final RegistryObject<MenuType<CarrierMenu>> CARRIER_MENU = MENUS.register(
      "carrier", () -> IForgeMenuType.create((windowId, inv, data) -> new CarrierMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> CARRIER_DECK = BLOCKS.register("carrier_deck", CarrierDeckBlock::new);
   public static final RegistryObject<Item> CARRIER_DECK_ITEM = ITEMS.register(
      "carrier_deck", () -> new BlockItem((Block)CARRIER_DECK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> AIRCRAFT_BAY = BLOCKS.register("aircraft_bay", AircraftBayBlock::new);
   public static final RegistryObject<Item> AIRCRAFT_BAY_ITEM = ITEMS.register(
      "aircraft_bay", () -> new BlockItem((Block)AIRCRAFT_BAY.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AircraftBayBlockEntity>> AIRCRAFT_BAY_BE = BLOCK_ENTITIES.register(
      "aircraft_bay",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(AircraftBayBlockEntity::new, new Block[]{(Block)AIRCRAFT_BAY.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<AircraftBayMenu>> AIRCRAFT_BAY_MENU = MENUS.register(
      "aircraft_bay", () -> IForgeMenuType.create((windowId, inv, data) -> new AircraftBayMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> LOYAL_WINGMAN_RACK = BLOCKS.register("loyal_wingman_rack", LoyalWingmanRackBlock::new);
   public static final RegistryObject<Item> LOYAL_WINGMAN_RACK_ITEM = ITEMS.register(
      "loyal_wingman_rack", () -> new BlockItem((Block)LOYAL_WINGMAN_RACK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<LoyalWingmanRackBlockEntity>> LOYAL_WINGMAN_RACK_BE = BLOCK_ENTITIES.register(
      "loyal_wingman_rack",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               LoyalWingmanRackBlockEntity::new, new Block[]{(Block)LOYAL_WINGMAN_RACK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> DRONE_STATION = BLOCKS.register("drone_station", DroneStationBlock::new);
   public static final RegistryObject<Item> DRONE_STATION_ITEM = ITEMS.register(
      "drone_station", () -> new BlockItem((Block)DRONE_STATION.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<DroneStationBlockEntity>> DRONE_STATION_BE = BLOCK_ENTITIES.register(
      "drone_station",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               DroneStationBlockEntity::new, new Block[]{(Block)DRONE_STATION.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<DroneStationMenu>> DRONE_STATION_MENU = MENUS.register(
      "drone_station", () -> IForgeMenuType.create((windowId, inv, data) -> new DroneStationMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> BALLISTIC_ASSIST = BLOCKS.register("ballistic_assist", BallisticAssistBlock::new);
   public static final RegistryObject<Item> BALLISTIC_ASSIST_ITEM = ITEMS.register(
      "ballistic_assist", () -> new BlockItem((Block)BALLISTIC_ASSIST.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<BallisticAssistBlockEntity>> BALLISTIC_ASSIST_BE = BLOCK_ENTITIES.register(
      "ballistic_assist",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               BallisticAssistBlockEntity::new, new Block[]{(Block)BALLISTIC_ASSIST.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> AMMO_MAGAZINE = BLOCKS.register("ammo_magazine", MagazineBlock::new);
   public static final RegistryObject<Item> AMMO_MAGAZINE_ITEM = ITEMS.register(
      "ammo_magazine", () -> new com.yourname.radaraddon.item.MagazineBlockItem((Block)AMMO_MAGAZINE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<MagazineBlockEntity>> AMMO_MAGAZINE_BE = BLOCK_ENTITIES.register(
      "ammo_magazine",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(MagazineBlockEntity::new, new Block[]{(Block)AMMO_MAGAZINE.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<MagazineMenu>> AMMO_MAGAZINE_MENU = MENUS.register(
      "ammo_magazine", () -> IForgeMenuType.create((windowId, inv, data) -> new MagazineMenu(windowId, inv, data.readBlockPos()))
   );
   public static final RegistryObject<Block> MISSILE_FUELER = BLOCKS.register("missile_fueler", MissileFuelerBlock::new);
   public static final RegistryObject<Item> MISSILE_FUELER_ITEM = ITEMS.register(
      "missile_fueler", () -> new BlockItem((Block)MISSILE_FUELER.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<MissileFuelerBlockEntity>> MISSILE_FUELER_BE = BLOCK_ENTITIES.register(
      "missile_fueler",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(MissileFuelerBlockEntity::new, new Block[]{(Block)MISSILE_FUELER.get()})
            .build(null)
   );
   public static final RegistryObject<MenuType<MissileFuelerMenu>> MISSILE_FUELER_MENU = MENUS.register(
      "missile_fueler", () -> IForgeMenuType.create((windowId, inv, data) -> new MissileFuelerMenu(windowId, inv, data.readBlockPos(), data.readBlockPos()))
   );
   public static final RegistryObject<net.minecraft.world.level.block.Block> CANNON_TURRET = BLOCKS.register(
      "cannonturret", com.yourname.radaraddon.rcws.CannonTurretBlock::new
   );
   public static final RegistryObject<Item> CANNON_TURRET_ITEM = ITEMS.register(
      "cannonturret", () -> new BlockItem((Block)CANNON_TURRET.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.rcws.CannonTurretBlockEntity>> CANNON_TURRET_BE = BLOCK_ENTITIES.register(
      "cannonturret",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.rcws.CannonTurretBlockEntity::new, new Block[]{(Block)CANNON_TURRET.get()}
            ).build(null)
   );
   public static final RegistryObject<net.minecraft.world.level.block.Block> DUAL_TURRET = BLOCKS.register(
      "amphibious_dual_turret", com.yourname.radaraddon.rcws.DualTurretBlock::new);
   public static final RegistryObject<Item> DUAL_TURRET_ITEM = ITEMS.register(
      "amphibious_dual_turret", () -> new BlockItem(DUAL_TURRET.get(), new Item.Properties()));
   public static final RegistryObject<net.minecraft.world.level.block.Block> QUAD_TURRET = BLOCKS.register(
      "quad_grenade_turret", () -> new com.yourname.radaraddon.rcws.DualTurretBlock(true));
   public static final RegistryObject<Item> QUAD_TURRET_ITEM = ITEMS.register(
      "quad_grenade_turret", () -> new BlockItem(QUAD_TURRET.get(), new Item.Properties()));
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.rcws.DualTurretEntity>> QUAD_TURRET_BE =
      BLOCK_ENTITIES.register("quad_grenade_turret", () -> BlockEntityType.Builder.of(
         com.yourname.radaraddon.rcws.DualTurretEntity::new, QUAD_TURRET.get()).build(null));
   public static final RegistryObject<Item> TURRET_FRAGMENT = ITEMS.register(
      "turret_fragment_round", () -> new Item(new Item.Properties()));
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.rcws.DualTurretEntity>> DUAL_TURRET_BE =
      BLOCK_ENTITIES.register("amphibious_dual_turret", () -> BlockEntityType.Builder.of(
         com.yourname.radaraddon.rcws.DualTurretEntity::new, DUAL_TURRET.get()).build(null));
   public static final RegistryObject<net.minecraft.world.level.block.Block> MG_RCWS = BLOCKS.register(
      "weaponcontrolsystem_2", com.yourname.radaraddon.rcws.MgRcwsBlock::new
   );
   public static final RegistryObject<Item> MG_RCWS_ITEM = ITEMS.register(
      "weaponcontrolsystem_2", () -> new BlockItem((Block)MG_RCWS.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<net.minecraft.world.level.block.Block> HEAVY_RCWS = BLOCKS.register(
      "heavycannonweaponstation", com.yourname.radaraddon.rcws.HeavyRcwsBlock::new
   );
   public static final RegistryObject<Item> HEAVY_RCWS_ITEM = ITEMS.register(
      "heavycannonweaponstation", () -> new BlockItem((Block)HEAVY_RCWS.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<net.minecraft.world.level.block.Block> HEAVY_RCWS_BARREL = BLOCKS.register(
      "heavycannonweaponstationbarrel", com.yourname.radaraddon.rcws.HeavyRcwsBarrelBlock::new
   );
   public static final RegistryObject<Item> HEAVY_RCWS_BARREL_ITEM = ITEMS.register(
      "heavycannonweaponstationbarrel", () -> new BlockItem((Block)HEAVY_RCWS_BARREL.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.rcws.RcwsStationBlockEntity>> RCWS_BE = BLOCK_ENTITIES.register(
      "rcws_station",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.rcws.RcwsStationBlockEntity::new,
               com.yourname.radaraddon.rcws.LegacyMgRcwsBlock.validBlocks((Block)MG_RCWS.get(), (Block)HEAVY_RCWS.get())
            ).build(null)
   );
   public static final RegistryObject<MenuType<com.yourname.radaraddon.rcws.RcwsStationMenu>> RCWS_MENU = MENUS.register(
      "rcws_station", () -> IForgeMenuType.create((windowId, inv, data) -> new com.yourname.radaraddon.rcws.RcwsStationMenu(windowId, inv, data))
   );
   public static final RegistryObject<Block> SHIP_RECYCLE_BIN = BLOCKS.register("ship_recycle_bin", ShipRecycleBinBlock::new);
   public static final RegistryObject<Item> SHIP_RECYCLE_BIN_ITEM = ITEMS.register(
      "ship_recycle_bin", () -> new BlockItem((Block)SHIP_RECYCLE_BIN.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ROUTE_BOARD = BLOCKS.register("route_board", RouteBoardBlock::new);
   public static final RegistryObject<Item> ROUTE_BOARD_ITEM = ITEMS.register(
      "route_board", () -> new BlockItem((Block)ROUTE_BOARD.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> COMPANY_HALL = BLOCKS.register("company_hall", CompanyHallBlock::new);
   public static final RegistryObject<Item> COMPANY_HALL_ITEM = ITEMS.register(
      "company_hall", () -> new BlockItem((Block)COMPANY_HALL.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> TACTICAL_RADIO = BLOCKS.register("tactical_radio", TacticalRadioBlock::new);
   public static final RegistryObject<Item> TACTICAL_RADIO_ITEM = ITEMS.register(
      "tactical_radio", () -> new BlockItem((Block)TACTICAL_RADIO.get(), new net.minecraft.world.item.Item.Properties())
   );
   /** BP-1：背负电台（胸甲槽），背着 = 随身战术电台。 */
   public static final RegistryObject<Item> BACKPACK_RADIO = ITEMS.register(
      "backpack_radio", com.yourname.radaraddon.item.BackpackRadioItem::new
   );
   /** BP-1：放在地上的背负电台（没有自己的物品，掉落 / 放置都用 {@link #BACKPACK_RADIO}）。 */
   public static final RegistryObject<Block> BACKPACK_RADIO_BLOCK = BLOCKS.register(
      "backpack_radio", com.yourname.radaraddon.block.BackpackRadioBlock::new
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.radionet.BackpackRadioBlockEntity>> BACKPACK_RADIO_BE = BLOCK_ENTITIES.register(
      "backpack_radio",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.radionet.BackpackRadioBlockEntity::new, new Block[]{(Block)BACKPACK_RADIO_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<BlockEntityType<TacticalRadioBlockEntity>> TACTICAL_RADIO_BE = BLOCK_ENTITIES.register(
      "tactical_radio",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               TacticalRadioBlockEntity::new, new Block[]{(Block)TACTICAL_RADIO.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Item> ADVENTURE_DAILY = ITEMS.register(
      "adventure_daily", NewsPaperItem::new
   );
   /** STRIKE-1：公司轰炸合同的侦察照片（新增 ID；NBT StrikePhoto 带照片字节）。 */
   public static final RegistryObject<Item> RECON_PHOTO = ITEMS.register(
      "recon_photo", com.yourname.radaraddon.item.ReconPhotoItem::new
   );
   public static final RegistryObject<Block> INDUSTRY_GATE = BLOCKS.register("industry_gate", IndustryGateBlock::new);
   public static final RegistryObject<Item> INDUSTRY_GATE_ITEM = ITEMS.register(
      "industry_gate", () -> new BlockItem((Block)INDUSTRY_GATE.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> RUNWAY = BLOCKS.register("runway", RunwayBlock::new);
   public static final RegistryObject<Item> RUNWAY_ITEM = ITEMS.register(
      "runway", () -> new BlockItem((Block)RUNWAY.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<RunwayBlockEntity>> RUNWAY_BE = BLOCK_ENTITIES.register(
      "runway",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(RunwayBlockEntity::new, new Block[]{(Block)RUNWAY.get()}).build(null)
   );
   public static final RegistryObject<Block> ENGINE_TELEGRAPH_BLOCK = BLOCKS.register(
      "engine_telegraph",
      () -> new EngineTelegraphBlock(
            Properties.of().mapColor(MapColor.COLOR_BROWN).strength(3.0F, 5.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> ENGINE_TELEGRAPH_ITEM = ITEMS.register(
      "engine_telegraph", () -> new BridgeGeoBlockItem((Block)ENGINE_TELEGRAPH_BLOCK.get(), new net.minecraft.world.item.Item.Properties(), "engine_telegraph")
   );
   public static final RegistryObject<BlockEntityType<EngineTelegraphBlockEntity>> ENGINE_TELEGRAPH_ENTITY = BLOCK_ENTITIES.register(
      "engine_telegraph",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               EngineTelegraphBlockEntity::new, new Block[]{(Block)ENGINE_TELEGRAPH_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> STEERING_GEAR_BLOCK = BLOCKS.register(
      "steering_gear",
      () -> new SteeringGearBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F, 5.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> STEERING_GEAR_ITEM = ITEMS.register(
      "steering_gear", () -> new BridgeGeoBlockItem((Block)STEERING_GEAR_BLOCK.get(), new net.minecraft.world.item.Item.Properties(), "steering_gear")
   );
   public static final RegistryObject<BlockEntityType<SteeringGearBlockEntity>> STEERING_GEAR_ENTITY = BLOCK_ENTITIES.register(
      "steering_gear",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               SteeringGearBlockEntity::new, new Block[]{(Block)STEERING_GEAR_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> HOVER_YAW_BLOCK = BLOCKS.register(
      "hover_yaw",
      () -> new HoverYawBlock(
            Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> HOVER_YAW_ITEM = ITEMS.register(
      "hover_yaw", () -> new BlockItem((Block)HOVER_YAW_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<HoverYawBlockEntity>> HOVER_YAW_ENTITY = BLOCK_ENTITIES.register(
      "hover_yaw",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               HoverYawBlockEntity::new, new Block[]{(Block)HOVER_YAW_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> AIRSHIP_DRIVE_COUPLER_BLOCK = BLOCKS.register(
      "airship_drive_coupler",
      () -> new AirshipDriveCouplerBlock(
            Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> AIRSHIP_DRIVE_COUPLER_ITEM = ITEMS.register(
      "airship_drive_coupler", () -> new BlockItem((Block)AIRSHIP_DRIVE_COUPLER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirshipDriveCouplerBlockEntity>> AIRSHIP_DRIVE_COUPLER_ENTITY = BLOCK_ENTITIES.register(
      "airship_drive_coupler",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirshipDriveCouplerBlockEntity::new, new Block[]{(Block)AIRSHIP_DRIVE_COUPLER_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> AIRSHIP_HELM_CONSOLE_BLOCK = BLOCKS.register(
      "airship_helm_console",
      () -> new AirshipHelmConsoleBlock(
            Properties.of().mapColor(MapColor.COLOR_GRAY).strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> AIRSHIP_HELM_CONSOLE_ITEM = ITEMS.register(
      "airship_helm_console", () -> new BlockItem((Block)AIRSHIP_HELM_CONSOLE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirshipHelmConsoleBlockEntity>> AIRSHIP_HELM_CONSOLE_ENTITY = BLOCK_ENTITIES.register(
      "airship_helm_console",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirshipHelmConsoleBlockEntity::new, new Block[]{(Block)AIRSHIP_HELM_CONSOLE_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<AirshipHelmMenu>> AIRSHIP_HELM_MENU = MENUS.register(
      "airship_helm", () -> IForgeMenuType.create((windowId, inv, data) -> new AirshipHelmMenu(windowId, inv, data))
   );
   public static final RegistryObject<Block> AIRSHIP_BALLAST_BLOCK = BLOCKS.register(
      "airship_ballast",
      () -> new AirshipBallastBlock(
            Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> AIRSHIP_BALLAST_ITEM = ITEMS.register(
      "airship_ballast", () -> new BlockItem((Block)AIRSHIP_BALLAST_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirshipBallastBlockEntity>> AIRSHIP_BALLAST_ENTITY = BLOCK_ENTITIES.register(
      "airship_ballast",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirshipBallastBlockEntity::new, new Block[]{(Block)AIRSHIP_BALLAST_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> AIRSHIP_GASBAG_BLOCK = BLOCKS.register(
      "airship_gasbag",
      () -> new AirshipGasbagBlock(
            Properties.of().mapColor(MapColor.WOOL).strength(0.8F, 0.5F).sound(SoundType.WOOL).ignitedByLava()
         )
   );
   public static final RegistryObject<Item> AIRSHIP_GASBAG_ITEM = ITEMS.register(
      "airship_gasbag", () -> new BlockItem((Block)AIRSHIP_GASBAG_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AirshipGasbagBlockEntity>> AIRSHIP_GASBAG_ENTITY = BLOCK_ENTITIES.register(
      "airship_gasbag",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AirshipGasbagBlockEntity::new, new Block[]{(Block)AIRSHIP_GASBAG_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> SUBMERSIBLE_CONTROLLER_BLOCK = BLOCKS.register(
      "submersible_controller",
      () -> new SubmersibleControllerBlock(Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3.5F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> SUBMERSIBLE_CONTROLLER_ITEM = ITEMS.register(
      "submersible_controller", () -> new BlockItem((Block)SUBMERSIBLE_CONTROLLER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> TORPEDO_NET_BLOCK = BLOCKS.register(
      "torpedo_net", TorpedoNetBlock::new
   );
   public static final RegistryObject<Item> TORPEDO_NET_ITEM = ITEMS.register(
      "torpedo_net", () -> new BlockItem((Block)TORPEDO_NET_BLOCK.get(), new Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<SubmersibleControllerBlockEntity>> SUBMERSIBLE_CONTROLLER_ENTITY = BLOCK_ENTITIES.register(
      "submersible_controller",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               SubmersibleControllerBlockEntity::new, new Block[]{(Block)SUBMERSIBLE_CONTROLLER_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<MenuType<SubmersibleControllerMenu>> SUBMERSIBLE_CONTROLLER_MENU = MENUS.register(
      "submersible_controller", () -> IForgeMenuType.create((windowId, inv, data) -> new SubmersibleControllerMenu(windowId, inv, data))
   );
   public static final RegistryObject<MenuType<HeliRotorMenu>> HELI_ROTOR_MENU = MENUS.register(
      "heli_rotor", () -> IForgeMenuType.create((windowId, inv, data) -> new HeliRotorMenu(windowId, inv, data))
   );
   public static final RegistryObject<Block> PERISCOPE_BLOCK = BLOCKS.register(
      "periscope", () -> new PeriscopeBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops())
   );
   public static final RegistryObject<Item> PERISCOPE_ITEM = ITEMS.register(
      "periscope", () -> new BlockItem((Block)PERISCOPE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<PeriscopeBlockEntity>> PERISCOPE_ENTITY = BLOCK_ENTITIES.register(
      "periscope",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(PeriscopeBlockEntity::new, new Block[]{(Block)PERISCOPE_BLOCK.get()})
            .build(null)
   );
   public static final RegistryObject<Block> CANNON_SCOPE_BLOCK = BLOCKS.register(
      "cannon_scope",
      () -> new CannonScopeBlock(
            Properties.of().mapColor(MapColor.COLOR_GRAY).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> CANNON_SCOPE_ITEM = ITEMS.register(
      "cannon_scope",
      () -> new com.yourname.radaraddon.item.CannonScopeItem(
            (Block)CANNON_SCOPE_BLOCK.get(), new net.minecraft.world.item.Item.Properties().stacksTo(16))
   );
   public static final RegistryObject<BlockEntityType<CannonScopeBlockEntity>> CANNON_SCOPE_ENTITY = BLOCK_ENTITIES.register(
      "cannon_scope",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               CannonScopeBlockEntity::new, new Block[]{(Block)CANNON_SCOPE_BLOCK.get()}
            )
            .build(null)
   );
   public static final RegistryObject<Block> BATTERY_TELESCOPE_BLOCK = BLOCKS.register(
      "battery_telescope",
      () -> new com.yourname.radaraddon.block.BatteryTelescopeBlock(
            Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F, 4.0F).sound(SoundType.METAL)
                  .requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> BATTERY_TELESCOPE_ITEM = ITEMS.register(
      "battery_telescope",
      () -> new BlockItem((Block)BATTERY_TELESCOPE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.block.entity.BatteryTelescopeBlockEntity>> BATTERY_TELESCOPE_ENTITY =
      BLOCK_ENTITIES.register(
         "battery_telescope",
         () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
                  com.yourname.radaraddon.block.entity.BatteryTelescopeBlockEntity::new,
                  new Block[]{(Block)BATTERY_TELESCOPE_BLOCK.get()}
               )
               .build(null)
      );
   public static final RegistryObject<Block> LASER_TARGETING_POD_BLOCK = BLOCKS.register(
      "laser_targeting_pod",
      () -> new LaserTargetingPodBlock(
            Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> LASER_TARGETING_POD_ITEM = ITEMS.register(
      "laser_targeting_pod", () -> new BlockItem((Block)LASER_TARGETING_POD_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> ELECTROOPTICALPOD_2_BLOCK = BLOCKS.register(
      "electroopticalpod_2",
      () -> new ElectroOpticalPod2Block(
            Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> ELECTROOPTICALPOD_2_ITEM = ITEMS.register(
      "electroopticalpod_2", () -> new BlockItem((Block)ELECTROOPTICALPOD_2_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> EW_POD_BLOCK = BLOCKS.register(
      "ew_pod",
      () -> new EwPodBlock(
            Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> EW_POD_ITEM = ITEMS.register(
      "ew_pod", () -> new BlockItem((Block)EW_POD_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<EwPodBlockEntity>> EW_POD_BE = BLOCK_ENTITIES.register(
      "ew_pod",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               EwPodBlockEntity::new,
               (Block)EW_POD_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> GROUND_EW_BLOCK = BLOCKS.register(
      "ground_ew",
      () -> new GroundEwBlock(
            Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> GROUND_EW_ITEM = ITEMS.register(
      "ground_ew", () -> new BlockItem((Block)GROUND_EW_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<GroundEwBlockEntity>> GROUND_EW_BE = BLOCK_ENTITIES.register(
      "ground_ew",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               GroundEwBlockEntity::new,
               (Block)GROUND_EW_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> AI_GROUND_EW_BLOCK = BLOCKS.register(
      "ai_ground_ew",
      () -> new AiGroundEwBlock(
            Properties.of().mapColor(MapColor.COLOR_BLACK).strength(2.5F, 4.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
         )
   );
   public static final RegistryObject<Item> AI_GROUND_EW_ITEM = ITEMS.register(
      "ai_ground_ew", () -> new BlockItem((Block)AI_GROUND_EW_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<AiGroundEwBlockEntity>> AI_GROUND_EW_BE = BLOCK_ENTITIES.register(
      "ai_ground_ew",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               AiGroundEwBlockEntity::new,
               (Block)AI_GROUND_EW_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> TARGET_POINTER_BLOCK = BLOCKS.register(
      "targetpointerblock",
      () -> new TargetPointerBlock(
            Properties.of().mapColor(MapColor.METAL).strength(1.0F, 10.0F).sound(SoundType.METAL).noOcclusion()
               .isRedstoneConductor((bs, br, bp) -> false)
         )
   );
   public static final RegistryObject<Item> TARGET_POINTER_ITEM = ITEMS.register(
      "targetpointerblock", () -> new BlockItem((Block)TARGET_POINTER_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<TargetPointerBlockEntity>> TARGET_POINTER_BE = BLOCK_ENTITIES.register(
      "targetpointerblock",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               TargetPointerBlockEntity::new,
               (Block)TARGET_POINTER_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> DS_CONSOLE_BLOCK = BLOCKS.register(
      "ds_console",
      () -> new DsConsoleBlock(
            Properties.of().mapColor(MapColor.COLOR_CYAN).strength(2.5F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
         )
   );
   public static final RegistryObject<Item> DS_CONSOLE_ITEM = ITEMS.register(
      "ds_console", () -> new BlockItem((Block)DS_CONSOLE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<DsConsoleBlockEntity>> DS_CONSOLE_BE = BLOCK_ENTITIES.register(
      "ds_console",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               DsConsoleBlockEntity::new,
               (Block)DS_CONSOLE_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> DS_FIGURINE_BLOCK = BLOCKS.register(
      "ds_figurine",
      () -> new com.yourname.radaraddon.deadlystrike.DsFigurineBlock(
            Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(1.5F, 6.0F).sound(SoundType.METAL).noOcclusion()
         )
   );
   public static final RegistryObject<Item> DS_FIGURINE_ITEM = ITEMS.register(
      "ds_figurine", () -> new com.yourname.radaraddon.item.DsFigurineBlockItem(
            (Block)DS_FIGURINE_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity>> DS_FIGURINE_BE = BLOCK_ENTITIES.register(
      "ds_figurine",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity::new,
               (Block)DS_FIGURINE_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> CANNONSCOPE_1_BLOCK = BLOCKS.register(
      "cannonscope_1",
      () -> new CannonScope1Block(
            Properties.of().mapColor(MapColor.METAL).strength(2.0F, 4.0F).sound(SoundType.METAL).noOcclusion(),
            1
         )
   );
   public static final RegistryObject<Item> CANNONSCOPE_1_ITEM = ITEMS.register(
      "cannonscope_1",
      () -> new com.yourname.radaraddon.item.ModernCannonScopeItem(
            (Block)CANNONSCOPE_1_BLOCK.get(), new net.minecraft.world.item.Item.Properties().stacksTo(1))
   );
   public static final RegistryObject<Block> CANNONSCOPE_2_BLOCK = BLOCKS.register(
      "cannonscope_2",
      () -> new CannonScope1Block(
            Properties.of().mapColor(MapColor.METAL).strength(2.0F, 4.0F).sound(SoundType.METAL).noOcclusion(),
            2
         )
   );
   public static final RegistryObject<Item> CANNONSCOPE_2_ITEM = ITEMS.register(
      "cannonscope_2",
      () -> new com.yourname.radaraddon.item.ModernCannonScopeItem(
            (Block)CANNONSCOPE_2_BLOCK.get(), new net.minecraft.world.item.Item.Properties().stacksTo(1))
   );
   public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity>> MODERN_CANNON_SCOPE_ENTITY =
      BLOCK_ENTITIES.register(
         "cannonscope",
         () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
                  com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity::new,
                  new Block[]{(Block)CANNONSCOPE_1_BLOCK.get(), (Block)CANNONSCOPE_2_BLOCK.get()}
               )
               .build(null)
      );
   public static final RegistryObject<BlockEntityType<LaserTargetingPodBlockEntity>> LASER_TARGETING_POD_ENTITY = BLOCK_ENTITIES.register(
      "laser_targeting_pod",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               LaserTargetingPodBlockEntity::new,
               (Block)LASER_TARGETING_POD_BLOCK.get(),
               (Block)ELECTROOPTICALPOD_2_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<EntityType<PeriscopeCameraEntity>> PERISCOPE_CAMERA = ENTITIES.register(
      "periscope_camera",
      () -> EntityType.Builder.<PeriscopeCameraEntity>of(PeriscopeCameraEntity::new, MobCategory.MISC)
            .sized(0.1F, 0.1F)
            .noSave()
            .noSummon()
            .fireImmune()
            .clientTrackingRange(0)
            .updateInterval(1)
            .build("periscope_camera")
   );
   public static final RegistryObject<Item> WARIUM_FRAG = ITEMS.register(
      "warium_frag", () -> new Item(new Item.Properties())
   );
   public static final RegistryObject<EntityType<WariumFragEntity>> WARIUM_FRAG_ENTITY = ENTITIES.register(
      "warium_frag",
      () -> EntityType.Builder.<WariumFragEntity>of(WariumFragEntity::new, MobCategory.MISC)
            .setCustomClientFactory(WariumFragEntity::new)
            .setShouldReceiveVelocityUpdates(true)
            .setTrackingRange(48)
            .setUpdateInterval(2)
            .sized(0.15F, 0.15F)
            .clientTrackingRange(48)
            .noSave()
            .build("warium_frag")
   );
   public static final RegistryObject<Block> SENSOR_DISPLAY_BLOCK = BLOCKS.register(
      "sensor_display",
      () -> new SensorDisplayBlock(Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F, 4.0F).sound(SoundType.METAL)
              .noOcclusion().isRedstoneConductor((s, g, p) -> false)
              .isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false))
   );
   public static final RegistryObject<Item> SENSOR_DISPLAY_ITEM = ITEMS.register(
      "sensor_display", () -> new BlockItem((Block)SENSOR_DISPLAY_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<Block> HUD_DISPLAY_BLOCK = BLOCKS.register(
      "hud_display",
      () -> new HudDisplayBlock(Properties.of().mapColor(MapColor.NONE).strength(0.3F).sound(SoundType.GLASS)
              .noOcclusion().isRedstoneConductor((s, g, p) -> false)
              .isSuffocating((s, g, p) -> false).isViewBlocking((s, g, p) -> false))
   );
   public static final RegistryObject<Item> HUD_DISPLAY_ITEM = ITEMS.register(
      "hud_display", () -> new BlockItem((Block)HUD_DISPLAY_BLOCK.get(), new net.minecraft.world.item.Item.Properties())
   );
   public static final RegistryObject<BlockEntityType<SensorDisplayBlockEntity>> SENSOR_DISPLAY_ENTITY = BLOCK_ENTITIES.register(
      "sensor_display",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
               SensorDisplayBlockEntity::new,
               (Block)SENSOR_DISPLAY_BLOCK.get(),
               (Block)HUD_DISPLAY_BLOCK.get()
            )
            .build(null)
   );
   public static final RegistryObject<Block> FIRE_BLOCK = BLOCKS.register("fire", () -> new FireBlock(Properties.of().mapColor(MapColor.COLOR_RED)));
   public static final RegistryObject<BlockEntityType<FireBlockEntity>> FIRE_ENTITY = BLOCK_ENTITIES.register(
      "fire",
      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(FireBlockEntity::new, new Block[]{(Block)FIRE_BLOCK.get()}).build(null)
   );
   public static final RegistryObject<BlockEntityType<HeliRotorBlockEntity>> HELI_ROTOR_ENTITY = RotorRegistry.createEntityType();
   public static final RegistryObject<Item> HELI_ROTOR_ITEM = RotorRegistry.ITEMS.get(RotorKind.HELI_2);
   public static final RegistryObject<Item> LARGE_HELI_ROTOR_ITEM = RotorRegistry.ITEMS.get(RotorKind.LARGE_2);
   public static final RegistryObject<Item> TAIL_ROTOR_ITEM = RotorRegistry.ITEMS.get(RotorKind.TAIL);
   public static final RegistryObject<CreativeModeTab> RADAR_ADDON_TAB = CREATIVE_MODE_TABS.register(
      "radaraddon_tab", RadarAddonCreativeTabs::all
   );
   // CTAB-1: bread_deco / fleet_missiles / heavy_bombs tabs folded into RADAR_ADDON_TAB (sub-category buttons).

   public RadarAddonMod() {
      com.yourname.radaraddon.industry.Industry.init();
      com.yourname.radaraddon.quad.QuadRegistry.init();
      com.yourname.radaraddon.campaign.CampaignNetwork.init();
      com.yourname.radaraddon.ai.tac.HeliNet.init();
      IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
      com.yourname.radaraddon.factory.FactoryBlocks.register(bus);
      com.yourname.radaraddon.cannon.AircraftCannonRegistry.register(bus);
      com.yourname.radaraddon.siren.DiveSirenRegistry.register(bus);
      com.yourname.radaraddon.tank.TankContent.register(bus);
      com.yourname.radaraddon.cannon.CannonSettingsNetwork.register();
      com.yourname.radaraddon.cannon.seat.SeatCannonNetwork.register();
      com.yourname.radaraddon.factory.FactoryNetwork.init();
      com.yourname.radaraddon.fleet.FleetRegistry.register(bus);
      com.yourname.radaraddon.linecharge.LineChargeRegistry.register(bus);
      com.yourname.radaraddon.cannon.lance.LanceRegistry.register(bus); // LANCE-1 CBC light lance (own channel radaraddon:light_lance)
      com.yourname.radaraddon.cannon.giant.GiantRegistry.register(bus); // ROT-2b giant rotary cannon (new ids rotary_giant_*, rotary_ammo_box; no channel)
      com.yourname.radaraddon.cannon.rotary.RotarySounds.register(bus); // ROT-1 small rotary cannon firing sounds (new ids rotary_cannon_burst_*)
      com.yourname.radaraddon.rappel.RappelRegistry.register(bus); // RP-1 helicopter rappel anchor
      com.yourname.radaraddon.parachute.ParachuteRegistry.register(bus); // PC-1 parachute
      com.yourname.radaraddon.vehicle.tree.TreeFallRegistry.register(bus); // TC-1 falling tree entity (new id: falling_tree)
      com.yourname.radaraddon.vehicle.building.StructureRegistry.register(bus);
      com.yourname.radaraddon.ai.ship.core.ShipCoreRegistry.register(bus); // SH-2 ship AI core block
      com.yourname.radaraddon.ai.ground.core.GroundCoreRegistry.register(bus); // GV-1 ground AI core block (PL-007)
      com.yourname.radaraddon.vehicle.ladder.BoardingLadderRegistry.register(bus);
      com.yourname.radaraddon.airc.game.AircRegistry.register(bus); // AIRC: bilge pump (new ids: airc_pump)
      com.yourname.radaraddon.munitions.heavy.HeavyBombRegistry.register(bus);
      com.yourname.radaraddon.munitions.kg.KgBombRegistry.register(bus);
      com.yourname.radaraddon.antimissile.AmRegistry.register(bus);
      com.yourname.radaraddon.beampd.BeamPdRegistry.register(bus);
      com.yourname.radaraddon.bombsight.NordenSightRegistry.register(bus); // NB-1 Norden bombsight
      com.yourname.radaraddon.limb.LimbRegistry.register(bus); // LIMB-1 mechanical limb (new ids: limb_base, limb_joint)
      com.yourname.radaraddon.turret.TurretRegistry.register(bus); // PL-023 turret loader (new id: turret_ring)
      ModParticles.PARTICLE_TYPES.register(bus);
      com.yourname.radaraddon.logistics.LogisticsRegistry.register(bus);
      ModSounds.SOUND_EVENTS.register(bus);
      com.yourname.radaraddon.sfx.hit.HitSfxSounds.SOUND_EVENTS.register(bus); // SFX-HIT-1: 81 new hit / flyby sound ids
      BLOCKS.register(bus);
      ITEMS.register(bus);
      // IB-1 大号交错负重轮：VS 方块质量按叠的层数（只管这个方块，其余照 VS 数据包 / 默认）
      com.yourname.radaraddon.vs2.VsPhysics.registerBlockMass("track_heavy_interleave_big", state ->
            state.getBlock() instanceof com.yourname.radaraddon.vehicle.wheel.TrackIbBlock
                  ? com.yourname.radaraddon.vehicle.wheel.TrackPose.ibMass(com.yourname.radaraddon.vehicle.wheel.TrackIbBlock.layers(state)) : null);
      // GT-1 巨型履带部件：VS 方块质量（每格，极重）；GT-1 R3 负重轮整格 / 端轮最下一排不进 VS 船体碰撞（车轮物理托着，GiantKind.noShipCollision）
      for (com.yourname.radaraddon.vehicle.wheel.GiantKind gk : com.yourname.radaraddon.vehicle.wheel.GiantKind.values()) {
         com.yourname.radaraddon.vs2.VsPhysics.registerBlockMass("track_giant_" + gk.id, state ->
               com.yourname.radaraddon.vehicle.wheel.GiantParts.kindOf(state) == gk ? gk.massPerBlock : null,
               state -> com.yourname.radaraddon.vehicle.wheel.GiantParts.kindOf(state) == gk
                     && gk.noShipCollision(state.getValue(com.yourname.radaraddon.vehicle.wheel.GiantParts.PART)));
      }
      com.yourname.radaraddon.bread.deco.BreadDecoBlocks.BLOCKS.register(bus);
      com.yourname.radaraddon.bread.deco.BreadDecoBlocks.ITEMS.register(bus);
      com.yourname.radaraddon.industry.IndustryDim.register(bus);
      com.yourname.radaraddon.activity.ActivityDim.register(bus);
      BLOCK_ENTITIES.register(bus);
      com.yourname.radaraddon.heliircm.HeliIrcmRegistry.register(bus);
      MENUS.register(bus);
      ENTITIES.register(bus);
      com.yourname.radaraddon.deadlystrike.DsFigurineLuckyAura.EFFECTS.register(bus);
      CREATIVE_MODE_TABS.register(bus);
      MianbaosModernwarfareMod.hook(bus);
      // AIRC-3a: the switches of the air chambers (config/radaraddon-airc.toml, both sides).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.airc.game.AircConfig.SPEC,
         com.yourname.radaraddon.airc.game.AircConfig.FILE);
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.vehicle.wheel.AircraftImpactConfig.SPEC,
         com.yourname.radaraddon.vehicle.wheel.AircraftImpactConfig.FILE);
      // VSPEED-2: terrain ahead of fast ships, riders do not wait for chunks (config/radaraddon-vsahead.toml).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.vs2.VsAheadConfig.SPEC,
         com.yourname.radaraddon.vs2.VsAheadConfig.FILE);
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.munition.runtime.MunitionRuntimeConfig.SPEC,
         "radaraddon-munition.toml");
      // PL-024 A: looking after Distant Horizons on a dedicated server (config/radaraddon-dh.toml).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.dh.DhConfig.SPEC,
         com.yourname.radaraddon.dh.DhConfig.FILE);
      // PL-024 B: rough ground ahead of fast aircraft, drawn by Distant Horizons (config/radaraddon-dhground.toml; own channel).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.dhground.DhGroundConfig.SPEC,
         com.yourname.radaraddon.dhground.DhGroundConfig.FILE);
      com.yourname.radaraddon.dhground.DhGroundNetwork.init();
      com.yourname.radaraddon.weather.net.WeatherNetwork.init();
      com.yourname.radaraddon.testflight.craft.CraftNetwork.init();
      com.yourname.radaraddon.siren.DiveSirenNetwork.init();
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.COMMON,com.yourname.radaraddon.weather.WeatherConfig.SPEC,"radaraddon-weather.toml");
      // LIMB-IK2: the tentacles' motion, ik2 | legacy (config/radaraddon-limb.toml, both sides).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.limb.LimbTentacleConfig.SPEC,
         com.yourname.radaraddon.limb.LimbTentacleConfig.FILE);
      // ZONE-1 v3: defaults of a new world's single campaign zone (config/radaraddon-zone.toml; the world's zone file wins once written).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.COMMON,
         com.yourname.radaraddon.campaign.CampaignZoneConfig.SPEC,
         com.yourname.radaraddon.campaign.CampaignZoneConfig.FILE);
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.SERVER,
         com.yourname.radaraddon.campaign.soldier.GasMaskConfig.SPEC, "radaraddon-fallout-server.toml");
      // PL-014 D3: per-world server switches for tactical radio / Milu support (serverconfig/radaraddon-radio-server.toml).
      net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
         net.minecraftforge.fml.config.ModConfig.Type.SERVER,
         com.yourname.radaraddon.radionet.RadioServerConfig.SPEC,
         com.yourname.radaraddon.radionet.RadioServerConfig.FILE);
      if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
         net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
            net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
            com.yourname.radaraddon.client.eo.EoTgpClientConfig.SPEC,
            "radaraddon-eo-tgp-client.toml");
         net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
            net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
            com.yourname.radaraddon.client.rcws.RcwsClientConfig.SPEC,
            com.yourname.radaraddon.client.rcws.RcwsClientConfig.FILE);
         net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
            net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
            com.yourname.radaraddon.client.vsr.ShipRenderHealConfig.SPEC,
            com.yourname.radaraddon.client.vsr.ShipRenderHealConfig.FILE);
         net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
            net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
            com.yourname.radaraddon.client.HitSfxClientConfig.SPEC,
            com.yourname.radaraddon.client.HitSfxClientConfig.FILE); // SFX-HIT-1
         net.minecraftforge.fml.ModLoadingContext.get().registerConfig(
            net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
            com.yourname.radaraddon.client.vapor.VaporConfig.SPEC,
            com.yourname.radaraddon.client.vapor.VaporConfig.FILE); // VAPOR-1
      }
      com.yourname.radaraddon.vs2.RadarShipForceInducer.register();
      bus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(
               () -> {
                  installBuildIdentity();
                  com.yourname.radaraddon.vs2.RadarShipForceInducer.register();
                  com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes.prepare();
                  com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.boot();
                  com.yourname.radaraddon.radar.RadarFeedOps.boot();
                  com.yourname.radaraddon.cannon.naval.NavalBreechMovement.boot();
                  com.yourname.radaraddon.compat.create.RadarCreateMovement.boot();
                  RadarAddonNetwork.register();
                  com.yourname.radaraddon.network.RcwsNetwork.register();
                  com.yourname.radaraddon.sfx.hit.HitSfxNetwork.register(); // SFX-HIT-1: radaraddon:hitsfx protocol 1
                  com.yourname.radaraddon.network.RadioNetChannel.register(); // PL-014 R2/D7: radaraddon:radionet (protocol in RadioNetChannel)
                  com.yourname.radaraddon.network.ExtNetwork.register();
                  com.yourname.radaraddon.network.CatapultNetwork.register();
                  com.yourname.radaraddon.bombsight.net.NordenNetwork.register(); // NB-1 / CCIP-1: radaraddon:bombsight (protocol in NordenNetwork)
                  com.yourname.radaraddon.eventveh.net.EventVehNetwork.register(); // PL-010: radaraddon:event protocol 1
                  com.yourname.radaraddon.eventplatform.EventNetwork.register();
                  com.yourname.radaraddon.roulette.net.RouletteNetwork.register(); // ROULETTE-1: radaraddon:roulette protocol 1
                  com.yourname.radaraddon.network.TrackNetwork.register();
                  com.yourname.radaraddon.network.RotorNetwork.register();
                  com.yourname.radaraddon.airc.game.AircNetwork.register(); // AIRC-3: radaraddon:airc protocol 1 (the water in ships' pools, server to client)
                  com.yourname.radaraddon.parachute.DragChuteNetwork.register(); // PC-5 r5: radaraddon:drag_chute protocol 1 (HUD drag chute key)
                  com.yourname.radaraddon.parachute.ParachuteNetwork.register(); // PC-6: radaraddon:parachute protocol 1 (pull the worn T-5 pack)
                  com.yourname.radaraddon.limb.LimbDriveNetwork.register(); // LIMB-5: radaraddon:limb_drive protocol 1 (a walker driver's keys)
                  com.yourname.radaraddon.ecs2.Ecs2Network.register();
                  com.yourname.radaraddon.munition.runtime.net.MunitionNetwork.register();
                  com.yourname.radaraddon.observer.net.ObserverNetwork.register();
                  com.yourname.radaraddon.eo.net.EoNetwork.register();
                  com.yourname.radaraddon.rounds.RoundNetwork.register();
                  com.yourname.radaraddon.deadlystrike.DsPolicyChannel.register();
                  com.yourname.radaraddon.deadlystrike.DsAssetChannel.register();
                  com.yourname.radaraddon.deadlystrike.DsFigurineChannel.register();
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)ILLUMINATION_SHELL_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)GUIDED_SHELL_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)CANNON_MISSILE_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)CLUSTER_MUNITION_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)EMP_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)GAS_SHELL_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)RAP_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)NAVAL_AP_SHELL_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)NAVAL_HE_SHELL_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)NAVAL_NUKE_SHELL_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)NAVAL_AP_SHOT_ENTITY.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)NAVAL_LANDING_POD_ENTITY.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)GRAPPLE_HOOK_ENTITY.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)TANK_APFSDS_ENTITY.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
                  );
                  MunitionPropertiesHandler.registerBlockPropellantHandler(
                     NAVAL_POWDER_CHARGE_BLOCK.get(), CBCMunitionPropertiesHandlers.POWDER_CHARGE
                  );
                  MunitionPropertiesHandler.registerProjectileHandler(
                     (EntityType)HEAVY_ROCKET_ENTITY.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                  );
                  ArmInteractionPointType.register(new RocketRackArmInteractionPointType(new ResourceLocation("radaraddon", "rocket_rack")));
                  ArmInteractionPointType.register(new com.yourname.radaraddon.munition.MunitionRackArmInteractionPointType(new ResourceLocation("radaraddon", "munition_rack")));
                  ArmInteractionPointType.register(new com.yourname.radaraddon.rcws.DualTurretArmType());
                  ArmInteractionPointType.register(new com.yourname.radaraddon.block.CiwsArmInteractionPointType(new ResourceLocation("radaraddon", "ciws")));
                  com.yourname.radaraddon.vs2.VS2ReflectionHelper.pairWorldEntityHandler(ORDINANCE_MISSILE.get());
                  com.yourname.radaraddon.vs2.VS2ReflectionHelper.pairWorldEntityHandler(com.yourname.radaraddon.quad.QuadRegistry.MISSILE.get());
                  com.yourname.radaraddon.vs2.VS2ReflectionHelper.pairMunitionWorldHandlers();
                  com.yourname.radaraddon.debug.WorldTelemetry.installCrashCallable();
                  try {
                     if (net.minecraftforge.fml.ModList.get().isLoaded("computercraft")) {
                        Class.forName("com.yourname.radaraddon.compat.cc.CcPeripherals")
                           .getMethod("register")
                           .invoke(null);
                     }
                  } catch (Throwable t) {
                     LOGGER.warn("[radaraddon] CC peripheral register skipped: {}", t.toString());
                  }
                  preloadTickPathClasses();
               }
            ));
   }

   static {
      RotorRegistry.bootstrap();
      com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes.prepare();
      // 注册表未就绪时不要 Class.forName 弹道导弹（会提前 new Block，facing 落到 minecraft:air）。
      ClassLoader cl = RadarAddonMod.class.getClassLoader();
      String[] early = {
         "com.yourname.radaraddon.munitions.EarthPenetratorOps",
         "com.yourname.radaraddon.block.entity.AirborneRadarTarget",
         "com.yourname.radaraddon.block.entity.AirborneMissileTrack",
         "com.yourname.radaraddon.airborne.AirborneCrewBus",
         "com.yourname.radaraddon.wingman.WingmanMode",
         "com.yourname.radaraddon.wingman.WingmanBehaviorKind",
         "com.yourname.radaraddon.wingman.WingmanPodProfile"
      };
      for (String n : early) {
         preloadOne(cl, n);
      }
   }

   private static void preloadTickPathClasses() {
      ClassLoader cl = RadarAddonMod.class.getClassLoader();
      String[] later = {
         "com.yourname.radaraddon.ordnance.OrdinanceLaunch",
         "com.yourname.radaraddon.ordnance.OrdinanceScan",
         "com.yourname.radaraddon.ordnance.OrdinanceLayout",
         "com.yourname.radaraddon.ordnance.OrdinanceKind",
         "com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight",
         "com.yourname.radaraddon.ordnance.OrdinanceTerrain",
         "com.yourname.radaraddon.ordnance.OrdinanceFirePlan",
         "com.yourname.radaraddon.ordnance.OrdinanceMissileEntity",
         "com.yourname.radaraddon.ordnance.OrdinanceLaunchDust",
         "com.yourname.radaraddon.ordnance.OrdinanceTrail",
         "com.yourname.radaraddon.ordnance.OrdinanceBuild",
         "com.yourname.radaraddon.ordnance.OrdinanceWarhead",
         "com.yourname.radaraddon.ordnance.OrdinanceGuidance",
         "com.yourname.radaraddon.menu.OrdinanceEngineData",
         "com.yourname.radaraddon.menu.OrdinanceTankData",
         "com.yourname.radaraddon.menu.OrdinanceEngineMenu",
         "com.yourname.radaraddon.menu.OrdinanceTankMenu",
         "com.yourname.radaraddon.munitions.GasCloudSnap",
         "com.yourname.radaraddon.munitions.GasCloudTracker",
         "com.yourname.radaraddon.munitions.ClusterSubOps",
         "com.yourname.radaraddon.munitions.ClusterSubPop",
         "com.yourname.radaraddon.firecontrol.BombReleaseOwnState",
         "com.yourname.radaraddon.firecontrol.BombReleaseResult",
         "com.yourname.radaraddon.firecontrol.BombReleaseSolver",
         "com.yourname.radaraddon.bread.procedures.FireBombScorch",
         "com.yourname.radaraddon.bread.cannon.MountedOrdinanceContraption",
         "com.yourname.radaraddon.sensor.SensorCore",
         "com.yourname.radaraddon.sensor.RadarKernel",
         "com.yourname.radaraddon.sensor.PropagationChannel",
         "com.yourname.radaraddon.flight.FlightKernel",
         "com.yourname.radaraddon.sensor.SeenTerrainSlice",
         "com.yourname.radaraddon.radar.RadarTerrainProbe",
         "com.yourname.radaraddon.radar.SeenTerrainAtlas",
         "com.yourname.radaraddon.radar.RadarSightBeam",
         "com.yourname.radaraddon.radar.RadarSightHit",
         "com.yourname.radaraddon.radar.RadarSightContact",
         "com.yourname.radaraddon.radar.RadarSightStamp",
         "com.yourname.radaraddon.radar.RadarSightClimate",
         "com.yourname.radaraddon.radar.RadarSightClutterBin",
         "com.yourname.radaraddon.radar.RadarSightCommands",
         "com.yourname.radaraddon.radar.RadarSightServer",
         "com.yourname.radaraddon.network.RadarSightFramePacket",
         "com.yourname.radaraddon.radar.SensorRf",
         "com.yourname.radaraddon.radar.SensorScanOps",
         "com.yourname.radaraddon.network.SensorFieldParsed",
         "com.yourname.radaraddon.client.RwrBand",
         "com.yourname.radaraddon.client.RwrAudioSnap",
         "com.yourname.radaraddon.network.AirbornePylonSnap",
         "com.yourname.radaraddon.network.FcrSaContact",
         "com.yourname.radaraddon.network.FcrWeaponListEntry",
         "com.yourname.radaraddon.display.SensorDisplayMode",
         "com.yourname.radaraddon.vs2.ShipBlockAccess",
         "com.yourname.radaraddon.vs2.PhysicsIslandSnap",
         "com.yourname.radaraddon.vs2.ShipForceSnap",
         "com.yourname.radaraddon.vs2.ShipForceAcc",
         "com.yourname.radaraddon.vs2.PhysicsTelemetryDim",
         "com.yourname.radaraddon.vs2.PhysicsTelemetryTrack",
         "com.yourname.radaraddon.guidance.GuidanceContractSpec",
         "com.yourname.radaraddon.BreadMissileVsSafety",
         "com.yourname.radaraddon.BombDropSafe",
         "com.yourname.radaraddon.bread.cannon.FarRocketOps",
         "com.yourname.radaraddon.bread.procedures.FireBombgoProcedure",
         "com.yourname.radaraddon.bread.procedures.Cluster_bomb_changeProcedure",
         "com.yourname.radaraddon.bread.procedures.RackLaunchSpawn",
         "com.yourname.radaraddon.bread.procedures.RackVsLaunch",
         "com.yourname.radaraddon.aam.AamRackSettings",
         "com.yourname.radaraddon.aam.RackTune",
         "com.yourname.radaraddon.aam.RackTuneStorage",
         "com.yourname.radaraddon.aam.RackTuneEvents",
         "com.yourname.radaraddon.company.CompanyOps",
         "com.yourname.radaraddon.company.CompanyEvents",
         "com.yourname.radaraddon.company.tech.WorldTechOps",
         "com.yourname.radaraddon.ops.ServerOpsControl",
         "com.yourname.radaraddon.shipyard.BlueprintImportAuditKind",
         "com.yourname.radaraddon.shipyard.BlueprintImportAuditEntry",
         "com.yourname.radaraddon.aps.ApsCellStatus",
         "com.yourname.radaraddon.aps.ApsCellCache",
         "com.yourname.radaraddon.aps.CiwsGunCache",
         "com.yourname.radaraddon.menu.FilterItemSlot",
         "com.yourname.radaraddon.menu.DeniedMenuSlot",
         "com.yourname.radaraddon.menu.CiwsMenu",
         "com.yourname.radaraddon.menu.MagazineMenu",
         "com.yourname.radaraddon.network.AirborneFcrArmSnap",
         "com.yourname.radaraddon.network.WorldMapSaMun",
         "com.yourname.radaraddon.network.OpsMapHot",
         "com.yourname.radaraddon.network.CbrSyncTrack",
         "com.yourname.radaraddon.network.CbrSyncBattery",
         "com.yourname.radaraddon.network.AirborneEsmPlotSnap",
         "com.yourname.radaraddon.guidance.ArmPilotLockState",
         "com.yourname.radaraddon.campaign.CampaignVehicleBlockEntity",
         "com.yourname.radaraddon.campaign.CampaignVehicles",
         "com.yourname.radaraddon.thermal.ThermalEmitters",
         "com.yourname.radaraddon.network.AntennaDirectoryRow",
         "com.yourname.radaraddon.network.DataLinkStatusRow",
         "com.yourname.radaraddon.network.RadioPresenceMember",
         "com.yourname.radaraddon.network.SquadronSyncData",
         "com.yourname.radaraddon.radio.RadioLogEntry",
         "com.yourname.radaraddon.firecontrol.FireControlSolution",
         "com.yourname.radaraddon.firecontrol.MunitionLoadout",
         "com.yourname.radaraddon.firecontrol.MunitionChargePiece",
         "com.yourname.radaraddon.firecontrol.MunitionProbe",
         "com.yourname.radaraddon.compat.cbcms.CbcMsDualShell",
         "com.yourname.radaraddon.compat.cbcms.CbcMsDualProps",
         "com.yourname.radaraddon.munitions.big_cannon.NavalShellTrailGate",
         // NavalShellTrail is client-only (NavalShellTrailGate reflects into it on the client): not preloaded here (LOG-1).
         "com.yourname.radaraddon.cannon.CannonScopeGpsHold",
         "com.yourname.radaraddon.cannon.CannonScopeGps",
         "com.yourname.radaraddon.cannon.CannonScopeOccupancy",
         "com.yourname.radaraddon.cannon.CannonScopeAimSample",
         "com.yourname.radaraddon.cannon.CannonScopeAim",
         "com.yourname.radaraddon.aps.ApsEngStatus",
         "com.yourname.radaraddon.aps.ApsEngagement",
         "com.yourname.radaraddon.aps.ApsThreatHint",
         "com.yourname.radaraddon.vs2.PhysicsLoad",
         "com.yourname.radaraddon.vs2.VsPipelineMetrics",
         "com.yourname.radaraddon.block.entity.MissileWarningTrack",
         "com.yourname.radaraddon.bread.procedures.McreatorArrow",
         "com.yourname.radaraddon.bread.procedures.BlockPersistentNbt",
         "com.yourname.radaraddon.bread.procedures.BlockFacing",
         "com.yourname.radaraddon.bread.procedures.McreatorTimedLoop",
         "com.yourname.radaraddon.bread.procedures.McreatorEntityUuid",
         "com.yourname.radaraddon.bread.procedures.McreatorGamemode",
         "com.yourname.radaraddon.client.screen.ShipYardBureauHit",
         "com.yourname.radaraddon.client.screen.ShipYardPreviewSel",
         "com.yourname.radaraddon.client.hmd.AirborneHmdTdResult",
         "com.yourname.radaraddon.client.hmd.AirborneHmdHudPos",
         "com.yourname.radaraddon.firecontrol.FireControlTrack",
         "com.yourname.radaraddon.magazine.MagazineHit",
         "com.yourname.radaraddon.navalfc.CounterBatteryTrack",
         "com.yourname.radaraddon.navalfc.CounterBatteryBattery",
         "com.yourname.radaraddon.navalfc.NavalFcPlanClick",
         "com.yourname.radaraddon.navalfc.NavalFcWeaponIntel",
         "com.yourname.radaraddon.client.worldmap.WorldMapSaTrack",
         "com.yourname.radaraddon.client.BridgeDialHit",
         "com.yourname.radaraddon.client.BridgeDialFrame",
         "com.yourname.radaraddon.energy.RadarFeBuffer",
         "com.yourname.radaraddon.client.display.FeedCaptureSnapshot",
         "com.yourname.radaraddon.ai.AiLockWarnSnap",
         "com.yourname.radaraddon.ew.GroundEwSpot",
         "com.yourname.radaraddon.ew.GroundEwIndex",
         "com.yourname.radaraddon.ew.AiGroundEwSpot",
         "com.yourname.radaraddon.ew.AiGroundEwIndex",
         "com.yourname.radaraddon.block.entity.CiwsTurretAnim",
         "com.yourname.radaraddon.aps.AiCiwsTargeting",
         "com.yourname.radaraddon.ai.AiMissileShip",
         "com.yourname.radaraddon.ai.AiMissileShipMem",
         "com.yourname.radaraddon.ai.AiMissileDbg",
         "com.yourname.radaraddon.deadlystrike.DsMissileShipAirframe",
         "com.yourname.radaraddon.deadlystrike.DsBundledAiSchematics",
         "com.yourname.radaraddon.vs2.TaovHelmIndex",
         "com.yourname.radaraddon.vs2.TaovHelmPenaltyFix",
         "com.yourname.radaraddon.mapsyncer.MapSyncerBandwidth",
         "com.yourname.radaraddon.wingman.WingmanMode",
         "com.yourname.radaraddon.wingman.WingmanBehaviorKind",
         "com.yourname.radaraddon.wingman.WingmanPodProfile",
         "com.yourname.radaraddon.wingman.DroneStationBlockEntity",
         "com.yourname.radaraddon.strike.BomberRaidOps",
         "com.yourname.radaraddon.strike.BomberRaidState",
         "com.yourname.radaraddon.strike.BomberRaidPlane",
         "com.yourname.radaraddon.strike.BomberRaidSnap",
         "com.yourname.radaraddon.strike.BomberRaidSavedData",
         "com.yourname.radaraddon.strike.BomberRaidCommands",
         "com.yourname.radaraddon.minefield.GhostMine",
         "com.yourname.radaraddon.minefield.GhostMineKind",
         "com.yourname.radaraddon.minefield.GhostMineSavedData",
         "com.yourname.radaraddon.minefield.GhostMinePulse"
      };
      for (String n : later) {
         preloadOne(cl, n);
      }
   }

   private static void preloadOne(ClassLoader cl, String n) {
      try {
         Class.forName(n, true, cl);
      } catch (Throwable t) {
         LOGGER.error("[radaraddon] preload failed: " + n, t);
      }
   }
}
