package com.verr1.taov.blocks.ship_hospital;

import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.IWorkPos;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.primitives.AABBdc;

public class ShipHospitalBlockEntity extends TaovBlockEntityBase implements IWorkPos {
   private final VariableTicker feedWorker = new VariableTicker(this::scheduleFeed);
   public List<BlockPos> workerPos = new ArrayList<>();

   public ShipHospitalBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::getWorkPos, this::setWorkPos, SerializeUtils.ofList(SerializeUtils.BLOCK_POS), TaovNetKeys.WORKPOS_LIST);
   }

   public void scheduleFeed(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(300);
      if (this.isOnShip()) {
         int workers = 0;
         int workerLevel = 0;
         BlockPos selfPos = this.m_58899_();

         for (BlockPos pos : this.workerPos) {
            if (selfPos.m_123333_(pos) <= 64) {
               AABB box = this.getAABBofPos(pos);
               List<BaseCrewNpc> crews = this.level().m_45976_(BaseCrewNpc.class, box);
               if (!crews.isEmpty()) {
                  BaseCrewNpc crew = crews.get(0);
                  if (!crew.crewProperties.profession.equals(CrewProfession.DOCTOR)) {
                     continue;
                  }

                  if (!crew.isWorking) {
                     crew.isWorking = true;
                     crew.workPos = pos;
                  }

                  if (!pos.equals(crew.workPos)) {
                     continue;
                  }

                  workers++;
                  workerLevel += (int)TaovCrewUtils.getEvaluatedWorkLevel(crew.crewProperties);
               }

               if (workers >= 2) {
                  break;
               }
            }
         }

         if (workers > 0) {
            AABBdc selfBox = this.aabb();
            if (selfBox != null) {
               AABB selfBoxAb = new AABB(selfBox.minX(), selfBox.minY(), selfBox.minZ(), selfBox.maxX(), selfBox.maxY(), selfBox.maxZ());
               List<BaseCrewNpc> crewsOnShip = this.level().m_45976_(BaseCrewNpc.class, selfBoxAb);
               workerLevel /= workers;
               double multiplier = (double)workerLevel * 0.008;
               crewsOnShip.forEach(crewx -> {
                  CrewProperties property = crewx.crewProperties;
                  if (!property.profession.equals(CrewProfession.DOCTOR)) {
                     if (this.m_58899_().m_123333_(crewx.workPos) <= 128 && this.m_58899_().m_123333_(crewx.bedPos) <= 128) {
                        if (crewx.m_21223_() < 20.0F && crewx.m_20089_() != Pose.SLEEPING) {
                           if (TaovCrewUtils.isAvailableBed(this.f_58857_, crewx.bedPos)) {
                              crewx.sleepOnBed(this.f_58857_, crewx.bedPos);
                              crewx.isWorking = false;
                           }
                        } else if (crewx.m_20089_() == Pose.SLEEPING) {
                           crewx.m_5634_((float)(multiplier * 10.0));
                           if (crewx.m_21223_() > crewx.m_21233_() - 5.0F) {
                              crewx.getUp(this.f_58857_);
                              crewx.isWorking = true;
                              if (this.level().m_8055_(crewx.workPos).m_60734_() instanceof SeatBlock) {
                                 List<BaseCrewNpc> crewAtSeat = this.level().m_45976_(BaseCrewNpc.class, this.getAABBofPos(crewx.workPos));
                                 if (crewAtSeat.isEmpty()) {
                                    SeatBlock.sitDown(this.f_58857_, crewx.workPos, crewx);
                                 }
                              }
                           }
                        }
                     }
                  }
               });
               if (workerLevel > 30) {
                  List<ServerPlayer> players = this.level().m_45976_(ServerPlayer.class, selfBoxAb);
                  players.forEach(p -> {
                     MobEffectInstance effect = new MobEffectInstance(MobEffects.f_19616_, 1000, 6, false, false, true);
                     p.m_7292_(effect);
                     p.m_5634_((float)(multiplier * 50.0));
                  });
               }

               int cooldown = Math.max(Math.max(crewsOnShip.size(), 1) * 250 / workers, 200);
               callback.setCooldownTicks(cooldown);
            }
         }
      }
   }

   public void tickServer() {
      super.tickServer();
      this.feedWorker.tick();
   }

   public List<BlockPos> getWorkPos() {
      return this.workerPos;
   }

   public void setWorkPos(List<BlockPos> workPos) {
      this.workerPos = workPos;
   }

   @Override
   public List<BlockPos> getAllWorkPos() {
      return this.getWorkPos();
   }

   @Override
   public void setAllWorkPos(List<BlockPos> allWorkPos) {
      this.workerPos = allWorkPos;
   }
}
