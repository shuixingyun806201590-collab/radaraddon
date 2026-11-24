package com.verr1.taov.unstable.management;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;

public interface AIYardAllocator {
   Vector3dc position(Long var1);

   Long allocate(AABBic var1);

   void free(Long var1);

   void clear();

   default CompoundTag serialize() {
      return new CompoundTag();
   }

   default void deserialize(CompoundTag tag) {
   }

   public static class Simple implements AIYardAllocator {
      public final Supplier<Vector3dc> position;
      private final Map<Long, Double> pointerToDistance = new HashMap<>();

      public Simple(Supplier<Vector3dc> position) {
         this.position = position;
      }

      @Override
      public Vector3dc position(Long pointer) {
         return this.position.get().fma(this.distance(pointer), AIControlUtils.randUnit3d(), new Vector3d());
      }

      private double distance(long pointer) {
         return this.pointerToDistance.getOrDefault(pointer, 10.0);
      }

      @Override
      public Long allocate(AABBic bounds) {
         double d = Math.pow(MathUtils.volume(bounds), 0.3333333333333333) + 5.0;
         long p = this.firstFreePointer();
         this.pointerToDistance.put(p, d);
         return p;
      }

      private long firstFreePointer() {
         long p = 1L;

         while (this.pointerToDistance.containsKey(p)) {
            p++;
         }

         return p;
      }

      @Override
      public void free(Long pointer) {
         this.pointerToDistance.remove(pointer);
      }

      @Override
      public void clear() {
         this.pointerToDistance.clear();
      }
   }
}
