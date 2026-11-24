package com.verr1.taov.blocks.cannon_companion;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.simibubi.create.foundation.utility.animation.LerpedFloat.Chaser;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.mixinduck.IPitchOrientedAccess;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

public class CannonCompanionBlockEntity extends TaovBlockEntityBase {
   protected CannonCompanionContraptionEntity cannonCompanion;
   protected LerpedFloat clientAnimatedAngle = LerpedFloat.angular();
   protected double angle = 0.0;
   private int clientContraptionId = 0;
   public List<BlockPos> mountPos = new ArrayList<>();

   public CannonCompanionBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::clientContraptionId, this::setClientContraptionId, SerializeUtils.INT, TaovNetKeys.CONTRAPTION_ID);
      this.registerSynchronizable(this::angle, this::setAngle, SerializeUtils.DOUBLE, TaovNetKeys.SYNC_0);
      this.registerSynchronizable(this::getMountPos, this::setMountPos, SerializeUtils.ofList(SerializeUtils.BLOCK_POS), TaovNetKeys.MOUNT_POS);
   }

   public double angle() {
      return this.angle;
   }

   public void setAngle(double angle) {
      this.angle = angle;
   }

   public boolean isAssembled() {
      return this.cannonCompanion != null;
   }

   public int clientContraptionId() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         return this.cannonCompanion == null ? -1 : this.cannonCompanion.m_19879_();
      } else {
         return this.clientContraptionId;
      }
   }

   public void setClientContraptionId(int clientContraptionId) {
      if (clientContraptionId != this.clientContraptionId) {
         this.clientContraptionId = clientContraptionId;
         if (this.f_58857_ != null
            && this.f_58857_.f_46443_
            && this.f_58857_.m_6815_(clientContraptionId) instanceof CannonCompanionContraptionEntity cannonComp) {
            this.cannonCompanion = cannonComp;
            this.clientAnimatedAngle.setValue(this.angle);
         }
      }
   }

   public void assemble() {
      if (!this.isAssembled()) {
         if (this.f_58857_ != null) {
            Direction direction = this.getDirection();
            Direction left = this.leftDirection();
            BearingContraption cannonContraption = new BearingContraption(false, this.getDirection());
            BlockPos assemblePosition = this.f_58858_;
            if (this.mountPos.size() <= 1) {
               assemblePosition = assemblePosition.m_121945_(left);
            }

            try {
               if (!cannonContraption.assemble(this.f_58857_, assemblePosition)) {
                  return;
               }
            } catch (AssemblyException var6) {
               TaovMod.LOGGER.info(var6.toString());
               this.sendData();
               return;
            }

            cannonContraption.removeBlocksFromWorld(this.f_58857_, BlockPos.f_121853_);
            this.cannonCompanion = CannonCompanionContraptionEntity.create(this.f_58857_, this, cannonContraption);
            if (this.mountPos.size() > 1) {
               this.cannonCompanion.setMultiTurret(true);
            }

            BlockPos anchor = this.f_58858_;
            anchor = anchor.m_121945_(direction);
            this.cannonCompanion.m_6034_((double)anchor.m_123341_(), (double)anchor.m_123342_(), (double)anchor.m_123343_());
            this.cannonCompanion.setAngleDirection(direction);
            this.cannonCompanion.setLeftDirection(left);
            this.f_58857_.m_7967_(this.cannonCompanion);
            AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(this.f_58857_, this.f_58858_);
            this.queueUpdate(new NetworkKey[]{TaovNetKeys.CONTRAPTION_ID});
            this.sendData();
         }
      }
   }

   public void disassemble() {
      if (this.isAssembled()) {
         this.cannonCompanion.disassemble();
         AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(this.f_58857_, this.f_58858_);
         this.cannonCompanion = null;
         this.queueUpdate(new NetworkKey[]{TaovNetKeys.CONTRAPTION_ID});
         this.sendData();
      }
   }

   public void tickServer() {
      super.tickServer();
      this.tickServerController();
   }

   public void tickClient() {
      super.tickClient();
      this.tickClientController();
      this.tickAnimationData();
   }

   public void tickCommon() {
      super.tickCommon();
      this.applyRotation();
   }

   private void tickServerController() {
      BlockPos cannonMountPosition = this.m_58899_().m_121945_(this.leftDirection());
      BlockEntityGetter.getLevelBlockEntityAt(this.level(), cannonMountPosition, ICannonAccess.class).ifPresent(be -> {
         if (be.taov$isAssembled() && !this.isAssembled()) {
            this.assemble();
         }

         if (!be.taov$isAssembled() && this.isAssembled()) {
            this.disassemble();
         }
      });
   }

   private void tickClientController() {
      if (this.f_58857_ != null) {
         BlockPos cannonMountPosition = this.m_58899_().m_121945_(this.leftDirection());
         BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, cannonMountPosition, ICannonAccess.class).ifPresent(be -> {
            PitchOrientedContraptionEntity po = be.taov$getContraption();
            if (this.cannonCompanion != null && po != null) {
               this.cannonCompanion.setYawOffset(po.getYawOffset());
               if (this.mountPos.size() > 1) {
                  for (BlockPos pos : this.mountPos) {
                     BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, pos, ICannonAccess.class).ifPresent(mount -> {
                        if (mount.taov$getContraption() instanceof IPitchOrientedAccess access) {
                           float dx = (float)(this.f_58858_.m_123341_() - pos.m_123341_());
                           float dz = (float)(this.f_58858_.m_123343_() - pos.m_123343_());
                           access.taov$setPivotOffset(dx, dz);
                        }
                     });
                  }
               }
            }

            this.setAngle((double)(-be.taov$getYaw()));
         });
      }
   }

   private void tickAnimationData() {
      this.clientAnimatedAngle.chase(this.angle, 0.8, Chaser.EXP);
      this.clientAnimatedAngle.tickChaser();
   }

   public boolean isAttachedTo(AbstractContraptionEntity contraption) {
      return contraption == this.cannonCompanion;
   }

   public void setMountOnPlace() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         List<BlockPos> found = new ArrayList<>();
         Set<BlockPos> visited = new HashSet<>();
         Queue<BlockPos> queue = new ArrayDeque<>();
         visited.add(this.f_58858_);

         for (Direction dir : Direction.values()) {
            BlockPos neighbor = this.f_58858_.m_121945_(dir);
            if (visited.add(neighbor) && this.f_58857_.m_7702_(neighbor) instanceof ICannonAccess) {
               found.add(neighbor);
               queue.add(neighbor);
            }
         }

         while (!queue.isEmpty() && found.size() < 12) {
            BlockPos current = queue.poll();

            for (Direction dirx : Direction.values()) {
               BlockPos neighbor = current.m_121945_(dirx);
               if (visited.add(neighbor) && this.f_58857_.m_7702_(neighbor) instanceof ICannonAccess) {
                  found.add(neighbor);
                  queue.add(neighbor);
               }
            }
         }

         this.mountPos = found;
         this.m_6596_();
         this.sendData();
      }
   }

   public void attach(CannonCompanionContraptionEntity contraption) {
      BlockState blockState = this.m_58900_();
      if (contraption.getContraption() instanceof BearingContraption) {
         if (blockState.m_61138_(BearingBlock.FACING)) {
            this.cannonCompanion = contraption;
            this.m_6596_();
            if (this.mountPos.size() > 1) {
               this.cannonCompanion.setMultiTurret(true);
            }

            BlockPos anchor = this.f_58858_;
            anchor = anchor.m_121945_((Direction)blockState.m_61143_(BearingBlock.FACING));
            this.cannonCompanion.m_6034_((double)anchor.m_123341_(), (double)anchor.m_123342_(), (double)anchor.m_123343_());
            if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
               this.sendData();
            }
         }
      }
   }

   public void remove() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.disassemble();
      }

      super.remove();
   }

   protected void applyRotation() {
      if (this.f_58857_ != null) {
         if (this.cannonCompanion != null) {
            float wingAngle = this.f_58857_.f_46443_ ? this.clientAnimatedAngle.getValue() : (float)this.angle;
            this.cannonCompanion.setAngle(wingAngle);
            this.cannonCompanion.setAngleDirection(this.getDirection());
         }
      }
   }

   public List<BlockPos> getMountPos() {
      return this.mountPos.stream().map(p -> p.m_121996_(this.f_58858_)).toList();
   }

   public void setMountPos(List<BlockPos> relMountPos) {
      this.mountPos = relMountPos.stream().<BlockPos>map(this.f_58858_::m_121955_).toList();
   }
}
