package com.verr1.taov.mixin;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedDualCannonContraption;
import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedProjectileRackContraption;
import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedTorpedoTubeContraption;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.breeches.quick_firing_breech.DualCannonMountPoint;
import com.cainiao1053.cbcmoreshells.cannons.projectile_rack.breeches.quick_firing_breech.ProjectileRackCannonMountPoint;
import com.cainiao1053.cbcmoreshells.cannons.torpedo_tube.breeches.quick_firing_breech.TorpedoCannonMountPoint;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.util.TaovCannonUtils;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint;

@Pseudo
@Mixin({CannonMountBlockEntity.class})
public abstract class MixinCannonMountBlockEntity implements ICannonAccess {
   @Shadow(
      remap = false
   )
   private float cannonYaw;
   @Shadow(
      remap = false
   )
   private float cannonPitch;
   @Shadow(
      remap = false
   )
   protected PitchOrientedContraptionEntity mountedContraption;
   @Shadow(
      remap = false
   )
   @Final
   protected CannonMountInterfaceBlockEntity pitchInterface;
   @Shadow(
      remap = false
   )
   @Final
   protected CannonMountInterfaceBlockEntity yawInterface;
   @Shadow(
      remap = false
   )
   private float prevYaw;
   @Shadow(
      remap = false
   )
   private float prevPitch;
   @Unique
   private boolean allowFireByRedstone = true;

   @Shadow(
      remap = false
   )
   public abstract void setYaw(float var1);

   @Shadow(
      remap = false
   )
   public abstract void setPitch(float var1);

   @Shadow(
      remap = false
   )
   protected abstract void assemble() throws AssemblyException;

   @Shadow(
      remap = false
   )
   public abstract void disassemble();

   @Shadow(
      remap = false
   )
   @Nullable
   public abstract PitchOrientedContraptionEntity getContraption();

   @Shadow(
      remap = false
   )
   public abstract CannonMountBlockEntity getCannonMount();

   @Override
   public void taov$setYaw(float value) {
      this.setYaw(value);
   }

   @Override
   public float taov$getYaw() {
      return this.cannonYaw;
   }

   @Override
   public float taov$getPrevYaw() {
      return this.prevYaw;
   }

   @Override
   public void taov$setPitch(float value) {
      this.setPitch(value);
   }

   @Override
   public float taov$getPitch() {
      return this.cannonPitch;
   }

   @Override
   public float taov$getPrevPitch() {
      return this.prevPitch;
   }

   @Unique
   private void taov$tryAssemble() {
      try {
         this.assemble();
         this.getCannonMount().sendData();
      } catch (AssemblyException var2) {
      }
   }

   @Unique
   private void taov$tryDisassemble() {
      this.disassemble();
      this.getCannonMount().sendData();
   }

   @Override
   public Direction taov$getInitialDirection() {
      return Optional.ofNullable(this.mountedContraption).<Direction>map(OrientedContraptionEntity::getInitialOrientation).orElse(Direction.NORTH);
   }

   @Override
   public void taov$assemble() {
      if (ControlCraftServer.onMainThread()) {
         this.taov$tryAssemble();
      } else {
         ControlCraftServer.SERVER_EXECUTOR.executeLater(this::taov$tryAssemble, 1);
      }
   }

   @Override
   public boolean taov$isAssembled() {
      return this.mountedContraption != null && this.mountedContraption.m_6084_();
   }

   @Override
   public void taov$fire(int strength, boolean fireChanged) {
      CannonMountBlockEntity self = this.getCannonMount();
      if (self != null) {
         ServerLevel sLevel = (ServerLevel)self.m_58904_();
         if (sLevel != null) {
            Optional.ofNullable(this.mountedContraption)
               .<Contraption>map(AbstractContraptionEntity::getContraption)
               .filter(AbstractMountedCannonContraption.class::isInstance)
               .map(AbstractMountedCannonContraption.class::cast)
               .ifPresent(contraption -> contraption.onRedstoneUpdate(sLevel, this.mountedContraption, fireChanged, strength, self));
         }
      }
   }

   @Override
   public PitchOrientedContraptionEntity taov$getContraption() {
      return this.getContraption();
   }

   @Override
   public boolean taov$isRemoved() {
      return this.getCannonMount().m_58901_();
   }

   @Override
   public void taov$disassemble() {
      if (ControlCraftServer.onMainThread()) {
         this.taov$tryDisassemble();
      } else {
         ControlCraftServer.SERVER_EXECUTOR.executeLater(this::taov$tryDisassemble, 1);
      }
   }

   @Override
   public ItemStack taov$reloadCannon(ItemStack stack, boolean simulate) {
      PitchOrientedContraptionEntity poce = this.getContraption();
      if (poce == null) {
         return ItemStack.f_41583_;
      } else {
         Contraption poceContraption = poce.getContraption();
         if (poceContraption instanceof MountedBigCannonContraption cannon) {
            return TaovCannonUtils.bigCannonInsert(stack, simulate, cannon, poce);
         } else if (poceContraption instanceof MountedAutocannonContraption cannon) {
            return CannonMountPoint.autocannonInsert(stack, simulate, cannon, poce);
         } else if (poceContraption instanceof MountedTorpedoTubeContraption cannon) {
            return TorpedoCannonMountPoint.torpedoTubeInsert(stack, simulate, cannon, poce);
         } else if (poceContraption instanceof MountedDualCannonContraption cannon) {
            return DualCannonMountPoint.dualCannonInsertCustomized(stack, simulate, cannon, poce);
         } else {
            return poceContraption instanceof MountedProjectileRackContraption cannon
               ? ProjectileRackCannonMountPoint.projectileRackInsert(stack, simulate, cannon, poce)
               : ItemStack.f_41583_;
         }
      }
   }

   @Override
   public boolean taov$canAutoControl() {
      return this.mountedContraption != null && this.mountedContraption.getContraption() instanceof MountedDualCannonContraption;
   }

   @Override
   public boolean taov$setExtraSpread(float additionalSpreadCoef) {
      if (this.mountedContraption == null) {
         return true;
      } else if (this.mountedContraption.getContraption() instanceof MountedDualCannonContraption dualCannon) {
         dualCannon.setAdditionalSpreadCoef(additionalSpreadCoef);
         return true;
      } else {
         return false;
      }
   }

   @Override
   public double taov$getReloadTime() {
      if (this.mountedContraption == null) {
         return 1.0;
      } else {
         Contraption var2 = this.mountedContraption.getContraption();
         return var2 instanceof MountedDualCannonContraption dualCannon
            ? (double)dualCannon.getReloadTimeModifier()
            : (double)(var2 instanceof MountedAutocannonContraption) * -4.9 + 5.0;
      }
   }

   @Override
   public double taov$getCannonAddedLifetime() {
      if (this.mountedContraption == null) {
         return 1.0;
      } else {
         Contraption var2 = this.mountedContraption.getContraption();
         return var2 instanceof MountedDualCannonContraption dualCannon
            ? (double)(dualCannon.commandLifetimeModifier * (float)dualCannon.getCannonMaterial().properties().addedLifetime())
            : (double)(var2 instanceof MountedAutocannonContraption) * 79.0 + 1.0;
      }
   }

   @Override
   public CannonMountInterfaceBlockEntity taov$getPitchInterface() {
      return this.pitchInterface;
   }

   @Override
   public CannonMountInterfaceBlockEntity taov$getYawInterface() {
      return this.yawInterface;
   }

   @Override
   public BlockPos taov$getBlockPos() {
      return this.getCannonMount().m_58899_();
   }

   @Override
   public Direction taovmod$facing() {
      BlockState state = this.getCannonMount().m_58900_();
      return state.m_61138_(BlockStateProperties.f_155997_)
         ? (Direction)state.m_61143_(BlockStateProperties.f_155997_)
         : (
            state.m_61138_(BlockStateProperties.f_61372_)
               ? (Direction)state.m_61143_(BlockStateProperties.f_61372_)
               : (state.m_61138_(BlockStateProperties.f_61374_) ? (Direction)state.m_61143_(BlockStateProperties.f_61374_) : Direction.UP)
         );
   }

   @Override
   public double taovmod$offset() {
      return -2.0;
   }

   @Override
   public void taov$setAllowFireByRedstone(boolean allowFireByRedstone) {
      this.allowFireByRedstone = allowFireByRedstone;
   }

   @Override
   public boolean taov$getAllowFireByRedstone() {
      return this.allowFireByRedstone;
   }

   @Inject(
      method = {"onRedstoneUpdate"},
      at = {@At("HEAD")},
      cancellable = true,
      remap = false
   )
   private void taov$disableRedstoneCompletely(
      boolean assemblyPowered, boolean prevAssemblyPowered, boolean firePowered, boolean prevFirePowered, int firePower, CallbackInfo ci
   ) {
      if (!this.taov$getAllowFireByRedstone()) {
         ci.cancel();
      }
   }
}
