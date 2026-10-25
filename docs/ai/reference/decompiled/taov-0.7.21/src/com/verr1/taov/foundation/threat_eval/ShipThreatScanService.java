package com.verr1.taov.foundation.threat_eval;

import com.verr1.taov.unstable.AIServer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ShipThreatScanService {
   private static final int BLOCKS_PER_TICK = 256;
   private static final int BLOCKS_PER_JOB_SLICE = 128;
   private final Map<Long, ShipThreatScanService.ThreatScanJob> jobs = new HashMap<>();
   private final ArrayDeque<Long> queue = new ArrayDeque<>();

   public void clear() {
      this.jobs.clear();
      this.queue.clear();
   }

   public void onLevelUnload(ServerLevel level) {
      if (level != null) {
         Iterator<Entry<Long, ShipThreatScanService.ThreatScanJob>> iterator = this.jobs.entrySet().iterator();

         while (iterator.hasNext()) {
            Entry<Long, ShipThreatScanService.ThreatScanJob> entry = iterator.next();
            if (entry.getValue().levelKey().equals(level.m_46472_())) {
               ShipThreatAttachment attachment = this.resolveAttachment(entry.getKey());
               if (attachment != null) {
                  attachment.cancelScan();
               }

               this.queue.remove(entry.getKey());
               iterator.remove();
            }
         }
      }
   }

   public boolean requestScan(ServerShip ship) {
      if (ship == null) {
         return false;
      } else {
         long shipId = ship.getId();
         if (this.jobs.containsKey(shipId)) {
            return false;
         } else {
            ShipThreatAttachment attachment = ShipThreatAttachment.getOrCreate(ship);
            if (!attachment.tryQueueScan()) {
               return false;
            } else {
               ShipThreatScanService.ThreatScanJob job = ShipThreatScanService.ThreatScanJob.create(ship, attachment.revision());
               this.jobs.put(shipId, job);
               this.queue.addLast(shipId);
               return true;
            }
         }
      }
   }

   public void tick() {
      if (!this.queue.isEmpty()) {
         MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
         if (server == null) {
            this.clear();
         } else {
            int budget = 256;
            int rounds = this.queue.size();

            while (budget > 0 && rounds-- > 0 && !this.queue.isEmpty()) {
               long shipId = this.queue.pollFirst();
               ShipThreatScanService.ThreatScanJob job = this.jobs.get(shipId);
               if (job != null) {
                  ShipThreatAttachment attachment = this.resolveAttachment(shipId);
                  if (attachment == null) {
                     this.jobs.remove(shipId);
                  } else {
                     attachment.beginScan();
                     int processed = job.scan(server, Math.min(128, budget));
                     budget -= processed;
                     if (!job.isComplete()) {
                        this.queue.addLast(shipId);
                     } else {
                        this.jobs.remove(shipId);
                        boolean accepted = attachment.finishScan(job.snapshot(), job.baseRevision(), job.lastGameTime());
                        if (!accepted && attachment.isDirty()) {
                           ServerShip ship = this.resolveShip(shipId);
                           if (ship != null) {
                              this.requestScan(ship);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @Nullable
   private ShipThreatAttachment resolveAttachment(long shipId) {
      ServerShip ship = this.resolveShip(shipId);
      return ship == null ? null : ShipThreatAttachment.get(ship);
   }

   @Nullable
   private ServerShip resolveShip(long shipId) {
      return AIServer.MANAGER.getShipOf(shipId).orElse(null);
   }

   private static final class ThreatScanJob {
      private final ResourceKey<Level> levelKey;
      private final long baseRevision;
      private final int minX;
      private final int minY;
      private final int minZ;
      private final int maxX;
      private final int maxY;
      private final int maxZ;
      private int cursorX;
      private int cursorY;
      private int cursorZ;
      private boolean complete = false;
      private long lastGameTime = -1L;
      private final ShipThreatSnapshot snapshot = new ShipThreatSnapshot();

      private ThreatScanJob(ResourceKey<Level> levelKey, long baseRevision, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
         this.levelKey = levelKey;
         this.baseRevision = baseRevision;
         this.minX = minX;
         this.minY = minY;
         this.minZ = minZ;
         this.maxX = maxX;
         this.maxY = maxY;
         this.maxZ = maxZ;
         this.cursorX = minX;
         this.cursorY = minY;
         this.cursorZ = minZ;
      }

      public static ShipThreatScanService.ThreatScanJob create(ServerShip ship, long baseRevision) {
         AABBic bounds = ship.getShipAABB();
         ResourceKey<Level> levelKey = VSGameUtilsKt.getResourceKey(ship.getChunkClaimDimension());
         if (bounds == null) {
            ShipThreatScanService.ThreatScanJob empty = new ShipThreatScanService.ThreatScanJob(levelKey, baseRevision, 0, 0, 0, -1, -1, -1);
            empty.complete = true;
            return empty;
         } else {
            return new ShipThreatScanService.ThreatScanJob(
               levelKey, baseRevision, bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ()
            );
         }
      }

      public int scan(MinecraftServer server, int budget) {
         if (!this.complete && budget > 0) {
            ServerLevel level = server.m_129880_(this.levelKey);
            if (level == null) {
               this.complete = true;
               return 0;
            } else {
               MutableBlockPos cursor = new MutableBlockPos();
               int processed = 0;

               while (processed < budget && !this.complete) {
                  cursor.m_122178_(this.cursorX, this.cursorY, this.cursorZ);
                  ThreatEntry entry = ShipThreatClassifier.classify(level.m_8055_(cursor), cursor);
                  if (entry != null) {
                     this.snapshot.put(entry);
                  }

                  processed++;
                  this.lastGameTime = level.m_46467_();
                  this.advance();
               }

               return processed;
            }
         } else {
            return 0;
         }
      }

      public boolean isComplete() {
         return this.complete;
      }

      public ShipThreatSnapshot snapshot() {
         return this.snapshot;
      }

      public long baseRevision() {
         return this.baseRevision;
      }

      public long lastGameTime() {
         return this.lastGameTime;
      }

      public ResourceKey<Level> levelKey() {
         return this.levelKey;
      }

      private void advance() {
         if (this.cursorX < this.maxX) {
            this.cursorX++;
         } else {
            this.cursorX = this.minX;
            if (this.cursorY < this.maxY) {
               this.cursorY++;
            } else {
               this.cursorY = this.minY;
               if (this.cursorZ < this.maxZ) {
                  this.cursorZ++;
               } else {
                  this.complete = true;
               }
            }
         }
      }
   }
}
