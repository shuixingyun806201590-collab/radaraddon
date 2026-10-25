package com.verr1.controlcraft.foundation.input;

import java.util.Arrays;
import java.util.Map.Entry;

public final class ControlChairInputTimeline {
   private final Object lock = new Object();
   private long sequence = 0L;
   private final double[] axes = new double[ControlChairAxis.VALUES.length];
   private long heldButtonsMask = 0L;
   private long pressedButtonsMask = 0L;
   private long releasedButtonsMask = 0L;
   private volatile ControlChairInputFrame publishedFrame = ControlChairInputFrame.empty();

   public void apply(ControlChairInputDelta delta) {
      synchronized (this.lock) {
         if (delta.sequence() >= this.sequence) {
            this.sequence = Math.max(this.sequence, delta.sequence());

            for (Entry<ControlChairAxis, Double> entry : delta.axisUpdates().entrySet()) {
               this.axes[entry.getKey().ordinal()] = entry.getValue();
            }

            if (delta.isFullSnapshot() && delta.heldButtonsMask() != null) {
               this.heldButtonsMask = delta.heldButtonsMask();
            }

            this.pressedButtonsMask = this.pressedButtonsMask | delta.pressedButtonsMask();
            this.releasedButtonsMask = this.releasedButtonsMask | delta.releasedButtonsMask();
            this.heldButtonsMask = this.heldButtonsMask | delta.pressedButtonsMask();
            this.heldButtonsMask = this.heldButtonsMask & ~delta.releasedButtonsMask();
            this.publishedFrame = this.captureFrame();
         }
      }
   }

   public ControlChairInputFrame snapshot() {
      return this.publishedFrame;
   }

   public ControlChairInputFrame snapshotAndClearTransient() {
      synchronized (this.lock) {
         ControlChairInputFrame frame = this.captureFrame();
         this.pressedButtonsMask = 0L;
         this.releasedButtonsMask = 0L;
         this.publishedFrame = this.captureFrame();
         return frame;
      }
   }

   public void reset() {
      synchronized (this.lock) {
         this.sequence = 0L;
         Arrays.fill(this.axes, 0.0);
         this.heldButtonsMask = 0L;
         this.pressedButtonsMask = 0L;
         this.releasedButtonsMask = 0L;
         this.publishedFrame = ControlChairInputFrame.empty();
      }
   }

   private ControlChairInputFrame captureFrame() {
      return new ControlChairInputFrame(this.sequence, this.axes, this.heldButtonsMask, this.pressedButtonsMask, this.releasedButtonsMask, System.nanoTime());
   }
}
