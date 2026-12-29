package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.TvguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.entity.BombtansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile3tansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm3tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;
import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;
import com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity;
import com.yourname.radaraddon.bread.entity.HeavyNuclearCruiseEntity;
import com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity;
import com.yourname.radaraddon.bread.entity.EarthpenetratorbombtansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketexplosiontansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketlaserguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketfiretansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketwptansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketwpsubtansheEntity;
import com.yourname.radaraddon.bread.entity.FarrocketclustertansheEntity;
import com.yourname.radaraddon.bread.entity.FireBombtansheEntity;
import com.yourname.radaraddon.bread.entity.GasbombtansheEntity;
import com.yourname.radaraddon.bread.entity.FirebombfiretansheEntity;
import com.yourname.radaraddon.bread.entity.Groundmissile2tansheEntity;
import com.yourname.radaraddon.bread.entity.Groundmissile3tansheEntity;
import com.yourname.radaraddon.bread.entity.GroundmissiletansheEntity;
import com.yourname.radaraddon.bread.entity.GroundnuclearcruisemissiletansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam1tansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam2TansheEntity;
import com.yourname.radaraddon.bread.entity.GlidebombtansheEntity;
import com.yourname.radaraddon.bread.entity.Laserpoint3Entity;
import com.yourname.radaraddon.bread.entity.Laserpoint4Entity;
import com.yourname.radaraddon.bread.entity.Littlebomb2Entity;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.entity.Missile2tansheEntity;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.entity.MortartansheEntity;
import com.yourname.radaraddon.bread.entity.MortarfiretansheEntity;
import com.yourname.radaraddon.bread.entity.MortargastansheEntity;
import com.yourname.radaraddon.bread.entity.MortarsmoketansheEntity;
import com.yourname.radaraddon.bread.entity.MortarlaserguidedtansheEntity;
import com.yourname.radaraddon.bread.entity.MortarairbursttansheEntity;
import com.yourname.radaraddon.bread.entity.MortargasammoexplodeentityEntity;
import com.yourname.radaraddon.bread.entity.NuclearbombtansheEntity;
import com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity;
import com.yourname.radaraddon.bread.entity.NukeshrapnelEntity;
import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import com.yourname.radaraddon.bread.entity.RocketShrapnelEntity;
import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.entity.FireballtansheEntity;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.entity.Shrapnel2Entity;
import com.yourname.radaraddon.bread.entity.ShrapnelEntity;
import com.yourname.radaraddon.bread.entity.ShellrackexplodetansheEntity;
import com.yourname.radaraddon.bread.entity.HighexplosivetorpedotansheEntity;
import com.yourname.radaraddon.bread.entity.HighexplosiveguidedtorpedotansheEntity;
import com.yourname.radaraddon.bread.entity.SmokelauncherammoentityEntity;
import com.yourname.radaraddon.bread.entity.SmokelauncherammogoEntity;

import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile6tansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile5tansheEntity;
import com.yourname.radaraddon.bread.entity.MediumBombtansheEntity;
import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD)
public class MianbaosModernwarfareModEntities {
	public static final DeferredRegister<EntityType<?>> REGISTRY = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MianbaosModernwarfareMod.MODID);

public static final RegistryObject<EntityType<ShellrackexplodetansheEntity>> SHELLRACKEXPLODETANSHE = register("shellrackexplodetanshe",
			EntityType.Builder.<ShellrackexplodetansheEntity>of(ShellrackexplodetansheEntity::new, MobCategory.MISC).setCustomClientFactory(ShellrackexplodetansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<ShrapnelEntity>> SHRAPNEL = register("shrapnel",
			EntityType.Builder.<ShrapnelEntity>of(ShrapnelEntity::new, MobCategory.MISC).setCustomClientFactory(ShrapnelEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<Shrapnel2Entity>> SHRAPNEL_2 = register("shrapnel_2",
			EntityType.Builder.<Shrapnel2Entity>of(Shrapnel2Entity::new, MobCategory.MISC).setCustomClientFactory(Shrapnel2Entity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<RocketstanshewuEntity>> ROCKETSTANSHEWU = register("rocketstanshewu", EntityType.Builder.<RocketstanshewuEntity>of(RocketstanshewuEntity::new, MobCategory.MISC)
			.setCustomClientFactory(RocketstanshewuEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<RocketShrapnelEntity>> ROCKET_SHRAPNEL = register("rocket_shrapnel",
			EntityType.Builder.<RocketShrapnelEntity>of(RocketShrapnelEntity::new, MobCategory.MISC).setCustomClientFactory(RocketShrapnelEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<CountermeasureEntity>> COUNTERMEASURE = register("countermeasure",
			EntityType.Builder.<CountermeasureEntity>of(CountermeasureEntity::new, MobCategory.MISC).setCustomClientFactory(CountermeasureEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<MissiletansheEntity>> MISSILETANSHE = register("missiletanshe",
			EntityType.Builder.<MissiletansheEntity>of(MissiletansheEntity::new, MobCategory.MISC).setCustomClientFactory(MissiletansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<BombtansheEntity>> BOMBTANSHE = register("bombtanshe",
			EntityType.Builder.<BombtansheEntity>of(BombtansheEntity::new, MobCategory.MISC).setCustomClientFactory(BombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Missile2tansheEntity>> MEDIUM_RADAR_A = register("medium_radar_a",
            EntityType.Builder.<Missile2tansheEntity>of(Missile2tansheEntity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true)
                    .setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Missile2tansheEntity>> MEDIUM_RADAR_D = register("medium_radar_d_missile",
            EntityType.Builder.<Missile2tansheEntity>of(Missile2tansheEntity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true)
                    .setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Missile2tansheEntity>> MISSILE_2TANSHE = register("missile_2tanshe",
			EntityType.Builder.<Missile2tansheEntity>of(Missile2tansheEntity::new, MobCategory.MISC).setCustomClientFactory(Missile2tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Jdam1tansheEntity>> JDAM_1TANSHE = register("jdam_1tanshe",
			EntityType.Builder.<Jdam1tansheEntity>of(Jdam1tansheEntity::new, MobCategory.MISC).setCustomClientFactory(Jdam1tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<ClusterbombtansheEntity>> CLUSTERBOMBTANSHE = register("clusterbombtanshe", EntityType.Builder.<ClusterbombtansheEntity>of(ClusterbombtansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(ClusterbombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<LittlebombEntity>> LITTLEBOMB = register("littlebomb",
			EntityType.Builder.<LittlebombEntity>of(LittlebombEntity::new, MobCategory.MISC).setCustomClientFactory(LittlebombEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Closemissile1tansheEntity>> LIGHT_IR_A = register("light_ir_a",
            EntityType.Builder.<Closemissile1tansheEntity>of(Closemissile1tansheEntity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true)
                    .setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Closemissile1tansheEntity>> CLOSEMISSILE_1TANSHE = register("closemissile_1tanshe", EntityType.Builder.<Closemissile1tansheEntity>of(Closemissile1tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Closemissile1tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Closemissile2tansheEntity>> LIGHT_IR_C = register("light_ir_c",
            EntityType.Builder.<Closemissile2tansheEntity>of(Closemissile2tansheEntity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Closemissile2tansheEntity>> LIGHT_IR_B = register("light_ir_b",
            EntityType.Builder.<Closemissile2tansheEntity>of(Closemissile2tansheEntity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true)
                    .setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Closemissile2tansheEntity>> CLOSEMISSILE_2TANSHE = register("closemissile_2tanshe", EntityType.Builder.<Closemissile2tansheEntity>of(Closemissile2tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Closemissile2tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Closemissile3tansheEntity>> CLOSEMISSILE_3TANSHE = register("closemissile_3tanshe", EntityType.Builder.<Closemissile3tansheEntity>of(Closemissile3tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Closemissile3tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Farmissile1tansheEntity>> FARMISSILE_1TANSHE = register("farmissile_1tanshe", EntityType.Builder.<Farmissile1tansheEntity>of(Farmissile1tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Farmissile1tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Farmissile2tansheEntity>> FARMISSILE_2TANSHE = register("farmissile_2tanshe", EntityType.Builder.<Farmissile2tansheEntity>of(Farmissile2tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Farmissile2tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<ArmmissiletansheEntity>> ARM_MISSILE_TANSHE = register("arm_missile_tanshe", EntityType.Builder.<ArmmissiletansheEntity>of(ArmmissiletansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(ArmmissiletansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<GroundmissiletansheEntity>> GROUNDMISSILETANSHE = register("groundmissiletanshe", EntityType.Builder.<GroundmissiletansheEntity>of(GroundmissiletansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(GroundmissiletansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Groundmissile2tansheEntity>> GROUNDMISSILE_2TANSHE = register("groundmissile_2tanshe", EntityType.Builder.<Groundmissile2tansheEntity>of(Groundmissile2tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Groundmissile2tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<EarthpenetratorbombtansheEntity>> EARTHPENETRATORBOMBTANSHE = register("earthpenetratorbombtanshe",
			EntityType.Builder.<EarthpenetratorbombtansheEntity>of(EarthpenetratorbombtansheEntity::new, MobCategory.MISC).setCustomClientFactory(EarthpenetratorbombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512)
					.setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Jdam2TansheEntity>> JDAM_2_TANSHE = register("jdam_2_tanshe",
			EntityType.Builder.<Jdam2TansheEntity>of(Jdam2TansheEntity::new, MobCategory.MISC).setCustomClientFactory(Jdam2TansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<GlidebombtansheEntity>> GLIDEBOMBTANSHE = register("glidebombtanshe",
			EntityType.Builder.<GlidebombtansheEntity>of(GlidebombtansheEntity::new, MobCategory.MISC).setCustomClientFactory(GlidebombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Agm1tansheEntity>> AGM_1TANSHE = register("agm_1tanshe",
			EntityType.Builder.<Agm1tansheEntity>of(Agm1tansheEntity::new, MobCategory.MISC).setCustomClientFactory(Agm1tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Agm2tansheEntity>> AGM_2TANSHE = register("agm_2tanshe",
			EntityType.Builder.<Agm2tansheEntity>of(Agm2tansheEntity::new, MobCategory.MISC).setCustomClientFactory(Agm2tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Agm3tansheEntity>> AGM_3TANSHE = register("agm_3tanshe",
			EntityType.Builder.<Agm3tansheEntity>of(Agm3tansheEntity::new, MobCategory.MISC).setCustomClientFactory(Agm3tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Agm4tansheEntity>> AGM_4TANSHE = register("agm_4tanshe",
			EntityType.Builder.<Agm4tansheEntity>of(Agm4tansheEntity::new, MobCategory.MISC).setCustomClientFactory(Agm4tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Lmur305TvguidedtansheEntity>> LMUR_305 = register("lmur_305",
            EntityType.Builder.<Lmur305TvguidedtansheEntity>of(Lmur305TvguidedtansheEntity::new, MobCategory.MISC)
                    .setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(.2f, .2f));

public static final RegistryObject<EntityType<TvguidedtansheEntity>> TV_GUIDED_TANSHE = register("tv_guided_tanshe",
			EntityType.Builder.<TvguidedtansheEntity>of(TvguidedtansheEntity::new, MobCategory.MISC).setCustomClientFactory(TvguidedtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Laserpoint3Entity>> LASERPOINT_3 = register("laserpoint_3",
			EntityType.Builder.<Laserpoint3Entity>of(Laserpoint3Entity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true).setTrackingRange(0).setUpdateInterval(3).setCustomClientFactory(Laserpoint3Entity::new).fireImmune().sized(0f, 0f));
public static final RegistryObject<EntityType<Laserpoint4Entity>> LASERPOINT_4 = register("laserpoint_4", EntityType.Builder.<Laserpoint4Entity>of(Laserpoint4Entity::new, MobCategory.CREATURE).setShouldReceiveVelocityUpdates(true)
			.setTrackingRange(0).setUpdateInterval(3).setCustomClientFactory(Laserpoint4Entity::new).fireImmune().sized(0f, 0f));
public static final RegistryObject<EntityType<FarrocketexplosiontansheEntity>> FARROCKETEXPLOSIONTANSHE = register("farrocketexplosiontanshe",
			EntityType.Builder.<FarrocketexplosiontansheEntity>of(FarrocketexplosiontansheEntity::new, MobCategory.MISC).setCustomClientFactory(FarrocketexplosiontansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128)
					.setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FarrocketlaserguidedtansheEntity>> FARROCKETLASERGUIDEDTANSHE = register("farrocketlaserguidedtanshe",
			EntityType.Builder.<FarrocketlaserguidedtansheEntity>of(FarrocketlaserguidedtansheEntity::new, MobCategory.MISC).setCustomClientFactory(FarrocketlaserguidedtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256)
					.setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FarrocketfiretansheEntity>> FARROCKETFIRETANSHE = register("farrocketfiretanshe",
			EntityType.Builder.<FarrocketfiretansheEntity>of(FarrocketfiretansheEntity::new, MobCategory.MISC).setCustomClientFactory(FarrocketfiretansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256)
					.setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FarrocketwptansheEntity>> FARROCKETWPTANSHE = register("farrocketwptanshe",
			EntityType.Builder.<FarrocketwptansheEntity>of(FarrocketwptansheEntity::new, MobCategory.MISC).setCustomClientFactory(FarrocketwptansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256)
					.setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FarrocketwpsubtansheEntity>> FARROCKETWPSUBTANSHE = register("farrocketwpsubtanshe",
			EntityType.Builder.<FarrocketwpsubtansheEntity>of(FarrocketwpsubtansheEntity::new, MobCategory.MISC).setCustomClientFactory(FarrocketwpsubtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128)
					.setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FarrocketclustertansheEntity>> FARROCKETCLUSTERTANSHE = register("farrocketclustertanshe",
			EntityType.Builder.<FarrocketclustertansheEntity>of(FarrocketclustertansheEntity::new, MobCategory.MISC).setCustomClientFactory(FarrocketclustertansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256)
					.setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<Groundmissile3tansheEntity>> GROUNDMISSILE_3TANSHE = register("groundmissile_3tanshe", EntityType.Builder.<Groundmissile3tansheEntity>of(Groundmissile3tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Groundmissile3tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<FireBombtansheEntity>> FIRE_BOMBTANSHE = register("fire_bombtanshe",
			EntityType.Builder.<FireBombtansheEntity>of(FireBombtansheEntity::new, MobCategory.MISC).setCustomClientFactory(FireBombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<GasbombtansheEntity>> GASBOMBTANSHE = register("gasbombtanshe",
			EntityType.Builder.<GasbombtansheEntity>of(GasbombtansheEntity::new, MobCategory.MISC).setCustomClientFactory(GasbombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<com.yourname.radaraddon.minefield.MineDispenserTansheEntity>> AIRMINETANSHE = register("airminetanshe",
			EntityType.Builder.<com.yourname.radaraddon.minefield.MineDispenserTansheEntity>of(com.yourname.radaraddon.minefield.MineDispenserTansheEntity::new, MobCategory.MISC).setCustomClientFactory(com.yourname.radaraddon.minefield.MineDispenserTansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<com.yourname.radaraddon.minefield.MineCanisterEntity>> AIRMINECANISTER = register("airminecanister",
			EntityType.Builder.<com.yourname.radaraddon.minefield.MineCanisterEntity>of(com.yourname.radaraddon.minefield.MineCanisterEntity::new, MobCategory.MISC).setCustomClientFactory(com.yourname.radaraddon.minefield.MineCanisterEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.35f, 0.25f));
public static final RegistryObject<EntityType<HeavyNuclearCruiseEntity>> HEAVY_NUCLEAR_CRUISE = register("heavy_nuclear_cruise",
            EntityType.Builder.<HeavyNuclearCruiseEntity>of(HeavyNuclearCruiseEntity::new, MobCategory.MISC)
                    .setCustomClientFactory(HeavyNuclearCruiseEntity::new).setShouldReceiveVelocityUpdates(true)
                    .setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Kh101CruisemissileEntity>> KH101 = register("kh101_cruisemissile",
            EntityType.Builder.<Kh101CruisemissileEntity>of(Kh101CruisemissileEntity::new, MobCategory.MISC)
                    .setCustomClientFactory(Kh101CruisemissileEntity::new).setShouldReceiveVelocityUpdates(true)
                    .setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<CruisemissiletansheEntity>> CRUISEMISSILETANSHE = register("cruisemissiletanshe", EntityType.Builder.<CruisemissiletansheEntity>of(CruisemissiletansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(CruisemissiletansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<PortableantimissilemissiletansheEntity>> PORTABLEANTIMISSILEMISSILETANSHE = register("portableantimissilemissiletanshe",
			EntityType.Builder.<PortableantimissilemissiletansheEntity>of(PortableantimissilemissiletansheEntity::new, MobCategory.MISC).setCustomClientFactory(PortableantimissilemissiletansheEntity::new).setShouldReceiveVelocityUpdates(true)
					.setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FirebombfiretansheEntity>> FIREBOMBFIRETANSHE = register("firebombfiretanshe", EntityType.Builder.<FirebombfiretansheEntity>of(FirebombfiretansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(FirebombfiretansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<MortargasammoexplodeentityEntity>> MORTARGASAMMOEXPLODEENTITY = register("mortargasammoexplodeentity",
			EntityType.Builder.<MortargasammoexplodeentityEntity>of(MortargasammoexplodeentityEntity::new, MobCategory.CREATURE).setShouldReceiveVelocityUpdates(true).setTrackingRange(0).setUpdateInterval(3)
					.setCustomClientFactory(MortargasammoexplodeentityEntity::new).fireImmune().sized(0f, 0f));
public static final RegistryObject<EntityType<MortartansheEntity>> MORTARTANSHE = register("mortartanshe",
			EntityType.Builder.<MortartansheEntity>of(MortartansheEntity::new, MobCategory.MISC).setCustomClientFactory(MortartansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<MortarfiretansheEntity>> MORTARFIRETANSHE = register("mortarfiretanshe",
			EntityType.Builder.<MortarfiretansheEntity>of(MortarfiretansheEntity::new, MobCategory.MISC).setCustomClientFactory(MortarfiretansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<MortargastansheEntity>> MORTARGASTANSHE = register("mortargastanshe",
			EntityType.Builder.<MortargastansheEntity>of(MortargastansheEntity::new, MobCategory.MISC).setCustomClientFactory(MortargastansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<MortarsmoketansheEntity>> MORTARSMOKETANSHE = register("mortarsmoketanshe",
			EntityType.Builder.<MortarsmoketansheEntity>of(MortarsmoketansheEntity::new, MobCategory.MISC).setCustomClientFactory(MortarsmoketansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<MortarlaserguidedtansheEntity>> MORTARLASERGUIDEDTANSHE = register("mortarlaserguidedtanshe",
			EntityType.Builder.<MortarlaserguidedtansheEntity>of(MortarlaserguidedtansheEntity::new, MobCategory.MISC).setCustomClientFactory(MortarlaserguidedtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<MortarairbursttansheEntity>> MORTARAIRBURSTTANSHE = register("mortarairbursttanshe",
			EntityType.Builder.<MortarairbursttansheEntity>of(MortarairbursttansheEntity::new, MobCategory.MISC).setCustomClientFactory(MortarairbursttansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<Littlebomb2Entity>> LITTLEBOMB_2 = register("littlebomb_2",
			EntityType.Builder.<Littlebomb2Entity>of(Littlebomb2Entity::new, MobCategory.MISC).setCustomClientFactory(Littlebomb2Entity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<Seat2Entity>> SEAT_2 = register("seat_2",
			EntityType.Builder.<Seat2Entity>of(Seat2Entity::new, MobCategory.MONSTER).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(3).setCustomClientFactory(Seat2Entity::new).fireImmune().sized(0.1f, 0.1f));
public static final RegistryObject<EntityType<SmokelauncherammoentityEntity>> SMOKELAUNCHERAMMOENTITY = register("smokelauncherammoentity",
			EntityType.Builder.<SmokelauncherammoentityEntity>of(SmokelauncherammoentityEntity::new, MobCategory.CREATURE).setShouldReceiveVelocityUpdates(true).setTrackingRange(0).setUpdateInterval(3)
					.setCustomClientFactory(SmokelauncherammoentityEntity::new).fireImmune().sized(0f, 0f));
public static final RegistryObject<EntityType<SmokelauncherammogoEntity>> SMOKELAUNCHERAMMOGO = register("smokelauncherammogo",
			EntityType.Builder.<SmokelauncherammogoEntity>of(SmokelauncherammogoEntity::new, MobCategory.MISC).setCustomClientFactory(SmokelauncherammogoEntity::new)
					.setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<NukeshrapnelEntity>> NUKESHRAPNEL = register("nukeshrapnel",
			EntityType.Builder.<NukeshrapnelEntity>of(NukeshrapnelEntity::new, MobCategory.MISC).setCustomClientFactory(NukeshrapnelEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0f, 0f));
public static final RegistryObject<EntityType<NuclearbombtansheEntity>> NUCLEARBOMBTANSHE = register("nuclearbombtanshe", EntityType.Builder.<NuclearbombtansheEntity>of(NuclearbombtansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(NuclearbombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<NuclearcruisemissiletansheEntity>> NUCLEARCRUISEMISSILETANSHE = register("nuclearcruisemissiletanshe",
			EntityType.Builder.<NuclearcruisemissiletansheEntity>of(NuclearcruisemissiletansheEntity::new, MobCategory.MISC).setCustomClientFactory(NuclearcruisemissiletansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128)
					.setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<GroundnuclearcruisemissiletansheEntity>> GROUNDNUCLEARCRUISEMISSILETANSHE = register("groundnuclearcruisemissiletanshe",
			EntityType.Builder.<GroundnuclearcruisemissiletansheEntity>of(GroundnuclearcruisemissiletansheEntity::new, MobCategory.MISC).setCustomClientFactory(GroundnuclearcruisemissiletansheEntity::new).setShouldReceiveVelocityUpdates(true)
					.setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));


public static final RegistryObject<EntityType<HighexplosivetorpedotansheEntity>> HIGHEXPLOSIVETORPEDOTANSHE = register("highexplosivetorpedotanshe",
			EntityType.Builder.<HighexplosivetorpedotansheEntity>of(HighexplosivetorpedotansheEntity::new, MobCategory.MISC).setCustomClientFactory(HighexplosivetorpedotansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<HighexplosiveguidedtorpedotansheEntity>> HIGHEXPLOSIVEGUIDEDTORPEDOTANSHE = register("highexplosiveguidedtorpedotanshe",
			EntityType.Builder.<HighexplosiveguidedtorpedotansheEntity>of(HighexplosiveguidedtorpedotansheEntity::new, MobCategory.MISC).setCustomClientFactory(HighexplosiveguidedtorpedotansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(256).setUpdateInterval(1).sized(0.5f, 0.5f));

public static final RegistryObject<EntityType<HighresistancebombtansheEntity>> HIGHRESISTANCEBOMBTANSHE = register("highresistancebombtanshe",
			EntityType.Builder.<HighresistancebombtansheEntity>of(HighresistancebombtansheEntity::new, MobCategory.MISC).setCustomClientFactory(HighresistancebombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512)
					.setUpdateInterval(1).sized(0.5f, 0.5f));

public static final RegistryObject<EntityType<Antitankmissile6tansheEntity>> ANTITANKMISSILE_6TANSHE = register("antitankmissile_6tanshe", EntityType.Builder.<Antitankmissile6tansheEntity>of(Antitankmissile6tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Antitankmissile6tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));

public static final RegistryObject<EntityType<Antitankmissile5tansheEntity>> ANTITANKMISSILE_5TANSHE = register("antitankmissile_5tanshe", EntityType.Builder.<Antitankmissile5tansheEntity>of(Antitankmissile5tansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(Antitankmissile5tansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));

public static final RegistryObject<EntityType<MediumBombtansheEntity>> MEDIUM_BOMBTANSHE = register("medium_bombtanshe", EntityType.Builder.<MediumBombtansheEntity>of(MediumBombtansheEntity::new, MobCategory.MISC)
			.setCustomClientFactory(MediumBombtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(512).setUpdateInterval(1).sized(0.5f, 0.5f));

public static final RegistryObject<EntityType<AntiairmissiletansheEntity>> ANTIAIRMISSILETANSHE = register("antiairmissiletanshe",
			EntityType.Builder.<AntiairmissiletansheEntity>of(AntiairmissiletansheEntity::new, MobCategory.MISC).setCustomClientFactory(AntiairmissiletansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<FireballtansheEntity>> FIREBALLTANSHE = register("fireballtanshe",
			EntityType.Builder.<FireballtansheEntity>of(FireballtansheEntity::new, MobCategory.MISC).setCustomClientFactory(FireballtansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).fireImmune().sized(0.5f, 0.5f));
public static final RegistryObject<EntityType<com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity>> BREAD_HMG_SEAT = register("bread_hmg_seat",
			EntityType.Builder.<com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity>of(com.yourname.radaraddon.bread.entity.BreadHmgSeatEntity::new, MobCategory.MISC).sized(0.1f, 0.1f).setTrackingRange(64).setUpdateInterval(1).noSave());
	// BREAD-HMG-2: the machine-gun round, renamed from gun_turrettanshe (old saves remap in MianbaoMissingMappings)
public static final RegistryObject<EntityType<com.yourname.radaraddon.bread.entity.BreadHmgBulletEntity>> BREAD_HMG_BULLET = register("bread_hmg_bullet",
			EntityType.Builder.<com.yourname.radaraddon.bread.entity.BreadHmgBulletEntity>of(com.yourname.radaraddon.bread.entity.BreadHmgBulletEntity::new, MobCategory.MISC).setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.5f, 0.5f));
	// BREAD-B2A: handheld RPG rockets, parameters as registered in bread 2.7.0 (tracking 64, interval 1, 0.25)
public static final RegistryObject<EntityType<com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity>> PORTABLEANTITANKROCKETTANSHE = register("portableantitankrockettanshe",
			EntityType.Builder.<com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity>of(com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity::new, MobCategory.MISC).setCustomClientFactory(com.yourname.radaraddon.bread.entity.PortableantitankrockettansheEntity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(64).setUpdateInterval(1).sized(0.25f, 0.25f));
public static final RegistryObject<EntityType<com.yourname.radaraddon.bread.entity.Portableantitankrockettanshe2Entity>> PORTABLEANTITANKROCKETTANSHE_2 = register("portableantitankrockettanshe_2",
			EntityType.Builder.<com.yourname.radaraddon.bread.entity.Portableantitankrockettanshe2Entity>of(com.yourname.radaraddon.bread.entity.Portableantitankrockettanshe2Entity::new, MobCategory.MISC).setCustomClientFactory(com.yourname.radaraddon.bread.entity.Portableantitankrockettanshe2Entity::new).setShouldReceiveVelocityUpdates(true).setTrackingRange(64).setUpdateInterval(1).sized(0.25f, 0.25f));

	private static <T extends Entity> RegistryObject<EntityType<T>> register(String registryname, EntityType.Builder<T> entityTypeBuilder) {
		return REGISTRY.register(registryname, () -> entityTypeBuilder.build(registryname));
	}


	@SubscribeEvent
	public static void registerAttributes(EntityAttributeCreationEvent event) {
		event.put(LASERPOINT_3.get(), Laserpoint3Entity.createAttributes().build());
		event.put(LASERPOINT_4.get(), Laserpoint4Entity.createAttributes().build());
		event.put(MORTARGASAMMOEXPLODEENTITY.get(), MortargasammoexplodeentityEntity.createAttributes().build());
		event.put(SEAT_2.get(), Seat2Entity.createAttributes().build());
		event.put(SMOKELAUNCHERAMMOENTITY.get(), SmokelauncherammoentityEntity.createAttributes().build());
	}

}
