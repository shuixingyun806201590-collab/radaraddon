package com.yourname.radaraddon.console;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/**
 * 席位注册（D5，TK-007 1.1）：方块/物品 {@code radaraddon:console_seat}、实体 {@code radaraddon:console_seat}。
 * 自成一体，不改 {@link ConsoleContent}。实体 {@code noSave}：区块与玩家存档（RootVehicle）都不写它。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConsoleSeatContent {

    public static ConsoleSeatBlock SEAT;
    public static EntityType<ConsoleSeatEntity> SEAT_ENTITY;

    private ConsoleSeatContent() {}

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK, h -> {
            SEAT = new ConsoleSeatBlock();
            h.register(ConsoleContent.id("console_seat"), SEAT);
        });
        e.register(Registries.ITEM, h -> h.register(ConsoleContent.id("console_seat"), new BlockItem(SEAT, new Item.Properties())));
        e.register(Registries.ENTITY_TYPE, h -> {
            SEAT_ENTITY = EntityType.Builder.<ConsoleSeatEntity>of(ConsoleSeatEntity::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F).noSave().noSummon().fireImmune()
                    .clientTrackingRange(10).updateInterval(20)
                    .build("radaraddon:console_seat");
            h.register(ConsoleContent.id("console_seat"), SEAT_ENTITY);
        });
    }
}
