package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Block;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.block.entity.CruisemissileblockBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FireBombBlockEntity;
import com.yourname.radaraddon.bread.block.entity.Groundmissile1BlockEntity;
import com.yourname.radaraddon.bread.block.entity.Groundmissile2BlockEntity;
import com.yourname.radaraddon.bread.block.entity.Groundmissile3BlockEntity;
import com.yourname.radaraddon.bread.block.entity.GroundnuclearcruisemissileBlockEntity;
import com.yourname.radaraddon.bread.block.entity.NuclearcruisemissileBlockEntity;
import com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity;
import com.yourname.radaraddon.bread.block.entity.RackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.CombinedRackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.BombrackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.MissilerackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.Missile2rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.Jdam1rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.CloseMissile1rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.CloseMissile2rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FarMissile2rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AgmMissile3rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AgmMissile4rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FarMissile1rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.ArmMissilerackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.MovementtrackerBlockEntity;
import com.yourname.radaraddon.bread.block.entity.EarthpenetratorbombrackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.Jdam2rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.GlidebombrackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.MediumrocketpodBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FlamelauncherBlockEntity;
import com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity;
import com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AgmMissile1rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.TvGuidedMissileRackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AgmMissile2rackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.HighresistancebombrackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.RackcontrolterminalBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FireBombrackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.CruisemissilerackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.MediumBombrackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AGMmissilemixedRACKBlockEntity;
import com.yourname.radaraddon.bread.block.entity.NuclearcruisemissilerackBlockEntity;
import com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AntiairmissilelauncherblockBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AntiairmissilelauncherleftBlockEntity;
import com.yourname.radaraddon.bread.block.entity.AntiairmissilelauncherrightBlockEntity;
import com.yourname.radaraddon.bread.block.entity.MountableAaLauncherBlockEntity;

public class MianbaosModernwarfareModBlockEntities {
	public static final DeferredRegister<BlockEntityType<?>> REGISTRY = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MianbaosModernwarfareMod.MODID);
	public static final RegistryObject<BlockEntityType<?>> FLIGHT_WIRE_SEAT = register("flight_wire_seat", MianbaosModernwarfareModBlocks.SEATBLOCK, com.yourname.radaraddon.testflight.craft.SeatWireBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> CRUISEMISSILEBLOCK = register("cruisemissileblock", MianbaosModernwarfareModBlocks.CRUISEMISSILEBLOCK, CruisemissileblockBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> FIRE_BOMB = register("fire_bomb", MianbaosModernwarfareModBlocks.FIRE_BOMB, FireBombBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> GROUNDMISSILE_1 = register("groundmissile_1", MianbaosModernwarfareModBlocks.GROUNDMISSILE_1, Groundmissile1BlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> GROUNDMISSILE_2 = register("groundmissile_2", MianbaosModernwarfareModBlocks.GROUNDMISSILE_2, Groundmissile2BlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> GROUNDMISSILE_3 = register("groundmissile_3", MianbaosModernwarfareModBlocks.GROUNDMISSILE_3, Groundmissile3BlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> GROUNDNUCLEARCRUISEMISSILE = register("groundnuclearcruisemissile", MianbaosModernwarfareModBlocks.GROUNDNUCLEARCRUISEMISSILE, GroundnuclearcruisemissileBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> NUCLEARCRUISEMISSILE = register("nuclearcruisemissile", MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILE, NuclearcruisemissileBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK = register("highexplosiveguidedtorpedoblock", MianbaosModernwarfareModBlocks.HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK, HighexplosiveguidedtorpedoblockBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> RACK = REGISTRY.register("rack", () ->
			BlockEntityType.Builder.of(RackBlockEntity::new, MianbaosModernwarfareModBlocks.RACK.get(),
					MianbaosModernwarfareModBlocks.LMUR_305_RACK.get(), MianbaosModernwarfareModBlocks.LMUR_305_QUAD_RACK.get()).build(null));
    public static final RegistryObject<BlockEntityType<CombinedRackBlockEntity>> COMBINED_RACK = REGISTRY.register("combined_rack", () ->
            BlockEntityType.Builder.of(CombinedRackBlockEntity::new, MianbaosModernwarfareModBlocks.COMBINED_RACK_2.get(),
                    MianbaosModernwarfareModBlocks.COMBINED_RACK_3.get(), MianbaosModernwarfareModBlocks.COMBINED_RACK_4.get()).build(null));
	public static final RegistryObject<BlockEntityType<?>> BOMBRACK = register("bombrack", MianbaosModernwarfareModBlocks.BOMBRACK, BombrackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> LASER_GUIDED_MISSILE_RACK = register("laser_guided_missile_rack", MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK, MissilerackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> MEDIUM_MISSILE_RACK = REGISTRY.register("medium_missile_rack", () ->
			BlockEntityType.Builder.of(Missile2rackBlockEntity::new, MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get(),
					MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get()).build(null));
	public static final RegistryObject<BlockEntityType<?>> JDAM_1RACK = register("jdam_1rack", MianbaosModernwarfareModBlocks.JDAM_1RACK, Jdam1rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> CLOSE_MISSILE_1RACK = register("close_missile_1rack", MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK, CloseMissile1rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> CLOSE_MISSILE_2RACK = register("close_missile_2rack", MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK, CloseMissile2rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> CLOSE_MISSILE_3RACK = register("close_missile_3rack", MianbaosModernwarfareModBlocks.CLOSE_MISSILE_3RACK, CloseMissile2rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> FAR_MISSILE_1RACK = register("far_missile_1rack", MianbaosModernwarfareModBlocks.FAR_MISSILE_1RACK, FarMissile1rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> FAR_MISSILE_2RACK = register("far_missile_2rack", MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK, FarMissile2rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> ARM_MISSILE_RACK = register("arm_missile_rack", MianbaosModernwarfareModBlocks.ARM_MISSILE_RACK, ArmMissilerackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> MOVEMENTTRACKER = register("movementtracker", MianbaosModernwarfareModBlocks.MOVEMENTTRACKER, MovementtrackerBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> EARTHPENETRATORBOMBRACK = register("earthpenetratorbombrack", MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK, EarthpenetratorbombrackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> JDAM_2RACK = register("jdam_2rack", MianbaosModernwarfareModBlocks.JDAM_2RACK, Jdam2rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> GLIDEBOMBRACK = register("glidebombrack", MianbaosModernwarfareModBlocks.GLIDEBOMBRACK, GlidebombrackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> AGM_MISSILE_1RACK = register("agm_missile_1rack", MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK, AgmMissile1rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> AGM_MISSILE_2RACK = register("agm_missile_2rack", MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK, AgmMissile2rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> AGM_MISSILE_3RACK = register("agm_missile_3rack", MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK, AgmMissile3rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> AGM_MISSILE_4RACK = register("agm_missile_4rack", MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK, AgmMissile4rackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> TV_GUIDED_MISSILE_RACK = register("tv_guided_missile_rack", MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK, TvGuidedMissileRackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> HIGHRESISTANCEBOMBRACK = register("highresistancebombrack", MianbaosModernwarfareModBlocks.HIGHRESISTANCEBOMBRACK, HighresistancebombrackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> RACKCONTROLTERMINAL = register("rackcontrolterminal", MianbaosModernwarfareModBlocks.RACKCONTROLTERMINAL, RackcontrolterminalBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> FIRE_BOMBRACK = register("fire_bombrack", MianbaosModernwarfareModBlocks.FIRE_BOMBRACK, FireBombrackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> AIRMINE_RACK = REGISTRY.register("airmine_rack",
			() -> BlockEntityType.Builder.of(com.yourname.radaraddon.minefield.MineDispenserRackBlockEntity::new,
					MianbaosModernwarfareModBlocks.AIRMINE_AP_RACK.get(),
					MianbaosModernwarfareModBlocks.AIRMINE_AT_RACK.get(),
					MianbaosModernwarfareModBlocks.AIRMINE_FIRE_RACK.get()).build(null));
	public static final RegistryObject<BlockEntityType<?>> CRUISEMISSILERACK = register("cruisemissilerack", MianbaosModernwarfareModBlocks.CRUISEMISSILERACK, CruisemissilerackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> MEDIUM_BOMBRACK = register("medium_bombrack", MianbaosModernwarfareModBlocks.MEDIUM_BOMBRACK, MediumBombrackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> AG_MMISSILEMIXED_RACK = REGISTRY.register("ag_mmissilemixed_rack",
			() -> BlockEntityType.Builder.of(AGMmissilemixedRACKBlockEntity::new,
					MianbaosModernwarfareModBlocks.AG_MMISSILEMIXED_RACK.get(),
					MianbaosModernwarfareModBlocks.ATGM_MISSILEMIXEDLAUNCHER.get(),
					MianbaosModernwarfareModBlocks.ATGM_MISSILEMIXEDLAUNCHER_2.get(),
					MianbaosModernwarfareModBlocks.ANTITANKMISSILELAUNCHERSIXING.get(),
					MianbaosModernwarfareModBlocks.ANTITANKMISSILELAUNCHERERXING_LEFT.get(),
					MianbaosModernwarfareModBlocks.ANTITANKMISSILELAUNCHERERXING_RIGHT.get()).build(null));
	public static final RegistryObject<BlockEntityType<?>> ANTIAIR_THIRD = REGISTRY.register("antiairmissilelauncherthird",
			() -> BlockEntityType.Builder.of(MountableAaLauncherBlockEntity::third,
					MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_1.get(),
					MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_2.get(),
					MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_1SAND.get(),
					MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_2SAND.get()).build(null));
	public static final RegistryObject<BlockEntityType<?>> NUCLEARCRUISEMISSILERACK = register("nuclearcruisemissilerack", MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK, NuclearcruisemissilerackBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> GROUNDMISSILELAUNCHERHEAD = register("groundmissilelauncherhead", MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERHEAD, GroundmissilelauncherheadBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> FARROCKETSLAUNCHERHEAD = register("farrocketslauncherhead", MianbaosModernwarfareModBlocks.FARROCKETSLAUNCHERHEAD, FarrocketslauncherheadBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> ANTIAIRMISSILELAUNCHERBLOCK = register("antiairmissilelauncherblock", MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERBLOCK, AntiairmissilelauncherblockBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> ANTIAIRMISSILELAUNCHERLEFT = register("antiairmissilelauncherleft", MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERLEFT, AntiairmissilelauncherleftBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> ANTIAIRMISSILELAUNCHERRIGHT = register("antiairmissilelauncherright", MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERRIGHT, AntiairmissilelauncherrightBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> MIXEDMISSILELAUNCHER_H_1 = register("mixedmissilelauncher_h_1", MianbaosModernwarfareModBlocks.MIXEDMISSILELAUNCHER_H_1, MountableAaLauncherBlockEntity::mixedH1);
	public static final RegistryObject<BlockEntityType<?>> ANTITANKEMISSILELAUNCHER = register("antitankemissilelauncher", MianbaosModernwarfareModBlocks.ANTITANKEMISSILELAUNCHER, MountableAaLauncherBlockEntity::antitank);
	public static final RegistryObject<BlockEntityType<?>> MEDIUMROCKETPOD = register("mediumrocketpod", MianbaosModernwarfareModBlocks.MEDIUMROCKETPOD, MediumrocketpodBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> FLAMELAUNCHER = register("flamelauncher", MianbaosModernwarfareModBlocks.FLAMELAUNCHER, FlamelauncherBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> COUNTERMEASURELAUNCHER = register("countermeasurelauncher", MianbaosModernwarfareModBlocks.COUNTERMEASURELAUNCHER, CountermeasurelauncherBlockEntity::new);
	public static final RegistryObject<BlockEntityType<?>> SMOKE_LAUNCHER = REGISTRY.register("smoke_launcher",
			() -> BlockEntityType.Builder.of(SmokeLauncherBlockEntity::new,
					MianbaosModernwarfareModBlocks.SMOKELAUNCHERSANXING.get(),
					MianbaosModernwarfareModBlocks.MULTIPLESMOKELAUNCHERFUHE.get(),
					MianbaosModernwarfareModBlocks.MULTIPLESMOKELAUNCHERFUHESHASE.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity>> HEAVYMACHINEGUN = REGISTRY.register("heavymachinegun",
			() -> BlockEntityType.Builder.of(com.yourname.radaraddon.bread.block.entity.HeavymachinegunBlockEntity::new, com.yourname.radaraddon.bread.block.BreadHmgStandBlock.validBlocks()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.block.entity.Heavymachinegun2BlockEntity>> HEAVYMACHINEGUN_2 = REGISTRY.register("heavymachinegun_2",
			() -> BlockEntityType.Builder.of(com.yourname.radaraddon.bread.block.entity.Heavymachinegun2BlockEntity::new, MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN_2.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.block.entity.Heavymachinegun3BlockEntity>> HEAVYMACHINEGUN_3 = REGISTRY.register("heavymachinegun_3",
			() -> BlockEntityType.Builder.of(com.yourname.radaraddon.bread.block.entity.Heavymachinegun3BlockEntity::new, MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN_3.get()).build(null));
	// BREAD-B2A APS block entities (old-save aliases in BreadLegacyBlockEntityIds)
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_BASIC_GREEN = REGISTRY.register("aps_basic_green",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_BASIC_GREEN.get(), p, s), MianbaosModernwarfareModBlocks.APS_BASIC_GREEN.get(), MianbaosModernwarfareModBlocks.APS_BASIC_SAND.get()).build(null)); // B2A-2: sand base gets one too (power pass-through)
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_TYPE_1_GREEN = REGISTRY.register("aps_type_1_green",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_TYPE_1_GREEN.get(), p, s), MianbaosModernwarfareModBlocks.APS_TYPE_1_GREEN.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_TYPE_1_SAND = REGISTRY.register("aps_type_1_sand",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_TYPE_1_SAND.get(), p, s), MianbaosModernwarfareModBlocks.APS_TYPE_1_SAND.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_TYPE_2_GREEN = REGISTRY.register("aps_type_2_green",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_TYPE_2_GREEN.get(), p, s), MianbaosModernwarfareModBlocks.APS_TYPE_2_GREEN.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_TYPE_2_SAND = REGISTRY.register("aps_type_2_sand",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_TYPE_2_SAND.get(), p, s), MianbaosModernwarfareModBlocks.APS_TYPE_2_SAND.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_TYPE_3_GREEN = REGISTRY.register("aps_type_3_green",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_TYPE_3_GREEN.get(), p, s), MianbaosModernwarfareModBlocks.APS_TYPE_3_GREEN.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>> APS_TYPE_3_SAND = REGISTRY.register("aps_type_3_sand",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity(MianbaosModernwarfareModBlockEntities.APS_TYPE_3_SAND.get(), p, s), MianbaosModernwarfareModBlocks.APS_TYPE_3_SAND.get()).build(null));
	public static final RegistryObject<BlockEntityType<com.yourname.radaraddon.bread.hardkill.BreadPortableApsBlockEntity>> PORTABLE_APS = REGISTRY.register("portable_aps",
			() -> BlockEntityType.Builder.<com.yourname.radaraddon.bread.hardkill.BreadPortableApsBlockEntity>of((p, s) -> new com.yourname.radaraddon.bread.hardkill.BreadPortableApsBlockEntity(MianbaosModernwarfareModBlockEntities.PORTABLE_APS.get(), p, s), MianbaosModernwarfareModBlocks.PORTABLE_APS.get()).build(null));

	private static RegistryObject<BlockEntityType<?>> register(String registryname, RegistryObject<Block> block, BlockEntityType.BlockEntitySupplier<?> supplier) {
		return REGISTRY.register(registryname, () -> BlockEntityType.Builder.of(supplier, block.get()).build(null));
	}
}
