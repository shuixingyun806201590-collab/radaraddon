package com.yourname.radaraddon.campaign.city;

import java.util.Arrays;

/** Scratch for one planner, reused across streets and never published with the plan. */
final class CityRoadCells {
    private final CityColumns columns = new CityColumns();
    private int[] lateral = new int[0];
    private double[] sum = new double[0], weight = new double[0];
    private int[] queue = new int[16];
    private int head, tail;
    int[] order, level, low, high;
    boolean[] live, reached;

    void reset() {
        columns.clear();
        head = tail = 0;
    }

    void sample(long key, int distance, double height, double wt) {
        int before = columns.size;
        int id = columns.intern(key);
        if (id == before) {
            if (id == lateral.length) {
                int n = columns.keys.length;
                lateral = Arrays.copyOf(lateral, n);
                sum = Arrays.copyOf(sum, n);
                weight = Arrays.copyOf(weight, n);
            }
            lateral[id] = distance;
            sum[id] = weight[id] = 0;
        } else if (distance < lateral[id]) lateral[id] = distance;
        sum[id] += height * wt;
        weight[id] += wt;
    }

    void finishSamples() {
        prepare();
        // The original HashMap's first key breaks flood ties; its traversal
        // also determines street and write order. Filter without rehashing.
        int pos = 0;
        for (long key : columns.asSet(CityPlan.WORKER.get())) order[pos++] = columns.find(key);
    }

    // Plaza and quay callers already have the desired traversal order.
    void load(java.util.Map<Long, int[]> map) {
        reset();
        for (long key : map.keySet()) columns.intern(key);
        prepare();
        int i = 0;
        for (int[] value : map.values()) {
            order[i] = i;
            level[i++] = value[1];
        }
    }

    private void prepare() {
        int n = columns.size;
        if (order == null || order.length < n) {
            int capacity = columns.keys.length;
            order = new int[capacity];
            level = new int[capacity];
            low = new int[capacity];
            high = new int[capacity];
            live = new boolean[capacity];
            reached = new boolean[capacity];
        }
        Arrays.fill(live, 0, n, true);
        Arrays.fill(reached, 0, n, false);
        Arrays.fill(low, 0, n, Integer.MIN_VALUE);
        Arrays.fill(high, 0, n, Integer.MAX_VALUE);
    }

    int size() { return columns.size; }
    long key(int id) { return columns.keys[id]; }
    double lateral(int id) { return lateral[id] / 2.0; }
    int average(int id) { return (int) Math.floor(sum[id] / weight[id] + 0.5); }
    int find(long key) {
        int i = columns.find(key);
        return i >= 0 && live[i] ? i : -1;
    }

    // Ramp and deck propagation may enqueue an ID more than once.
    void push(int id) {
        if (tail - head == queue.length) {
            int[] larger = new int[queue.length * 2];
            for (int i = 0; i < queue.length; i++) larger[i] = queue[(head + i) & (queue.length - 1)];
            head = 0;
            tail = queue.length;
            queue = larger;
        }
        queue[tail++ & (queue.length - 1)] = id;
    }
    boolean empty() { return head == tail; }
    int pop() { return queue[head++ & (queue.length - 1)]; }
}
