package com.yourname.radaraddon.campaign.rail;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Offline replay of frozen routes and the exact replacements in old version-2 journals. */
public final class RailRepairPlan {
    private record Change(int writer, String after) {}
    public final ArrayDeque<RailRepairPatch> patches = new ArrayDeque<>();
    public final ArrayDeque<double[]> curves = new ArrayDeque<>();

    public static long key(int x, int y, int z) {
        return ((long)x << 38) | (((long)z & 0x3ffffffL) << 12) | (y & 4095);
    }
    static long end(double[] c, int i) {
        return key((int)c[i], (int)c[i+1], (int)c[i+2]);
    }

    public static RailRepairPlan read(Path dir, Map<Integer,List<int[]>> routes) throws IOException {
        RailRepairPlan result = new RailRepairPlan();
        Map<Long,Change> changes = new HashMap<>();
        for (int id : routes.keySet()) {
            Path path = dir.resolve("zone-" + (200+id) + ".bin");
            if (Files.isRegularFile(path)) scan(path,id,changes);
        }
        if (changes.isEmpty()) return result;

        Map<Long,Integer> axes = new HashMap<>();
        Set<Long> damaged = new HashSet<>();
        List<double[]> candidates = new ArrayList<>();
        RailPlanner planner = new RailPlanner(null,new RailParams(),null);
        for (var entry : routes.entrySet()) {
            RailBuild build = planner.trackOnly(entry.getValue());
            for (int[] t : build.track) {
                long key = key(t[0],t[1],t[2]);
                Change change = changes.get(key);
                if (change == null) continue;
                axes.merge(key,RailJunction.axes(RailGeom.shape(t[3])) | (t[4]<<4), (a,b) -> a|b);
                if (change.writer != entry.getKey()) damaged.add(key);
            }
            candidates.addAll(build.curves);
        }
        for (long key : damaged) {
            int mask = axes.get(key);
            String shape = RailJunction.shape(mask & 15);
            if (!shape.isEmpty()) result.patches.add(new RailRepairPatch(key,changes.get(key).after,shape,(mask & 16)!=0));
        }

        // Removing a turn can also downgrade the other end. Follow chains of adjacent turns.
        Map<Long,List<double[]>> adjacent = new HashMap<>();
        for (double[] c : candidates) {
            adjacent.computeIfAbsent(end(c,0), k -> new ArrayList<>()).add(c);
            adjacent.computeIfAbsent(end(c,3), k -> new ArrayList<>()).add(c);
        }
        ArrayDeque<Long> queue = new ArrayDeque<>(damaged);
        Set<List<Long>> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            long k = queue.remove();
            for (double[] c : adjacent.getOrDefault(k,List.of())) {
                long a = end(c,0), b = end(c,3);
                if (!seen.add(List.of(Math.min(a,b),Math.max(a,b)))) continue;
                result.curves.add(c);
                if (damaged.add(a)) queue.add(a);
                if (damaged.add(b)) queue.add(b);
            }
        }
        return result;
    }

    private static void scan(Path file, int id, Map<Long,Change> changes) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file),65536),65536))) {
            if (in.readInt()!=0x52445231 || in.readInt()!=2) return;
            int count = in.readInt();
            if (count<0 || count>1<<20) throw new IOException("Invalid journal palette");
            String[] names = new String[count];
            boolean[] rail = new boolean[count];
            for (int i=0; i<count; i++) {
                String name = names[i] = in.readUTF();
                rail[i] = name.startsWith("railways:track_spruce[") || name.startsWith("create:track[");
            }
            int n = in.readInt();
            if (n<0 || n>24000000) throw new IOException("Invalid journal size");
            for (int i=0; i<n; i++) {
                long key = in.readLong();
                int a = in.readInt(), b = in.readInt();
                if (a>=count || b>=count) throw new IOException("Invalid journal entry");
                if (a>=0 && b>=0 && a!=b && rail[a]) changes.put(key,new Change(id,names[b]));
            }
            if (in.read()!=-1) throw new IOException("Trailing journal data");
        }
    }
}
