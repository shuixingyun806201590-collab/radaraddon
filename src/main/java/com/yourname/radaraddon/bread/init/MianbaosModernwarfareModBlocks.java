package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraft.world.level.block.Block;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.block.ClusterbombblockBlock;
import com.yourname.radaraddon.bread.block.CruisemissileblockBlock;
import com.yourname.radaraddon.bread.block.FireBombBlock;
import com.yourname.radaraddon.bread.block.GasbombBlock;
import com.yourname.radaraddon.bread.block.GasbombrackBlock;
import com.yourname.radaraddon.bread.block.Groundmissile1Block;
import com.yourname.radaraddon.bread.block.Groundmissile2Block;
import com.yourname.radaraddon.bread.block.Groundmissile3Block;
import com.yourname.radaraddon.bread.block.GroundmissilelauncherheadBlock;
import com.yourname.radaraddon.bread.block.GroundmissilelaunchertailBlock;
import com.yourname.radaraddon.bread.block.GroundnuclearcruisemissileBlock;
import com.yourname.radaraddon.bread.block.NuclearcruisemissileBlock;
import com.yourname.radaraddon.bread.block.Scorchedland2Block;
import com.yourname.radaraddon.bread.block.ScorchedlandBlock;
import com.yourname.radaraddon.bread.block.Scorchedstone2Block;
import com.yourname.radaraddon.bread.block.ScorchedstoneBlock;
import com.yourname.radaraddon.bread.block.HighexplosivetorpedoblockBlock;
import com.yourname.radaraddon.bread.block.HighexplosiveguidedtorpedoblockBlock;
import com.yourname.radaraddon.bread.block.ScorchedwoodBlock;
import com.yourname.radaraddon.bread.block.ScorchedplanksBlock;
import com.yourname.radaraddon.bread.block.PoisonedLeavesBlock;
import com.yourname.radaraddon.bread.block.PoisonedLogBlock;

import com.yourname.radaraddon.bread.block.RewardCrateBlock;
import com.yourname.radaraddon.bread.block.RackcontrolterminalBlock;
import net.minecraft.world.level.block.SoundType;
import com.yourname.radaraddon.bread.block.RackBlock;
import com.yourname.radaraddon.bread.block.Lmur305RackBlock;
import com.yourname.radaraddon.bread.block.NuclearcruisemissilerackBlock;
import com.yourname.radaraddon.bread.block.NuclearbombrackBlock;
import com.yourname.radaraddon.bread.block.MovementtrackerBlock;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile4Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile3Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile2Block;
import com.yourname.radaraddon.bread.block.Mixedracklasermissile1Block;
import com.yourname.radaraddon.bread.block.MixedbombrackBlock;
import com.yourname.radaraddon.bread.block.Mixedjdamrack1Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack2Block;
import com.yourname.radaraddon.bread.block.Mixedjdamrack3Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack1Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack2Block;
import com.yourname.radaraddon.bread.block.Mixedmediumbombrack3Block;
import com.yourname.radaraddon.bread.block.MixedrackBlock;
import com.yourname.radaraddon.bread.block.MissilerackBlock;
import com.yourname.radaraddon.bread.block.Missile2rackBlock;
import com.yourname.radaraddon.bread.block.MediumRadarDRackBlock;
import com.yourname.radaraddon.bread.block.MediumBombrackBlock;
import com.yourname.radaraddon.bread.block.Jdam2rackBlock;
import com.yourname.radaraddon.bread.block.Jdam1rackBlock;
import com.yourname.radaraddon.bread.block.GlidebombrackBlock;
import com.yourname.radaraddon.bread.block.Mixedglidebomb1Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb2Block;
import com.yourname.radaraddon.bread.block.Mixedglidebomb3Block;
import com.yourname.radaraddon.bread.block.HighresistancebombrackBlock;
import com.yourname.radaraddon.bread.block.FireBombrackBlock;
import com.yourname.radaraddon.bread.block.FarMissile1rackBlock;
import com.yourname.radaraddon.bread.block.ArmMissilerackBlock;
import com.yourname.radaraddon.bread.block.EarthpenetratorbombrackBlock;
import com.yourname.radaraddon.bread.block.CruisemissilerackBlock;
import com.yourname.radaraddon.bread.block.ClusterBombrackBlock;
import com.yourname.radaraddon.bread.block.CloseMissile1rackBlock;
import com.yourname.radaraddon.bread.block.CloseMissile2rackBlock;
import com.yourname.radaraddon.bread.block.CloseMissile3rackBlock;
import com.yourname.radaraddon.bread.block.FarMissile2rackBlock;
import com.yourname.radaraddon.bread.block.AgmMissile3rackBlock;
import com.yourname.radaraddon.bread.block.AgmMissile4rackBlock;
import com.yourname.radaraddon.bread.block.BombrackBlock;
import com.yourname.radaraddon.bread.block.AgmMissile2rackBlock;
import com.yourname.radaraddon.bread.block.AgmMissile1rackBlock;
import com.yourname.radaraddon.bread.block.TvGuidedMissileRackBlock;
import com.yourname.radaraddon.bread.block.AGMmissilemixedRACKBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherblockBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherleftBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherrightBlock;
import com.yourname.radaraddon.bread.block.AntitankemissilelauncherBlock;
import com.yourname.radaraddon.bread.block.RocketpodBlock;
import com.yourname.radaraddon.bread.block.MediumrocketpodBlock;
import com.yourname.radaraddon.bread.block.FlamelauncherBlock;
import com.yourname.radaraddon.bread.block.FlamelauncherbarrelBlock;
import com.yourname.radaraddon.bread.block.CountermeasurelauncherBlock;
import com.yourname.radaraddon.bread.block.MixedmissilelauncherH1Block;
import com.yourname.radaraddon.bread.block.SeatblockBlock;
import com.yourname.radaraddon.bread.block.SmokeLauncherBlock;
import com.yourname.radaraddon.bread.block.SmokeLauncherKind;
import com.yourname.radaraddon.bread.block.FarrocketslauncherheadBlock;
import com.yourname.radaraddon.bread.block.FarrocketslaunchertailBlock;
import com.yourname.radaraddon.bread.block.FarRocketPylonBlock;
import com.yourname.radaraddon.bread.block.LittleBombRackBlock;
import com.yourname.radaraddon.bread.block.LittilebombblockBlock;
import com.yourname.radaraddon.bread.block.AntiairThirdLauncherBlock;
import com.yourname.radaraddon.bread.block.AtgmMixedLauncherBlock;
import com.yourname.radaraddon.bread.block.AtgmVehicleLauncherBlock;
import com.yourname.radaraddon.bread.block.DecorativeFacingBlock;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
public class MianbaosModernwarfareModBlocks {
	public static final DeferredRegister<Block> REGISTRY = DeferredRegister.create(ForgeRegistries.BLOCKS, MianbaosModernwarfareMod.MODID);
	public static final RegistryObject<Block> CLUSTERBOMBBLOCK = REGISTRY.register("clusterbombblock", () -> new ClusterbombblockBlock());
	public static final RegistryObject<Block> CRUISEMISSILEBLOCK = REGISTRY.register("cruisemissileblock", () -> new CruisemissileblockBlock());
	public static final RegistryObject<Block> FIRE_BOMB = REGISTRY.register("fire_bomb", () -> new FireBombBlock());
	public static final RegistryObject<Block> GASBOMB = REGISTRY.register("gasbomb", () -> new GasbombBlock());
	public static final RegistryObject<Block> GROUNDMISSILE_1 = REGISTRY.register("groundmissile_1", () -> new Groundmissile1Block());
	public static final RegistryObject<Block> GROUNDMISSILE_2 = REGISTRY.register("groundmissile_2", () -> new Groundmissile2Block());
	public static final RegistryObject<Block> GROUNDMISSILE_3 = REGISTRY.register("groundmissile_3", () -> new Groundmissile3Block());
	public static final RegistryObject<Block> GROUNDNUCLEARCRUISEMISSILE = REGISTRY.register("groundnuclearcruisemissile", () -> new GroundnuclearcruisemissileBlock());
	public static final RegistryObject<Block> NUCLEARCRUISEMISSILE = REGISTRY.register("nuclearcruisemissile", () -> new NuclearcruisemissileBlock());
	public static final RegistryObject<Block> SCORCHEDLAND_2 = REGISTRY.register("scorchedland_2", () -> new Scorchedland2Block());
	public static final RegistryObject<Block> SCORCHEDLAND = REGISTRY.register("scorchedland", () -> new ScorchedlandBlock());
	public static final RegistryObject<Block> SCORCHEDSTONE_2 = REGISTRY.register("scorchedstone_2", () -> new Scorchedstone2Block());
	public static final RegistryObject<Block> SCORCHEDSTONE = REGISTRY.register("scorchedstone", () -> new ScorchedstoneBlock());
	public static final RegistryObject<Block> SCORCHEDWOOD = REGISTRY.register("scorchedwood", () -> new ScorchedwoodBlock());
	public static final RegistryObject<Block> SCORCHEDPLANKS = REGISTRY.register("scorchedplanks", () -> new ScorchedplanksBlock());
	public static final RegistryObject<Block> POISONED_LEAVES = REGISTRY.register("poisoned_leaves", () -> new PoisonedLeavesBlock());
	public static final RegistryObject<Block> POISONED_LOG = REGISTRY.register("poisoned_log", () -> new PoisonedLogBlock());
	public static final RegistryObject<Block> HIGHEXPLOSIVETORPEDOBLOCK = REGISTRY.register("highexplosivetorpedoblock", () -> new HighexplosivetorpedoblockBlock());
	public static final RegistryObject<Block> HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK = REGISTRY.register("highexplosiveguidedtorpedoblock", () -> new HighexplosiveguidedtorpedoblockBlock());
	public static final RegistryObject<Block> RACK = REGISTRY.register("rack", () -> new RackBlock());
	public static final RegistryObject<Block> COMBINED_RACK_2 = REGISTRY.register("combined_rack_2", com.yourname.radaraddon.bread.block.CombinedRackBlock::new);
	public static final RegistryObject<Block> COMBINED_RACK_3 = REGISTRY.register("combined_rack_3", com.yourname.radaraddon.bread.block.CombinedRackBlock::triple);
	public static final RegistryObject<Block> COMBINED_RACK_4 = REGISTRY.register("combined_rack_4", com.yourname.radaraddon.bread.block.CombinedRackBlock::quad);
	public static final RegistryObject<Block> BOMBRACK = REGISTRY.register("bombrack", () -> new BombrackBlock());
	public static final RegistryObject<Block> LASER_GUIDED_MISSILE_RACK = REGISTRY.register("laser_guided_missile_rack", () -> new MissilerackBlock());
	public static final RegistryObject<Block> LMUR_305_RACK = REGISTRY.register("lmur_305_rack", Lmur305RackBlock::new);
	public static final RegistryObject<Block> LMUR_305_QUAD_RACK = REGISTRY.register("lmur_305_quad_rack", Lmur305RackBlock::quad);
	public static final RegistryObject<Block> MEDIUM_MISSILE_RACK = REGISTRY.register("medium_missile_rack", () -> new Missile2rackBlock());
	public static final RegistryObject<Block> MEDIUM_RADAR_D_RACK = REGISTRY.register("medium_radar_d_rack", MediumRadarDRackBlock::new);
	public static final RegistryObject<Block> JDAM_1RACK = REGISTRY.register("jdam_1rack", () -> new Jdam1rackBlock());
	public static final RegistryObject<Block> CLUSTER_BOMBRACK = REGISTRY.register("cluster_bombrack", () -> new ClusterBombrackBlock());
	public static final RegistryObject<Block> CLOSE_MISSILE_1RACK = REGISTRY.register("close_missile_1rack", () -> new CloseMissile1rackBlock());
	public static final RegistryObject<Block> CLOSE_MISSILE_2RACK = REGISTRY.register("close_missile_2rack", () -> new CloseMissile2rackBlock());
	public static final RegistryObject<Block> CLOSE_MISSILE_3RACK = REGISTRY.register("close_missile_3rack", CloseMissile3rackBlock::new);
	public static final RegistryObject<Block> FAR_MISSILE_1RACK = REGISTRY.register("far_missile_1rack", () -> new FarMissile1rackBlock());
	public static final RegistryObject<Block> FAR_MISSILE_2RACK = REGISTRY.register("far_missile_2rack", () -> new FarMissile2rackBlock());
	public static final RegistryObject<Block> ARM_MISSILE_RACK = REGISTRY.register("arm_missile_rack", () -> new ArmMissilerackBlock());
	public static final RegistryObject<Block> MOVEMENTTRACKER = REGISTRY.register("movementtracker", () -> new MovementtrackerBlock());
	public static final RegistryObject<Block> EARTHPENETRATORBOMBRACK = REGISTRY.register("earthpenetratorbombrack", () -> new EarthpenetratorbombrackBlock());
	public static final RegistryObject<Block> JDAM_2RACK = REGISTRY.register("jdam_2rack", () -> new Jdam2rackBlock());
	public static final RegistryObject<Block> AGM_MISSILE_1RACK = REGISTRY.register("agm_missile_1rack", () -> new AgmMissile1rackBlock());
	public static final RegistryObject<Block> AGM_MISSILE_2RACK = REGISTRY.register("agm_missile_2rack", () -> new AgmMissile2rackBlock());
	public static final RegistryObject<Block> AGM_MISSILE_3RACK = REGISTRY.register("agm_missile_3rack", () -> new AgmMissile3rackBlock());
	public static final RegistryObject<Block> AGM_MISSILE_4RACK = REGISTRY.register("agm_missile_4rack", () -> new AgmMissile4rackBlock());
	public static final RegistryObject<Block> TV_GUIDED_MISSILE_RACK = REGISTRY.register("tv_guided_missile_rack", () -> new TvGuidedMissileRackBlock());
	public static final RegistryObject<Block> HIGHRESISTANCEBOMBRACK = REGISTRY.register("highresistancebombrack", () -> new HighresistancebombrackBlock());
	public static final RegistryObject<Block> RACKCONTROLTERMINAL = REGISTRY.register("rackcontrolterminal", () -> new RackcontrolterminalBlock());
	public static final RegistryObject<Block> FIRE_BOMBRACK = REGISTRY.register("fire_bombrack", () -> new FireBombrackBlock());
	public static final RegistryObject<Block> GASBOMBRACK = REGISTRY.register("gasbombrack", () -> new GasbombrackBlock());
	public static final RegistryObject<Block> AIRMINE_AP_RACK = REGISTRY.register("airmine_ap_rack",
			() -> new com.yourname.radaraddon.minefield.MineDispenserRackBlock(com.yourname.radaraddon.minefield.GhostMineKind.GAS));
	public static final RegistryObject<Block> AIRMINE_AT_RACK = REGISTRY.register("airmine_at_rack",
			() -> new com.yourname.radaraddon.minefield.MineDispenserRackBlock(com.yourname.radaraddon.minefield.GhostMineKind.HE));
	public static final RegistryObject<Block> AIRMINE_FIRE_RACK = REGISTRY.register("airmine_fire_rack",
			() -> new com.yourname.radaraddon.minefield.MineDispenserRackBlock(com.yourname.radaraddon.minefield.GhostMineKind.FIRE));
	public static final RegistryObject<Block> CRUISEMISSILERACK = REGISTRY.register("cruisemissilerack", () -> new CruisemissilerackBlock());
	public static final RegistryObject<Block> MEDIUM_BOMBRACK = REGISTRY.register("medium_bombrack", () -> new MediumBombrackBlock());
	public static final RegistryObject<Block> AG_MMISSILEMIXED_RACK = REGISTRY.register("ag_mmissilemixed_rack", () -> new AGMmissilemixedRACKBlock());
	public static final RegistryObject<Block> NUCLEARBOMBRACK = REGISTRY.register("nuclearbombrack", () -> new NuclearbombrackBlock());
	public static final RegistryObject<Block> NUCLEARCRUISEMISSILERACK = REGISTRY.register("nuclearcruisemissilerack", () -> new NuclearcruisemissilerackBlock());
	public static final RegistryObject<Block> MIXEDRACK = REGISTRY.register("mixedrack", () -> new MixedrackBlock());
	public static final RegistryObject<Block> GROUNDMISSILELAUNCHERHEAD = REGISTRY.register("groundmissilelauncherhead", () -> new GroundmissilelauncherheadBlock());
	public static final RegistryObject<Block> GROUNDMISSILELAUNCHERTAIL = REGISTRY.register("groundmissilelaunchertail", () -> new GroundmissilelaunchertailBlock());
	public static final RegistryObject<Block> MIXEDRACKLASERMISSILE_1 = REGISTRY.register("mixedracklasermissile_1", () -> new Mixedracklasermissile1Block());
	public static final RegistryObject<Block> MIXEDRACKLASERMISSILE_2 = REGISTRY.register("mixedracklasermissile_2", () -> new Mixedracklasermissile2Block());
	public static final RegistryObject<Block> MIXEDRACKLASERMISSILE_3 = REGISTRY.register("mixedracklasermissile_3", () -> new Mixedracklasermissile3Block());
	public static final RegistryObject<Block> MIXEDRACKLASERMISSILE_4 = REGISTRY.register("mixedracklasermissile_4", () -> new Mixedracklasermissile4Block());
	public static final RegistryObject<Block> MIXEDBOMBRACK = REGISTRY.register("mixedbombrack", () -> new MixedbombrackBlock());
	public static final RegistryObject<Block> MIXEDMEDIUMBOMBRACK_1 = REGISTRY.register("mixedmediumbombrack_1", () -> new Mixedmediumbombrack1Block());
	public static final RegistryObject<Block> MIXEDMEDIUMBOMBRACK_2 = REGISTRY.register("mixedmediumbombrack_2", () -> new Mixedmediumbombrack2Block());
	public static final RegistryObject<Block> MIXEDMEDIUMBOMBRACK_3 = REGISTRY.register("mixedmediumbombrack_3", () -> new Mixedmediumbombrack3Block());
	public static final RegistryObject<Block> MIXEDJDAMRACK_1 = REGISTRY.register("mixedjdamrack_1", () -> new Mixedjdamrack1Block());
	public static final RegistryObject<Block> MIXEDJDAMRACK_2 = REGISTRY.register("mixedjdamrack_2", () -> new Mixedjdamrack2Block());
	public static final RegistryObject<Block> MIXEDJDAMRACK_3 = REGISTRY.register("mixedjdamrack_3", () -> new Mixedjdamrack3Block());
	public static final RegistryObject<Block> GLIDEBOMBRACK = REGISTRY.register("glidebombrack", () -> new GlidebombrackBlock());
	public static final RegistryObject<Block> MIXEDGLIDEBOMB_1 = REGISTRY.register("mixedglidebomb_1", () -> new Mixedglidebomb1Block());
	public static final RegistryObject<Block> MIXEDGLIDEBOMB_2 = REGISTRY.register("mixedglidebomb_2", () -> new Mixedglidebomb2Block());
	public static final RegistryObject<Block> MIXEDGLIDEBOMB_3 = REGISTRY.register("mixedglidebomb_3", () -> new Mixedglidebomb3Block());
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERBLOCK = REGISTRY.register("antiairmissilelauncherblock", () -> new AntiairmissilelauncherblockBlock());
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERLEFT = REGISTRY.register("antiairmissilelauncherleft", () -> new AntiairmissilelauncherleftBlock());
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERRIGHT = REGISTRY.register("antiairmissilelauncherright", () -> new AntiairmissilelauncherrightBlock());
	public static final RegistryObject<Block> MIXEDMISSILELAUNCHER_H_1 = REGISTRY.register("mixedmissilelauncher_h_1", () -> new MixedmissilelauncherH1Block());
	public static final RegistryObject<Block> ANTITANKEMISSILELAUNCHER = REGISTRY.register("antitankemissilelauncher", () -> new AntitankemissilelauncherBlock());
	public static final RegistryObject<Block> ROCKETPOD = REGISTRY.register("rocketpod", () -> new RocketpodBlock(14));
	public static final RegistryObject<Block> ROCKETPOD_1 = REGISTRY.register("rocketpod_1", () -> new RocketpodBlock(13));
	public static final RegistryObject<Block> ROCKETPOD_2 = REGISTRY.register("rocketpod_2", () -> new RocketpodBlock(12));
	public static final RegistryObject<Block> ROCKETPOD_3 = REGISTRY.register("rocketpod_3", () -> new RocketpodBlock(11));
	public static final RegistryObject<Block> ROCKETPOD_4 = REGISTRY.register("rocketpod_4", () -> new RocketpodBlock(10));
	public static final RegistryObject<Block> ROCKETPOD_5 = REGISTRY.register("rocketpod_5", () -> new RocketpodBlock(9));
	public static final RegistryObject<Block> ROCKETPOD_6 = REGISTRY.register("rocketpod_6", () -> new RocketpodBlock(8));
	public static final RegistryObject<Block> ROCKETPOD_7 = REGISTRY.register("rocketpod_7", () -> new RocketpodBlock(7));
	public static final RegistryObject<Block> ROCKETPOD_8 = REGISTRY.register("rocketpod_8", () -> new RocketpodBlock(6));
	public static final RegistryObject<Block> ROCKETPOD_9 = REGISTRY.register("rocketpod_9", () -> new RocketpodBlock(5));
	public static final RegistryObject<Block> ROCKETPOD_10 = REGISTRY.register("rocketpod_10", () -> new RocketpodBlock(4));
	public static final RegistryObject<Block> ROCKETPOD_11 = REGISTRY.register("rocketpod_11", () -> new RocketpodBlock(3));
	public static final RegistryObject<Block> ROCKETPOD_12 = REGISTRY.register("rocketpod_12", () -> new RocketpodBlock(2));
	public static final RegistryObject<Block> ROCKETPOD_13 = REGISTRY.register("rocketpod_13", () -> new RocketpodBlock(1));
	public static final RegistryObject<Block> ROCKETPOD_14 = REGISTRY.register("rocketpod_14", () -> new RocketpodBlock(0));
	public static final RegistryObject<Block> MEDIUMROCKETPOD = REGISTRY.register("mediumrocketpod", () -> new MediumrocketpodBlock());
	public static final RegistryObject<Block> FLAMELAUNCHER = REGISTRY.register("flamelauncher", () -> new FlamelauncherBlock());
	public static final RegistryObject<Block> FLAMELAUNCHERBARREL = REGISTRY.register("flamelauncherbarrel", () -> new FlamelauncherbarrelBlock());
	public static final RegistryObject<Block> COUNTERMEASURELAUNCHER = REGISTRY.register("countermeasurelauncher", () -> new CountermeasurelauncherBlock());
	public static final RegistryObject<Block> SEATBLOCK = REGISTRY.register("seatblock", com.yourname.radaraddon.bread.block.FlightWireSeatBlock::new);
	public static final RegistryObject<Block> GUNNER_SEAT = REGISTRY.register("gunner_seat", () -> new SeatblockBlock());
	public static final RegistryObject<Block> SMOKELAUNCHERSANXING = REGISTRY.register("smokelaunchersanxing",
			() -> new SmokeLauncherBlock(SmokeLauncherKind.SANXING));
	public static final RegistryObject<Block> MULTIPLESMOKELAUNCHERFUHE = REGISTRY.register("multiplesmokelauncherfuhe",
			() -> new SmokeLauncherBlock(SmokeLauncherKind.MIXED));
	public static final RegistryObject<Block> MULTIPLESMOKELAUNCHERFUHESHASE = REGISTRY.register("multiplesmokelauncherfuheshase",
			() -> new SmokeLauncherBlock(SmokeLauncherKind.MIXED_SHASE));
	public static final RegistryObject<Block> FARROCKETSLAUNCHERHEAD = REGISTRY.register("farrocketslauncherhead",
			() -> new FarrocketslauncherheadBlock());
	public static final RegistryObject<Block> FARROCKETSLAUNCHERTAIL = REGISTRY.register("farrocketslaunchertail",
			() -> new FarrocketslaunchertailBlock());
	public static final RegistryObject<Block> FARROCKETHERACK = REGISTRY.register("farrocketherack",
			() -> new FarRocketPylonBlock(FarRocketOps.Kind.HE));
	public static final RegistryObject<Block> FARROCKETFIRERACK = REGISTRY.register("farrocketfirerack",
			() -> new FarRocketPylonBlock(FarRocketOps.Kind.FIRE));
	public static final RegistryObject<Block> FARROCKETCLUSTERRACK = REGISTRY.register("farrocketclusterrack",
			() -> new FarRocketPylonBlock(FarRocketOps.Kind.CLUSTER));
	public static final RegistryObject<Block> FARROCKETLASERGUIDEDRACK = REGISTRY.register("farrocketlaserguidedrack",
			() -> new FarRocketPylonBlock(FarRocketOps.Kind.GUIDED));
	public static final RegistryObject<Block> FARROCKETWPRACK = REGISTRY.register("farrocketwprack",
			() -> new FarRocketPylonBlock(FarRocketOps.Kind.WP));
	public static final RegistryObject<Block> LITTILEBOMBRACK = REGISTRY.register("littilebombrack",
			() -> new LittleBombRackBlock());
	public static final RegistryObject<Block> LITTILEBOMBBLOCK = REGISTRY.register("littilebombblock",
			() -> new LittilebombblockBlock());
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERTHIRD_H_1 = REGISTRY.register("antiairmissilelauncherthird_h_1",
			() -> new AntiairThirdLauncherBlock("antiairmissilelauncherthird_h_1"));
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERTHIRD_H_2 = REGISTRY.register("antiairmissilelauncherthird_h_2",
			() -> new AntiairThirdLauncherBlock("antiairmissilelauncherthird_h_2"));
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERTHIRD_H_1SAND = REGISTRY.register("antiairmissilelauncherthird_h_1sand",
			() -> new AntiairThirdLauncherBlock("antiairmissilelauncherthird_h_1sand"));
	public static final RegistryObject<Block> ANTIAIRMISSILELAUNCHERTHIRD_H_2SAND = REGISTRY.register("antiairmissilelauncherthird_h_2sand",
			() -> new AntiairThirdLauncherBlock("antiairmissilelauncherthird_h_2sand"));
	public static final RegistryObject<Block> ATGM_MISSILEMIXEDLAUNCHER = REGISTRY.register("atgm_missilemixedlauncher",
			() -> new AtgmMixedLauncherBlock("atgm_missilemixedlauncher"));
	public static final RegistryObject<Block> ATGM_MISSILEMIXEDLAUNCHER_2 = REGISTRY.register("atgm_missilemixedlauncher_2",
			() -> new AtgmMixedLauncherBlock("atgm_missilemixedlauncher_2"));
	public static final RegistryObject<Block> ANTITANKMISSILELAUNCHERSIXING = REGISTRY.register("antitankmissilelaunchersixing",
			() -> new AtgmVehicleLauncherBlock("antitankmissilelaunchersixing", AtgmVehicleLauncherBlock.HULL_SIXING, 2));
	public static final RegistryObject<Block> ANTITANKMISSILELAUNCHERERXING_LEFT = REGISTRY.register("antitankmissilelaunchererxing_left",
			() -> new AtgmVehicleLauncherBlock("antitankmissilelaunchererxing_left", AtgmVehicleLauncherBlock.HULL_LEFT, 2));
	public static final RegistryObject<Block> ANTITANKMISSILELAUNCHERERXING_RIGHT = REGISTRY.register("antitankmissilelaunchererxing_right",
			() -> new AtgmVehicleLauncherBlock("antitankmissilelaunchererxing_right", AtgmVehicleLauncherBlock.HULL_RIGHT, 2));
	public static final RegistryObject<Block> JETRADAR = REGISTRY.register("jetradar", () -> new DecorativeFacingBlock());
	public static final RegistryObject<Block> COMMANDERSSCOPESMALL_1 = REGISTRY.register("commandersscopesmall_1",
			() -> new DecorativeFacingBlock());
	public static final RegistryObject<Block> COMMANDERSSCOPESMALL_2 = REGISTRY.register("commandersscopesmall_2",
			() -> new DecorativeFacingBlock());
	public static final RegistryObject<Block> AMMOBOXOPEN = REGISTRY.register("ammoboxopen",
			() -> new DecorativeFacingBlock());
	public static final RegistryObject<Block> ANTITANKMINE = REGISTRY.register("antitankmine",
			() -> new com.yourname.radaraddon.minefield.BreadMineBlock(com.yourname.radaraddon.minefield.GhostMineKind.HE));
	public static final RegistryObject<Block> FIREMINE = REGISTRY.register("firemine",
			() -> new com.yourname.radaraddon.minefield.BreadMineBlock(com.yourname.radaraddon.minefield.GhostMineKind.FIRE));
	public static final RegistryObject<Block> GASMINE = REGISTRY.register("gasmine",
			() -> new com.yourname.radaraddon.minefield.BreadMineBlock(com.yourname.radaraddon.minefield.GhostMineKind.GAS));
	public static final RegistryObject<Block> CAISSON = REGISTRY.register("caisson",
			() -> new RewardCrateBlock(SoundType.WOOD, 0.5, 0, 1.5, 15.5, 7.5, 14.5));
	public static final RegistryObject<Block> GEARBOX = REGISTRY.register("gearbox",
			() -> new RewardCrateBlock(SoundType.METAL, -0.5, 0, 1.5, 16.5, 12, 14.5));
	public static final RegistryObject<Block> GEARBOX_2 = REGISTRY.register("gearbox_2",
			() -> new RewardCrateBlock(SoundType.METAL, 0, 0, 0, 16, 16, 16));
	public static final RegistryObject<Block> WEAPONBOX = REGISTRY.register("weaponbox",
			() -> new RewardCrateBlock(SoundType.METAL, 0, 0, 1, 16, 8, 15));
	public static final RegistryObject<Block> HEAVYMACHINEGUN = REGISTRY.register("heavymachinegun", () -> new com.yourname.radaraddon.bread.block.HeavymachinegunBlock());
	public static final RegistryObject<Block> HEAVYMACHINEGUN_2 = REGISTRY.register("heavymachinegun_2", () -> new com.yourname.radaraddon.bread.block.Heavymachinegun2Block());
	public static final RegistryObject<Block> HEAVYMACHINEGUN_3 = REGISTRY.register("heavymachinegun_3", () -> new com.yourname.radaraddon.bread.block.Heavymachinegun3Block());
	// BREAD-B2A APS (vehicle bases + launchers, portable)
	/** B2A-2 Q1 (user 11-24: "all base-station"): which behaviour the three vehicle launchers get - this one line. */
	private static final com.yourname.radaraddon.bread.hardkill.BreadApsKind APS_KIND = com.yourname.radaraddon.bread.hardkill.BreadApsKind.ROTATING;
	public static final RegistryObject<Block> APS_BASIC_GREEN = REGISTRY.register("aps_basic_green", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsBaseBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.GREEN, MianbaosModernwarfareModBlockEntities.APS_BASIC_GREEN));
	public static final RegistryObject<Block> APS_BASIC_SAND = REGISTRY.register("aps_basic_sand", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsBaseBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.SAND, MianbaosModernwarfareModBlockEntities.APS_BASIC_GREEN));
	public static final RegistryObject<Block> APS_TYPE_1_GREEN = REGISTRY.register("aps_type_1_green", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.GREEN, 2, APS_KIND, MianbaosModernwarfareModBlockEntities.APS_TYPE_1_GREEN));
	public static final RegistryObject<Block> APS_TYPE_1_SAND = REGISTRY.register("aps_type_1_sand", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.SAND, 2, APS_KIND, MianbaosModernwarfareModBlockEntities.APS_TYPE_1_SAND));
	public static final RegistryObject<Block> APS_TYPE_2_GREEN = REGISTRY.register("aps_type_2_green", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.GREEN, 4, APS_KIND, MianbaosModernwarfareModBlockEntities.APS_TYPE_2_GREEN));
	public static final RegistryObject<Block> APS_TYPE_2_SAND = REGISTRY.register("aps_type_2_sand", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.SAND, 4, APS_KIND, MianbaosModernwarfareModBlockEntities.APS_TYPE_2_SAND));
	public static final RegistryObject<Block> APS_TYPE_3_GREEN = REGISTRY.register("aps_type_3_green", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.GREEN, 2, APS_KIND, MianbaosModernwarfareModBlockEntities.APS_TYPE_3_GREEN));
	public static final RegistryObject<Block> APS_TYPE_3_SAND = REGISTRY.register("aps_type_3_sand", () -> new com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock(com.yourname.radaraddon.bread.hardkill.BreadApsColor.SAND, 2, APS_KIND, MianbaosModernwarfareModBlockEntities.APS_TYPE_3_SAND));
	public static final RegistryObject<Block> PORTABLE_APS = REGISTRY.register("portable_aps", () -> new com.yourname.radaraddon.bread.hardkill.BreadPortableApsBlock(MianbaosModernwarfareModBlockEntities.PORTABLE_APS));
	public static final RegistryObject<Block> LIGHTBLOCK = REGISTRY.register("lightblock", () -> new com.yourname.radaraddon.bread.block.LightblockBlock());
}
