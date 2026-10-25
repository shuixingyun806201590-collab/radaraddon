package com.verr1.controlcraft.registry;

import com.simibubi.create.foundation.data.AssetLookup;
import com.tterrag.registrate.util.entry.ItemEntry;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.items.AweInWandItem;
import com.verr1.controlcraft.content.items.CameraLinkItem;
import com.verr1.controlcraft.content.items.CircuitCompilerItem;
import com.verr1.controlcraft.content.items.LuaCompilerItem;

public class ControlCraftItems {
   public static final ItemEntry<AweInWandItem> ALL_IN_WAND = ControlCraft.REGISTRATE
      .item("awe_in_wand", AweInWandItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .lang("Awe-In-Wand")
      .register();
   public static final ItemEntry<CameraLinkItem> CAMERA_LINK = ControlCraft.REGISTRATE
      .item("camera_link", CameraLinkItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .lang("Camera Link")
      .register();
   public static final ItemEntry<CircuitCompilerItem> CIRCUIT_COMPILER = ControlCraft.REGISTRATE
      .item("compiler", CircuitCompilerItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .lang("Circuit Compiler")
      .register();
   public static final ItemEntry<LuaCompilerItem> LUA_COMPILER = ControlCraft.REGISTRATE
      .item("lua_compiler", LuaCompilerItem::new)
      .model(AssetLookup.existingItemModel())
      .properties(p -> p.m_41487_(1))
      .lang("Lua Compiler")
      .register();

   public static void register() {
   }

   static {
      ControlCraft.REGISTRATE.setCreativeTab(ControlCraftCreativeTabs.MAIN);
      ControlCraft.REGISTRATE.setCreativeTab(ControlCraftCreativeTabs.CIMULINK);
   }
}
