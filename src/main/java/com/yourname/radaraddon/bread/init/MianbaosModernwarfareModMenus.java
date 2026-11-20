package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraft.world.inventory.MenuType;
import com.yourname.radaraddon.bread.world.inventory.EarthpenetratorbombguiMenu;
import com.yourname.radaraddon.bread.world.inventory.PortableantiairmissilelaunchermodeMenu;
import com.yourname.radaraddon.bread.world.inventory.Rackcontrolterminalgui1newMenu;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

public class MianbaosModernwarfareModMenus {
	public static final DeferredRegister<MenuType<?>> REGISTRY = DeferredRegister.create(ForgeRegistries.MENU_TYPES, MianbaosModernwarfareMod.MODID);
	public static final RegistryObject<MenuType<Rackcontrolterminalgui1newMenu>> RACKCONTROLTERMINALGUI_1NEW = REGISTRY.register("rackcontrolterminalgui_1new", () -> IForgeMenuType.create(Rackcontrolterminalgui1newMenu::new));
	public static final RegistryObject<MenuType<EarthpenetratorbombguiMenu>> EARTHPENETRATORBOMBGUI = REGISTRY.register("earthpenetratorbombgui", () -> IForgeMenuType.create(EarthpenetratorbombguiMenu::new));
	public static final RegistryObject<MenuType<PortableantiairmissilelaunchermodeMenu>> PORTABLEANTIAIRMISSILELAUNCHERMODE = REGISTRY.register("portableantiairmissilelaunchermode", () -> IForgeMenuType.create(PortableantiairmissilelaunchermodeMenu::new));
	public static final RegistryObject<MenuType<com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu>> HEAVYMACHINEGUNGUI = REGISTRY.register("heavymachinegungui",
			() -> IForgeMenuType.create(com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu::new));
}
