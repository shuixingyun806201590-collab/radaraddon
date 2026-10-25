/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraftforge.fml.loading.FMLPaths
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.ControlCraft;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

public final class AsyncDebugFileLogger {
    private static final Path ROOT_DIRECTORY = FMLPaths.GAMEDIR.get().resolve("controlcraft-debug").resolve("lua");
    private static final int MAX_PENDING_OPERATIONS = 8192;
    private static final int MAX_BATCH_SIZE = 128;
    private static final LinkedBlockingQueue<WriteOperation> QUEUE = new LinkedBlockingQueue(8192);
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final AtomicLong DROPPED_OPERATIONS = new AtomicLong(0L);
    private static final Object LIFECYCLE_LOCK = new Object();
    @Nullable
    private static Thread workerThread;

    private AsyncDebugFileLogger() {
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void start() {
        Object object = LIFECYCLE_LOCK;
        synchronized (object) {
            if (RUNNING.get()) {
                return;
            }
            RUNNING.set(true);
            Thread worker = new Thread(AsyncDebugFileLogger::runWorkerLoop, "ControlCraft-DebugFileLogger");
            worker.setDaemon(true);
            worker.start();
            workerThread = worker;
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void stop() {
        Thread worker;
        Object object = LIFECYCLE_LOCK;
        synchronized (object) {
            if (!RUNNING.get()) {
                return;
            }
            RUNNING.set(false);
            worker = workerThread;
            if (worker != null) {
                worker.interrupt();
            }
            workerThread = null;
        }
        if (worker != null) {
            try {
                worker.join(3000L);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public static boolean appendLine(@Nullable String fileName, String message) {
        AsyncDebugFileLogger.start();
        return AsyncDebugFileLogger.enqueue(new AppendOperation(AsyncDebugFileLogger.normalizeFileName(fileName), Objects.requireNonNullElse(message, "")));
    }

    public static boolean resetFile(@Nullable String fileName) {
        AsyncDebugFileLogger.start();
        return AsyncDebugFileLogger.enqueue(new ResetOperation(AsyncDebugFileLogger.normalizeFileName(fileName)));
    }

    public static Path getRootDirectory() {
        return ROOT_DIRECTORY;
    }

    public static Path resolvePath(@Nullable String fileName) {
        return ROOT_DIRECTORY.resolve(AsyncDebugFileLogger.normalizeFileName(fileName));
    }

    public static String normalizeFileName(@Nullable String rawName) {
        String candidate;
        String string = candidate = rawName == null ? "" : rawName.trim();
        if (candidate.isEmpty()) {
            return "debug.log";
        }
        StringBuilder sanitized = new StringBuilder(candidate.length());
        for (int i = 0; i < candidate.length(); ++i) {
            char c = candidate.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '-') {
                sanitized.append(c);
                continue;
            }
            sanitized.append('_');
        }
        Object normalized = sanitized.toString();
        while (((String)normalized).startsWith(".")) {
            normalized = ((String)normalized).substring(1);
        }
        if (((String)normalized).isBlank()) {
            return "debug.log";
        }
        if (!((String)normalized).contains(".")) {
            normalized = (String)normalized + ".log";
        }
        return normalized;
    }

    private static boolean enqueue(WriteOperation operation) {
        long dropped;
        boolean accepted = QUEUE.offer(operation);
        if (!(accepted || (dropped = DROPPED_OPERATIONS.incrementAndGet()) != 1L && dropped % 100L != 0L)) {
            ControlCraft.LOGGER.warn("Async debug log queue is full, dropped {} log operations.", (Object)dropped);
        }
        return accepted;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private static void runWorkerLoop() {
        HashMap<Path, BufferedWriter> writers = new HashMap<Path, BufferedWriter>();
        ArrayList<WriteOperation> batch = new ArrayList<WriteOperation>(128);
        try {
            while (RUNNING.get() || !QUEUE.isEmpty()) {
                WriteOperation first = QUEUE.poll(500L, TimeUnit.MILLISECONDS);
                if (first == null) {
                    AsyncDebugFileLogger.flushAll(writers);
                    continue;
                }
                batch.add(first);
                QUEUE.drainTo(batch, 127);
                for (WriteOperation operation : batch) {
                    AsyncDebugFileLogger.execute(operation, writers);
                }
                AsyncDebugFileLogger.flushAll(writers);
                batch.clear();
            }
        }
        catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        finally {
            WriteOperation remaining;
            while ((remaining = QUEUE.poll()) != null) {
                AsyncDebugFileLogger.execute(remaining, writers);
            }
            AsyncDebugFileLogger.flushAll(writers);
            AsyncDebugFileLogger.closeAll(writers);
        }
    }

    private static void execute(WriteOperation operation, Map<Path, BufferedWriter> writers) {
        try {
            if (operation instanceof AppendOperation) {
                AppendOperation append = (AppendOperation)operation;
                Path path = AsyncDebugFileLogger.resolvePath(append.fileName());
                BufferedWriter writer = writers.computeIfAbsent(path, AsyncDebugFileLogger::openWriter);
                writer.write(append.message());
                if (!append.message().endsWith("\n")) {
                    writer.newLine();
                }
                return;
            }
            if (operation instanceof ResetOperation) {
                ResetOperation reset = (ResetOperation)operation;
                Path path = AsyncDebugFileLogger.resolvePath(reset.fileName());
                BufferedWriter existing = writers.remove(path);
                AsyncDebugFileLogger.closeQuietly(existing);
                Files.createDirectories(path.getParent(), new FileAttribute[0]);
                BufferedWriter ignored = Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                if (ignored != null) {
                    ignored.close();
                }
            }
        }
        catch (Exception e) {
            ControlCraft.LOGGER.warn("Failed to write async debug log '{}': {}", (Object)operation.fileName(), (Object)e.toString());
        }
    }

    private static BufferedWriter openWriter(Path path) {
        try {
            Files.createDirectories(path.getParent(), new FileAttribute[0]);
            return Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
        }
        catch (IOException e) {
            throw new IllegalStateException("Unable to open debug log file " + String.valueOf(path), e);
        }
    }

    private static void flushAll(Map<Path, BufferedWriter> writers) {
        for (BufferedWriter writer : writers.values()) {
            try {
                writer.flush();
            }
            catch (IOException e) {
                ControlCraft.LOGGER.warn("Failed to flush async debug log writer: {}", (Object)e.toString());
            }
        }
    }

    private static void closeAll(Map<Path, BufferedWriter> writers) {
        for (BufferedWriter writer : writers.values()) {
            AsyncDebugFileLogger.closeQuietly(writer);
        }
        writers.clear();
    }

    private static void closeQuietly(@Nullable BufferedWriter writer) {
        if (writer == null) {
            return;
        }
        try {
            writer.close();
        }
        catch (IOException e) {
            ControlCraft.LOGGER.warn("Failed to close async debug log writer: {}", (Object)e.toString());
        }
    }

    private record AppendOperation(String fileName, String message) implements WriteOperation
    {
    }

    /*
     * Uses 'sealed' constructs - enablewith --sealed true
     */
    private static interface WriteOperation {
        public String fileName();
    }

    private record ResetOperation(String fileName) implements WriteOperation
    {
    }
}

