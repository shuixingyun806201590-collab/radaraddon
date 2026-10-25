/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.Create
 *  com.tterrag.registrate.builders.MenuBuilder$ForgeMenuFactory
 *  com.tterrag.registrate.builders.MenuBuilder$ScreenFactory
 *  com.tterrag.registrate.util.entry.MenuEntry
 *  com.tterrag.registrate.util.nullness.NonNullSupplier
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.world.inventory.AbstractContainerMenu
 */
package com.verr1.controlcraft.registry;

import com.simibubi.create.Create;
import com.tterrag.registrate.builders.MenuBuilder;
import com.tterrag.registrate.util.entry.MenuEntry;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.controlcraft.content.gui.screens.CircuitWirelessScreen;
import com.verr1.controlcraft.content.gui.screens.TerminalScreen;
import com.verr1.controlcraft.foundation.cimulink.game.misc.CircuitWirelessMenu;
import com.verr1.controlcraft.foundation.redstone.TerminalMenu;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;

public class ControlCraftMenuTypes {
    public static final MenuEntry<TerminalMenu> TERMINAL = ControlCraftMenuTypes.register("terminal_", TerminalMenu::new, () -> TerminalScreen::new);
    public static final MenuEntry<CircuitWirelessMenu> CIRCUIT = ControlCraftMenuTypes.register("circuit", CircuitWirelessMenu::new, () -> CircuitWirelessScreen::new);

    private static <C extends AbstractContainerMenu, S extends Screen> MenuEntry<C> register(String name, MenuBuilder.ForgeMenuFactory<C> factory, NonNullSupplier<MenuBuilder.ScreenFactory<C, S>> screenFactory) {
        return Create.REGISTRATE.menu(name, factory, screenFactory).register();
    }

    public static void register() {
    }
}

