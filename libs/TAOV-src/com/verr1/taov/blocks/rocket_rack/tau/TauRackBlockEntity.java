package com.verr1.taov.blocks.rocket_rack.tau;

import com.cainiao1053.cbcmoreshells.index.CBCMSSoundEvents;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.rocket_rack.SingleTossRocketRackBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.TauPlant;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class TauRackBlockEntity extends SingleTossRocketRackBlockEntity {
   private final TauInventory inventory = new TauInventory(this);
   private BlockPos linkedSeatOffset = BlockPos.f_121853_;
   private ViewProvider cachedViewProvider = null;
   private Vector3dc serverView = new Vector3d(0.0, 0.0, 1.0);
   private final TauPlant plant = new TauPlant(this);
   private TauProjectile latestTossed = null;

   public TauRackBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizeOnly(this::itemTag, this::loadItemTag, SerializeUtils.UNIT, TaovNetKeys.ROCKET_INVENTORY);
      this.registerSaveLoad(this::linkOffset, this::link, SerializeUtils.BLOCK_POS, TaovNetKeys.SYNC_0);
   }

   @Nullable
   protected ViewProvider linkedEntityOrCamera() {
      BlockPos seatPosition = this.m_58899_().m_121955_(this.linkedSeatOffset);
      List<SeatEntity> seats = this.level().m_45976_(SeatEntity.class, new AABB(seatPosition));
      if (seats.isEmpty()) {
         return this.linkedCamera();
      } else {
         SeatEntity seat = seats.get(0);
         List<Entity> entities = seat.m_20197_();
         return entities.isEmpty() ? this.linkedCamera() : ViewProvider.ofEntity(entities.get(0));
      }
   }

   @Nullable
   protected ViewProvider linkedCamera() {
      BlockPos camPosition = this.m_58899_().m_121955_(this.linkedSeatOffset);
      CameraBlockEntity cbe = (CameraBlockEntity)BlockEntityGetter.getLevelBlockEntityAt(this.level(), camPosition, CameraBlockEntity.class).orElse(null);
      return cbe == null ? null : ViewProvider.ofCamera(cbe);
   }

   public Vector3dc getViewVector() {
      return this.serverView;
   }

   private Vector3dc getLatestViewVector() {
      return (Vector3dc)(this.cachedViewProvider == null ? this.front() : this.cachedViewProvider.getViewVector());
   }

   public void updateViewVector() {
      this.serverView = this.getLatestViewVector();
   }

   public Vector3dc getViewPosition() {
      Vector3dc center = ValkyrienSkies.toJOML(Vec3.m_82512_(this.m_58899_()));
      Ship s = VSGameUtilsKt.getShipManagingPos(this.f_58857_, this.m_58899_());
      return (Vector3dc)(s == null ? center : s.getTransform().getShipToWorld().transformPosition(center, new Vector3d()));
   }

   public boolean hasAliveProjectile() {
      return this.latestTossed != null;
   }

   @Override
   protected int getCooldown() {
      return 200;
   }

   protected void readExtra(CompoundTag compound) {
      CompoundTag tag = compound.m_128469_("location");
      if (!tag.m_128456_()) {
         BlockPos seatPosition = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag);
         this.link(seatPosition.m_121996_(this.m_58899_()));
      }
   }

   public void updateEntity() {
      this.cachedViewProvider = this.linkedEntityOrCamera();
   }

   public void link(BlockPos offset) {
      this.linkedSeatOffset = offset;
   }

   public BlockPos linkOffset() {
      return this.linkedSeatOffset;
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.updateViewVector();
   }

   @NotNull
   public TauPlant plant() {
      return this.plant;
   }

   @Override
   public void tryToss() {
      if (this.latestTossed != null && !this.latestTossed.m_213877_()) {
         this.latestTossed.detonateManual();
         this.latestTossed = null;
      } else {
         super.tryToss();
      }
   }

   @Override
   public boolean toss() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         TauProjectile proj = this.inventory.pollAndToss((ServerLevel)this.f_58857_);
         this.latestTossed = proj;
         if (proj == null) {
            return false;
         } else {
            Vec3 p = this.tossPosition();
            Vec3 v = this.tossVelocity();
            proj.m_146884_(p);
            proj.m_6686_(v.m_7096_(), v.m_7098_(), v.m_7094_(), (float)v.m_82553_(), 0.0F);
            proj.m_146915_(true);
            this.f_58857_.m_7967_(proj);
            this.f_58857_.m_247517_(null, this.m_58899_(), CBCMSSoundEvents.ROCKET_LAUNCH.getMainEvent(), SoundSource.BLOCKS);
            return true;
         }
      } else {
         return false;
      }
   }

   public Optional<ViewProvider> controller() {
      return Optional.ofNullable(this.cachedViewProvider);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.updateEntity();
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   public void sendItemUpdate() {
      this.m_6596_();
      this.syncForNear(true, new NetworkKey[]{TaovNetKeys.ROCKET_INVENTORY});
   }

   @Override
   public ItemStack renderedStack() {
      return this.inventory.loaded();
   }

   public CompoundTag itemTag() {
      return this.inventory.serialize();
   }

   public void loadItemTag(CompoundTag tag) {
      this.inventory.deserialize(tag);
   }
}
