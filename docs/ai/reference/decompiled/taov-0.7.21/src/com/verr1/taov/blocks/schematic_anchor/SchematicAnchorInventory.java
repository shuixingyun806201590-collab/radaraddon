package com.verr1.taov.blocks.schematic_anchor;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SchematicAnchorInventory extends SimpleInventory {
   private final SchematicAnchorBlockEntity delegate;

   public SchematicAnchorInventory(@Nullable SchematicAnchorBlockEntity delegate) {
      super(1);
      this.delegate = delegate;
   }

   public void m_6596_() {
      if (this.delegate != null) {
         this.delegate.m_6596_();
         this.delegate.queueSchematicUpdate();
      }
   }

   public ItemStack getSchematic() {
      return this.m_8020_(0);
   }

   public boolean m_6542_(@NotNull Player player) {
      return false;
   }
}
