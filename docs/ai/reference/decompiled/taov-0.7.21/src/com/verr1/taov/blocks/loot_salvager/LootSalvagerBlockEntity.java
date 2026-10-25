package com.verr1.taov.blocks.loot_salvager;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.entities.loot_eneity.LootEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.util.TaovLootUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class LootSalvagerBlockEntity extends TaovBlockEntityBase {
   protected String lootTable = "";
   protected int lootCount = 0;
   protected final VariableTicker dropWorker = new VariableTicker(this::scheduleDrop);

   public LootSalvagerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::getLootCount, this::setLootCount, TaovNetKeys.LOOT_COUNT);
      this.registerString(this::getLootTable, this::setLootTable, TaovNetKeys.LOOT_TABLE);
   }

   public void tickServer() {
      super.tickServer();
      this.dropWorker.tick();
   }

   public void trySalvage() {
      if (this.isOnShip()) {
         if (this.lootCount <= 0) {
            Ship s = this.getShipOn();
            if (s != null) {
               Vector3dc selfPosDc = this.position();
               Vec3 selfPos = new Vec3(selfPosDc.x(), selfPosDc.y(), selfPosDc.z());
               AABB box = AABB.m_165882_(selfPos, 64.0, 10.0, 64.0);
               List<LootEntity> loots = this.level().m_45976_(LootEntity.class, box);
               if (!loots.isEmpty()) {
                  LootEntity lootEntity = loots.get(0);
                  List<ItemStack> lootItems = lootEntity.extractLootItems();
                  if (!lootItems.isEmpty()) {
                     Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
                     getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing)
                        .ifPresent(target -> TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, lootItems));
                  }

                  this.lootTable = lootEntity.getLootTable();
                  this.lootCount = lootEntity.getLootCount();
                  AIVehicleBlackboard vehicleData = lootEntity.getAIBlackboard();
                  TaovTeamShipsData shipData = TaovTeamShipsStorage.get(this.level()).get(this.readSelf().ID());
                  if (shipData != null) {
                     TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(this.level()).getOrCreate(shipData.teamId);
                     if (playerData.allied) {
                        TaovFactionData faction = TaovFactionStorage.get(this.level()).get(playerData.allyFactionId);
                        if (faction != null && vehicleData != null) {
                           if (vehicleData.hasBelonging) {
                              this.lootCount = (int)((double)this.lootCount * faction.factionPreference.factionLootModifier());
                           } else {
                              this.lootCount = (int)((double)this.lootCount * faction.factionPreference.pirateLootModifier());
                           }
                        }
                     }
                  }

                  this.f_58857_.m_5594_(null, lootEntity.m_20183_(), SoundEvents.f_11725_, SoundSource.BLOCKS, 3.0F, 0.7F);
                  lootEntity.m_146870_();
               }
            }
         }
      }
   }

   public static Optional<IItemHandler> getTargetHandler(ServerLevel level, BlockPos targetPos, @Nullable Direction side) {
      BlockEntity be = level.m_7702_(targetPos);
      return be == null ? Optional.empty() : be.getCapability(ForgeCapabilities.ITEM_HANDLER, side).resolve();
   }

   public void scheduleDrop(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(15);
      if (this.lootCount > 0) {
         Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
         getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
            TaovLootUtils.rollIntoHandler(this.level(), ResourceLocation.m_135820_(this.lootTable), this.f_58858_, target);
            this.lootCount--;
         });
      }
   }

   @Override
   public void lazyTickServer() {
   }

   public int getLootCount() {
      return this.lootCount;
   }

   public void setLootCount(int count) {
      this.lootCount = count;
   }

   public String getLootTable() {
      return this.lootTable;
   }

   public void setLootTable(String table) {
      this.lootTable = table;
   }
}
