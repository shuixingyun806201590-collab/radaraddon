package com.verr1.taov.index.blocks;

import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.data.ModelGen;
import com.simibubi.create.foundation.data.SharedProperties;
import com.simibubi.create.foundation.data.TagGen;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air.AIAirBlock;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlock;
import com.verr1.taov.blocks.ai_flight.AIFlightBlock;
import com.verr1.taov.blocks.ai_helm.AIHelmBlock;
import com.verr1.taov.blocks.ai_manager.AIManagerBlock;
import com.verr1.taov.blocks.ai_naval.AINavalBlock;
import com.verr1.taov.blocks.ai_spawner.AISpawnerBlock;
import com.verr1.taov.blocks.anti_boarding_block.AntiBoardingBlock;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockItem;
import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlock;
import com.verr1.taov.blocks.explosive_critical_area.ExplosiveCriticalAreaBlock;
import com.verr1.taov.blocks.flammable_critical_area.FlammableCriticalAreaBlock;
import com.verr1.taov.experimental_ai.ExperimentalAIAirBlock;
import com.verr1.taov.experimental_ai.weapon.block.ExperimentalAIWeaponBlock;
import com.verr1.taov.experimental_naval.weapon.big_cannon.ExperimentalBigCannonControllerBlock;
import com.verr1.taov.index.TaovTabs;
import com.verr1.taov.index.TaovTags;
import com.verr1.taov.unstable.blocks.attacker.AiAttackerBlock;
import com.verr1.taov.unstable.blocks.autocannon.AiAutoCannonBlock;
import com.verr1.taov.unstable.blocks.cannon.AiBigCannonBlock;
import com.verr1.taov.unstable.blocks.cruiser.CruiserBlock;
import com.verr1.taov.unstable.blocks.deploy.DirectDeployerBlock;
import com.verr1.taov.unstable.blocks.explosive.ExplosiveBlock;
import com.verr1.taov.unstable.blocks.monitor.MonitorBlock;
import com.verr1.taov.unstable.blocks.schematic.SchematicBlock;
import com.verr1.taov.unstable.blocks.weight.StandardWeightBlock;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.material.MapColor;

public class TaovAIBlocks {
   public static final BlockEntry<CruiserBlock> CRUISER = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_cruiser", CruiserBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("cruiser")
      .register();
   public static final BlockEntry<AiAttackerBlock> JET = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_jet", AiAttackerBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("attacker")
      .register();
   public static final BlockEntry<MonitorBlock> MONITOR = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_monitor", MonitorBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("monitor")
      .register();
   public static final BlockEntry<SchematicBlock> SCHEMATIC = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_schematic", SchematicBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("schematic")
      .register();
   public static final BlockEntry<AiAutoCannonBlock> AUTO_CANNON = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_autocannon", AiAutoCannonBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("autocannon")
      .register();
   public static final BlockEntry<AiBigCannonBlock> BIG_CANNON = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_big_cannon", AiBigCannonBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("big_cannon")
      .register();
   public static final BlockEntry<ExplosiveBlock> EXPLOSIVE = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_explosive", ExplosiveBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("war head")
      .register();
   public static final BlockEntry<StandardWeightBlock> WEIGHT = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_weight", StandardWeightBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("100KG")
      .register();
   public static final BlockEntry<DirectDeployerBlock> DIRECT_DEPLOYER = ((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
            .block("ai_direct_deployer", DirectDeployerBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
            .transform(TagGen.axeOrPickaxe()))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Direct Deployer")
      .register();
   public static final BlockEntry<AIBigCannonControllerBlock> AI_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_big_cannon_controller", AIBigCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(400.0F, 6.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<ExperimentalBigCannonControllerBlock> EXPERIMENTAL_BIG_CANNON_CONTROLLER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("experimental_big_cannon_controller", ExperimentalBigCannonControllerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(400.0F, 23.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .lang("Experimental Big Cannon Controller")
      .register();
   public static final BlockEntry<AIHelmBlock> AI_HELM = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_helm", AIHelmBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(400.0F, 600.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AINavalBlock> AI_NAVAL = ((BlockBuilder)TaovMod.REGISTRATE
         .block("naval_navigator", AINavalBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(400.0F, 13.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item(CannonControllerBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AIManagerBlock> AI_MANAGER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_manager", AIManagerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(1200.0F, 1200.0F))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AntiBoardingBlock> ANTI_BOARDING_BLOCK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("anti_boarding_block", AntiBoardingBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(128.0F, 3200.0F))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<FlammableCriticalAreaBlock> FLAMMABLE_CRITICAL_AREA = ((BlockBuilder)TaovMod.REGISTRATE
         .block("flammable_critical_area", FlammableCriticalAreaBlock::new)
         .initialProperties(SharedProperties::copperMetal)
         .properties(p -> p.m_60913_(900.0F, 9.0F))
         .item(BlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AIFlightBlock> AI_FLIGHT = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_flight", AIFlightBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(128.0F, 64.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AISpawnerBlock> AI_SPAWNER = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_spawner", AISpawnerBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(128.0F, 3200.0F))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AIAirBlock> AI_AIR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_air", AIAirBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .properties(p -> p.m_60913_(128.0F, 3200.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<ExperimentalAIAirBlock> EXPERIMENTAL_AI_AIR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("experimental_ai_air", ExperimentalAIAirBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .properties(p -> p.m_60913_(128.0F, 3200.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Experimental Air AI")
      .register();
   public static final BlockEntry<AIWeaponBlock> AI_WEAPON = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ai_weapon", AIWeaponBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<ExperimentalAIWeaponBlock> EXPERIMENTAL_AI_WEAPON = ((BlockBuilder)TaovMod.REGISTRATE
         .block("experimental_ai_weapon", ExperimentalAIWeaponBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .tag(new TagKey[]{TaovTags.TaovBlockTags.UNMOVEABLE})
         .item()
         .transform(ModelGen.customItemModel()))
      .lang("Experimental AI Weapon")
      .register();
   public static final BlockEntry<ExplosiveCriticalAreaBlock> EXPLOSIVE_CRITICAL_AREA = ((BlockBuilder)TaovMod.REGISTRATE
         .block("explosive_critical_area", ExplosiveCriticalAreaBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(-1.0F, 9.0F).m_284180_(MapColor.f_283913_))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();

   public static void register() {
   }

   static {
      TaovMod.REGISTRATE.setCreativeTab(TaovTabs.AI);
   }
}
