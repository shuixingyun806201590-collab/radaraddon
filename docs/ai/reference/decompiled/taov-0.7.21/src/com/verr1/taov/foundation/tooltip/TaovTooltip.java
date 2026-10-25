package com.verr1.taov.foundation.tooltip;

import com.simibubi.create.foundation.item.TooltipHelper;
import com.simibubi.create.foundation.item.TooltipHelper.Palette;
import com.simibubi.create.foundation.utility.Components;
import com.simibubi.create.foundation.utility.Lang;
import com.verr1.taov.items.TradeStockItem;
import com.verr1.taov.items.player_helm.PlayerHelmCommandItem;
import com.verr1.taov.items.player_helm.PlayerHelmUpdateItem;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public class TaovTooltip {
   private static Style primary = Palette.GRAY_AND_WHITE.primary();
   private static Style highlight = Palette.GRAY_AND_WHITE.highlight();

   public static void addHoldShift(boolean desc, List<Component> tooltip) {
      String[] holdDesc = Lang.translateDirect("tooltip.holdForDescription", new Object[]{"$"}).getString().split("\\$");
      Component keyShift = Lang.translateDirect("tooltip.keyShift", new Object[0]);
      MutableComponent tabBuilder = Components.literal("");
      tabBuilder.m_7220_(Components.literal(holdDesc[0]).m_130940_(ChatFormatting.DARK_GRAY));
      tabBuilder.m_7220_(keyShift.m_6879_().m_130940_(ChatFormatting.GRAY));
      tabBuilder.m_7220_(Components.literal(holdDesc[1]).m_130940_(ChatFormatting.DARK_GRAY));
      tooltip.add(tabBuilder);
   }

   public static void appendStockInfo(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      boolean desc = Screen.m_96638_();
      addHoldShift(desc, tooltip);
      if (desc) {
         Palette palette = getPalette(level, stack);
         String key1 = "item.taov_core.stock.tooltip";
         tooltip.addAll(TooltipHelper.cutStringTextComponent(I18n.m_118938_(key1 + ".main", new Object[0]), palette.primary(), palette.highlight(), 1));
         CompoundTag tag = stack.m_41783_();
         if (tag != null) {
            if (tag.m_128441_("PurchasePrice")) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(key1 + ".price", new Object[]{String.format("%d", tag.m_128451_("PurchasePrice"))}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }

            if (tag.m_128441_("TradePos")) {
               BlockPos tradePos = BlockPos.m_122022_(tag.m_128454_("TradePos"));
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(key1 + ".location", new Object[]{String.format("%d", tradePos.m_123341_()), String.format("%d", tradePos.m_123343_())}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }

            if (tag.m_128441_("TradeTime") && stack.m_41720_() instanceof TradeStockItem ts) {
               long time = level.m_46467_() - tag.m_128454_("TradeTime");
               int minutesLeft = (ts.getMaxTime() - (int)time) / 1200;
               int secsLeft = (ts.getMaxTime() - (int)time) % 1200 / 20;
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(key1 + ".time", new Object[]{String.format("%d", minutesLeft), String.format("%d", secsLeft)}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }
         }
      }
   }

   public static void appendGenericInfo(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      boolean desc = Screen.m_96638_();
      addHoldShift(desc, tooltip);
      if (desc) {
         Palette palette = getPalette(level, stack);
         String key = stack.m_41778_() + ".tooltip";
         tooltip.add(Components.translatable(key).m_130940_(ChatFormatting.GRAY));
         tooltip.addAll(TooltipHelper.cutStringTextComponent(I18n.m_118938_(key + ".main", new Object[0]), palette.primary(), palette.highlight(), 1));
      }
   }

   public static void appendExpManualInfo(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      Palette palette = getPalette(level, stack);
      String key = stack.m_41778_() + ".tooltip";
      CompoundTag tag = stack.m_41783_();
      if (tag != null && tag.m_128441_("Exp")) {
         int exp = tag.m_128451_("Exp");
         tooltip.addAll(
            TooltipHelper.cutStringTextComponent(
               I18n.m_118938_(key + ".main", new Object[]{String.format("%d", exp)}), palette.primary(), palette.highlight(), 1
            )
         );
      }
   }

   public static void appendHelmUpgradeInfo(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      boolean desc = Screen.m_96638_();
      addHoldShift(desc, tooltip);
      if (desc) {
         if (stack.m_41720_() instanceof PlayerHelmUpdateItem upgradeItem) {
            Palette palette = getPalette(level, stack);
            String key = "item.taov_core.helm_upgrade.tooltip";
            String upgradeKey = "tooltip.taov_core.player_helm.upgrade";
            tooltip.add(Components.translatable(key).m_130940_(ChatFormatting.GRAY));
            tooltip.addAll(TooltipHelper.cutStringTextComponent(I18n.m_118938_(key + ".main", new Object[0]), palette.primary(), palette.highlight(), 1));
            double thrustDiff = upgradeItem.getThrustModifier() - 1.0;
            double accelDiff = upgradeItem.getAccelModifier() - 1.0;
            double accelRateDiff = upgradeItem.getAccelRateModifier() - 1.0;
            double pivotSwitchTimeDiff = upgradeItem.getPivotSwitchTimeModifier() - 1.0;
            if (Math.abs(thrustDiff) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".thrust", new Object[]{String.format("%+.0f", thrustDiff * 100.0)}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }

            if (Math.abs(accelDiff) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".accel", new Object[]{String.format("%+.0f", accelDiff * 100.0)}), palette.primary(), palette.highlight(), 1
                  )
               );
            }

            if (Math.abs(pivotSwitchTimeDiff) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".pivot_switch_time", new Object[]{String.format("%+.0f", pivotSwitchTimeDiff * 100.0)}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }
         }
      }
   }

   public static void appendHelmCommandInfo(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      boolean desc = Screen.m_96638_();
      addHoldShift(desc, tooltip);
      if (desc) {
         if (stack.m_41720_() instanceof PlayerHelmCommandItem upgradeItem) {
            Palette palette = getPalette(level, stack);
            String key = "item.taov_core.helm_command.tooltip";
            String upgradeKey = "tooltip.taov_core.player_helm.upgrade";
            tooltip.add(Components.translatable(key).m_130940_(ChatFormatting.GRAY));
            tooltip.addAll(TooltipHelper.cutStringTextComponent(I18n.m_118938_(key + ".main", new Object[0]), palette.primary(), palette.highlight(), 1));
            tooltip.add(Components.translatable(key + ".intro").m_130940_(ChatFormatting.GRAY));
            double thrustDiff = upgradeItem.getThrustModifier();
            double accelDiff = upgradeItem.getAccelModifier();
            double pivotSwitchTimeDiff = upgradeItem.getPivotSwitchTimeModifier();
            double explo = upgradeItem.getExplosionResistanceModifier() - 1.0;
            if (Math.abs(thrustDiff) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".thrust", new Object[]{String.format("%+.0f", thrustDiff * 100.0)}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }

            if (Math.abs(accelDiff) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".accel", new Object[]{String.format("%+.0f", accelDiff * 100.0)}), palette.primary(), palette.highlight(), 1
                  )
               );
            }

            if (Math.abs(pivotSwitchTimeDiff) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".pivot_switch_time", new Object[]{String.format("%+.0f", pivotSwitchTimeDiff * 100.0)}),
                     palette.primary(),
                     palette.highlight(),
                     1
                  )
               );
            }

            if (Math.abs(explo) > 0.01) {
               tooltip.addAll(
                  TooltipHelper.cutStringTextComponent(
                     I18n.m_118938_(upgradeKey + ".explosion", new Object[]{String.format("%+.0f", explo * 100.0)}), palette.primary(), palette.highlight(), 1
                  )
               );
            }

            tooltip.addAll(
               TooltipHelper.cutStringTextComponent(
                  I18n.m_118938_(upgradeKey + ".activation", new Object[]{String.format("%.1f", (double)upgradeItem.getActivationTime() * 5.0)}),
                  palette.primary(),
                  palette.highlight(),
                  1
               )
            );
            tooltip.addAll(
               TooltipHelper.cutStringTextComponent(
                  I18n.m_118938_(upgradeKey + ".cooldown", new Object[]{String.format("%.1f", (double)upgradeItem.getCooldownTime() * 5.0)}),
                  palette.primary(),
                  palette.highlight(),
                  1
               )
            );
         }
      }
   }

   public static Palette getPalette(Level level, ItemStack stack) {
      return Palette.STANDARD_CREATE;
   }
}
