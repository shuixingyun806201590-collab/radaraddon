package com.verr1.taov.blocks.loader;

import com.verr1.taov.blocks.schematic_anchor.SimpleInventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ReloadLoaderInventory extends SimpleInventory {
   private final ReloadLoaderBlockEntity delegate;

   public ReloadLoaderInventory(@Nullable ReloadLoaderBlockEntity delegate) {
      super(1);
      this.delegate = delegate;
   }

   public void m_6596_() {
      if (this.delegate != null) {
         this.delegate.m_6596_();
      }
   }

   public boolean m_6542_(@NotNull Player player) {
      return this.delegate != null && !this.delegate.m_58901_() ? player.m_20238_(Vec3.m_82512_(this.delegate.m_58899_())) <= 64.0 : true;
   }
}
