package com.yourname.radaraddon.flight;

/** One scratch instance per concurrent caller. Never share while step() is executing. */
public final class FlightScratch {
    final double[] state = new double[13], temporary = new double[13];
    final double[] k1 = new double[13], k2 = new double[13], k3 = new double[13], k4 = new double[13];
    double thrust, fuelStart, fuelRate, fuelUsed;
    /** Last rigid substep, newtons. Diagnostics only; they do not change the integrated state. */
    public double diagLiftN, diagInducedN, diagZeroDragN, diagCrossflowN, diagThrustN;
    final FlightCommand actuatorCommand = new FlightCommand();
    double surfaceX, surfaceY, surfaceZ;
}
