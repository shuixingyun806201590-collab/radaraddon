package com.yourname.radaraddon.observer.record;

import java.util.Comparator;

/** {distance, index} rows, nearest first then by index (deterministic). Top-level class (tick path, no lambdas). */
final class ReplayRecordOrder implements Comparator<double[]> {
    static final ReplayRecordOrder NEAREST = new ReplayRecordOrder();

    private ReplayRecordOrder() {
    }

    @Override
    public int compare(double[] a, double[] b) {
        int c = Double.compare(a[0], b[0]);
        return c != 0 ? c : Double.compare(a[1], b[1]);
    }
}
