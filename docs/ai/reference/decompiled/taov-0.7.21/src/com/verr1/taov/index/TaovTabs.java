package com.verr1.taov.index;

import com.simibubi.create.AllCreativeModeTabs;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.simibubi.create.foundation.utility.Components;
import com.tterrag.registrate.util.entry.RegistryEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.index.blocks.TaovAIBlocks;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlocks;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class TaovTabs {
   private static final DeferredRegister<CreativeModeTab> REGISTER = DeferredRegister.create(Registries.f_279569_, "taov_core");
   public static final RegistryObject<CreativeModeTab> MAIN = REGISTER.register(
      "main",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.taov_core.main"))
            .withTabsBefore(new ResourceKey[]{CreativeModeTabs.f_256731_})
            .m_257737_(TaovMainBlocks.PLAYER_CANNON_CONTROLLER::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = TaovMod.REGISTRATE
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
   public static final RegistryObject<CreativeModeTab> AI = REGISTER.register(
      "ai",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.taov_core.ai"))
            .withTabsBefore(new ResourceKey[]{CreativeModeTabs.f_256731_})
            .m_257737_(TaovAIBlocks.AI_MANAGER::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = TaovMod.REGISTRATE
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
   public static final RegistryObject<CreativeModeTab> EXPERIMENTAL_ISLAND = REGISTER.register(
      "experimental_island",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.taov_core.experimental_island"))
            .withTabsBefore(new ResourceKey[]{CreativeModeTabs.f_256731_})
            .m_257737_(TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_CORE::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = TaovMod.REGISTRATE
                     .getAll(Registries.f_256913_)
                     .stream()
                     .filter(e -> CreateRegistrate.isInCreativeTab(e, EXPERIMENTAL_ISLAND))
                     .map(RegistryEntry::get)
                     .<ItemStack>map(ItemStack::new)
                     .toList();
                  output.m_246601_(items);
               }
            )
            .m_257652_()
   );
   public static final RegistryObject<CreativeModeTab> WEAPON = REGISTER.register(
      "weapon",
      () -> CreativeModeTab.builder()
            .m_257941_(Components.translatable("itemGroup.taov_core.weapon"))
            .withTabsBefore(new ResourceKey[]{AllCreativeModeTabs.PALETTES_CREATIVE_TAB.getKey()})
            .m_257737_(TaovWeaponBlocks.GUN::asStack)
            .m_257501_(
               (params, output) -> {
                  List<ItemStack> items = TaovMod.REGISTRATE
                     .getAll(Registries.f_256913_)
                     .stream()
                     .filter(e -> CreateRegistrate.isInCreativeTab(e, WEAPON))
                     .map(RegistryEntry::get)
                     .<ItemStack>map(ItemStack::new)
                     .toList();
                  output.m_246601_(items);
               }
            )
            .m_257652_()
   );

   public static void register(IEventBus modEventBus) {
      TaovMod.LOGGER.info("Registering Creative Tabs");
      REGISTER.register(modEventBus);
   }
}
