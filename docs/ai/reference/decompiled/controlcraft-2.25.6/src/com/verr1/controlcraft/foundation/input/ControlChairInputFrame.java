package com.verr1.controlcraft.foundation.input;

public record ControlChairInputFrame(long sequence, double[] axes, long heldButtonsMask, long pressedButtonsMask, long releasedButtonsMask, long capturedAtNanos) {
   private static final double[] EMPTY_AXES = new double[ControlChairAxis.VALUES.length];
   private static final ControlChairInputFrame EMPTY = new ControlChairInputFrame(0L, EMPTY_AXES, 0L, 0L, 0L, 0L);

   public ControlChairInputFrame(long sequence, double[] axes, long heldButtonsMask, long pressedButtonsMask, long releasedButtonsMask, long capturedAtNanos) {
      axes = (double[])axes.clone();
      this.sequence = sequence;
      this.axes = axes;
      this.heldButtonsMask = heldButtonsMask;
      this.pressedButtonsMask = pressedButtonsMask;
      this.releasedButtonsMask = releasedButtonsMask;
      this.capturedAtNanos = capturedAtNanos;
   }

   public static ControlChairInputFrame empty() {
      return EMPTY;
   }

   public double axis(ControlChairAxis axis) {
      return this.axes[axis.ordinal()];
   }

   public boolean held(ControlChairButton button) {
      return (this.heldButtonsMask & button.mask()) != 0L;
   }

   public boolean pressed(ControlChairButton button) {
      return (this.pressedButtonsMask & button.mask()) != 0L;
   }

   public boolean released(ControlChairButton button) {
      return (this.releasedButtonsMask & button.mask()) != 0L;
   }

   public double[] axesCopy() {
      return (double[])this.axes.clone();
   }
}
