package com.verr1.taov.blocks.naval_canteen;

import com.simibubi.create.foundation.item.ItemHelper;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.IWorkPos;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.joml.primitives.AABBdc;

public class NavalCanteenBlockEntity extends TaovBlockEntityBase implements IWorkPos {
   private final VariableTicker feedWorker = new VariableTicker(this::scheduleFeed);
   public List<BlockPos> workerPos = new ArrayList<>();

   public NavalCanteenBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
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
                  if (!crew.crewProperties.profession.equals(CrewProfession.CHIEF)) {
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
               List<BaseCrewNpc> crewsOnShip = this.level()
                  .m_45976_(BaseCrewNpc.class, new AABB(selfBox.minX(), selfBox.minY(), selfBox.minZ(), selfBox.maxX(), selfBox.maxY(), selfBox.maxZ()));
               Optional<IItemHandler> invOpt = this.getAdjacentInventory();
               if (!invOpt.isEmpty()) {
                  workerLevel /= workers;
                  double multiplier = (double)workerLevel * 0.005;
                  IItemHandler inv = invOpt.get();
                  crewsOnShip.forEach(crewx -> {
                     if (crewx.crewProperties.saturation < 80.0) {
                        ItemStack extracted = ItemHelper.extract(inv, ItemStack::m_41614_, 1, false);
                        crewx.feed(extracted, multiplier);
                     }
                  });
                  int cooldown = Math.max(Math.max(crewsOnShip.size(), 1) * 250 / workers, 200);
                  callback.setCooldownTicks(cooldown);
               }
            }
         }
      }
   }

   public Optional<IItemHandler> getAdjacentInventory() {
      List<IItemHandler> handlers = new ArrayList<>();

      for (Direction direction : Direction.values()) {
         BlockPos neighbor = this.m_58899_().m_121945_(direction);
         BlockEntity be = this.level().m_7702_(neighbor);
         if (be != null) {
            be.getCapability(ForgeCapabilities.ITEM_HANDLER, direction.m_122424_()).resolve().ifPresent(handlers::add);
         }
      }

      return handlers.isEmpty() ? Optional.empty() : Optional.of(handlers.get(0));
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
