import jdk.jfr.EventType;
import jdk.jfr.consumer.RecordedClass;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedObject;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

import java.io.BufferedWriter;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Offline, single-event-at-a-time reader. No attach, JVM flag changes, heap dump or retained-object analysis. */
public class MemoryPressureRead {
    private static final int MAX_STACK_FRAMES = 48;
    private static final Set<String> EXPECTED = Set.of(
        "jdk.ObjectAllocationSample", "jdk.ThreadAllocationStatistics", "jdk.GCHeapSummary", "jdk.GarbageCollection",
        "jdk.GCPhasePause", "jdk.GCPhaseConcurrent", "jdk.ZAllocationStall", "jdk.SafepointBegin",
        "jdk.SafepointStateSynchronization", "jdk.SafepointCleanup", "jdk.SafepointEnd", "jdk.ExecuteVMOperation",
        "jdk.GCConfiguration", "jdk.GCHeapConfiguration", "jdk.ActiveSetting", "jdk.DataLoss");

    private static final class Weight {
        long samples, bytes, truncatedStacks;
        void add(long value, boolean truncated) {
            samples++;
            bytes = Math.addExact(bytes, value);
            if (truncated) truncatedStacks++;
        }
    }

    private static final class Ranking {
        final int limit;
        final Map<String, Weight> rows = new HashMap<>();
        final Weight overflow = new Weight();
        Ranking(int limit) { this.limit = limit; }
        void add(String key, long bytes, boolean truncated) {
            Weight row = rows.get(key);
            if (row == null && rows.size() < limit) {
                row = new Weight();
                rows.put(key, row);
            }
            (row == null ? overflow : row).add(bytes, truncated);
        }
        void write(Path file, String keyHeader) throws Exception {
            List<Map.Entry<String, Weight>> sorted = new ArrayList<>(rows.entrySet());
            sorted.sort(Comparator.<Map.Entry<String, Weight>>comparingLong(e -> e.getValue().bytes).reversed().thenComparing(Map.Entry::getKey));
            try (BufferedWriter out = writer(file)) {
                row(out, "sample_weight_bytes_estimate", "sample_events", "truncated_stack_events", keyHeader);
                for (Map.Entry<String, Weight> entry : sorted) {
                    Weight value = entry.getValue();
                    row(out, value.bytes, value.samples, value.truncatedStacks, entry.getKey());
                }
                if (overflow.samples > 0) row(out, overflow.bytes, overflow.samples, overflow.truncatedStacks,
                    "<OVERFLOW: samples for new keys after " + limit + " keys; not a ranked owner>");
            }
        }
    }

    private static final class Counter {
        String name;
        Instant firstTime, lastTime;
        long firstValue, lastValue, points;
        void add(Instant time, long value, String currentName) {
            name = currentName;
            points++;
            // RecordingFile events need not arrive in timestamp order.
            if (firstTime == null || time.isBefore(firstTime)) { firstTime = time; firstValue = value; }
            if (lastTime == null || time.isAfter(lastTime)) { lastTime = time; lastValue = value; }
        }
        boolean usable() { return points >= 2 && lastTime.isAfter(firstTime) && lastValue >= firstValue; }
        long delta() { return lastValue - firstValue; }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 && args.length != 4) {
            throw new IllegalArgumentException("usage: java MemoryPressureRead.java input.jfr NEW_OUTPUT_DIR [from_epoch_ms to_epoch_ms]");
        }
        Path input = Path.of(args[0]);
        if (!Files.isRegularFile(input)) throw new IllegalArgumentException("Not a recording file: " + input);
        Instant from = args.length == 4 ? Instant.ofEpochMilli(Long.parseLong(args[2])) : Instant.MIN;
        Instant to = args.length == 4 ? Instant.ofEpochMilli(Long.parseLong(args[3])) : Instant.MAX;
        if (!from.isBefore(to)) throw new IllegalArgumentException("from must be before to");
        Path output = Files.createDirectory(Path.of(args[1]));
        Ranking threads = new Ranking(4096), classes = new Ranking(8192), stacks = new Ranking(20000);
        Map<String, Counter> counters = new HashMap<>();
        long droppedCounterPoints = 0;
        Map<String, Long> counts = new TreeMap<>();
        Map<Long, String> eventNames = new HashMap<>();
        long readEvents = 0, keptEvents = 0, missingStacks = 0, sampleWeights = 0, dataLostBytes = 0;
        Instant first = null, last = null;

        try (RecordingFile recording = new RecordingFile(input);
             BufferedWriter timeline = writer(output.resolve("timeline.tsv"));
             BufferedWriter points = writer(output.resolve("thread-allocation-points.tsv"));
             BufferedWriter stalls = writer(output.resolve("allocation-stalls.tsv"));
             BufferedWriter configuration = writer(output.resolve("gc-configuration.tsv"));
             BufferedWriter settings = writer(output.resolve("active-settings.tsv"))) {
            for (EventType type : recording.readEventTypes()) eventNames.put(type.getId(), type.getName());
            row(timeline, "event", "start_utc", "end_utc", "duration_ns", "start_epoch_ms", "gc_id", "safepoint_id", "thread", "meaning", "details");
            row(points, "time_utc", "epoch_ms", "thread_id", "thread_name", "approx_cumulative_allocated_bytes");
            row(stalls, "start_utc", "end_utc", "duration_ns", "thread", "request_type", "request_size_bytes", "stack_truncated", "allocation_trigger_stack");
            row(configuration, "time_utc", "event", "field", "value");
            row(settings, "time_utc", "event", "setting", "effective_value");
            while (recording.hasMoreEvents()) {
                RecordedEvent e = recording.readEvent();
                readEvents++;
                String name = e.getEventType().getName();
                if (!EXPECTED.contains(name) || !overlaps(e, from, to)) continue;
                keptEvents++;
                counts.merge(name, 1L, Long::sum);
                if (first == null || e.getStartTime().isBefore(first)) first = e.getStartTime();
                if (last == null || e.getEndTime().isAfter(last)) last = e.getEndTime();
                switch (name) {
                    case "jdk.ObjectAllocationSample" -> {
                        long weight = e.getLong("weight");
                        if (weight < 0) throw new IllegalStateException("Negative allocation sample weight");
                        sampleWeights = Math.addExact(sampleWeights, weight);
                        RecordedClass objectClass = e.getClass("objectClass");
                        String type = objectClass == null ? "<unknown class>" : objectClass.getName();
                        RecordedStackTrace trace = e.getStackTrace();
                        boolean truncated = isTruncated(trace);
                        if (trace == null || trace.getFrames().isEmpty()) missingStacks++;
                        threads.add(thread(e.getThread()), weight, truncated);
                        classes.add(type, weight, truncated);
                        stacks.add(thread(e.getThread()) + " | " + type + " | " + stack(trace), weight, truncated);
                    }
                    case "jdk.ThreadAllocationStatistics" -> {
                        RecordedThread t = e.getThread("thread");
                        String id = threadId(t), currentName = threadName(t);
                        long allocated = e.getLong("allocated");
                        row(points, e.getStartTime(), e.getStartTime().toEpochMilli(), id, currentName, allocated);
                        Counter counter = counters.get(id);
                        if (counter == null && counters.size() < 4096) { counter = new Counter(); counters.put(id, counter); }
                        if (counter != null) counter.add(e.getStartTime(), allocated, currentName);
                        else droppedCounterPoints++;
                    }
                    case "jdk.ZAllocationStall" -> {
                        row(stalls, e.getStartTime(), e.getEndTime(), e.getDuration().toNanos(), thread(e.getThread()),
                            value(e, "type"), value(e, "size"), isTruncated(e.getStackTrace()), stack(e.getStackTrace()));
                        timeline(timeline, e, "allocation-wait; trigger stack is not a dominant-allocator proof", "type=" + value(e, "type") + "; request_size=" + value(e, "size"));
                    }
                    case "jdk.GarbageCollection" -> timeline(timeline, e, "collector cycle; elapsed duration may include concurrent work",
                        "name=" + value(e, "name") + "; cause=" + value(e, "cause") + "; sum_of_pauses_ns=" + e.getDuration("sumOfPauses").toNanos()
                            + "; longest_pause_ns=" + e.getDuration("longestPause").toNanos());
                    case "jdk.GCPhasePause" -> timeline(timeline, e, "GC pause phase; not whole concurrent cycle", "name=" + value(e, "name"));
                    case "jdk.GCPhaseConcurrent" -> timeline(timeline, e, "concurrent GC phase; not a STW pause", "name=" + value(e, "name"));
                    case "jdk.GCHeapSummary" -> {
                        RecordedObject space = e.getValue("heapSpace");
                        timeline(timeline, e, "heap observation at GC boundary; not retained-owner evidence", "when=" + value(e, "when")
                            + "; heap_used_bytes=" + value(e, "heapUsed") + "; committed_bytes=" + value(space, "committedSize")
                            + "; reserved_bytes=" + value(space, "reservedSize"));
                    }
                    case "jdk.SafepointBegin" -> timeline(timeline, e, "safepoint begin interval; components can overlap; do not sum",
                        "total_threads=" + value(e, "totalThreadCount") + "; jni_critical_threads=" + value(e, "jniCriticalThreadCount"));
                    case "jdk.SafepointStateSynchronization" -> timeline(timeline, e, "thread rendezvous; not all threads stopped for full interval",
                        "initial_threads=" + value(e, "initialThreadCount") + "; running_threads=" + value(e, "runningThreadCount") + "; iterations=" + value(e, "iterations"));
                    case "jdk.SafepointCleanup", "jdk.SafepointEnd" -> timeline(timeline, e, "safepoint component; join by safepoint_id; do not sum overlapping components", "");
                    case "jdk.ExecuteVMOperation" -> timeline(timeline, e, "VM operation; at_safepoint flag and matching id qualify its context",
                        "operation=" + value(e, "operation") + "; at_safepoint=" + value(e, "safepoint")
                            + "; caller_blocked=" + value(e, "blocking") + "; caller=" + thread(e.getThread("caller")));
                    case "jdk.GCConfiguration", "jdk.GCHeapConfiguration" -> {
                        List<String> fields = name.equals("jdk.GCConfiguration")
                            ? List.of("youngCollector", "oldCollector", "parallelGCThreads", "concurrentGCThreads", "usesDynamicGCThreads", "isExplicitGCConcurrent", "isExplicitGCDisabled")
                            : List.of("minSize", "maxSize", "initialSize", "usesCompressedOops", "compressedOopsMode", "objectAlignment", "heapAddressBits");
                        for (String field : fields) row(configuration, e.getStartTime(), name, field, value(e, field));
                    }
                    case "jdk.ActiveSetting" -> {
                        String event = eventNames.get(e.getLong("id"));
                        if (EXPECTED.contains(event == null ? "" : event)) row(settings, e.getStartTime(), event, e.getString("name"), e.getString("value"));
                    }
                    case "jdk.DataLoss" -> {
                        dataLostBytes = Math.addExact(dataLostBytes, e.getLong("amount"));
                        timeline(timeline, e, "recording data loss; absence of other events is weaker evidence", "amount=" + value(e, "amount") + "; total_for_thread=" + value(e, "total"));
                    }
                    default -> throw new AssertionError(name);
                }
            }
        }
        threads.write(output.resolve("allocations-by-thread.tsv"), "thread");
        classes.write(output.resolve("allocations-by-type.tsv"), "object_class");
        stacks.write(output.resolve("allocations-by-stack.tsv"), "thread | class | stack (max 48 frames)");
        List<Map.Entry<String, Counter>> sorted = new ArrayList<>(counters.entrySet());
        sorted.sort(Comparator.<Map.Entry<String, Counter>>comparingLong(e -> e.getValue().usable() ? e.getValue().delta() : -1).reversed().thenComparing(Map.Entry::getKey));
        try (BufferedWriter out = writer(output.resolve("thread-allocation-deltas.tsv"))) {
            row(out, "thread_id", "thread_name", "points", "first_utc", "last_utc", "first_approx_cumulative_bytes", "last_approx_cumulative_bytes", "approx_counter_delta_bytes", "observed_interval_ns", "status");
            for (Map.Entry<String, Counter> entry : sorted) {
                Counter c = entry.getValue();
                row(out, entry.getKey(), c.name, c.points, c.firstTime, c.lastTime, c.firstValue, c.lastValue,
                    c.usable() ? c.delta() : "NA", java.time.Duration.between(c.firstTime, c.lastTime).toNanos(),
                    c.usable() ? "OBSERVED_INTERVAL_ONLY" : "INSUFFICIENT_POINTS_OR_NONMONOTONIC_COUNTER");
            }
        }
        try (BufferedWriter out = writer(output.resolve("summary.txt"))) {
            out.write("input_sha256=" + sha256(input) + "\n");
            out.write("input_bytes=" + Files.size(input) + "\nreader_java_version=" + Runtime.version() + "\n");
            out.write("window=" + (args.length == 4 ? "[" + from + ", " + to + ")" : "whole recording") + "\n");
            out.write("events_read=" + readEvents + "\nselected_events=" + keptEvents + "\nfirst_selected_event=" + first + "\nlast_selected_event_end=" + last + "\n");
            out.write("allocation_sample_weight_bytes_estimate=" + (counts.getOrDefault("jdk.ObjectAllocationSample", 0L) == 0
                ? "NA (NOT_OBSERVED)" : sampleWeights) + "\nallocation_samples_missing_stack=" + missingStacks + "\n");
            out.write("observed_data_loss_amount_bytes=" + dataLostBytes + " (no observed loss is not proof of complete coverage)\n");
            out.write("ranking_overflow_sample_events_thread_type_stack=" + threads.overflow.samples + "," + classes.overflow.samples + "," + stacks.overflow.samples + "\n");
            out.write("counter_points_without_summary_due_to_4096_thread_cap=" + droppedCounterPoints + " (still present in points TSV)\n");
            out.write("Allocation weights estimate pressure, not exact allocated objects/bytes or retained heap. A sample may represent allocations preceding its timestamp; narrow windows have edge bias.\n");
            out.write("ThreadAllocationStatistics is a VM approximate cumulative byte counter; first/last delta covers only those observations, not whole recording.\n");
            out.write("Missing events mean NOT_OBSERVED; this does not mean zero allocations/stalls/pauses. Check active settings, collector, sampling and data loss.\n");
            out.write("GC cycle elapsed time may be concurrent. GCPhasePause, safepoint synchronization and VM operations are distinct intervals; overlapping intervals must not be added.\n");
            out.write("Timeline retains full event durations that overlap a requested window; timestamps are UTC. Data is not sorted globally; join/filter by timestamps and IDs.\n");
            out.write("A long-frame overlap alone does not identify its cause. Allocation-stall stacks show the waiting allocation trigger, not necessarily the largest allocator.\n");
            out.write("This profile is opt-in diagnosis; do not compare its FPS with runs without this additional sampling.\n");
            for (String event : EXPECTED.stream().sorted().toList()) out.write("event\t" + event + "\t" + counts.getOrDefault(event, 0L)
                + "\t" + (counts.getOrDefault(event, 0L) == 0 ? "NOT_OBSERVED" : "OBSERVED") + "\n");
        }
        System.out.println("Read " + readEvents + " events; selected " + keptEvents + ". Wrote " + output + ". This is allocation diagnosis, not an FPS acceptance result.");
    }

    private static boolean overlaps(RecordedEvent event, Instant from, Instant to) {
        if (event.getDuration().isZero()) return !event.getStartTime().isBefore(from) && event.getStartTime().isBefore(to);
        return event.getStartTime().isBefore(to) && event.getEndTime().isAfter(from);
    }

    private static boolean isTruncated(RecordedStackTrace trace) {
        return trace != null && (trace.isTruncated() || trace.getFrames().size() > MAX_STACK_FRAMES);
    }

    private static String stack(RecordedStackTrace trace) {
        if (trace == null || trace.getFrames().isEmpty()) return "<no recorded stack>";
        StringBuilder result = new StringBuilder();
        int count = 0;
        for (RecordedFrame frame : trace.getFrames()) {
            if (count++ == MAX_STACK_FRAMES) break;
            if (!result.isEmpty()) result.append(" <- ");
            result.append(frame.getMethod().getType().getName()).append('.').append(frame.getMethod().getName())
                .append(frame.getMethod().getDescriptor()).append(':').append(frame.getLineNumber());
        }
        if (isTruncated(trace)) result.append(" <- <TRUNCATED>");
        return result.toString();
    }

    private static String threadId(RecordedThread thread) {
        if (thread == null) return "<unknown>";
        return thread.getJavaThreadId() > 0 ? "java:" + thread.getJavaThreadId() : "os:" + thread.getOSThreadId();
    }

    private static String threadName(RecordedThread thread) {
        if (thread == null) return "<unknown>";
        return thread.getJavaName() != null ? thread.getJavaName() : thread.getOSName();
    }

    private static String thread(RecordedThread thread) { return threadId(thread) + " " + threadName(thread); }

    private static String value(RecordedObject object, String field) {
        return object != null && object.hasField(field) ? String.valueOf((Object) object.getValue(field)) : "NA";
    }

    private static void timeline(BufferedWriter out, RecordedEvent e, String meaning, String details) throws Exception {
        row(out, e.getEventType().getName(), e.getStartTime(), e.getEndTime(), e.getDuration().toNanos(), e.getStartTime().toEpochMilli(),
            value(e, "gcId"), value(e, "safepointId"), thread(e.getThread()), meaning, details);
    }

    private static BufferedWriter writer(Path path) throws Exception {
        return Files.newBufferedWriter(path, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE_NEW);
    }

    private static void row(BufferedWriter out, Object... values) throws Exception {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.write('\t');
            out.write(String.valueOf(values[i]).replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n"));
        }
        out.write('\n');
    }

    private static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = Files.newInputStream(file)) {
            byte[] block = new byte[64 * 1024];
            int n;
            while ((n = input.read(block)) >= 0) if (n > 0) digest.update(block, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
