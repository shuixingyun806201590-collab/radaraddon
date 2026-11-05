package com.yourname.radaraddon.heliircm;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Three new appearance blocks. Existing block entries and their behavior stay independent. */
public final class HeliIrcmRegistry {
    private HeliIrcmRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.copy(RadarAddonMod.EW_POD_BLOCK.get());
    }

    public static final RegistryObject<Block> POD = BLOCKS.register("heli_ircm_pod", () -> new HeliIrcmPodBlock(properties()));
    public static final RegistryObject<Block> WINGTIP_LEFT = BLOCKS.register("heli_ircm_wingtip_left", () -> new HeliIrcmMountBlock(properties()));
    public static final RegistryObject<Block> WINGTIP_RIGHT = BLOCKS.register("heli_ircm_wingtip_right", () -> new HeliIrcmMountBlock(properties()));
    public static final RegistryObject<Item> POD_ITEM = ITEMS.register("heli_ircm_pod", () -> new HeliIrcmPodItem(POD.get(), new Item.Properties()));
    public static final RegistryObject<Item> WINGTIP_LEFT_ITEM = ITEMS.register("heli_ircm_wingtip_left", () -> new HeliIrcmItem(WINGTIP_LEFT.get(), new Item.Properties()));
    public static final RegistryObject<Item> WINGTIP_RIGHT_ITEM = ITEMS.register("heli_ircm_wingtip_right", () -> new HeliIrcmItem(WINGTIP_RIGHT.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<HeliIrcmPodBlockEntity>> POD_BE = BES.register("heli_ircm_pod",
            () -> BlockEntityType.Builder.of(HeliIrcmPodBlockEntity::new, POD.get()).build(null));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
    }
}
