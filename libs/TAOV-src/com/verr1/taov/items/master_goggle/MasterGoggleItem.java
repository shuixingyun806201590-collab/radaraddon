package com.verr1.taov.items.master_goggle;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.ui.element.DirectionEnum;
import com.verr1.taov.foundation.ui.element.item.TaovItemUI;
import com.verr1.taov.items.TaovGenericBlockItem;
import com.verr1.taov.network.packets.item_sync.ItemNetworkKey;
import com.verr1.taov.network.synchronizer.INetworkItem;
import java.awt.Color;
import java.util.Collection;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class MasterGoggleItem extends TaovGenericBlockItem implements Equipable, INetworkItem {
   public static final ItemNetworkKey<Long> K_SHIP = new ItemNetworkKey<>("shipId", Long.class, SerializeUtils.LONG);
   public static final ItemNetworkKey<Boolean> K_ABS_GUN = new ItemNetworkKey<>("abs_gun", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Boolean> K_ABS_RKT = new ItemNetworkKey<>("abs_rkt", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Boolean> K_ABS_BMB = new ItemNetworkKey<>("abs_bmb", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Double> K_C_BMB = new ItemNetworkKey<>("c_bmb", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_G_BMB = new ItemNetworkKey<>("g_bmb", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TV_BMB = new ItemNetworkKey<>("vt_bmb", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Boolean> K_EN_BMB = new ItemNetworkKey<>("en_bmb", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Double> K_C_RKT = new ItemNetworkKey<>("c_rkt", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_G_RKT = new ItemNetworkKey<>("g_rkt", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TV_RKT = new ItemNetworkKey<>("vt_rkt", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_VSS_RKT = new ItemNetworkKey<>("vss_rkt", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_THT_RKT = new ItemNetworkKey<>("tht_rkt", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Boolean> K_EN_RKT = new ItemNetworkKey<>("en_rkt", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Double> K_C_GUN = new ItemNetworkKey<>("c_gun", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_G_GUN = new ItemNetworkKey<>("g_gun", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Double> K_TV_GUN = new ItemNetworkKey<>("vt_gun", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<Boolean> K_EN_GUN = new ItemNetworkKey<>("en_gun", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Double> K_RADIUS = new ItemNetworkKey<>("r_cir", Double.class, SerializeUtils.DOUBLE);
   public static final ItemNetworkKey<DirectionEnum> K_DIR_GUN = new ItemNetworkKey<>("dir", DirectionEnum.class, SerializeUtils.ofEnum(DirectionEnum.class));
   public static final ItemNetworkKey<DirectionEnum> K_DIR_BMB = new ItemNetworkKey<>(
      "dir_bmb", DirectionEnum.class, SerializeUtils.ofEnum(DirectionEnum.class)
   );
   public static final ItemNetworkKey<DirectionEnum> K_DIR_RKT = new ItemNetworkKey<>(
      "dir_rkt", DirectionEnum.class, SerializeUtils.ofEnum(DirectionEnum.class)
   );
   public static final ItemNetworkKey<Vector3d> K_OFF_GUN = new ItemNetworkKey<>("off", Vector3d.class, SerializeUtils.VECTOR3D);
   public static final ItemNetworkKey<Vector3d> K_OFF_BMB = new ItemNetworkKey<>("off_bmb", Vector3d.class, SerializeUtils.VECTOR3D);
   public static final ItemNetworkKey<Vector3d> K_OFF_RKT = new ItemNetworkKey<>("off_rkt", Vector3d.class, SerializeUtils.VECTOR3D);
   public static final ItemNetworkKey<Boolean> K_LOCK_OFF_GUN = new ItemNetworkKey<>("off_lock", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Boolean> K_LOCK_OFF_BMB = new ItemNetworkKey<>("off_bmb_lock", Boolean.class, SerializeUtils.BOOLEAN);
   public static final ItemNetworkKey<Boolean> K_LOCK_OFF_RKT = new ItemNetworkKey<>("off_rkt_lock", Boolean.class, SerializeUtils.BOOLEAN);

   @Override
   public Collection<ItemNetworkKey<?>> modifiableNetworkKeys(ItemStack stack) {
      return Set.of(
         K_SHIP,
         K_ABS_BMB,
         K_ABS_GUN,
         K_ABS_RKT,
         K_C_BMB,
         K_G_BMB,
         K_TV_BMB,
         K_EN_BMB,
         K_C_RKT,
         K_G_RKT,
         K_TV_RKT,
         K_VSS_RKT,
         K_THT_RKT,
         K_EN_RKT,
         K_C_GUN,
         K_G_GUN,
         K_TV_GUN,
         K_EN_GUN,
         K_OFF_GUN,
         K_OFF_BMB,
         K_OFF_RKT,
         K_DIR_GUN,
         K_DIR_BMB,
         K_DIR_RKT,
         K_RADIUS,
         K_LOCK_OFF_GUN,
         K_LOCK_OFF_BMB,
         K_LOCK_OFF_RKT
      );
   }

   public MasterGoggleItem(Block block, Properties property) {
      super(block, property.m_41487_(1));
   }

   @Nullable
   public EquipmentSlot getEquipmentSlot(ItemStack stack) {
      return this.m_40402_();
   }

   @NotNull
   public SoundEvent m_150681_() {
      return ArmorMaterials.NETHERITE.m_7344_();
   }

   @NotNull
   public InteractionResult m_6225_(@NotNull UseOnContext context) {
      return InteractionResult.CONSUME;
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      Level world = context.m_43725_();
      Player player = context.m_43723_();
      BlockPos pos = context.m_8083_();
      Direction dir = context.m_43719_();
      boolean lock_gun = this.get(stack, K_LOCK_OFF_GUN);
      boolean lock_bmb = this.get(stack, K_LOCK_OFF_BMB);
      boolean lock_rkt = this.get(stack, K_LOCK_OFF_RKT);
      if (!world.f_46443_ && player != null) {
         ServerLevel sWorld = (ServerLevel)world;
         Ship ship = VSGameUtilsKt.getShipManagingPos(sWorld, pos);
         if (ship == null) {
            return InteractionResult.SUCCESS;
         } else {
            Vector3dc center = ship.getTransform().getPositionInShip();
            Vector3d off = ValkyrienSkies.toJOML(Vec3.m_82512_(pos)).sub(center);
            this.set(stack, K_SHIP, Long.valueOf(ship.getId()));
            if (lock_gun) {
               this.set(stack, K_OFF_GUN, off);
               this.set(stack, K_DIR_GUN, DirectionEnum.of(dir));
            }

            if (lock_bmb) {
               this.set(stack, K_OFF_BMB, off);
               this.set(stack, K_DIR_BMB, DirectionEnum.of(dir));
            }

            if (lock_rkt) {
               this.set(stack, K_OFF_RKT, off);
               this.set(stack, K_DIR_RKT, DirectionEnum.of(dir));
            }

            return super.onItemUseFirst(stack, context);
         }
      } else {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
               ClientOutliner.drawOutline(pos, dir, Color.MAGENTA.getRGB(), "master_goggle_selection");
               if (player != null) {
                  player.m_213846_(Component.m_237113_("Setting Toss Offset And Direction For Enabled View"));
               }
            });
         return InteractionResult.SUCCESS;
      }
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, @NotNull Player _player, @NotNull InteractionHand hand) {
      ItemStack stack = _player.m_21120_(hand);
      if (world.f_46443_) {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> MasterGoggleItem::displayScreen);
         return InteractionResultHolder.m_19090_(stack);
      } else {
         return super.m_7203_(world, _player, hand);
      }
   }

   @OnlyIn(Dist.CLIENT)
   public static void displayScreen() {
      ScreenOpener.open(TaovItemUI.createMasterGoggle());
   }

   @NotNull
   public EquipmentSlot m_40402_() {
      return EquipmentSlot.HEAD;
   }
}
