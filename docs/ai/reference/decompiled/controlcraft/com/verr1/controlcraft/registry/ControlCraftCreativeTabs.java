/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllBlocks
 *  com.simibubi.create.AllCreativeModeTabs
 *  com.simibubi.create.foundation.data.CreateRegistrate
 *  com.simibubi.create.foundation.utility.Components
 *  com.tterrag.registrate.util.entry.BlockEntry
 *  com.tterrag.registrate.util.entry.RegistryEntry
 *  net.minecraft.core.registries.Registries
 *  net.minecraft.network.chat.Component
 *  net.minecraft.resources.ResourceKey
 *  net.minecraft.world.item.CreativeModeTab
 *  net.minecraft.world.item.ItemStack
 *  net.minecraftforge.eventbus.api.IEventBus
 *  net.minecraftforge.registries.DeferredRegister
 *  net.minecraftforge.registries.RegistryObject
 */
package com.verr1.controlcraft.registry;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllCreativeModeTabs;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.simibubi.create.foundation.utility.Components;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.tterrag.registrate.util.entry.RegistryEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.registry.CimulinkBlocks;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class ControlCraftCreativeTabs {
    private static final DeferredRegister<CreativeModeTab> REGISTER = DeferredRegister.create((ResourceKey)Registries.f_279569_, (String)"vscontrolcraft");
    public static final RegistryObject<CreativeModeTab> MAIN = REGISTER.register("main", () -> CreativeModeTab.builder().m_257941_((Component)Components.translatable((String)"itemGroup.vscontrolcraft.main")).withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey()}).m_257737_(() -> ControlCraftBlocks.CONSTRAINT_SERVO_MOTOR_BLOCK.asStack()).m_257501_((params, output) -> {
        List<ItemStack> items = ControlCraft.REGISTRATE.getAll(Registries.f_256913_).stream().filter(e -> CreateRegistrate.isInCreativeTab((RegistryEntry)e, MAIN)).map(RegistryEntry::get).map(ItemStack::new).toList();
        output.m_246601_(items);
    }).m_257652_());
    public static final RegistryObject<CreativeModeTab> CIMULINK = REGISTER.register("circuits", () -> CreativeModeTab.builder().m_257941_((Component)Components.translatable((String)"itemGroup.vscontrolcraft.cimulink")).withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey()}).m_257737_(() -> CimulinkBlocks.LOGIC_GATE.asStack()).m_257501_((params, output) -> {
        List<ItemStack> items = ControlCraft.REGISTRATE.getAll(Registries.f_256913_).stream().filter(e -> CreateRegistrate.isInCreativeTab((RegistryEntry)e, CIMULINK)).map(RegistryEntry::get).map(ItemStack::new).toList();
        output.m_246601_(items);
    }).m_257652_());
    public static final RegistryObject<CreativeModeTab> AI = REGISTER.register("ai", () -> CreativeModeTab.builder().m_257941_((Component)Components.translatable((String)"itemGroup.vscontrolcraft.ai")).withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey()}).m_257737_(() -> ((BlockEntry)AllBlocks.DISPLAY_LINK).asStack()).m_257501_((params, output) -> {
        List<ItemStack> items = ControlCraft.REGISTRATE.getAll(Registries.f_256913_).stream().filter(e -> CreateRegistrate.isInCreativeTab((RegistryEntry)e, AI)).map(RegistryEntry::get).map(ItemStack::new).toList();
        output.m_246601_(items);
    }).m_257652_());

    public static void register(IEventBus modEventBus) {
        ControlCraft.LOGGER.info("Registering Creative Tabs");
        REGISTER.register(modEventBus);
    }
}

