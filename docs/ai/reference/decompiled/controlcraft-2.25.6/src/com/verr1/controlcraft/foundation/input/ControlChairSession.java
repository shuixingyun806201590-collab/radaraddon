package com.verr1.controlcraft.foundation.input;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.UUID;

public final class ControlChairSession {
   private final UUID playerId;
   private final WorldBlockPos chairPos;
   private final ControlChairInputTimeline timeline = new ControlChairInputTimeline();
   private volatile long lastInputAtNanos = System.nanoTime();
   private volatile boolean acceptingInput = true;
   private volatile boolean thirdPersonView = false;
   private volatile double viewYaw = 0.0;
   private volatile double viewPitch = 0.0;

   public ControlChairSession(UUID playerId, WorldBlockPos chairPos) {
      this.playerId = playerId;
      this.chairPos = chairPos;
   }

   public UUID playerId() {
      return this.playerId;
   }

   public WorldBlockPos chairPos() {
      return this.chairPos;
   }

   public long lastInputAtNanos() {
      return this.lastInputAtNanos;
   }

   public boolean acceptingInput() {
      return this.acceptingInput;
   }

   public boolean thirdPersonView() {
      return this.thirdPersonView;
   }

   public double viewYaw() {
      return this.viewYaw;
   }

   public double viewPitch() {
      return this.viewPitch;
   }

   public void accept(ControlChairInputDelta delta) {
      this.acceptingInput = delta.acceptingInput();
      this.thirdPersonView = delta.thirdPersonView();
      this.viewYaw = delta.viewYaw();
      this.viewPitch = delta.viewPitch();
      this.timeline.apply(delta);
      this.lastInputAtNanos = System.nanoTime();
   }

   public ControlChairInputFrame snapshot() {
      return this.timeline.snapshot();
   }

   public ControlChairInputFrame latestFrame() {
      return this.timeline.snapshot();
   }

   public ControlChairInputFrame pollFrame() {
      return this.timeline.snapshotAndClearTransient();
   }

   public void resetInput() {
      this.timeline.reset();
      this.acceptingInput = false;
      this.lastInputAtNanos = System.nanoTime();
   }
}
