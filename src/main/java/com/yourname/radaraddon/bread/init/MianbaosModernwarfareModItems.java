package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraft.world.item.Item;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.bread.item.Agmmissile1Item;
import com.yourname.radaraddon.bread.item.TvguidedmissileItem;
import com.yourname.radaraddon.bread.item.Agmmissile2Item;
import com.yourname.radaraddon.bread.item.BombitemItem;
import com.yourname.radaraddon.bread.item.ChennelchangerItem;
import com.yourname.radaraddon.bread.item.CordinatechangerItem;
import com.yourname.radaraddon.bread.item.Closemissile1Item;
import com.yourname.radaraddon.bread.item.Closemissile2Item;
import com.yourname.radaraddon.bread.item.FarMissile2Item;
import com.yourname.radaraddon.bread.item.Agmmissile3Item;
import com.yourname.radaraddon.bread.item.Agmmissile4Item;
import com.yourname.radaraddon.bread.item.ClusterbombitemItem;
import com.yourname.radaraddon.bread.item.CruisemissileitemItem;
import com.yourname.radaraddon.bread.item.EarthpenetratorbombitemItem;
import com.yourname.radaraddon.bread.item.FarMissile1Item;
import com.yourname.radaraddon.bread.item.ArmMissileItem;
import com.yourname.radaraddon.bread.item.FarrocketsexplosionItem;
import com.yourname.radaraddon.bread.item.FarrocketlaserguidedItem;
import com.yourname.radaraddon.item.LaserPointerItem;
import com.yourname.radaraddon.bread.item.FarrocketsfireItem;
import com.yourname.radaraddon.bread.item.FarrocketswpItem;
import com.yourname.radaraddon.bread.item.FarrocketsclusterItem;
import com.yourname.radaraddon.bread.item.FireBombitemItem;
import com.yourname.radaraddon.bread.item.GasbombitemItem;
import com.yourname.radaraddon.bread.item.Groundmissile1itemItem;
import com.yourname.radaraddon.bread.item.Groundmissile2itemItem;
import com.yourname.radaraddon.bread.item.Groundmissile3itemItem;
import com.yourname.radaraddon.bread.item.GroundnuclearcruisemissileitemItem;
import com.yourname.radaraddon.bread.item.Jdam1Item;
import com.yourname.radaraddon.bread.item.Jdam2Item;
import com.yourname.radaraddon.bread.item.GlidebombitemItem;
import com.yourname.radaraddon.bread.item.LittlebombitemItem;
import com.yourname.radaraddon.bread.item.MediumBombitemItem;
import com.yourname.radaraddon.bread.item.Missile2Item;
import com.yourname.radaraddon.bread.item.MissileItem;
import com.yourname.radaraddon.bread.item.NuclearbombitemItem;
import com.yourname.radaraddon.bread.item.NuclearcruisemissileitemItem;
import com.yourname.radaraddon.bread.item.PortableantimissilemissileItem;
import com.yourname.radaraddon.bread.item.RocketsItem;
import com.yourname.radaraddon.bread.item.HighexplosivetorpedoitemItem;
import com.yourname.radaraddon.bread.item.HighexplosiveguidedtorpedoitemItem;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Rarity;

import net.minecraft.world.level.block.Block;
import com.yourname.radaraddon.item.AamRackItem;
import com.yourname.radaraddon.item.BombRackItem;
import com.yourname.radaraddon.bread.item.TerminalconectorItem;

import com.yourname.radaraddon.bread.item.HighresistancebombItem;
import com.yourname.radaraddon.bread.item.DianzuanItem;
import com.yourname.radaraddon.bread.item.Antitankmissile1Item;
import com.yourname.radaraddon.bread.item.Antitankmissile2Item;
import com.yourname.radaraddon.bread.item.TerminalsaverItem;
import com.yourname.radaraddon.bread.item.PortableantiairmissileItem;
import com.yourname.radaraddon.bread.item.Portableantiairmissile2Item;
import com.yourname.radaraddon.bread.item.PortableantiairmissilelauncherItem;
import com.yourname.radaraddon.bread.item.CountermeasureammoItem;
import com.yourname.radaraddon.bread.item.SmokelauncherammoItem;
import com.yourname.radaraddon.bread.item.MortarammoItem;
import com.yourname.radaraddon.bread.item.MortarfireammoItem;
import com.yourname.radaraddon.bread.item.MortargasammoItem;
import com.yourname.radaraddon.bread.item.MortarsmokeammoItem;
import com.yourname.radaraddon.bread.item.MortarlaserguidedammoItem;
import com.yourname.radaraddon.bread.item.MortarairburstammoItem;
import com.yourname.radaraddon.bread.item.FiresupportcallermortarItem;
public class MianbaosModernwarfareModItems {
	public static final DeferredRegister<Item> REGISTRY = DeferredRegister.create(ForgeRegistries.ITEMS, MianbaosModernwarfareMod.MODID);
	public static final RegistryObject<Item> AGMMISSILE_1 = REGISTRY.register("agmmissile_1", () -> new Agmmissile1Item());
	public static final RegistryObject<Item> AGMMISSILE_2 = REGISTRY.register("agmmissile_2", () -> new Agmmissile2Item());
	public static final RegistryObject<Item> AGMMISSILE_3 = REGISTRY.register("agmmissile_3", () -> new Agmmissile3Item());
	public static final RegistryObject<Item> AGMMISSILE_4 = REGISTRY.register("agmmissile_4", () -> new Agmmissile4Item());
	public static final RegistryObject<Item> TVGUIDEDMISSILE = REGISTRY.register("tvguidedmissile", () -> new TvguidedmissileItem());
	public static final RegistryObject<Item> BOMBITEM = REGISTRY.register("bombitem", () -> new BombitemItem());
	public static final RegistryObject<Item> CHENNELCHANGER = REGISTRY.register("chennelchanger", () -> new ChennelchangerItem());
	public static final RegistryObject<Item> COORDINATECHANGER = REGISTRY.register("coordinatechanger", () -> new CordinatechangerItem());
	public static final RegistryObject<Item> CLOSEMISSILE_1 = REGISTRY.register("closemissile_1", () -> new Closemissile1Item());
	public static final RegistryObject<Item> CLOSEMISSILE_2 = REGISTRY.register("closemissile_2", () -> new Closemissile2Item());
	public static final RegistryObject<Item> CLUSTERBOMBITEM = REGISTRY.register("clusterbombitem", () -> new ClusterbombitemItem());
	public static final RegistryObject<Item> CRUISEMISSILEITEM = REGISTRY.register("cruisemissileitem", () -> new CruisemissileitemItem());
	public static final RegistryObject<Item> EARTHPENETRATORBOMBITEM = REGISTRY.register("earthpenetratorbombitem", () -> new EarthpenetratorbombitemItem());
	public static final RegistryObject<Item> FAR_MISSILE_1 = REGISTRY.register("far_missile_1", () -> new FarMissile1Item());
	public static final RegistryObject<Item> FAR_MISSILE_2 = REGISTRY.register("far_missile_2", () -> new FarMissile2Item());
	public static final RegistryObject<Item> ARM_MISSILE = REGISTRY.register("arm_missile", () -> new ArmMissileItem());
	public static final RegistryObject<Item> FARROCKETSEXPLOSION = REGISTRY.register("farrocketsexplosion", () -> new FarrocketsexplosionItem());
	public static final RegistryObject<Item> FARROCKETSFIRE = REGISTRY.register("farrocketsfire", () -> new FarrocketsfireItem());
	public static final RegistryObject<Item> FARROCKETSWP = REGISTRY.register("farrocketswp", () -> new FarrocketswpItem());
	public static final RegistryObject<Item> FARROCKETSCLUSTER = REGISTRY.register("farrocketscluster", () -> new FarrocketsclusterItem());
	public static final RegistryObject<Item> FARROCKETLASERGUIDED = REGISTRY.register("farrocketlaserguided", () -> new FarrocketlaserguidedItem());
	public static final RegistryObject<Item> LASERPOINTER = REGISTRY.register("laserpointer", () -> new LaserPointerItem());
	public static final RegistryObject<Item> FIRE_BOMBITEM = REGISTRY.register("fire_bombitem", () -> new FireBombitemItem());
	public static final RegistryObject<Item> GASBOMBITEM = REGISTRY.register("gasbombitem", () -> new GasbombitemItem());
	public static final RegistryObject<Item> AIRMINE_AP_ITEM = REGISTRY.register("airmine_ap_item",
			() -> new com.yourname.radaraddon.minefield.MineDispenserBombItem(com.yourname.radaraddon.minefield.GhostMineKind.GAS));
	public static final RegistryObject<Item> AIRMINE_AT_ITEM = REGISTRY.register("airmine_at_item",
			() -> new com.yourname.radaraddon.minefield.MineDispenserBombItem(com.yourname.radaraddon.minefield.GhostMineKind.HE));
	public static final RegistryObject<Item> AIRMINE_FIRE_ITEM = REGISTRY.register("airmine_fire_item",
			() -> new com.yourname.radaraddon.minefield.MineDispenserBombItem(com.yourname.radaraddon.minefield.GhostMineKind.FIRE));
	public static final RegistryObject<Item> GHOST_MINE_AP = REGISTRY.register("ghost_mine_ap", () -> new Item(new Item.Properties()));
	public static final RegistryObject<Item> GHOST_MINE_AT = REGISTRY.register("ghost_mine_at", () -> new Item(new Item.Properties()));
	public static final RegistryObject<Item> GHOST_MINE_FIRE = REGISTRY.register("ghost_mine_fire", () -> new Item(new Item.Properties()));
	public static final RegistryObject<Item> ANTITANKMINE = block(MianbaosModernwarfareModBlocks.ANTITANKMINE);
	public static final RegistryObject<Item> FIREMINE = block(MianbaosModernwarfareModBlocks.FIREMINE);
	public static final RegistryObject<Item> GASMINE = block(MianbaosModernwarfareModBlocks.GASMINE);
	public static final RegistryObject<Item> GROUNDMISSILE_1ITEM = REGISTRY.register("groundmissile_1item", () -> new Groundmissile1itemItem());
	public static final RegistryObject<Item> GROUNDMISSILE_2ITEM = REGISTRY.register("groundmissile_2item", () -> new Groundmissile2itemItem());
	public static final RegistryObject<Item> GROUNDMISSILE_3ITEM = REGISTRY.register("groundmissile_3item", () -> new Groundmissile3itemItem());
	public static final RegistryObject<Item> GROUNDNUCLEARCRUISEMISSILEITEM = REGISTRY.register("groundnuclearcruisemissileitem", () -> new GroundnuclearcruisemissileitemItem());
	public static final RegistryObject<Item> JDAM_1 = REGISTRY.register("jdam_1", () -> new Jdam1Item());
	public static final RegistryObject<Item> JDAM_2 = REGISTRY.register("jdam_2", () -> new Jdam2Item());
	public static final RegistryObject<Item> GLIDEBOMBITEM = REGISTRY.register("glidebombitem", () -> new GlidebombitemItem());
	public static final RegistryObject<Item> LITTLEBOMBITEM = REGISTRY.register("littlebombitem", () -> new LittlebombitemItem());
	public static final RegistryObject<Item> MEDIUM_BOMBITEM = REGISTRY.register("medium_bombitem", () -> new MediumBombitemItem());
	public static final RegistryObject<Item> MEDIUM_MISSILE = REGISTRY.register("medium_missile", () -> new Missile2Item());
	public static final RegistryObject<Item> LASER_GUIDED_MISSILE = REGISTRY.register("laser_guided_missile", () -> new MissileItem());
	public static final RegistryObject<Item> NUCLEARBOMBITEM = REGISTRY.register("nuclearbombitem", () -> new NuclearbombitemItem());
	public static final RegistryObject<Item> NUCLEARCRUISEMISSILEITEM = REGISTRY.register("nuclearcruisemissileitem", () -> new NuclearcruisemissileitemItem());
	public static final RegistryObject<Item> PORTABLEANTIMISSILEMISSILE = REGISTRY.register("portableantimissilemissile", () -> new PortableantimissilemissileItem());
	public static final RegistryObject<Item> ROCKETS = REGISTRY.register("rockets", () -> new RocketsItem());
	public static final RegistryObject<Item> CLUSTERBOMBBLOCK = REGISTRY.register("clusterbombblock", () -> new BlockItem(MianbaosModernwarfareModBlocks.CLUSTERBOMBBLOCK.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> CRUISEMISSILEBLOCK = REGISTRY.register("cruisemissileblock", () -> new BlockItem(MianbaosModernwarfareModBlocks.CRUISEMISSILEBLOCK.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> FIRE_BOMB = REGISTRY.register("fire_bomb", () -> new BlockItem(MianbaosModernwarfareModBlocks.FIRE_BOMB.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> GASBOMB = REGISTRY.register("gasbomb", () -> new BlockItem(MianbaosModernwarfareModBlocks.GASBOMB.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> GROUNDMISSILE_1 = REGISTRY.register("groundmissile_1", () -> new BlockItem(MianbaosModernwarfareModBlocks.GROUNDMISSILE_1.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> GROUNDMISSILE_2 = REGISTRY.register("groundmissile_2", () -> new BlockItem(MianbaosModernwarfareModBlocks.GROUNDMISSILE_2.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> GROUNDMISSILE_3 = REGISTRY.register("groundmissile_3", () -> new BlockItem(MianbaosModernwarfareModBlocks.GROUNDMISSILE_3.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> GROUNDNUCLEARCRUISEMISSILE = REGISTRY.register("groundnuclearcruisemissile", () -> new BlockItem(MianbaosModernwarfareModBlocks.GROUNDNUCLEARCRUISEMISSILE.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> NUCLEARCRUISEMISSILE = REGISTRY.register("nuclearcruisemissile", () -> new BlockItem(MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILE.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> SCORCHEDLAND_2 = REGISTRY.register("scorchedland_2", () -> new BlockItem(MianbaosModernwarfareModBlocks.SCORCHEDLAND_2.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> SCORCHEDLAND = REGISTRY.register("scorchedland", () -> new BlockItem(MianbaosModernwarfareModBlocks.SCORCHEDLAND.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> SCORCHEDSTONE_2 = REGISTRY.register("scorchedstone_2", () -> new BlockItem(MianbaosModernwarfareModBlocks.SCORCHEDSTONE_2.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> SCORCHEDSTONE = REGISTRY.register("scorchedstone", () -> new BlockItem(MianbaosModernwarfareModBlocks.SCORCHEDSTONE.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> SCORCHEDWOOD = REGISTRY.register("scorchedwood", () -> new BlockItem(MianbaosModernwarfareModBlocks.SCORCHEDWOOD.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> SCORCHEDPLANKS = REGISTRY.register("scorchedplanks", () -> new BlockItem(MianbaosModernwarfareModBlocks.SCORCHEDPLANKS.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> POISONED_LEAVES = REGISTRY.register("poisoned_leaves", () -> new BlockItem(MianbaosModernwarfareModBlocks.POISONED_LEAVES.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> POISONED_LOG = REGISTRY.register("poisoned_log", () -> new BlockItem(MianbaosModernwarfareModBlocks.POISONED_LOG.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> HIGHEXPLOSIVETORPEDOITEM = REGISTRY.register("highexplosivetorpedoitem", () -> new HighexplosivetorpedoitemItem());
	public static final RegistryObject<Item> HIGHEXPLOSIVEGUIDEDTORPEDOITEM = REGISTRY.register("highexplosiveguidedtorpedoitem", () -> new HighexplosiveguidedtorpedoitemItem());
	public static final RegistryObject<Item> HIGHEXPLOSIVETORPEDOBLOCK = REGISTRY.register("highexplosivetorpedoblock", () -> new BlockItem(MianbaosModernwarfareModBlocks.HIGHEXPLOSIVETORPEDOBLOCK.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK = REGISTRY.register("highexplosiveguidedtorpedoblock", () -> new BlockItem(MianbaosModernwarfareModBlocks.HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK.get(), new Item.Properties().rarity(Rarity.COMMON)));
	public static final RegistryObject<Item> RACK = block(MianbaosModernwarfareModBlocks.RACK);
	public static final RegistryObject<Item> BOMBRACK = bombRack(MianbaosModernwarfareModBlocks.BOMBRACK);
	public static final RegistryObject<Item> LASER_GUIDED_MISSILE_RACK = block(MianbaosModernwarfareModBlocks.LASER_GUIDED_MISSILE_RACK);
	public static final RegistryObject<Item> MEDIUM_MISSILE_RACK = aamRack(MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK);
	public static final RegistryObject<Item> JDAM_1RACK = bombRack(MianbaosModernwarfareModBlocks.JDAM_1RACK);
	public static final RegistryObject<Item> CLUSTER_BOMBRACK = bombRack(MianbaosModernwarfareModBlocks.CLUSTER_BOMBRACK);
	public static final RegistryObject<Item> CLOSE_MISSILE_1RACK = aamRack(MianbaosModernwarfareModBlocks.CLOSE_MISSILE_1RACK);
	public static final RegistryObject<Item> CLOSE_MISSILE_2RACK = aamRack(MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK);
	public static final RegistryObject<Item> FAR_MISSILE_1RACK = aamRack(MianbaosModernwarfareModBlocks.FAR_MISSILE_1RACK);
	public static final RegistryObject<Item> FAR_MISSILE_2RACK = aamRack(MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK);
	public static final RegistryObject<Item> ARM_MISSILE_RACK = block(MianbaosModernwarfareModBlocks.ARM_MISSILE_RACK);
	public static final RegistryObject<Item> MOVEMENTTRACKER = block(MianbaosModernwarfareModBlocks.MOVEMENTTRACKER);
	public static final RegistryObject<Item> EARTHPENETRATORBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.EARTHPENETRATORBOMBRACK);
	public static final RegistryObject<Item> JDAM_2RACK = bombRack(MianbaosModernwarfareModBlocks.JDAM_2RACK);
	public static final RegistryObject<Item> AGM_MISSILE_1RACK = block(MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK);
	public static final RegistryObject<Item> AGM_MISSILE_2RACK = block(MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK);
	public static final RegistryObject<Item> AGM_MISSILE_3RACK = block(MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK);
	public static final RegistryObject<Item> AGM_MISSILE_4RACK = block(MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK);
	public static final RegistryObject<Item> TV_GUIDED_MISSILE_RACK = block(MianbaosModernwarfareModBlocks.TV_GUIDED_MISSILE_RACK);
	public static final RegistryObject<Item> HIGHRESISTANCEBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.HIGHRESISTANCEBOMBRACK);
	public static final RegistryObject<Item> RACKCONTROLTERMINAL = block(MianbaosModernwarfareModBlocks.RACKCONTROLTERMINAL);
	public static final RegistryObject<Item> TERMINALCONECTOR = REGISTRY.register("terminalconector", () -> new TerminalconectorItem());
	public static final RegistryObject<Item> FIRE_BOMBRACK = bombRack(MianbaosModernwarfareModBlocks.FIRE_BOMBRACK);
	public static final RegistryObject<Item> GASBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.GASBOMBRACK);
	public static final RegistryObject<Item> AIRMINE_AP_RACK = bombRack(MianbaosModernwarfareModBlocks.AIRMINE_AP_RACK);
	public static final RegistryObject<Item> AIRMINE_AT_RACK = bombRack(MianbaosModernwarfareModBlocks.AIRMINE_AT_RACK);
	public static final RegistryObject<Item> AIRMINE_FIRE_RACK = bombRack(MianbaosModernwarfareModBlocks.AIRMINE_FIRE_RACK);
	public static final RegistryObject<Item> CRUISEMISSILERACK = bombRack(MianbaosModernwarfareModBlocks.CRUISEMISSILERACK);
	public static final RegistryObject<Item> MEDIUM_BOMBRACK = bombRack(MianbaosModernwarfareModBlocks.MEDIUM_BOMBRACK);
	public static final RegistryObject<Item> AG_MMISSILEMIXED_RACK = block(MianbaosModernwarfareModBlocks.AG_MMISSILEMIXED_RACK);
	public static final RegistryObject<Item> NUCLEARBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.NUCLEARBOMBRACK);
	public static final RegistryObject<Item> NUCLEARCRUISEMISSILERACK = bombRack(MianbaosModernwarfareModBlocks.NUCLEARCRUISEMISSILERACK);
	public static final RegistryObject<Item> GROUNDMISSILELAUNCHERHEAD = block(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERHEAD);
	public static final RegistryObject<Item> GROUNDMISSILELAUNCHERTAIL = block(MianbaosModernwarfareModBlocks.GROUNDMISSILELAUNCHERTAIL);
	public static final RegistryObject<Item> MIXEDRACK = block(MianbaosModernwarfareModBlocks.MIXEDRACK);
	public static final RegistryObject<Item> MIXEDRACKLASERMISSILE_1 = block(MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_1);
	public static final RegistryObject<Item> MIXEDRACKLASERMISSILE_2 = block(MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_2);
	public static final RegistryObject<Item> MIXEDRACKLASERMISSILE_3 = block(MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_3);
	public static final RegistryObject<Item> MIXEDRACKLASERMISSILE_4 = block(MianbaosModernwarfareModBlocks.MIXEDRACKLASERMISSILE_4);
	public static final RegistryObject<Item> MIXEDBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.MIXEDBOMBRACK);
	public static final RegistryObject<Item> MIXEDMEDIUMBOMBRACK_1 = bombRack(MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_1);
	public static final RegistryObject<Item> MIXEDMEDIUMBOMBRACK_2 = bombRack(MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_2);
	public static final RegistryObject<Item> MIXEDMEDIUMBOMBRACK_3 = bombRack(MianbaosModernwarfareModBlocks.MIXEDMEDIUMBOMBRACK_3);
	public static final RegistryObject<Item> MIXEDJDAMRACK_1 = bombRack(MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1);
	public static final RegistryObject<Item> MIXEDJDAMRACK_2 = bombRack(MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_2);
	public static final RegistryObject<Item> MIXEDJDAMRACK_3 = bombRack(MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3);
	public static final RegistryObject<Item> GLIDEBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.GLIDEBOMBRACK);
	public static final RegistryObject<Item> MIXEDGLIDEBOMB_1 = bombRack(MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_1);
	public static final RegistryObject<Item> MIXEDGLIDEBOMB_2 = bombRack(MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_2);
	public static final RegistryObject<Item> MIXEDGLIDEBOMB_3 = bombRack(MianbaosModernwarfareModBlocks.MIXEDGLIDEBOMB_3);

	public static final RegistryObject<Item> HIGHRESISTANCEBOMB = REGISTRY.register("highresistancebomb", () -> new HighresistancebombItem());

	public static final RegistryObject<Item> DIANZUAN = REGISTRY.register("dianzuan", () -> new DianzuanItem());

	public static final RegistryObject<Item> ANTITANKMISSILE_1 = REGISTRY.register("antitankmissile_1", () -> new Antitankmissile1Item());

	public static final RegistryObject<Item> ANTITANKMISSILE_2 = REGISTRY.register("antitankmissile_2", () -> new Antitankmissile2Item());

	/** 机炮弹药箱：耐久 100，打光消失。旧包 id 由缺失映射转到这里。 */
	public static final RegistryObject<Item> AMMOBOX_1 = REGISTRY.register("ammobox_1",
			() -> new Item(new Item.Properties().durability(100)));

	public static final RegistryObject<Item> TERMINALSAVER = REGISTRY.register("terminalsaver", () -> new TerminalsaverItem());
	public static final RegistryObject<Item> PORTABLEANTIAIRMISSILE = REGISTRY.register("portableantiairmissile", () -> new PortableantiairmissileItem());
	public static final RegistryObject<Item> PORTABLEANTIAIRMISSILE_2 = REGISTRY.register("portableantiairmissile_2", () -> new Portableantiairmissile2Item());
	public static final RegistryObject<Item> PORTABLEANTIAIRMISSILELAUNCHER = REGISTRY.register("portableantiairmissilelauncher", () -> new PortableantiairmissilelauncherItem());
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERBLOCK = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERBLOCK);
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERLEFT = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERLEFT);
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERRIGHT = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERRIGHT);
	public static final RegistryObject<Item> MIXEDMISSILELAUNCHER_H_1 = block(MianbaosModernwarfareModBlocks.MIXEDMISSILELAUNCHER_H_1);
	public static final RegistryObject<Item> ANTITANKEMISSILELAUNCHER = block(MianbaosModernwarfareModBlocks.ANTITANKEMISSILELAUNCHER);
	public static final RegistryObject<Item> ROCKETPOD = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD);
	public static final RegistryObject<Item> ROCKETPOD_1 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_1);
	public static final RegistryObject<Item> ROCKETPOD_2 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_2);
	public static final RegistryObject<Item> ROCKETPOD_3 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_3);
	public static final RegistryObject<Item> ROCKETPOD_4 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_4);
	public static final RegistryObject<Item> ROCKETPOD_5 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_5);
	public static final RegistryObject<Item> ROCKETPOD_6 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_6);
	public static final RegistryObject<Item> ROCKETPOD_7 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_7);
	public static final RegistryObject<Item> ROCKETPOD_8 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_8);
	public static final RegistryObject<Item> ROCKETPOD_9 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_9);
	public static final RegistryObject<Item> ROCKETPOD_10 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_10);
	public static final RegistryObject<Item> ROCKETPOD_11 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_11);
	public static final RegistryObject<Item> ROCKETPOD_12 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_12);
	public static final RegistryObject<Item> ROCKETPOD_13 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_13);
	public static final RegistryObject<Item> ROCKETPOD_14 = aamRack(MianbaosModernwarfareModBlocks.ROCKETPOD_14);
	public static final RegistryObject<Item> MEDIUMROCKETPOD = aamRack(MianbaosModernwarfareModBlocks.MEDIUMROCKETPOD);
	public static final RegistryObject<Item> FLAMELAUNCHER = block(MianbaosModernwarfareModBlocks.FLAMELAUNCHER);
	public static final RegistryObject<Item> FLAMELAUNCHERBARREL = block(MianbaosModernwarfareModBlocks.FLAMELAUNCHERBARREL);
	public static final RegistryObject<Item> COUNTERMEASURELAUNCHER = block(MianbaosModernwarfareModBlocks.COUNTERMEASURELAUNCHER);
	public static final RegistryObject<Item> COUNTERMEASUREAMMO = REGISTRY.register("countermeasureammo", () -> new CountermeasureammoItem());
	public static final RegistryObject<Item> SEATBLOCK = block(MianbaosModernwarfareModBlocks.SEATBLOCK);
	public static final RegistryObject<Item> GUNNER_SEAT = block(MianbaosModernwarfareModBlocks.GUNNER_SEAT);
	public static final RegistryObject<Item> SMOKELAUNCHERSANXING = block(MianbaosModernwarfareModBlocks.SMOKELAUNCHERSANXING);
	public static final RegistryObject<Item> MULTIPLESMOKELAUNCHERFUHE = block(MianbaosModernwarfareModBlocks.MULTIPLESMOKELAUNCHERFUHE);
	public static final RegistryObject<Item> MULTIPLESMOKELAUNCHERFUHESHASE = block(MianbaosModernwarfareModBlocks.MULTIPLESMOKELAUNCHERFUHESHASE);
	public static final RegistryObject<Item> SMOKELAUNCHERAMMO = REGISTRY.register("smokelauncherammo", () -> new SmokelauncherammoItem());
	public static final RegistryObject<Item> MORTARAMMO = REGISTRY.register("mortarammo", () -> new MortarammoItem());
	public static final RegistryObject<Item> MORTARFIREAMMO = REGISTRY.register("mortarfireammo", () -> new MortarfireammoItem());
	public static final RegistryObject<Item> MORTARGASAMMO = REGISTRY.register("mortargasammo", () -> new MortargasammoItem());
	public static final RegistryObject<Item> MORTARSMOKEAMMO = REGISTRY.register("mortarsmokeammo", () -> new MortarsmokeammoItem());
	public static final RegistryObject<Item> MORTARLASERGUIDEDAMMO = REGISTRY.register("mortarlaserguidedammo", () -> new MortarlaserguidedammoItem());
	public static final RegistryObject<Item> MORTARAIRBURSTAMMO = REGISTRY.register("mortarairburstammo", () -> new MortarairburstammoItem());
	public static final RegistryObject<Item> FIRESUPPORTCALLERMORTAR = REGISTRY.register("firesupportcallermortar", () -> new FiresupportcallermortarItem());
	public static final RegistryObject<Item> FARROCKETSLAUNCHERHEAD = block(MianbaosModernwarfareModBlocks.FARROCKETSLAUNCHERHEAD);
	public static final RegistryObject<Item> FARROCKETSLAUNCHERTAIL = block(MianbaosModernwarfareModBlocks.FARROCKETSLAUNCHERTAIL);
	public static final RegistryObject<Item> FARROCKETHERACK = aamRack(MianbaosModernwarfareModBlocks.FARROCKETHERACK);
	public static final RegistryObject<Item> FARROCKETFIRERACK = aamRack(MianbaosModernwarfareModBlocks.FARROCKETFIRERACK);
	public static final RegistryObject<Item> FARROCKETCLUSTERRACK = aamRack(MianbaosModernwarfareModBlocks.FARROCKETCLUSTERRACK);
	public static final RegistryObject<Item> FARROCKETLASERGUIDEDRACK = aamRack(MianbaosModernwarfareModBlocks.FARROCKETLASERGUIDEDRACK);
	public static final RegistryObject<Item> FARROCKETWPRACK = aamRack(MianbaosModernwarfareModBlocks.FARROCKETWPRACK);
	public static final RegistryObject<Item> LITTILEBOMBRACK = bombRack(MianbaosModernwarfareModBlocks.LITTILEBOMBRACK);
	public static final RegistryObject<Item> LITTILEBOMBBLOCK = block(MianbaosModernwarfareModBlocks.LITTILEBOMBBLOCK);
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERTHIRD_H_1 = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_1);
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERTHIRD_H_2 = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_2);
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERTHIRD_H_1SAND = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_1SAND);
	public static final RegistryObject<Item> ANTIAIRMISSILELAUNCHERTHIRD_H_2SAND = block(MianbaosModernwarfareModBlocks.ANTIAIRMISSILELAUNCHERTHIRD_H_2SAND);
	public static final RegistryObject<Item> ATGM_MISSILEMIXEDLAUNCHER = block(MianbaosModernwarfareModBlocks.ATGM_MISSILEMIXEDLAUNCHER);
	public static final RegistryObject<Item> ATGM_MISSILEMIXEDLAUNCHER_2 = block(MianbaosModernwarfareModBlocks.ATGM_MISSILEMIXEDLAUNCHER_2);
	public static final RegistryObject<Item> ANTITANKMISSILELAUNCHERSIXING = block(MianbaosModernwarfareModBlocks.ANTITANKMISSILELAUNCHERSIXING);
	public static final RegistryObject<Item> ANTITANKMISSILELAUNCHERERXING_LEFT = block(MianbaosModernwarfareModBlocks.ANTITANKMISSILELAUNCHERERXING_LEFT);
	public static final RegistryObject<Item> ANTITANKMISSILELAUNCHERERXING_RIGHT = block(MianbaosModernwarfareModBlocks.ANTITANKMISSILELAUNCHERERXING_RIGHT);
	public static final RegistryObject<Item> JETRADAR = block(MianbaosModernwarfareModBlocks.JETRADAR);
	public static final RegistryObject<Item> COMMANDERSSCOPESMALL_1 = block(MianbaosModernwarfareModBlocks.COMMANDERSSCOPESMALL_1);
	public static final RegistryObject<Item> COMMANDERSSCOPESMALL_2 = block(MianbaosModernwarfareModBlocks.COMMANDERSSCOPESMALL_2);
	public static final RegistryObject<Item> AMMOBOXOPEN = block(MianbaosModernwarfareModBlocks.AMMOBOXOPEN);
	public static final RegistryObject<Item> CAISSON = block(MianbaosModernwarfareModBlocks.CAISSON);
	public static final RegistryObject<Item> GEARBOX = block(MianbaosModernwarfareModBlocks.GEARBOX);
	public static final RegistryObject<Item> GEARBOX_2 = block(MianbaosModernwarfareModBlocks.GEARBOX_2);
	public static final RegistryObject<Item> WEAPONBOX = block(MianbaosModernwarfareModBlocks.WEAPONBOX);
	public static final RegistryObject<Item> HEAVYMACHINEGUN = block(MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN);
	public static final RegistryObject<Item> HEAVYMACHINEGUN_2 = block(MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN_2);
	public static final RegistryObject<Item> HEAVYMACHINEGUN_3 = block(MianbaosModernwarfareModBlocks.HEAVYMACHINEGUN_3);
	public static final RegistryObject<Item> LIGHTBLOCK = block(MianbaosModernwarfareModBlocks.LIGHTBLOCK);
	public static final RegistryObject<Item> MACHINEGUN_NORMAL_AMMUNITION = REGISTRY.register("machinegun_normal_ammunition",
			() -> new com.yourname.radaraddon.bread.item.MachinegunNormalAmmunitionItem());
	public static final RegistryObject<Item> MACHINEGUN_NORMAL_AMMUNITIONCREATE = REGISTRY.register("machinegun_normal_ammunitioncreate",
			() -> new com.yourname.radaraddon.bread.item.MachinegunNormalAmmunitioncreateItem());
	// BREAD-B2A handheld RPG: empty / HEAT-loaded / HE-loaded tubes and the two rockets
	public static final RegistryObject<Item> PORTABLE_RPG_ITEM = REGISTRY.register("portable_rpg_item", () -> new com.yourname.radaraddon.bread.rpg.BreadRpgItem(com.yourname.radaraddon.bread.rpg.BreadRpgLoad.EMPTY));
	public static final RegistryObject<Item> PORTABLE_RPG_ITEM_2 = REGISTRY.register("portable_rpg_item_2", () -> new com.yourname.radaraddon.bread.rpg.BreadRpgItem(com.yourname.radaraddon.bread.rpg.BreadRpgLoad.HEAT));
	public static final RegistryObject<Item> PORTABLE_RPG_ITEM_3 = REGISTRY.register("portable_rpg_item_3", () -> new com.yourname.radaraddon.bread.rpg.BreadRpgItem(com.yourname.radaraddon.bread.rpg.BreadRpgLoad.HE));
	public static final RegistryObject<Item> PORTABLEANTITANKROCKET = REGISTRY.register("portableantitankrocket", () -> new com.yourname.radaraddon.bread.rpg.BreadRpgRocketItem(com.yourname.radaraddon.bread.rpg.BreadRpgLoad.HEAT, "portableantitankrocket"));
	public static final RegistryObject<Item> PORTABLEANTITANKROCKET_2 = REGISTRY.register("portableantitankrocket_2", () -> new com.yourname.radaraddon.bread.rpg.BreadRpgRocketItem(com.yourname.radaraddon.bread.rpg.BreadRpgLoad.HE, "portableantitankrocket_2"));
	// BREAD-B2A APS block items and ammunition
	public static final RegistryObject<Item> APS_BASIC_GREEN = block(MianbaosModernwarfareModBlocks.APS_BASIC_GREEN);
	public static final RegistryObject<Item> APS_BASIC_SAND = block(MianbaosModernwarfareModBlocks.APS_BASIC_SAND);
	public static final RegistryObject<Item> APS_TYPE_1_GREEN = block(MianbaosModernwarfareModBlocks.APS_TYPE_1_GREEN);
	public static final RegistryObject<Item> APS_TYPE_1_SAND = block(MianbaosModernwarfareModBlocks.APS_TYPE_1_SAND);
	public static final RegistryObject<Item> APS_TYPE_2_GREEN = block(MianbaosModernwarfareModBlocks.APS_TYPE_2_GREEN);
	public static final RegistryObject<Item> APS_TYPE_2_SAND = block(MianbaosModernwarfareModBlocks.APS_TYPE_2_SAND);
	public static final RegistryObject<Item> APS_TYPE_3_GREEN = block(MianbaosModernwarfareModBlocks.APS_TYPE_3_GREEN);
	public static final RegistryObject<Item> APS_TYPE_3_SAND = block(MianbaosModernwarfareModBlocks.APS_TYPE_3_SAND);
	public static final RegistryObject<Item> PORTABLE_APS = block(MianbaosModernwarfareModBlocks.PORTABLE_APS);
	public static final RegistryObject<Item> AP_SAMMO = REGISTRY.register("ap_sammo", () -> new Item(new Item.Properties()));

	private static RegistryObject<Item> block(RegistryObject<Block> block) {
		return REGISTRY.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties().rarity(Rarity.COMMON)));
	}

	private static RegistryObject<Item> aamRack(RegistryObject<Block> block) {
		return REGISTRY.register(block.getId().getPath(),
				() -> new AamRackItem(block.get(), new Item.Properties().rarity(Rarity.COMMON)));
	}

	private static RegistryObject<Item> bombRack(RegistryObject<Block> block) {
		return REGISTRY.register(block.getId().getPath(),
				() -> new BombRackItem(block.get(), new Item.Properties().rarity(Rarity.COMMON)));
	}
}
