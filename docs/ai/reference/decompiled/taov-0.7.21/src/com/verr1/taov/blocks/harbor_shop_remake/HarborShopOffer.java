package com.verr1.taov.blocks.harbor_shop_remake;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public abstract class HarborShopOffer {
   public abstract List<ItemStack> getToSell(ServerPlayer var1);

   public abstract List<ItemStack> getToBuy(ServerPlayer var1);

   public abstract boolean isAvailable(ServerPlayer var1);

   public abstract HarborTradeResult onPlayerTrade(ServerPlayer var1);
}
