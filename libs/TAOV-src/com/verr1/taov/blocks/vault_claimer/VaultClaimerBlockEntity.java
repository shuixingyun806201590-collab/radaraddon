package com.verr1.taov.blocks.vault_claimer;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.util.TaovLootUtils;
import com.verr1.taov.util.TaovTradeUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Map.Entry;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

public class VaultClaimerBlockEntity extends TaovBlockEntityBase {
   protected String lootTable = "";
   protected int lootCount = 0;
   protected String team = "";
   protected final VariableTicker dropWorker = new VariableTicker(this::scheduleDrop);

   public VaultClaimerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::getLootCount, this::setLootCount, TaovNetKeys.LOOT_COUNT);
      this.registerString(this::getLootTable, this::setLootTable, TaovNetKeys.LOOT_TABLE);
      this.registerString(this::getTeam, this::setTeam, TaovNetKeys.TEAM);
   }

   public void tickServer() {
      super.tickServer();
      this.dropWorker.tick();
   }

   public void trySalvage() {
      if (!this.isOnShip()) {
         if (this.lootCount <= 0) {
            TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
            TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
            boolean dirty = false;
            if (vault != null) {
               if (vault.vault > 0) {
                  List<ItemStack> money = TaovTradeUtils.priceToEmerald(vault.vault);
                  Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
                  getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
                     TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, money);
                     vault.vault = 0;
                  });
                  dirty = true;
               }

               List<ItemStack> lootItems = vault.stacks;
               if (!lootItems.isEmpty()) {
                  Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
                  getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
                     TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, lootItems);
                     vault.stacks.clear();
                  });
                  dirty = true;
               }

               if (!vault.resources.isEmpty()) {
                  List<ItemStack> resourceItems = new ArrayList<>();

                  for (Entry<String, Integer> entry : vault.resources.entrySet()) {
                     resourceItems.addAll(TaovTradeUtils.registryNameToStacks(entry.getKey(), entry.getValue()));
                  }

                  Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
                  getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
                     TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, resourceItems);
                     vault.resources.clear();
                  });
                  dirty = true;
               }

               List<String> lootTables = new ArrayList<>(vault.loots.keySet());
               if (!lootTables.isEmpty()) {
                  String loot = lootTables.get(0);
                  this.lootTable = loot;
                  this.lootCount = vault.loots.get(loot);
                  vault.loots.remove(loot);
                  dirty = true;
               }

               if (dirty) {
                  vaultStorage.m_77762_();
               }
            }
         }
      }
   }

   public void restoreMoney(int count, ServerPlayer player) {
      if (!this.isOnShip()) {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
         TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
         if (vault != null) {
            int moneyInPack = TaovTradeUtils.countEmeraldsInPack(player.m_150109_());
            int exchange = Math.min(count, moneyInPack);
            if (TaovTradeUtils.consumeEmeraldsInPack(player, exchange)) {
               vault.vault += exchange;
               vaultStorage.m_77762_();
            }
         }
      }
   }

   public void extractMoney(int count, ServerPlayer player) {
      if (!this.isOnShip()) {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
         TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
         if (vault != null) {
            if (vault.vault > 0) {
               int extractedAmount = Math.min(vault.vault, count);
               List<ItemStack> money = TaovTradeUtils.priceToEmerald(extractedAmount);
               TaovTradeUtils.sendEmeraldToPlayer(money, player);
               vault.vault -= extractedAmount;
               vaultStorage.m_77762_();
            }
         }
      }
   }

   public void extracItem() {
      if (!this.isOnShip()) {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
         TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
         if (vault != null) {
            List<ItemStack> lootItems = vault.stacks;
            if (!lootItems.isEmpty()) {
               Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
               getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
                  TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, lootItems);
                  vault.stacks.clear();
               });
               vaultStorage.m_77762_();
            }
         }
      }
   }

   public void extractEmeraldCheque() {
      if (!this.isOnShip()) {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
         TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
         if (vault != null) {
            if (vault.vault > 0) {
               List<ItemStack> money = TaovTradeUtils.priceToEmerald(vault.vault);
               Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
               getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
                  TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, money);
                  vault.vault = 0;
               });
               vaultStorage.m_77762_();
            }
         }
      }
   }

   public void extractOres() {
      if (!this.isOnShip()) {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
         TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
         if (vault != null) {
            if (!vault.resources.isEmpty()) {
               List<ItemStack> resourceItems = new ArrayList<>();

               for (Entry<String, Integer> entry : vault.resources.entrySet()) {
                  resourceItems.addAll(TaovTradeUtils.registryNameToStacks(entry.getKey(), entry.getValue()));
               }

               Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
               getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing).ifPresent(target -> {
                  TaovLootUtils.addContentToInv(this.level(), this.f_58858_, target, resourceItems);
                  vault.resources.clear();
               });
               vaultStorage.m_77762_();
            }
         }
      }
   }

   public void extractLoot() {
      if (!this.isOnShip()) {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(this.level());
         TaovTeamVaultData vault = vaultStorage.getOrCreate(this.getTeam());
         if (vault != null) {
            List<String> lootTables = new ArrayList<>(vault.loots.keySet());
            if (!lootTables.isEmpty()) {
               String loot = lootTables.get(0);
               this.lootTable = loot;
               this.lootCount = vault.loots.get(loot);
               vault.loots.remove(loot);
               vaultStorage.m_77762_();
            }
         }
      }
   }

   public boolean hasChestBehind() {
      Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
      Optional<IItemHandler> handler = getTargetHandler(this.level(), this.m_58899_().m_121945_(facing.m_122424_()), facing);
      return handler.isPresent();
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

   public String getTeam() {
      return this.team;
   }

   public void setTeam(String team) {
      this.team = team;
   }
}
