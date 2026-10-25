package com.verr1.taov.items.ballistic_helmet;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.ui.element.item.TaovItemUI;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.synchronizer.INetworkItem;
import java.awt.Color;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;

public class BallisticHelmet extends Item implements INetworkItem {
   public static final ItemNetworkKey<Double> K_C = new ItemNetworkKey<>("c", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_G = new ItemNetworkKey<>("g", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TV = new ItemNetworkKey<>("vt", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_VSS = new ItemNetworkKey<>("vss", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Boolean> K_ROCKET = new ItemNetworkKey<>("rkt", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Double> K_THT = new ItemNetworkKey<>("tht", Double.class, SerializeUtils.DOUBLE);

   public BallisticHelmet(Properties properties) {
      super(properties);
   }

   public EquipmentSlot getEquipmentSlot(ItemStack stack) {
      return EquipmentSlot.HEAD;
   }

   @OnlyIn(Dist.CLIENT)
   public static void displayScreen() {
      ScreenOpener.open(TaovItemUI.createBallisticHelmet());
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, @NotNull Player _player, @NotNull InteractionHand hand) {
      ItemStack stack = _player.m_21120_(hand);
      if (world.f_46443_) {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> BallisticHelmet::displayScreen);
         return InteractionResultHolder.m_19090_(stack);
      } else {
         return super.m_7203_(world, _player, hand);
      }
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      Level world = context.m_43725_();
      Player player = context.m_43723_();
      BlockPos pos = context.m_8083_();
      Direction dir = context.m_43719_();
      if (world.f_46443_) {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
               ClientOutliner.drawOutline(pos, Color.MAGENTA.getRGB(), "ballistic_helmet_selection");
               TaovClient.IMPACT_RENDERER.renderObject().track(pos);
            });
         return InteractionResult.CONSUME;
      } else {
         return super.onItemUseFirst(stack, context);
      }
   }

   @Override
   public Collection<ItemNetworkKey<?>> modifiableNetworkKeys(ItemStack stack) {
      return List.of(K_C, K_G, K_TV, K_VSS, K_ROCKET, K_THT);
   }
}
