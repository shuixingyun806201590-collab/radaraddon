package com.verr1.taov.blocks.island_buildings.trade_center;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.island.IslandTradeCenterBuyC2S;
import com.verr1.taov.network.packets.trade.HarborShopCheckC2S;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class IslandTradeCenterScreen extends AbstractSimiScreen {
   private final BlockPos shopPos;
   private List<HarborShopOffersV1> offers = new ArrayList<>();
   private List<Integer> indexList = new ArrayList<>();
   Map<Integer, Integer> cart = new HashMap<>();
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   public static final String SHOP_LANG = "screen.taov_core.harbor_shop";
   private static final int ROWS = 10;
   private int page = 0;
   private double reputation;
   private final List<IconButton> tradeButtons = new ArrayList<>();
   WorldPeriodicalProperties properties;
   FactionPreference factionPreference;

   public IslandTradeCenterScreen(
      BlockPos pos,
      double reputation,
      List<HarborShopOffersV1> offers,
      List<Integer> indexList,
      WorldPeriodicalProperties worldProperties,
      FactionPreference factionPreference
   ) {
      super(Component.m_237115_("screen.taov_core.harbor_shop"));
      this.shopPos = pos;
      this.reputation = reputation;
      this.offers = offers;
      this.indexList = indexList;
      this.properties = worldProperties;
      this.factionPreference = factionPreference;
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.title = new Label(x + 10, y + 10, Component.m_237113_("Create Shop")).withShadow();
      this.title.text = Component.m_237115_("screen.taov_core.harbor_shop.title");
      this.m_142416_(this.title);
      this.prevBtn = new IconButton(x + 10, y + 270, AllIcons.I_MTD_LEFT);
      this.nextBtn = new IconButton(x + 32, y + 270, AllIcons.I_MTD_RIGHT);
      this.prevBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.harbor_shop.prev")));
      this.nextBtn.m_257544_(Tooltip.m_257550_(Component.m_237115_("screen.taov_core.harbor_shop.next")));
      this.prevBtn.withCallback(() -> {
         if (this.page > 0) {
            this.page--;
         }

         this.updatePageLabel();
      });
      this.nextBtn.withCallback(() -> {
         if ((this.page + 1) * 10 < this.offers.size()) {
            this.page++;
         }

         this.updatePageLabel();
      });
      this.m_142416_(this.prevBtn);
      this.m_142416_(this.nextBtn);
      this.pageLabel = new Label(x + 60, y + 272, Component.m_237119_()).withShadow();
      this.m_142416_(this.pageLabel);
      this.updatePageLabel();
   }

   private void updatePageLabel() {
      int totalPages = Math.max(1, (this.offers.size() + 10 - 1) / 10);
      this.page = Math.min(this.page, totalPages - 1);
      this.pageLabel.text = Component.m_237113_(this.page + 1 + "/" + totalPages);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      TaovGUIUtil.drawGraph(TaovGUIUtil.BACKGROUND, g, x, y, x + w, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.sell"), x + 12, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.buy"), x + 80, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.charge"), x + 140, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.pay"), x + 185, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.stock"), x + 220, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.level"), x + 265, y + 30, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.cart"), x + 380, y + 30, 723723, false);
      TaovGUIUtil.renderHoverTooltip(g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.sell.tooltip"), mouseX, mouseY, x + 12, y + 30, 40, 15);
      TaovGUIUtil.renderHoverTooltip(g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.buy.tooltip"), mouseX, mouseY, x + 80, y + 30, 40, 15);
      TaovGUIUtil.renderHoverTooltip(
         g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.charge.tooltip"), mouseX, mouseY, x + 140, y + 30, 40, 15
      );
      TaovGUIUtil.renderHoverTooltip(g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.pay.tooltip"), mouseX, mouseY, x + 185, y + 30, 40, 15);
      TaovGUIUtil.renderHoverTooltip(
         g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.stock.tooltip"), mouseX, mouseY, x + 220, y + 30, 20, 15
      );
      TaovGUIUtil.renderHoverTooltip(
         g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.level.tooltip"), mouseX, mouseY, x + 265, y + 30, 20, 15
      );
      TaovGUIUtil.renderHoverTooltip(
         g, this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.cart.tooltip"), mouseX, mouseY, x + 380, y + 30, 20, 15
      );
      int start = this.page * 10;
      int end = Math.min(start + 10, this.offers.size());
      int rowY = y + 46;
      this.tradeButtons.forEach(x$0 -> this.m_169411_(x$0));
      this.tradeButtons.clear();

      for (int i = start; i < end; i++) {
         HarborShopOffersV1 o = this.offers.get(i);
         int serverIndex = this.indexList.get(i);
         int idxOnPage = i - start;
         int index = i;
         TaovGUIUtil.drawGraph(TaovGUIUtil.TRADE_BAR, g, x + 10, rowY - 2, x + 140, rowY + 18);
         int sellX = x + 14;
         int buyX = x + 70;
         if (!o.itemSold.m_41619_()) {
            this.drawStackWithText(g, o.itemSold, "", x + 14, rowY);
         } else {
            g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.buy_only"), x + 14, rowY, 723723, false);
         }

         if (!o.itemPurchase.m_41619_()) {
            this.drawStackWithText(g, o.itemPurchase, "", x + 75, rowY);
         } else {
            g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.harbor_shop.sell_only"), x + 75, rowY, 723723, false);
         }

         String stockText = o.stock < 0 ? "∞" : String.valueOf(o.stock);
         int price = o.emeraldPrice;
         if (o.isCharging) {
            g.m_280056_(this.f_96547_, String.valueOf(price), x + 150, rowY + 4, 12632256, false);
         } else {
            if (o.customsCheck) {
               price = (int)((double)price * TaovMathUtils.reputationToPriceModifier(this.reputation) * this.factionPreference.salesPriceModifier());
            }

            g.m_280056_(this.f_96547_, String.valueOf(price), x + 185, rowY + 4, 12632256, false);
         }

         g.m_280056_(this.f_96547_, stockText, x + 225, rowY + 4, 12632256, false);
         g.m_280056_(this.f_96547_, String.valueOf(o.requiredLevel), x + 265, rowY + 4, 12632256, false);
         int cartAmount = this.cart.getOrDefault(i, 0);
         g.m_280056_(this.f_96547_, String.valueOf(cartAmount), x + 385, rowY + 4, 12632256, false);
         int bx = x + 315;
         int by = rowY - 1;
         IconButton add = new IconButton(bx, by, AllIcons.I_PRIORITY_HIGH);
         IconButton minus = new IconButton(bx + 40, by, AllIcons.I_PRIORITY_LOW);
         IconButton check = new IconButton(bx + 20, by, AllIcons.I_MTD_SCAN);
         check.m_257544_(Tooltip.m_257550_(Component.m_237113_("Check")));
         add.withCallback(() -> {
            int count = this.cart.getOrDefault(index, 0);
            if (count < o.stock) {
               this.cart.put(index, count + 1);
            }
         });
         minus.withCallback(() -> {
            int count = this.cart.getOrDefault(index, 0);
            if (count > 0) {
               this.cart.put(index, count - 1);
            }
         });
         check.withCallback(() -> {
            if (o.customsCheck) {
               TaovNetworks.CHANNEL.sendToServer(new HarborShopCheckC2S(this.shopPos, o));
            }
         });
         this.m_142416_(check);
         this.m_142416_(minus);
         this.m_142416_(add);
         this.tradeButtons.add(check);
         this.tradeButtons.add(minus);
         this.tradeButtons.add(add);
         if (!o.itemSold.m_41619_() && isMouseIn(mouseX, mouseY, sellX, rowY, 16, 16)) {
            g.m_280153_(this.f_96547_, o.itemSold, mouseX, mouseY);
         }

         if (!o.itemPurchase.m_41619_() && isMouseIn(mouseX, mouseY, buyX, rowY, 16, 16)) {
            g.m_280153_(this.f_96547_, o.itemPurchase, mouseX, mouseY);
         }

         rowY += 22;
      }

      IconButton buy = new IconButton(x + 335, y + 270, AllIcons.I_CONFIRM);
      IconButton delete = new IconButton(x + 355, y + 270, AllIcons.I_TRASH);
      buy.withCallback(() -> {
         Map<Integer, Integer> serverCart = new HashMap<>();

         for (Entry<Integer, Integer> entry : this.cart.entrySet()) {
            serverCart.put(this.indexList.get(entry.getKey()), entry.getValue());
         }

         TaovNetworks.CHANNEL.sendToServer(new IslandTradeCenterBuyC2S(this.shopPos, serverCart, this.factionPreference));
         this.cart.clear();
         Minecraft.m_91087_().m_91152_(null);
      });
      delete.withCallback(() -> this.cart.clear());
      this.m_142416_(buy);
      this.tradeButtons.add(buy);
   }

   private static boolean isMouseIn(int mx, int my, int left, int top, int w, int h) {
      return mx >= left && mx < left + w && my >= top && my < top + h;
   }

   private void drawStackWithText(GuiGraphics g, ItemStack stack, String text, int ix, int iy) {
      g.m_280480_(stack, ix, iy);
      g.m_280370_(this.f_96547_, stack, ix, iy);
      g.m_280056_(this.f_96547_, text, ix + 22, iy + 4, 15658734, false);
   }

   public boolean m_7043_() {
      return false;
   }
}
