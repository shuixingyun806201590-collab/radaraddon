package com.verr1.taov.index.blocks;

import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.data.ModelGen;
import com.simibubi.create.foundation.data.SharedProperties;
import com.simibubi.create.foundation.data.TagGen;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.blocks.cannon_companion.CannonCompanionBlock;
import com.verr1.taov.blocks.gun.ammo.GunAmmoBlock;
import com.verr1.taov.blocks.gun.ammo.GunAmmoBlockItem;
import com.verr1.taov.blocks.gun.machine.MachineGunBlock;
import com.verr1.taov.blocks.gun.single.GunBlock;
import com.verr1.taov.blocks.radar.RadarBlock;
import com.verr1.taov.blocks.radar_antenna.AntennaBlock;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireDirectorBlock;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireMissileBlock;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireMissileBlockItem;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireRackBlock;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireRackBlockItem;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketBlock;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketBlockItem;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodBlock;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodTubeBlock;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodTubeBlockItem;
import com.verr1.taov.blocks.rocket_rack.single.RocketRackBlock;
import com.verr1.taov.blocks.rocket_rack.tau.TauMissileBlock;
import com.verr1.taov.blocks.rocket_rack.tau.TauMissileBlockItem;
import com.verr1.taov.blocks.rocket_rack.tau.TauRackBlock;
import com.verr1.taov.blocks.rocket_rack.tau.TauRackBlockItem;
import com.verr1.taov.index.TaovTabs;
import com.verr1.taov.items.ballistic_displayer.BallisticHelmetItem;
import com.verr1.taov.items.ballistic_helmet.BallisticHelmetBlock;
import com.verr1.taov.items.master_goggle.MasterGoggleBlock;
import com.verr1.taov.items.master_goggle.MasterGoggleItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import rbasamoyai.createbigcannons.datagen.assets.CBCBuilderTransformers;

public class TaovWeaponBlocks {
   public static final BlockEntry<RadarBlock> RADAR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("radar", RadarBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<AntennaBlock> ANTENNA = ((BlockBuilder)TaovMod.REGISTRATE
         .block("antenna", AntennaBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<MasterGoggleBlock> MASTER_GOGGLE = ((BlockBuilder)TaovMod.REGISTRATE
         .block("master_goggle", MasterGoggleBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(2.0F, 12.0F))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(MasterGoggleItem::new)
         .properties(p -> p.m_41497_(Rarity.create("legendary", style -> style.m_131157_(ChatFormatting.RED).m_131136_(true))))
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<RocketRackBlock> ROCKET_RACK = ((BlockBuilder)TaovMod.REGISTRATE
         .block("rocket_rack", RocketRackBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<RocketPodTubeBlock> ROCKET_POD_TUBE = ((BlockBuilder)TaovMod.REGISTRATE
         .block(RocketPodTubeBlock.ID, RocketPodTubeBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item(RocketPodTubeBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<RocketPodBlock> ROCKET_POD = ((BlockBuilder)TaovMod.REGISTRATE
         .block("rocket_pod", RocketPodBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TauRackBlock> TAU = ((BlockBuilder)TaovMod.REGISTRATE
         .block("tau_rack", TauRackBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item(TauRackBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<GunBlock> GUN = ((BlockBuilder)TaovMod.REGISTRATE
         .block("gun", GunBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<GunAmmoBlock> GUN_AMMO = ((BlockBuilder)TaovMod.REGISTRATE
         .block("gun_ammo", GunAmmoBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item(GunAmmoBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<MachineGunBlock> MACHINE_GUN = ((BlockBuilder)TaovMod.REGISTRATE
         .block("machine_gun", MachineGunBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<TauMissileBlock> TAU_MISSILE = ((BlockBuilder)((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
               .block("tau", TauMissileBlock::new)
               .initialProperties(SharedProperties::stone)
               .transform(TagGen.axeOrPickaxe()))
            .transform(CBCBuilderTransformers.safeNbt()))
         .loot(CBCBuilderTransformers.shellLoot())
         .properties(p -> p.m_60913_(2.0F, 14.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item(TauMissileBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<HellFireRackBlock> HELL_FIRE = ((BlockBuilder)TaovMod.REGISTRATE
         .block("hell_fire_rack", HellFireRackBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item(HellFireRackBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<HellFireMissileBlock> HELL_FIRE_MISSILE = ((BlockBuilder)((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
               .block("hell_fire", HellFireMissileBlock::new)
               .initialProperties(SharedProperties::stone)
               .transform(TagGen.axeOrPickaxe()))
            .transform(CBCBuilderTransformers.safeNbt()))
         .loot(CBCBuilderTransformers.shellLoot())
         .properties(p -> p.m_60913_(2.0F, 14.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item(HellFireMissileBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<HellFireDirectorBlock> HELL_FIRE_DIRECTOR = ((BlockBuilder)TaovMod.REGISTRATE
         .block("hell_fire_director", HellFireDirectorBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<HiSpeedRocketBlock> HISPEED_ROCKET = ((BlockBuilder)((BlockBuilder)((BlockBuilder)TaovMod.REGISTRATE
               .block("hispeed", HiSpeedRocketBlock::new)
               .initialProperties(SharedProperties::stone)
               .transform(TagGen.axeOrPickaxe()))
            .transform(CBCBuilderTransformers.safeNbt()))
         .loot(CBCBuilderTransformers.shellLoot())
         .properties(p -> p.m_60913_(2.0F, 14.0F).m_60955_())
         .addLayer(() -> RenderType::m_110466_)
         .blockstate(BlockStateGen.directionalBlockProvider(true))
         .item(HiSpeedRocketBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<CannonCompanionBlock> CANNON_COMPANION = ((BlockBuilder)TaovMod.REGISTRATE
         .block("cannon_companion", CannonCompanionBlock::new)
         .initialProperties(SharedProperties::wooden)
         .properties(p -> p.m_60955_().m_284180_(MapColor.f_283819_).m_60913_(4.0F, 32.0F).m_60955_().m_60918_(SoundType.f_56725_))
         .blockstate(FullRotationBlock.DataGenerator.generate())
         .item()
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<BallisticHelmetBlock> BALLISTIC_HELMET = ((BlockBuilder)TaovMod.REGISTRATE
         .block("ballistic_helmet", BallisticHelmetBlock::new)
         .initialProperties(SharedProperties::wooden)
         .properties(p -> p.m_60913_(0.25F, 6.0F).m_60955_().m_60918_(SoundType.f_56745_))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(BallisticHelmetItem::new)
         .transform(ModelGen.customItemModel()))
      .register();

   public static void register() {
   }

   static {
      TaovMod.REGISTRATE.setCreativeTab(TaovTabs.WEAPON);
   }
}
