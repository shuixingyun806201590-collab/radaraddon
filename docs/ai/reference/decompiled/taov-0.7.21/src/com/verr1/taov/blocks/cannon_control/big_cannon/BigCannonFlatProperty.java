package com.verr1.taov.blocks.cannon_control.big_cannon;

public record BigCannonFlatProperty(double[] C0, double[] C1, double minF, double maxF) {
   public static final BigCannonFlatProperty EMPTY = new BigCannonFlatProperty(
      new double[]{2.3E-9, -2.57E-6, 0.0011117, -0.176024878, 12.14759286}, new double[]{0.0, 9.45E-9, 5.83E-6, -0.009441773, 3.03466128}, 125.0, 500.0
   );
}
