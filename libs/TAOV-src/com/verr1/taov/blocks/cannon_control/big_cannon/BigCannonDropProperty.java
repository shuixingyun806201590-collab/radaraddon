package com.verr1.taov.blocks.cannon_control.big_cannon;

public record BigCannonDropProperty(double[] C0d, double[] C1d, double[] C0f, double[] C1f, double minF, double maxF, double minD, double maxD) {
   public static final BigCannonDropProperty EMPTY = new BigCannonDropProperty(
      new double[]{-1.3E-8, 1.91E-5, -0.010604754, 2.518919416, -147.2505198},
      new double[]{0.0, -2.83E-7, 3.15526E-4, -0.116781789, 14.2432833},
      new double[]{2.3E-9, -2.57E-6, 0.0011117, -0.176024878, 12.14759286},
      new double[]{0.0, 9.45E-9, 5.83E-6, -0.009441773, 3.03466128},
      125.0,
      500.0,
      260.0,
      510.0
   );
}
