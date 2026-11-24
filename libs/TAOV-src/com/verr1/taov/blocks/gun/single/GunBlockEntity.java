package com.verr1.taov.blocks.gun.single;

import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.simibubi.create.foundation.utility.animation.LerpedFloat.Chaser;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovClient;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.gun.ammo.GunAmmoBlockEntity;
import com.verr1.taov.foundation.client.renderer.IBulletChainRenderer;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.GunPlant;
import com.verr1.taov.index.TaovPartialModels;
import com.verr1.taov.unstable.util.LazyTicker;
import com.verr1.taov.util.ShaojectileUtil;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.index.CBCSoundEvents;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

public class GunBlockEntity extends TaovBlockEntityBase implements IPlant {
   private final LazyTicker fireWorker = new LazyTicker(0, this::fire);
   private IBulletChainRenderer.CurveData curveData = IBulletChainRenderer.CurveData.EMPTY;
   private BlockPos trackedAmmoOffset = new BlockPos(0, -1, 0);
   private int latestSignal = 0;
   private boolean extraFireControl = false;
   private BlockPos trackedControlOffset_0 = BlockPos.f_121853_;
   private BlockPos trackedControlOffset_1 = BlockPos.f_121853_;
   private final GunPlant plant = new GunPlant(this);
   protected final LerpedFloat clientAnimatedAngle = LerpedFloat.angular();
   protected float clientAnimationAngle = 0.0F;
   private boolean clientFireing = false;

   public GunBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizeOnly(this::shouldFire, this::setClientFiring, SerializeUtils.BOOLEAN, TaovNetKeys.SYNC_0);
      this.registerSynchronizable(this::trackedAmmoOffset, this::setTrackedAmmoOffset, SerializeUtils.BLOCK_POS, TaovNetKeys.SYNC_1);
      this.registerSaveLoad(this::trackedFirstControlOffset, this::setTrackedFirstControlOffset, SerializeUtils.BLOCK_POS, TaovNetKeys.SYNC_2);
      this.registerSaveLoad(this::trackedSecondControlOffset, this::setTrackedSecondControlOffset, SerializeUtils.BLOCK_POS, TaovNetKeys.SYNC_3);
   }

   public Vector3dc getChainInOffset() {
      Vector3dc p = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
      Vector3dc left = this.leftLocal();
      Vector3dc dir = this.frontLocal();
      return new Vector3d().fma(0.5, left, new Vector3d());
   }

   public boolean shouldFire() {
      return this.latestSignal > 0 || this.extraFireControl;
   }

   public boolean extraFireControl() {
      return this.extraFireControl;
   }

   public boolean shouldClientFire() {
      return this.shouldFire();
   }

   public void setClientFiring(boolean clientFiring) {
      this.clientFireing = clientFiring;
   }

   public void tickClientAnimationData() {
      this.clientAnimatedAngle.chase((double)this.clientAnimationAngle, 1.0, Chaser.EXP);
      this.clientAnimatedAngle.tickChaser();
      float speed = this.clientFireing ? 40.0F : 0.0F;
      this.clientAnimationAngle = (this.clientAnimationAngle + speed) % 360.0F;
   }

   public void setActivated(boolean extraFireControl) {
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.SYNC_0});
      this.extraFireControl = extraFireControl;
   }

   public void setTrackedAmmoOffset(BlockPos trackedAmmoOffset) {
      if (!(trackedAmmoOffset.m_252807_().m_82553_() > 5.0)) {
         this.queueUpdate(new NetworkKey[]{TaovNetKeys.SYNC_1});
         this.trackedAmmoOffset = trackedAmmoOffset;
         this.m_6596_();
      }
   }

   public BlockPos trackedAmmoOffset() {
      return this.trackedAmmoOffset;
   }

   protected BlockPos ammoPosition() {
      return this.m_58899_().m_121955_(this.trackedAmmoOffset);
   }

   protected GunAmmoBlockEntity ammo() {
      return this.trackedAmmoOffset == BlockPos.f_121853_
         ? null
         : (GunAmmoBlockEntity)BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.ammoPosition(), GunAmmoBlockEntity.class).orElse(null);
   }

   public Vec3 tossPosition() {
      int inflate = 8;
      return Vec3.m_82512_(this.m_58899_().m_5484_(this.getDirection(), inflate));
   }

   public Vec3 tossVelocity() {
      Vec3i dir = this.getDirection().m_122436_();
      return new Vec3((double)dir.m_123341_(), (double)dir.m_123342_(), (double)dir.m_123343_()).m_82490_(20.0);
   }

   public void fire() {
      if (this.shouldFire()) {
         GunAmmoBlockEntity ammo = this.ammo();
         if (ammo != null) {
            AbstractAutocannonProjectile proj = ammo.poll();
            if (proj != null) {
               Vec3 p = this.tossPosition();
               Vec3 v = this.tossVelocity();
               proj.setLifetime(80);
               proj.m_146884_(p);
               proj.m_6686_(v.m_7096_(), v.m_7098_(), v.m_7094_(), (float)v.m_82553_(), 0.5F);
               ShaojectileUtil.convertAndFire(proj, this.level());
               this.level().m_247517_(null, this.m_58899_(), CBCSoundEvents.FIRE_AUTOCANNON.getMainEvent(), SoundSource.BLOCKS);
            }
         }
      }
   }

   public void onRedstoneUpdate(int signal) {
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.SYNC_0});
      this.latestSignal = signal;
   }

   @Override
   public void setDeviceName(String name) {
      super.setName(name);
   }

   @Override
   public String deviceName() {
      return super.getName();
   }

   public void tickServer() {
      super.tickServer();
      this.fireWorker.tick();
   }

   public void refreshClientAmmo() {
      GunAmmoBlockEntity ammo = this.ammo();
      if (ammo == null) {
         this.curveData = IBulletChainRenderer.CurveData.EMPTY;
      } else {
         Vector3dc inDir = this.frontLocal();
         Vector3dc inLeft = this.leftLocal();
         Vector3dc in = this.getChainInOffset();
         Vector3dc outDir = ammo.frontLocal();
         Vector3dc outLeft = ammo.leftLocal();
         Vector3dc out = ValkyrienSkies.set(new Vector3d(), this.trackedAmmoOffset).add(ammo.getChainOutOffset());
         Vector3dc control_0 = this.trackedControlOffset_0 == BlockPos.f_121853_
            ? in.fma(2.0, inLeft, new Vector3d())
            : ValkyrienSkies.set(new Vector3d(), this.trackedControlOffset_0);
         Vector3dc control_1 = this.trackedControlOffset_1 == BlockPos.f_121853_
            ? out.fma(2.0, outLeft, new Vector3d())
            : ValkyrienSkies.set(new Vector3d(), this.trackedControlOffset_0);
         int segments = MathUtils.clamp((int)in.distance(out) * 25, 10, 80);
         this.curveData = IBulletChainRenderer.CurveData.bezier(in, inDir, control_0, control_1, out, outDir, segments, TaovPartialModels.AMMO_RACK);
      }
   }

   public void debug_norm() {
      for (int i = 0; i < this.curveData.points().size(); i++) {
         IBulletChainRenderer.PositionRotation pr = this.curveData.points().get(i);
         Vector3dc dir = pr.direction();
         Vector3dc norm = pr.normal();
         Vector3dc pos = pr.position();
         Vector3dc abs_pos = pos.add(this.positionModel(), new Vector3d());
         TaovClient.RENDERER.renderLine(abs_pos, abs_pos.fma(0.5, dir, new Vector3d()), 1.0, Color.RED.getRGB(), this.hashCode() + i);
         TaovClient.RENDERER.renderLine(abs_pos, abs_pos.fma(0.5, norm, new Vector3d()), 1.0, Color.GREEN.getRGB(), this.hashCode() - i);
      }
   }

   public void tickClient() {
      super.tickClient();
      this.refreshClientAmmo();
      this.tickClientAnimationData();
   }

   public IBulletChainRenderer.CurveData curveData() {
      return this.curveData;
   }

   public LerpedFloat getClientAnimatedAngle() {
      return this.clientAnimatedAngle;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   public BlockPos trackedFirstControlOffset() {
      return this.trackedControlOffset_0;
   }

   public void setTrackedFirstControlOffset(BlockPos trackedControlOffset_0) {
      this.trackedControlOffset_0 = trackedControlOffset_0;
      this.m_6596_();
   }

   public BlockPos trackedSecondControlOffset() {
      return this.trackedControlOffset_1;
   }

   public void setTrackedSecondControlOffset(BlockPos trackedControlOffset_1) {
      this.trackedControlOffset_1 = trackedControlOffset_1;
      this.m_6596_();
   }
}
