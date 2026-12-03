import jdk.jfr.Configuration;
import jdk.jfr.EventType;
import jdk.jfr.FlightRecorder;
import jdk.jfr.Recording;
import jdk.jfr.SettingDescriptor;
import jdk.jfr.ValueDescriptor;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Standalone diagnostic fixture. Never attach it to a game JVM. */
public class VerifyMemoryPressure {
    private static volatile Object escape;

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !(args[0].equals("metadata") || args[0].equals("fixture"))) {
            throw new IllegalArgumentException("usage: java VerifyMemoryPressure.java metadata|fixture profile.jfc NEW_OUTPUT_DIR");
        }
        if (Runtime.version().feature() != 21) {
            throw new IllegalStateException("Run with the JDK 21 used for this diagnosis; found " + Runtime.version());
        }
        Configuration config = Configuration.create(Path.of(args[1]));
        Path out = Files.createDirectory(Path.of(args[2]));
        Map<String, EventType> types = new TreeMap<>();
        for (EventType type : FlightRecorder.getFlightRecorder().getEventTypes()) types.put(type.getName(), type);
        List<String> names = config.getSettings().keySet().stream().map(k -> k.substring(0, k.indexOf('#'))).distinct().sorted().toList();
        try (BufferedWriter w = Files.newBufferedWriter(out.resolve("metadata.txt"), StandardCharsets.UTF_8)) {
            w.write("java.runtime.version=" + System.getProperty("java.runtime.version") + "\n");
            w.write("java.vendor=" + System.getProperty("java.vendor") + "\n");
            for (String name : names) {
                EventType type = types.get(name);
                if (type == null) throw new IllegalStateException("Event absent on this JDK: " + name);
                w.write("\n" + name + "\n");
                for (SettingDescriptor s : type.getSettingDescriptors()) {
                    w.write("  setting " + s.getName() + " default=" + s.getDefaultValue() + " description=" + s.getDescription() + "\n");
                }
                for (ValueDescriptor f : type.getFields()) {
                    w.write("  field " + f.getName() + ":" + f.getTypeName() + " description=" + f.getDescription() + "\n");
                }
            }
        }
        for (Map.Entry<String, String> setting : config.getSettings().entrySet()) {
            String[] key = setting.getKey().split("#", 2);
            if (types.get(key[0]).getSettingDescriptors().stream().noneMatch(s -> s.getName().equals(key[1]))) {
                throw new IllegalStateException("Unknown setting on this JDK: " + setting.getKey());
            }
        }
        try (BufferedWriter w = Files.newBufferedWriter(out.resolve("requested-settings.tsv"), StandardCharsets.UTF_8)) {
            w.write("setting\tvalue\n");
            for (Map.Entry<String, String> s : new TreeMap<>(config.getSettings()).entrySet()) w.write(s.getKey() + "\t" + s.getValue() + "\n");
        }
        if (args[0].equals("metadata")) {
            System.out.println("JDK 21 event and setting names verified: " + names.size() + " events. Values need the fixture/actual ActiveSetting check.");
            return;
        }

        CountDownLatch workDone = new CountDownLatch(2);
        CountDownLatch mayExit = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Thread> workers = new ArrayList<>();
        Path jfr = out.resolve("fixture.jfr");
        try (Recording recording = new Recording(config)) {
            recording.setName("radaraddon-memory-pressure-fixture");
            recording.setMaxSize(64L * 1024 * 1024);
            if (!recording.getSettings().equals(config.getSettings())) throw new IllegalStateException("Requested settings changed");
            recording.start();
            for (int lane = 0; lane < 2; lane++) {
                final int which = lane;
                Thread worker = new Thread(() -> {
                    try {
                        // 200 MiB + 100 MiB of escaping arrays, bounded work in a separate JVM.
                        for (int batch = 0; batch < 200; batch++) {
                            for (int i = 0; i < 16; i++) {
                                if (which == 0) {
                                    byte[] value = new byte[64 * 1024];
                                    value[0] = (byte) batch;
                                    escape = value;
                                } else {
                                    long[] value = new long[4096];
                                    value[0] = batch;
                                    escape = value;
                                }
                            }
                            Thread.sleep(20);
                        }
                    } catch (Throwable t) {
                        failure.compareAndSet(null, t);
                    } finally {
                        workDone.countDown();
                        try { mayExit.await(30, TimeUnit.SECONDS); }
                        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    }
                }, which == 0 ? "fixture-byte-allocator" : "fixture-long-allocator");
                workers.add(worker);
                worker.start();
            }
            Thread.sleep(1200);
            // Artificial GC only here: verifies the GC/safepoint event path, not game behavior.
            System.gc();
            if (!workDone.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture workers timed out");
            if (failure.get() != null) throw new IllegalStateException("Fixture worker failed", failure.get());
            Thread.sleep(1200); // Keep worker threads alive for their last periodic counters.
            recording.stop();
            recording.dump(jfr);
        } finally {
            mayExit.countDown();
            for (Thread worker : workers) worker.join(1000);
        }

        Map<String, Long> counts = new TreeMap<>();
        Map<String, List<Long>> counters = new TreeMap<>();
        Map<String, Long> sampledWorkers = new TreeMap<>();
        Map<Long, String> ids = new HashMap<>();
        Map<String, String> active = new TreeMap<>();
        long sampleWeight = 0;
        long samplesWithStack = 0;
        try (RecordingFile recording = new RecordingFile(jfr)) {
            for (EventType type : recording.readEventTypes()) ids.put(type.getId(), type.getName());
            while (recording.hasMoreEvents()) {
                RecordedEvent e = recording.readEvent();
                String name = e.getEventType().getName();
                counts.merge(name, 1L, Long::sum);
                if (name.equals("jdk.ObjectAllocationSample")) {
                    sampleWeight += e.getLong("weight");
                    if (e.getStackTrace() != null && !e.getStackTrace().getFrames().isEmpty()) samplesWithStack++;
                    if (e.getThread() != null) sampledWorkers.merge(e.getThread().getJavaName(), 1L, Long::sum);
                } else if (name.equals("jdk.ThreadAllocationStatistics")) {
                    RecordedThread thread = e.getThread("thread");
                    if (thread != null && thread.getJavaName().startsWith("fixture-")) {
                        counters.computeIfAbsent(thread.getJavaName(), k -> new ArrayList<>()).add(e.getLong("allocated"));
                    }
                } else if (name.equals("jdk.ActiveSetting")) {
                    String key = ids.get(e.getLong("id")) + "#" + e.getString("name");
                    if (config.getSettings().containsKey(key)) active.put(key, e.getString("value"));
                }
            }
        }
        List<String> errors = new ArrayList<>();
        for (String name : List.of("jdk.ObjectAllocationSample", "jdk.ThreadAllocationStatistics", "jdk.GCHeapSummary",
                "jdk.GarbageCollection", "jdk.GCPhasePause", "jdk.SafepointBegin", "jdk.SafepointStateSynchronization",
                "jdk.SafepointEnd", "jdk.ExecuteVMOperation", "jdk.GCConfiguration", "jdk.GCHeapConfiguration", "jdk.ActiveSetting")) {
            if (counts.getOrDefault(name, 0L) == 0) errors.add("not observed: " + name);
        }
        if (samplesWithStack == 0 || sampleWeight <= 0) errors.add("no weighted allocation sample with stack");
        for (String worker : List.of("fixture-byte-allocator", "fixture-long-allocator")) {
            List<Long> values = counters.getOrDefault(worker, List.of());
            if (values.size() < 2 || values.stream().max(Comparator.naturalOrder()).orElse(0L)
                    <= values.stream().min(Comparator.naturalOrder()).orElse(0L)) errors.add("no positive counter interval: " + worker);
            if (sampledWorkers.getOrDefault(worker, 0L) == 0) errors.add("no allocation sample for: " + worker);
        }
        for (String key : List.of("jdk.ObjectAllocationSample#enabled", "jdk.ObjectAllocationSample#stackTrace", "jdk.ObjectAllocationSample#throttle",
                "jdk.ThreadAllocationStatistics#enabled", "jdk.ThreadAllocationStatistics#period")) {
            if (!config.getSettings().get(key).equals(active.get(key))) errors.add("effective ActiveSetting mismatch: " + key + " = " + active.get(key));
        }
        try (BufferedWriter w = Files.newBufferedWriter(out.resolve("verification.txt"), StandardCharsets.UTF_8)) {
            w.write("fixture_status=" + (errors.isEmpty() ? "PASS" : "FAIL") + "\n");
            w.write("scope=isolated JDK 21 fixture; one explicit System.gc(); no game JVM; no heap or collector flags\n");
            w.write("allocation_sample_weight_bytes_estimate=" + sampleWeight + "\nallocation_samples_with_stack=" + samplesWithStack + "\n");
            w.write("not_a_game_benchmark=true\nZAllocationStall absence does not validate a stall path.\n");
            for (String name : names) w.write("event\t" + name + "\t" + counts.getOrDefault(name, 0L) + "\t" + (counts.getOrDefault(name, 0L) == 0 ? "NOT_OBSERVED" : "OBSERVED") + "\n");
            for (Map.Entry<String, List<Long>> entry : counters.entrySet()) w.write("thread_counters\t" + entry.getKey() + "\t" + entry.getValue() + "\n");
            for (Map.Entry<String, String> entry : active.entrySet()) w.write("effective_setting\t" + entry.getKey() + "\t" + entry.getValue() + "\n");
            for (String error : errors) w.write("ERROR\t" + error + "\n");
        }
        System.out.println((errors.isEmpty() ? "PASS" : "FAIL") + ": " + jfr + "; events=" + counts + "; errors=" + errors);
        if (!errors.isEmpty()) throw new IllegalStateException("See verification.txt");
    }
}
