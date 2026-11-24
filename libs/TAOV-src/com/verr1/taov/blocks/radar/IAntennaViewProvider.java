package com.verr1.taov.blocks.radar;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.radar_antenna.RotationViewAntenna;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface IAntennaViewProvider {
   IAntennaViewProvider.Factory EMPTY = $ -> new IAntennaViewProvider() {
         @Override
         public void updateInternal(IAntenna antenna) {
         }

         @Override
         public Vector3dc viewVector() {
            return new Vector3d();
         }

         @Override
         public void tick() {
         }

         @Override
         public boolean changed() {
            return false;
         }

         @Override
         public void unsetChange() {
         }

         @Override
         public CompoundTag writeChangesToNetwork() {
            return new CompoundTag();
         }

         @Override
         public void readChangesFromNetwork(CompoundTag nbt) {
         }

         @Override
         public CompoundTag writeAllToNetwork() {
            return new CompoundTag();
         }

         @Override
         public void readAllFromNetwork(CompoundTag nbt) {
         }

         @Override
         public CompoundTag serializeInternal() {
            return new CompoundTag();
         }

         @Override
         public String type() {
            return "empty";
         }
      };
   Serializer<IAntennaViewProvider> SER = SerializeUtils.of(IAntennaViewProvider::serialize, IAntennaViewProvider::deserialize);
   Map<String, IAntennaViewProvider.Factory> FACTORIES = new HashMap<>(Map.of("empty", EMPTY));

   void updateInternal(IAntenna var1);

   Vector3dc viewVector();

   void tick();

   boolean changed();

   void unsetChange();

   CompoundTag writeChangesToNetwork();

   void readChangesFromNetwork(CompoundTag var1);

   CompoundTag writeAllToNetwork();

   void readAllFromNetwork(CompoundTag var1);

   CompoundTag serializeInternal();

   String type();

   default CompoundTag serialize() {
      return CompoundTagBuilder.create().withString("ty", this.type()).withCompound("ant", this.serializeInternal()).build();
   }

   static IAntennaViewProvider deserialize(CompoundTag tag) {
      String type = tag.m_128461_("ty");
      return Optional.ofNullable(FACTORIES.get(type)).map(f -> f.create(tag.m_128469_("ant"))).orElse(null);
   }

   static void register(String type, IAntennaViewProvider.Factory factory) {
      if (FACTORIES.containsKey(type)) {
         throw new IllegalArgumentException("Antenna view provider type already registered: " + type);
      } else {
         FACTORIES.put(type, factory);
      }
   }

   static void register() {
      register("rotation", RotationViewAntenna::deserializeInternal);
   }

   @FunctionalInterface
   public interface Factory {
      IAntennaViewProvider create(CompoundTag var1);

      default IAntennaViewProvider get() {
         return this.create(new CompoundTag());
      }
   }
}
