package com.yourname.radaraddon.quad;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.RegistryObject;
import java.util.EnumMap;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="radaraddon",bus=net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
public final class QuadRegistry {
    public static final RegistryObject<QuadFrameBlock> FRAME =
            RadarAddonMod.BLOCKS.register("quad_modular_frame", QuadFrameBlock::new);
    public static final RegistryObject<Item> FRAME_ITEM = RadarAddonMod.ITEMS.register("quad_modular_frame",
            () -> new BlockItem(FRAME.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<QuadFrameEntity>> FRAME_ENTITY = RadarAddonMod.BLOCK_ENTITIES.register(
            "quad_modular_frame", () -> BlockEntityType.Builder.of(QuadFrameEntity::new, FRAME.get()).build(null));
    public static final RegistryObject<EntityType<QuadMissileEntity>> MISSILE = RadarAddonMod.ENTITIES.register(
            "quad_modular_missile", () -> EntityType.Builder.<QuadMissileEntity>of(QuadMissileEntity::new, MobCategory.MISC)
                    .sized(0.30F, 0.30F).fireImmune().clientTrackingRange(512).updateInterval(1)
                    .setShouldReceiveVelocityUpdates(true).build("quad_modular_missile"));
    private static final EnumMap<QuadPart, RegistryObject<Item>> PARTS = new EnumMap<>(QuadPart.class);

    static {
        for (QuadPart part : QuadPart.values()) {
            PARTS.put(part, RadarAddonMod.ITEMS.register("quad_modular_" + part.id, () -> new QuadPartItem(part)));
        }
    }

    private QuadRegistry() {}
    public static void init() { QuadNetwork.register(); }
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void setup(net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            com.simibubi.create.AllMovementBehaviours.registerBehaviour(FRAME.get(),new QuadMoving());
            com.simibubi.create.AllInteractionBehaviours.registerBehaviour(FRAME.get(),new QuadMovingInteraction());
        });
    }
    public static Item item(QuadPart part) { return PARTS.get(part).get(); }
}
