package com.yourname.radaraddon.bread.init;

import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraft.client.gui.screens.MenuScreens;
import com.yourname.radaraddon.bread.client.gui.EarthpenetratorbombguiScreen;
import com.yourname.radaraddon.bread.client.gui.PortableantiairmissilelaunchermodeScreen;
import com.yourname.radaraddon.bread.client.gui.Rackcontrolterminalgui1newScreen;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT, modid = MianbaosModernwarfareMod.MODID)
public class MianbaosModernwarfareModScreens {
	@SubscribeEvent
	public static void clientLoad(FMLClientSetupEvent event) {
		event.enqueueWork(() -> {
			MenuScreens.register(MianbaosModernwarfareModMenus.RACKCONTROLTERMINALGUI_1NEW.get(), Rackcontrolterminalgui1newScreen::new);
			MenuScreens.register(MianbaosModernwarfareModMenus.EARTHPENETRATORBOMBGUI.get(), EarthpenetratorbombguiScreen::new);
			MenuScreens.register(MianbaosModernwarfareModMenus.PORTABLEANTIAIRMISSILELAUNCHERMODE.get(), PortableantiairmissilelaunchermodeScreen::new);
			MenuScreens.register(MianbaosModernwarfareModMenus.HEAVYMACHINEGUNGUI.get(), com.yourname.radaraddon.bread.client.gui.HeavymachinegunguiScreen::new);
		});
	}
}
