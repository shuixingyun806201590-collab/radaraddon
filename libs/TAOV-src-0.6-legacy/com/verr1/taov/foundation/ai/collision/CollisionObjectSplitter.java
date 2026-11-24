package com.verr1.taov.foundation.ai.collision;

import com.verr1.taov.workers.TimeCache;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;

public class CollisionObjectSplitter {
   public static Map<Long, CollisionObjectSplitter.SplitEntry> CACHE = new HashMap<>();

   public static List<CollisionObjectSplitter.CenterWithRadius> getSplits(ServerShip ship) {
      long shipId = ship.getId();
      CollisionObjectSplitter.SplitEntry entry = CACHE.computeIfAbsent(shipId, id -> new CollisionObjectSplitter.SplitEntry(ship));
      return entry.getAndUpdateIfExpired(ship);
   }

   public static List<CollisionObjectSplitter.CenterWithRadius> split(AABBic aabBi) {
      AABBi correct = new AABBi(aabBi).correctBounds();
      int dx = correct.maxX - correct.minX;
      int dy = correct.maxY - correct.minY;
      int dz = correct.maxZ - correct.minZ;
      int[] sorted = sort3(dx, dy, dz);
      Vector3dc axis = dx == sorted[2] ? new Vector3d(1.0, 0.0, 0.0) : (dy == sorted[2] ? new Vector3d(0.0, 1.0, 0.0) : new Vector3d(0.0, 0.0, 1.0));
      int max = sorted[2];
      int mid = sorted[1];
      int min = sorted[0];
      Vector3dc center = aabBi.center(new Vector3d());
      Vector3dc start = center.sub(axis.mul((double)max / 2.0, new Vector3d()), new Vector3d());
      int count = (int)Math.ceil((double)max / (double)mid);
      List<CollisionObjectSplitter.CenterWithRadius> result = new ArrayList<>();

      for (int i = 0; i < count; i++) {
         Vector3dc c = start.add(axis.mul((double)mid / 2.0 + (double)(i * mid), new Vector3d()), new Vector3d());
         double radius = Math.sqrt(Math.pow((double)mid / 2.0, 2.0) + Math.pow((double)min / 2.0, 2.0));
         result.add(new CollisionObjectSplitter.CenterWithRadius(c, radius));
      }

      return result;
   }

   private static int[] sort3(int x, int y, int z) {
      int[] arr = new int[]{x, y, z};
      Arrays.sort(arr);
      return arr;
   }

   public static int volume(AABBic aabBic) {
      return Math.abs((aabBic.maxX() - aabBic.minX()) * (aabBic.maxY() - aabBic.minY()) * (aabBic.maxZ() - aabBic.minZ()));
   }

   public static record CenterWithRadius(Vector3dc center, double radius) {
   }

   public static class SplitEntry {
      final List<CollisionObjectSplitter.CenterWithRadius> splits = new ArrayList<>();
      final AABBi lastestAABB = new AABBi();
      long timestamp;

      public void update(ServerShip ship) {
         AABBic aabbic = ship.getShipAABB();
         if (aabbic != null) {
            this.lastestAABB.set(aabbic);
            List<CollisionObjectSplitter.CenterWithRadius> newSplits = CollisionObjectSplitter.split(aabbic);
            if (!newSplits.equals(this.splits)) {
               this.splits.clear();
               this.splits.addAll(newSplits);
               this.timestamp = TimeCache.time();
            }
         }
      }

      public SplitEntry(ServerShip ship) {
         this.update(ship);
      }

      public boolean expired() {
         return TimeCache.time() - this.timestamp > 300000L;
      }

      public boolean changedTooMuch(@Nullable AABBic newAABB) {
         if (newAABB == null) {
            return true;
         } else {
            AABBi newAABBi = new AABBi(newAABB).correctBounds();
            int oldVolume = CollisionObjectSplitter.volume(this.lastestAABB);
            int newVolume = CollisionObjectSplitter.volume(newAABBi);
            double ratio = (double)Math.max(oldVolume, newVolume) / ((double)Math.min(oldVolume, newVolume) + 0.001);
            return ratio > 1.5;
         }
      }

      public List<CollisionObjectSplitter.CenterWithRadius> getAndUpdateIfExpired(ServerShip ship) {
         if (this.expired() || this.changedTooMuch(ship.getShipAABB())) {
            this.update(ship);
         }

         return this.splits;
      }
   }
}
