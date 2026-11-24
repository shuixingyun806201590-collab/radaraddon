package com.verr1.taov.index;

import com.tterrag.registrate.builders.MenuBuilder.ForgeMenuFactory;
import com.tterrag.registrate.builders.MenuBuilder.ScreenFactory;
import com.tterrag.registrate.util.entry.MenuEntry;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ui.menu.machine_gun.MachineGunMenu;
import com.verr1.taov.foundation.ui.menu.machine_gun.MachineGunScreen;
import com.verr1.taov.foundation.ui.menu.reloader.ReloadLoaderMenu;
import com.verr1.taov.foundation.ui.menu.reloader.ReloadLoaderScreen;
import com.verr1.taov.foundation.ui.menu.schematic.SchematicAnchorMenu;
import com.verr1.taov.foundation.ui.menu.schematic.SchematicAnchorScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.world.inventory.AbstractContainerMenu;

public class TaovMenus {
   public static final MenuEntry<SchematicAnchorMenu> SCHEMATIC_ANCHOR = register(
      "schematic_anchor", SchematicAnchorMenu::new, () -> SchematicAnchorScreen::new
   );
   public static final MenuEntry<ReloadLoaderMenu> RELOAD_LOADER = register("reload_loader", ReloadLoaderMenu::new, () -> ReloadLoaderScreen::new);
   public static final MenuEntry<MachineGunMenu> MACHINE_GUN = register("machine_gun", MachineGunMenu::new, () -> MachineGunScreen::new);

   private static <C extends AbstractContainerMenu, S extends Screen & MenuAccess<C>> MenuEntry<C> register(
      String name, ForgeMenuFactory<C> factory, NonNullSupplier<ScreenFactory<C, S>> screenFactory
   ) {
      return TaovMod.REGISTRATE.menu(name, factory, screenFactory).register();
   }

   public static void register() {
   }
}
