package com.verr1.controlcraft.registry;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllCreativeModeTabs;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.simibubi.create.foundation.utility.Components;
import com.tterrag.registrate.util.entry.RegistryEntry;
import com.verr1.controlcraft.ControlCraft;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class ControlCraftCreativeTabs {
   private static final DeferredRegister<CreativeModeTab> REGISTER = DeferredRegister.create(Registries.f_279569_, "vscontrolcraft");
   public static final RegistryObject<CreativeModeTab> MAIN = REGISTER.register(
      "main",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.vscontrolcraft.main"))
            .withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey()})
            .m_257737_(ControlCraftBlocks.CONSTRAINT_SERVO_MOTOR_BLOCK::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = ControlCraft.REGISTRATE
                     .getAll(Registries.f_256913_)
                     .stream()
                     .filter(e -> CreateRegistrate.isInCreativeTab(e, MAIN))
                     .map(RegistryEntry::get)
                     .<ItemStack>map(ItemStack::new)
                     .toList();
                  output.m_246601_(items);
               }
            )
            .m_257652_()
   );
   public static final RegistryObject<CreativeModeTab> CIMULINK = REGISTER.register(
      "circuits",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.vscontrolcraft.cimulink"))
            .withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey()})
            .m_257737_(CimulinkBlocks.LOGIC_GATE::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = ControlCraft.REGISTRATE
                     .getAll(Registries.f_256913_)
                     .stream()
                     .filter(e -> CreateRegistrate.isInCreativeTab(e, CIMULINK))
                     .map(RegistryEntry::get)
                     .<ItemStack>map(ItemStack::new)
                     .toList();
                  output.m_246601_(items);
               }
            )
            .m_257652_()
   );
   public static final RegistryObject<CreativeModeTab> AI = REGISTER.register(
      "ai",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.vscontrolcraft.ai"))
            .withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey()})
            .m_257737_(AllBlocks.DISPLAY_LINK::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = ControlCraft.REGISTRATE
                     .getAll(Registries.f_256913_)
                     .stream()
                     .filter(e -> CreateRegistrate.isInCreativeTab(e, AI))
                     .map(RegistryEntry::get)
                     .<ItemStack>map(ItemStack::new)
                     .toList();
                  output.m_246601_(items);
               }
            )
            .m_257652_()
   );

   public static void register(IEventBus modEventBus) {
      ControlCraft.LOGGER.info("Registering Creative Tabs");
      REGISTER.register(modEventBus);
   }
}
