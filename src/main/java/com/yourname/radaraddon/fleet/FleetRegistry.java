package com.yourname.radaraddon.fleet;

import java.util.EnumMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.*;
import net.minecraftforge.eventbus.api.IEventBus;
public final class FleetRegistry {
 public static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES=DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES,"radaraddon");
 public static final RegistryObject<net.minecraft.core.particles.SimpleParticleType> JET_SMOKE=PARTICLES.register("fleet_jet_smoke",()->new net.minecraft.core.particles.SimpleParticleType(true));
 public static final RegistryObject<net.minecraft.core.particles.SimpleParticleType> JET_FLAME=PARTICLES.register("fleet_jet_flame",()->new net.minecraft.core.particles.SimpleParticleType(true));
 public static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"radaraddon");
 public static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"radaraddon");
 public static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"radaraddon");
 public static final DeferredRegister<BlockEntityType<?>> BES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"radaraddon");
 public static final DeferredRegister<CreativeModeTab> TABS=DeferredRegister.create(Registries.CREATIVE_MODE_TAB,"radaraddon");
 public static final EnumMap<FleetRound,RegistryObject<Item>> AMMO=new EnumMap<>(FleetRound.class);
 public static final EnumMap<FleetLauncherKind,RegistryObject<Block>> LAUNCHERS=new EnumMap<>(FleetLauncherKind.class);
 public static final RegistryObject<EntityType<FleetCapEntity>> CAP=ENTITIES.register("fleet_ejected_cap",()->EntityType.Builder.<FleetCapEntity>of(FleetCapEntity::new,MobCategory.MISC).sized(.8f,.18f).clientTrackingRange(24).updateInterval(2).build("fleet_ejected_cap"));
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> HARPOON=cruise("rgm84_cruisemissile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> ONIKS=cruise("p800_cruisemissile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> TERMIT=cruise("p15_cruisemissile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> KH38MT=cruise("kh38mt_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> ESSM=cruise("rim162_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> SM6=cruise("sm6_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> LD10=cruise("ld10_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> KH58=cruise("kh58_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> KH31P=cruise("kh31p_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> AIM54=cruise("aim54c_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> AIM260=cruise("aim260a_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> R37M=cruise("r37m_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> S400_40N6=cruise("s400_40n6_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> S400_48N6=cruise("s400_48n6_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> S400_9M96E2=cruise("s400_9m96e2_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> PAC2=cruise("patriot_pac2_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> PAC3_MSE=cruise("patriot_pac3_mse_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> KH35U=cruise("kh35u_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> KH32=cruise("kh32_missile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> VIKHR=cruise("vikhr_missile");
 public static final RegistryObject<EntityType<S25RocketEntity>> S25O=ENTITIES.register("s25o_rocket",()->EntityType.Builder.<S25RocketEntity>of(S25RocketEntity::new,MobCategory.MISC).sized(.42f,.42f).clientTrackingRange(24).updateInterval(1).build("s25o_rocket"));
 public static final RegistryObject<EntityType<NavalMineEntity>> CONTACT_MINE=mine("ww2_contact_mine_entity",1.0f,16);
 public static final RegistryObject<EntityType<NavalMineEntity>> MK62=mine("mk62_mine_entity",.45f,256);
 public static final RegistryObject<Item> CONTACT_AMMO=ITEMS.register("ww2_contact_mine",NavalMineItem::new);
 private static RegistryObject<EntityType<NavalMineEntity>> mine(String id,float size,int track){return ENTITIES.register(id,()->EntityType.Builder.<NavalMineEntity>of(NavalMineEntity::new,MobCategory.MISC).sized(size,size).clientTrackingRange(track).updateInterval(2).build(id));}
 public static final RegistryObject<EntityType<SpikeTvguidedEntity>> SPIKE=ENTITIES.register("spike_tvguided",()->EntityType.Builder.<SpikeTvguidedEntity>of(SpikeTvguidedEntity::new,MobCategory.MISC).sized(.2f,.2f).clientTrackingRange(16).updateInterval(1).build("spike_tvguided"));
 public static final java.util.List<RegistryObject<Item>> SAM_COMPONENTS=new java.util.ArrayList<>();
 public static final EnumMap<MineRailKind,RegistryObject<Block>> MINE_RAILS=new EnumMap<>(MineRailKind.class);
 static {
  for(String id:new String[]{"s400_launcher_rack","s400_empty_canister_large","s400_empty_canister_small","patriot_launcher_rack","patriot_empty_canister_pac2","patriot_empty_canister_pac3_mse"})SAM_COMPONENTS.add(ITEMS.register(id,()->new SamComponentItem(id)));
  for(MineRailKind k:MineRailKind.values()){
   RegistryObject<Block> block=BLOCKS.register(k.id,()->new MineRailBlock(k));MINE_RAILS.put(k,block);ITEMS.register(k.id,()->new MineRailItem(block.get()));
  }
  for(FleetRound r:FleetRound.values())AMMO.put(r,ITEMS.register(r.id,()->new FleetAmmoItem(r)));
  for(FleetLauncherKind k:FleetLauncherKind.values()){
   RegistryObject<Block> block=BLOCKS.register(k.id,()->new FleetLauncherBlock(k));LAUNCHERS.put(k,block);
   ITEMS.register(k.id,()->new FleetLauncherItem(block.get()));
  }
 }
 public static final RegistryObject<BlockEntityType<MineRailBlockEntity>> MINE_RAIL_BE=BES.register("mine_rail",()->BlockEntityType.Builder.of(MineRailBlockEntity::new,MINE_RAILS.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));
 public static final RegistryObject<Block> PART=BLOCKS.register("fleet_collision_part",FleetPartBlock::new);
 public static final RegistryObject<BlockEntityType<FleetPartBlockEntity>> PART_BE=BES.register("fleet_collision_part",()->BlockEntityType.Builder.of(FleetPartBlockEntity::new,PART.get()).build(null));
 public static final RegistryObject<BlockEntityType<FleetLauncherBlockEntity>> LAUNCHER_BE=BES.register("fleet_launcher",()->BlockEntityType.Builder.of(FleetLauncherBlockEntity::new,LAUNCHERS.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));
 public static final RegistryObject<CreativeModeTab> TAB=TABS.register("fleet_missiles",()->CreativeModeTab.builder().title(Component.translatable("itemGroup.radaraddon.fleet_missiles")).icon(()->new ItemStack(AMMO.get(FleetRound.HARPOON).get())).displayItems((params,out)->{AMMO.values().forEach(i->out.accept(i.get()));out.accept(CONTACT_AMMO.get());SAM_COMPONENTS.forEach(i->out.accept(i.get()));MINE_RAILS.values().forEach(i->out.accept(i.get()));LAUNCHERS.forEach((k,b)->{if(!k.standardRack()||k==FleetLauncherKind.O25)out.accept(b.get());});}).build());
 private static RegistryObject<EntityType<FleetCruisemissileEntity>> cruise(String id){return ENTITIES.register(id,()->EntityType.Builder.<FleetCruisemissileEntity>of(FleetCruisemissileEntity::new,MobCategory.MISC).sized(.45f,.45f).clientTrackingRange(24).updateInterval(1).build(id));}
 private static void setup(net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent e){e.enqueueWork(()->{
  var behaviour=new FleetMovingInteraction();LAUNCHERS.values().forEach(b->com.simibubi.create.AllInteractionBehaviours.registerBehaviour(b.get(),behaviour));
  com.simibubi.create.AllInteractionBehaviours.registerBehaviour(PART.get(),behaviour);
 });}
 public static void register(IEventBus bus){bus.addListener(FleetRegistry::setup);FleetNetwork.init();PARTICLES.register(bus);BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);BES.register(bus);TABS.register(bus);}
}
