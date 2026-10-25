package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintKey;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintSerializable;
import com.verr1.controlcraft.foundation.data.constraint.SavedConstraintObject;
import java.util.HashMap;
import java.util.Map.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public class ConstraintSavedData extends SavedData {
   private static final String DATA_NAME = "vscontrolcraft_constrains";
   public final HashMap<ConstraintKey, ConstraintSerializable> data = new HashMap<>();

   public static ConstraintSavedData create() {
      return new ConstraintSavedData();
   }

   private static ConstraintSavedData load(@NotNull CompoundTag tag) {
      ConstraintSavedData savedData = new ConstraintSavedData();
      CompoundTag savedTag = tag.m_128469_("data");
      int size = tag.m_128451_("size");
      ControlCraft.LOGGER.info("Loading {} constrains", size);

      for (int i = 0; i < size; i++) {
         try {
            SavedConstraintObject savedConstrain = SavedConstraintObject.deserialize(savedTag.m_128469_(String.valueOf(i)));
            savedData.data.put(savedConstrain.key(), savedConstrain.constrain());
         } catch (Exception var6) {
            ControlCraft.LOGGER.error("Failed to load ConstraintSavedData", var6);
         }
      }

      return savedData;
   }

   public void clear() {
      this.data.clear();
      this.m_77762_();
   }

   public static ConstraintSavedData load(MinecraftServer server) {
      return (ConstraintSavedData)server.m_129783_().m_8895_().m_164861_(ConstraintSavedData::load, ConstraintSavedData::create, "vscontrolcraft_constrains");
   }

   public void put(ConstraintKey key, VSConstraint constrain) {
      this.data.put(key, new ConstraintSerializable(constrain));
      this.m_77762_();
   }

   public void remove(ConstraintKey key) {
      this.data.remove(key);
      this.m_77762_();
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      CompoundTag savedTag = new CompoundTag();
      int saveCounter = 0;

      for (Entry<ConstraintKey, ConstraintSerializable> entry : this.data.entrySet()) {
         try {
            savedTag.m_128365_(String.valueOf(saveCounter), new SavedConstraintObject(entry.getKey(), entry.getValue()).serialize());
            saveCounter++;
         } catch (Exception var7) {
            ControlCraft.LOGGER.error("Failed to save ConstraintSavedData", var7);
         }
      }

      tag.m_128365_("data", savedTag);
      tag.m_128405_("size", this.data.size());
      ControlCraft.LOGGER.info("Saved {} constrains", this.data.size());
      return tag;
   }
}
