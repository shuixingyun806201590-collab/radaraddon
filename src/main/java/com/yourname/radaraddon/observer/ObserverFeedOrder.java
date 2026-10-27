package com.yourname.radaraddon.observer;

import java.util.Comparator;

/** {squared distance, index} rows, nearest first then by index (deterministic). Top-level class (tick path, no lambdas). */
final class ObserverFeedOrder implements Comparator<double[]> {
    static final ObserverFeedOrder NEAREST = new ObserverFeedOrder();

    private ObserverFeedOrder() {
    }

    @Override
    public int compare(double[] a, double[] b) {
        int c = Double.compare(a[0], b[0]);
        return c != 0 ? c : Double.compare(a[1], b[1]);
    }
}
