package com.verr1.taov.foundation.threat_eval;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

@JsonAutoDetect(
   fieldVisibility = Visibility.ANY,
   getterVisibility = Visibility.NONE,
   isGetterVisibility = Visibility.NONE,
   setterVisibility = Visibility.NONE
)
@JsonIgnoreProperties(
   ignoreUnknown = true
)
public class ShipThreatAttachment {
   private ShipThreatSnapshot snapshot = new ShipThreatSnapshot();
   private boolean dirty = true;
   private boolean scanQueued = false;
   private boolean scanning = false;
   private long revision = 0L;
   private long lastCompletedGameTime = -1L;
   @JsonIgnore
   public transient ServerShip ship;

   public static ShipThreatAttachment getOrCreate(ServerShip ship) {
      ShipThreatAttachment attachment = (ShipThreatAttachment)ship.getAttachment(ShipThreatAttachment.class);
      if (attachment == null) {
         attachment = new ShipThreatAttachment();
         attachment.ship = ship;
         ship.saveAttachment(ShipThreatAttachment.class, attachment);
      } else {
         attachment.ship = ship;
      }

      return attachment;
   }

   @Nullable
   public static ShipThreatAttachment get(ServerShip ship) {
      ShipThreatAttachment attachment = (ShipThreatAttachment)ship.getAttachment(ShipThreatAttachment.class);
      if (attachment != null) {
         attachment.ship = ship;
      }

      return attachment;
   }

   public ShipThreatSnapshot snapshot() {
      if (this.snapshot == null) {
         this.snapshot = new ShipThreatSnapshot();
      }

      return this.snapshot;
   }

   public boolean isDirty() {
      return this.dirty;
   }

   public boolean isScanQueued() {
      return this.scanQueued;
   }

   public boolean isScanning() {
      return this.scanning;
   }

   public long revision() {
      return this.revision;
   }

   public long lastCompletedGameTime() {
      return this.lastCompletedGameTime;
   }

   public void markDirty() {
      this.dirty = true;
      this.revision++;
      this.save();
   }

   public void replaceAt(BlockPos pos, @Nullable ThreatEntry nextEntry) {
      this.snapshot().remove(pos);
      if (nextEntry != null) {
         this.snapshot().put(nextEntry);
      }

      this.revision++;
      this.save();
   }

   public boolean tryQueueScan() {
      if (!this.scanQueued && !this.scanning) {
         this.scanQueued = true;
         this.save();
         return true;
      } else {
         return false;
      }
   }

   public void beginScan() {
      if (!this.scanning || this.scanQueued) {
         this.scanQueued = false;
         this.scanning = true;
         this.save();
      }
   }

   public void cancelScan() {
      if (this.scanQueued || this.scanning) {
         this.scanQueued = false;
         this.scanning = false;
         this.save();
      }
   }

   public boolean finishScan(ShipThreatSnapshot scanned, long baseRevision, long gameTime) {
      this.scanQueued = false;
      this.scanning = false;
      boolean accepted = this.revision == baseRevision;
      if (accepted) {
         this.snapshot = scanned == null ? new ShipThreatSnapshot() : scanned.copy();
         this.dirty = false;
         this.lastCompletedGameTime = gameTime;
      }

      this.save();
      return accepted;
   }

   private void save() {
      if (this.ship != null) {
         this.ship.saveAttachment(ShipThreatAttachment.class, this);
      }
   }
}
