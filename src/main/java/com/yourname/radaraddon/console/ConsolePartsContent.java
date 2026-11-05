package com.yourname.radaraddon.console;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.NewRegistryEvent;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryBuilder;
import org.jetbrains.annotations.Nullable;

/**
 * D2a 注册（MOD 总线）：部件注册表 {@code radaraddon:console_part}（从 {@link ConsolePartTypes} 静态表填充，不存档不同步）、
 * 14 个部件物品（13 种 + 3×3 PPI 变体）。独立通道 {@link ConsoleNetwork} 由 {@link ConsoleContent} 统一注册（只注册一次）。创造栏由 {@code RadarAddonCreativeTabs.appendLeftovers}
 * 自动收入本模组全部物品，不另登记。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConsolePartsContent {

    public static final ResourceLocation REGISTRY_ID = new ResourceLocation("radaraddon", "console_part");
    public static final ResourceKey<Registry<ConsolePartType>> REGISTRY_KEY = ResourceKey.createRegistryKey(REGISTRY_ID);
    @Nullable
    public static Supplier<IForgeRegistry<ConsolePartType>> REGISTRY;

    /** 物品 ID 路径 → 物品，顺序 = 创造栏顺序 */
    private static final Map<String, ConsolePartItem> ITEMS = new LinkedHashMap<>();
    /** D2b：线缆与剪线钳 */
    public static ConsoleCableItem CABLE;
    public static ConsoleCutterItem CUTTER;

    private ConsolePartsContent() {}

    @SubscribeEvent
    public static void newRegistry(NewRegistryEvent e) {
        REGISTRY = e.create(new RegistryBuilder<ConsolePartType>().setName(REGISTRY_ID).disableSaving().disableSync());
    }

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(REGISTRY_KEY, h -> {
            for (ConsolePartType t : ConsolePartTypes.all()) h.register(new ResourceLocation("radaraddon", t.id), t);
        });
        e.register(Registries.ITEM, h -> {
            ITEMS.clear();
            for (ConsolePartType t : ConsolePartTypes.all()) {
                for (int[] sz : t.sizes) {
                    String path = ConsolePartTypes.itemId(t, sz[0], sz[1]);
                    ConsolePartItem item = new ConsolePartItem(t, sz[0], sz[1]);
                    ITEMS.put(path, item);
                    h.register(new ResourceLocation("radaraddon", path), item);
                }
            }
            CABLE = new ConsoleCableItem();
            CUTTER = new ConsoleCutterItem();
            h.register(new ResourceLocation("radaraddon", "console_cable"), CABLE);
            h.register(new ResourceLocation("radaraddon", "console_cutter"), CUTTER);
        });
    }

    @Nullable
    public static ConsolePartItem itemFor(ConsolePartType type, int w, int h) {
        ConsolePartItem exact = ITEMS.get(ConsolePartTypes.itemId(type, w, h));
        return exact != null ? exact : ITEMS.get(ConsolePartTypes.itemId(type, type.w, type.h));
    }

    public static Iterable<ConsolePartItem> items() {
        return ITEMS.values();
    }
}
