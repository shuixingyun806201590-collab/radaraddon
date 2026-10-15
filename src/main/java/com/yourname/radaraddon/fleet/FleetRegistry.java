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
 public static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"radaraddon");
 public static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"radaraddon");
 public static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"radaraddon");
 public static final DeferredRegister<BlockEntityType<?>> BES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"radaraddon");
 public static final DeferredRegister<CreativeModeTab> TABS=DeferredRegister.create(Registries.CREATIVE_MODE_TAB,"radaraddon");
 public static final EnumMap<FleetRound,RegistryObject<Item>> AMMO=new EnumMap<>(FleetRound.class);
 public static final EnumMap<FleetLauncherKind,RegistryObject<Block>> LAUNCHERS=new EnumMap<>(FleetLauncherKind.class);
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> HARPOON=cruise("rgm84_cruisemissile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> ONIKS=cruise("p800_cruisemissile");
 public static final RegistryObject<EntityType<FleetCruisemissileEntity>> TERMIT=cruise("p15_cruisemissile");
 public static final RegistryObject<EntityType<SpikeTvguidedEntity>> SPIKE=ENTITIES.register("spike_tvguided",()->EntityType.Builder.<SpikeTvguidedEntity>of(SpikeTvguidedEntity::new,MobCategory.MISC).sized(.2f,.2f).clientTrackingRange(16).updateInterval(1).build("spike_tvguided"));
 static {
  for(FleetRound r:FleetRound.values())AMMO.put(r,ITEMS.register(r.id,()->new FleetAmmoItem(r)));
  for(FleetLauncherKind k:FleetLauncherKind.values()){
   RegistryObject<Block> block=BLOCKS.register(k.id,()->new FleetLauncherBlock(k));LAUNCHERS.put(k,block);
   ITEMS.register(k.id,()->new FleetLauncherItem(block.get()));
  }
 }
 public static final RegistryObject<BlockEntityType<FleetLauncherBlockEntity>> LAUNCHER_BE=BES.register("fleet_launcher",()->BlockEntityType.Builder.of(FleetLauncherBlockEntity::new,LAUNCHERS.values().stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));
 public static final RegistryObject<CreativeModeTab> TAB=TABS.register("fleet_missiles",()->CreativeModeTab.builder().title(Component.translatable("itemGroup.radaraddon.fleet_missiles")).icon(()->new ItemStack(AMMO.get(FleetRound.HARPOON).get())).displayItems((params,out)->{AMMO.values().forEach(i->out.accept(i.get()));LAUNCHERS.values().forEach(b->out.accept(b.get()));}).build());
 private static RegistryObject<EntityType<FleetCruisemissileEntity>> cruise(String id){return ENTITIES.register(id,()->EntityType.Builder.<FleetCruisemissileEntity>of(FleetCruisemissileEntity::new,MobCategory.MISC).sized(.45f,.45f).clientTrackingRange(24).updateInterval(1).build(id));}
 public static void register(IEventBus bus){FleetNetwork.init();BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);BES.register(bus);TABS.register(bus);}
}
