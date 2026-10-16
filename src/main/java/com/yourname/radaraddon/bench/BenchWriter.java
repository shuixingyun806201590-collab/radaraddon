package com.yourname.radaraddon.bench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/** 后台写 CSV，不阻塞服务端线程。失败记 lastError，不往上抛。 */
public final class BenchWriter {
    private final Path csv;
    private final Path summary;
    private final String header;
    private final ConcurrentLinkedQueue<String> queue = new ConcurrentLinkedQueue<>();
    private final Thread thread;
    private volatile boolean stop;
    private volatile String lastError = "";

    public BenchWriter(Path csv, Path summary) {
        this(csv, summary, BenchCsv.HEADER);
    }

    /** W3：-w3.csv 用自己的表头；summary 可为 null（不写汇总）。 */
    public BenchWriter(Path csv, Path summary, String header) {
        this.csv = csv;
        this.summary = summary;
        this.header = header == null ? BenchCsv.HEADER : header;
        this.thread = new Thread(this::loop, "radaraddon-bench-csv");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    public Path csv() {
        return csv;
    }

    public String lastError() {
        return lastError;
    }

    public void enqueue(String line) {
        if (line != null) queue.add(line);
    }

    public void enqueueSummary(String text) {
        if (text == null) return;
        queue.add("\u0001SUMMARY\u0001" + text);
    }

    public void requestStop() {
        stop = true;
        thread.interrupt();
    }

    private void loop() {
        try {
            Path parent = csv.getParent();
            if (parent != null) Files.createDirectories(parent);
            try (BufferedWriter w = Files.newBufferedWriter(csv, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                w.write(header);
                w.newLine();
                w.flush();
                while (!stop || !queue.isEmpty()) {
                    String line = queue.poll();
                    if (line == null) {
                        try {
                            TimeUnit.MILLISECONDS.sleep(20);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                        continue;
                    }
                    if (line.startsWith("\u0001SUMMARY\u0001")) {
                        writeSummary(line.substring("\u0001SUMMARY\u0001".length()));
                        continue;
                    }
                    w.write(line);
                    w.newLine();
                    w.flush();
                }
            }
        } catch (Exception e) {
            lastError = e.toString();
        }
    }

    private void writeSummary(String text) {
        if (summary == null) return;
        try {
            Path parent = summary.getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(summary, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            lastError = e.toString();
        }
    }
}
