package com.yourname.radaraddon.campaign;

/** Five batteries on a 590 km² continent. Small custom islands and legacy 4 km rings need shorter baselines. */
final class NodeSpacing {
    private NodeSpacing() {}
    static double minimum(boolean single, double[] x, double[] z) {
        if (!single) return 3500;
        double twice = 0;
        for (int i=0, j=x.length-1; i<x.length; j=i++) twice += x[j]*z[i]-z[j]*x[i];
        return Math.max(4000, Math.min(6800, Math.sqrt(Math.abs(twice)*.5)*.32));
    }
    static double score(double nearest, double pac, double minimum) {
        return nearest < 2200 || pac < minimum ? -1 : Math.min(nearest, 4500) + Math.min(pac, 10000);
    }
}
