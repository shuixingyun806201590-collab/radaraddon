package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleContent;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConsoleClientSetup {

    private ConsoleClientSetup() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> MenuScreens.register(ConsoleContent.CORE_MENU, ConsoleCoreScreen::new));
        // PL-008 D3b：CRT 视频 / 显示参数按线缆解析（替换 D4 的桩）
        ConsoleVideoSource.setResolver(ConsoleWireResolver.INSTANCE);
    }

    /** A3 梯形台：斜台四个朝向 + 物品模型换成平滑 30° 楔形（{@link ConsoleSlantModel}）。 */
    @SubscribeEvent
    public static void onModifyBaking(ModelEvent.ModifyBakingResult e) {
        java.util.Map<ResourceLocation, BakedModel> map = e.getModels();
        for (ResourceLocation loc : new java.util.ArrayList<>(map.keySet())) {
            if (!(loc instanceof ModelResourceLocation mrl) || !"radaraddon".equals(loc.getNamespace())
                    || !"console_panel_slant".equals(loc.getPath())) continue;
            BakedModel inner = map.get(loc);
            if (inner == null || inner instanceof ConsoleSlantModel) continue;
            map.put(mrl, new ConsoleSlantModel(inner));
        }
    }
}
