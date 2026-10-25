package com.verr1.taov.index.blocks;

import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air.AIAirBlockEntity;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.blocks.ai_helm.AIHelmBlockEntity;
import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.blocks.ai_naval.AINavalBlockEntity;
import com.verr1.taov.blocks.ai_spawner.AISpawnerBlockEntity;
import com.verr1.taov.blocks.anti_boarding_block.AntiBoardingBlockEntity;
import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity;
import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.weapon.block.ExperimentalAIWeaponBlockEntity;
import com.verr1.taov.experimental_naval.weapon.big_cannon.ExperimentalBigCannonControllerBlockEntity;
import com.verr1.taov.unstable.blocks.attacker.AiAttackerBlockEntity;
import com.verr1.taov.unstable.blocks.autocannon.AiAutocannonBlockEntity;
import com.verr1.taov.unstable.blocks.cannon.AiBigCannonBlockEntity;
import com.verr1.taov.unstable.blocks.cruiser.CruiserBlockEntity;
import com.verr1.taov.unstable.blocks.deploy.DirectDeployerBlockEntity;
import com.verr1.taov.unstable.blocks.monitor.MonitorBlockEntity;
import com.verr1.taov.unstable.blocks.schematic.SchematicBlockEntity;

public class TaovAIBlockEntities {
   public static final BlockEntityEntry<CruiserBlockEntity> CRUISER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_cruiser", CruiserBlockEntity::new)
      .validBlock(TaovAIBlocks.CRUISER)
      .register();
   public static final BlockEntityEntry<AiAttackerBlockEntity> AI_JET_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_jet", AiAttackerBlockEntity::new)
      .validBlock(TaovAIBlocks.JET)
      .register();
   public static final BlockEntityEntry<MonitorBlockEntity> AI_MONITOR_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_monitor", MonitorBlockEntity::new)
      .validBlock(TaovAIBlocks.MONITOR)
      .register();
   public static final BlockEntityEntry<SchematicBlockEntity> AI_SCHEMATIC_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_schematic", SchematicBlockEntity::new)
      .validBlock(TaovAIBlocks.SCHEMATIC)
      .register();
   public static final BlockEntityEntry<AiAutocannonBlockEntity> AI_AUTOCANNON_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_autocannon", AiAutocannonBlockEntity::new)
      .validBlock(TaovAIBlocks.AUTO_CANNON)
      .register();
   public static final BlockEntityEntry<AiBigCannonBlockEntity> AI_BIG_CANNON_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_big_cannon", AiBigCannonBlockEntity::new)
      .validBlock(TaovAIBlocks.BIG_CANNON)
      .register();
   public static final BlockEntityEntry<DirectDeployerBlockEntity> AI_DIRECT_DEPLOYER_BLOCKENTITY = ControlCraft.REGISTRATE
      .blockEntity("ai_direct_deployer", DirectDeployerBlockEntity::new)
      .validBlock(TaovAIBlocks.DIRECT_DEPLOYER)
      .register();
   public static final BlockEntityEntry<AIBigCannonControllerBlockEntity> AI_CANNON_CONTROLLER = TaovMod.REGISTRATE
      .blockEntity("ai_big_cannon_controller", AIBigCannonControllerBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_CANNON_CONTROLLER)
      .register();
   public static final BlockEntityEntry<ExperimentalBigCannonControllerBlockEntity> EXPERIMENTAL_BIG_CANNON_CONTROLLER = TaovMod.REGISTRATE
      .blockEntity("experimental_big_cannon_controller", ExperimentalBigCannonControllerBlockEntity::new)
      .validBlock(TaovAIBlocks.EXPERIMENTAL_BIG_CANNON_CONTROLLER)
      .register();
   public static final BlockEntityEntry<AIHelmBlockEntity> AI_HELM = TaovMod.REGISTRATE
      .blockEntity("ai_helm", AIHelmBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_HELM)
      .register();
   public static final BlockEntityEntry<AINavalBlockEntity> AI_NAVAL = TaovMod.REGISTRATE
      .blockEntity("naval_navigator", AINavalBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_NAVAL)
      .register();
   public static final BlockEntityEntry<AIManagerBlockEntity> AI_MANAGER = TaovMod.REGISTRATE
      .blockEntity("ai_manager", AIManagerBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_MANAGER)
      .register();
   public static final BlockEntityEntry<AntiBoardingBlockEntity> ANTI_BOARDING_BLOCK = TaovMod.REGISTRATE
      .blockEntity("anti_boarding_block", AntiBoardingBlockEntity::new)
      .validBlock(TaovAIBlocks.ANTI_BOARDING_BLOCK)
      .register();
   public static final BlockEntityEntry<AIFlightBlockEntity> AI_FLIGHT = TaovMod.REGISTRATE
      .blockEntity("ai_flight", AIFlightBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_FLIGHT)
      .register();
   public static final BlockEntityEntry<AIAirBlockEntity> AI_AIR = TaovMod.REGISTRATE
      .blockEntity("ai_air", AIAirBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_AIR)
      .register();
   public static final BlockEntityEntry<AiAirBlockEntity> EXPERIMENTAL_AI_AIR = TaovMod.REGISTRATE
      .blockEntity("experimental_ai_air", AiAirBlockEntity::new)
      .validBlock(TaovAIBlocks.EXPERIMENTAL_AI_AIR)
      .register();
   public static final BlockEntityEntry<AIWeaponBlockEntity> AI_WEAPON = TaovMod.REGISTRATE
      .blockEntity("ai_weapon", AIWeaponBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_WEAPON)
      .register();
   public static final BlockEntityEntry<ExperimentalAIWeaponBlockEntity> EXPERIMENTAL_AI_WEAPON = TaovMod.REGISTRATE
      .blockEntity("experimental_ai_weapon", ExperimentalAIWeaponBlockEntity::new)
      .validBlock(TaovAIBlocks.EXPERIMENTAL_AI_WEAPON)
      .register();
   public static final BlockEntityEntry<AISpawnerBlockEntity> AI_SPAWNER = TaovMod.REGISTRATE
      .blockEntity("ai_spawner", AISpawnerBlockEntity::new)
      .validBlock(TaovAIBlocks.AI_SPAWNER)
      .register();

   public static void register() {
   }
}
