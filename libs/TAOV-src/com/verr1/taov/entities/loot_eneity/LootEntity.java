package com.verr1.taov.entities.loot_eneity;

import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.index.TaovItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.ItemStackHandler;

public class LootEntity extends Entity {
   private ItemStackHandler inventory = new ItemStackHandler(9);
   private int lootCount = 0;
   protected String lootTable = "";
   protected ItemStack displayStack = new ItemStack(TaovItems.JEWELRY_TRADE_STOCK);
   private int lifetime;
   private AIVehicleBlackboard aiBlackboard = AIVehicleBlackboard.getDefault();

   public LootEntity(EntityType<?> entityType, Level level) {
      super(entityType, level);
      this.lifetime = 6000;
   }

   protected void m_8097_() {
   }

   public void m_8119_() {
      super.m_8119_();
      this.lifetime--;
      if (this.lifetime <= 0) {
         this.m_146870_();
      }

      Vec3 v = this.m_20184_();
      if (!this.m_20068_()) {
         v = v.m_82520_(0.0, -0.04, 0.0);
      }

      if (this.m_20072_()) {
         v = v.m_82520_(0.0, 0.06, 0.0);
         v = v.m_82542_(0.8, 0.8, 0.8);
      }

      this.m_20256_(v);
      this.m_6478_(MoverType.SELF, this.m_20184_());
      double dragXZ = 0.98;
      double dragY = 0.98;
      if (this.m_20096_()) {
         BlockPos below = this.m_20099_();
         float friction = this.m_9236_().m_8055_(below).getFriction(this.m_9236_(), below, this);
         dragXZ = (double)friction * 0.98;
      }

      Vec3 after = this.m_20184_();
      this.m_20334_(after.f_82479_ * dragXZ, after.f_82480_ * dragY, after.f_82481_ * dragXZ);
   }

   protected void m_7378_(CompoundTag tag) {
      if (tag.m_128441_("Inventory")) {
         this.inventory.deserializeNBT(tag.m_128469_("Inventory"));
      }

      this.lootCount = tag.m_128451_("LootCount");
      this.lootTable = tag.m_128461_("LootTable");
      this.aiBlackboard = (AIVehicleBlackboard)AIVehicleBlackboard.SER.deserialize(tag.m_128469_("aiBlackboard"));
   }

   protected void m_7380_(CompoundTag tag) {
      tag.m_128365_("Inventory", this.inventory.serializeNBT());
      tag.m_128405_("LootCount", this.lootCount);
      if (this.lootTable != null) {
         tag.m_128359_("LootTable", this.lootTable.toString());
      }

      tag.m_128365_("aiBlackboard", AIVehicleBlackboard.SER.serialize(this.aiBlackboard));
   }

   public void initializeContent(ItemStackHandler inventory, int lootCount, String lootTable, AIVehicleBlackboard aiBlackboard) {
      this.inventory = inventory;
      this.lootCount = lootCount;
      this.lootTable = lootTable;
      this.aiBlackboard = aiBlackboard;
   }

   public ItemStackHandler getLootInventory() {
      return this.inventory;
   }

   public List<ItemStack> extractLootItems() {
      List<ItemStack> out = new ArrayList<>();

      for (int i = 0; i < this.inventory.getSlots(); i++) {
         if (!this.inventory.getStackInSlot(i).m_41619_()) {
            out.add(this.inventory.getStackInSlot(i));
         }
      }

      this.clearInventory();
      return out;
   }

   public boolean m_6087_() {
      return true;
   }

   public void clearInventory() {
      this.inventory = new ItemStackHandler(9);
   }

   public boolean eat() {
      if (this.lootCount < 0) {
         return false;
      } else {
         this.lootCount--;
         return true;
      }
   }

   public AIVehicleBlackboard getAIBlackboard() {
      return this.aiBlackboard;
   }

   public ItemStack getDisplayStack() {
      return this.displayStack;
   }

   public String getLootTable() {
      return this.lootTable.toString();
   }

   public int getLootCount() {
      return this.lootCount;
   }
}
