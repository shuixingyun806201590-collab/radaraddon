package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.ControlCraft;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
   private static final LinkedBlockingQueue<AsyncDebugFileLogger.WriteOperation> QUEUE = new LinkedBlockingQueue<>(8192);
   private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
   private static final AtomicLong DROPPED_OPERATIONS = new AtomicLong(0L);
   private static final Object LIFECYCLE_LOCK = new Object();
   @Nullable
   private static Thread workerThread;

   private AsyncDebugFileLogger() {
   }

   public static void start() {
      synchronized (LIFECYCLE_LOCK) {
         if (!RUNNING.get()) {
            RUNNING.set(true);
            Thread worker = new Thread(AsyncDebugFileLogger::runWorkerLoop, "ControlCraft-DebugFileLogger");
            worker.setDaemon(true);
            worker.start();
            workerThread = worker;
         }
      }
   }

   public static void stop() {
      Thread worker;
      synchronized (LIFECYCLE_LOCK) {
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
         } catch (InterruptedException var3) {
            Thread.currentThread().interrupt();
         }
      }
   }

   public static boolean appendLine(@Nullable String fileName, String message) {
      start();
      return enqueue(new AsyncDebugFileLogger.AppendOperation(normalizeFileName(fileName), Objects.requireNonNullElse(message, "")));
   }

   public static boolean resetFile(@Nullable String fileName) {
      start();
      return enqueue(new AsyncDebugFileLogger.ResetOperation(normalizeFileName(fileName)));
   }

   public static Path getRootDirectory() {
      return ROOT_DIRECTORY;
   }

   public static Path resolvePath(@Nullable String fileName) {
      return ROOT_DIRECTORY.resolve(normalizeFileName(fileName));
   }

   public static String normalizeFileName(@Nullable String rawName) {
      String candidate = rawName == null ? "" : rawName.trim();
      if (candidate.isEmpty()) {
         return "debug.log";
      } else {
         StringBuilder sanitized = new StringBuilder(candidate.length());

         for (int i = 0; i < candidate.length(); i++) {
            char c = candidate.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '.' && c != '_' && c != '-') {
               sanitized.append('_');
            } else {
               sanitized.append(c);
            }
         }

         String normalized = sanitized.toString();

         while (normalized.startsWith(".")) {
            normalized = normalized.substring(1);
         }

         if (normalized.isBlank()) {
            return "debug.log";
         } else {
            if (!normalized.contains(".")) {
               normalized = normalized + ".log";
            }

            return normalized;
         }
      }
   }

   private static boolean enqueue(AsyncDebugFileLogger.WriteOperation operation) {
      boolean accepted = QUEUE.offer(operation);
      if (!accepted) {
         long dropped = DROPPED_OPERATIONS.incrementAndGet();
         if (dropped == 1L || dropped % 100L == 0L) {
            ControlCraft.LOGGER.warn("Async debug log queue is full, dropped {} log operations.", dropped);
         }
      }

      return accepted;
   }

   private static void runWorkerLoop() {
      Map<Path, BufferedWriter> writers = new HashMap<>();
      List<AsyncDebugFileLogger.WriteOperation> batch = new ArrayList<>(128);

      try {
         while (RUNNING.get() || !QUEUE.isEmpty()) {
            AsyncDebugFileLogger.WriteOperation first = QUEUE.poll(500L, TimeUnit.MILLISECONDS);
            if (first == null) {
               flushAll(writers);
            } else {
               batch.add(first);
               QUEUE.drainTo(batch, 127);

               for (AsyncDebugFileLogger.WriteOperation operation : batch) {
                  execute(operation, writers);
               }

               flushAll(writers);
               batch.clear();
            }
         }
      } catch (InterruptedException var9) {
         Thread.currentThread().interrupt();
      } finally {
         AsyncDebugFileLogger.WriteOperation remaining;
         while ((remaining = QUEUE.poll()) != null) {
            execute(remaining, writers);
         }

         flushAll(writers);
         closeAll(writers);
      }
   }

   private static void execute(AsyncDebugFileLogger.WriteOperation operation, Map<Path, BufferedWriter> writers) {
      try {
         if (operation instanceof AsyncDebugFileLogger.AppendOperation append) {
            Path path = resolvePath(append.fileName());
            BufferedWriter writer = writers.computeIfAbsent(path, AsyncDebugFileLogger::openWriter);
            writer.write(append.message());
            if (!append.message().endsWith("\n")) {
               writer.newLine();
            }

            return;
         }

         if (operation instanceof AsyncDebugFileLogger.ResetOperation reset) {
            Path path = resolvePath(reset.fileName());
            BufferedWriter existing = writers.remove(path);
            closeQuietly(existing);
            Files.createDirectories(path.getParent());
            BufferedWriter ignored = Files.newBufferedWriter(
               path, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE
            );
            if (ignored != null) {
               ignored.close();
            }
         }
      } catch (Exception var6) {
         ControlCraft.LOGGER.warn("Failed to write async debug log '{}': {}", operation.fileName(), var6.toString());
      }
   }

   private static BufferedWriter openWriter(Path path) {
      try {
         Files.createDirectories(path.getParent());
         return Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
      } catch (IOException var2) {
         throw new IllegalStateException("Unable to open debug log file " + path, var2);
      }
   }

   private static void flushAll(Map<Path, BufferedWriter> writers) {
      for (BufferedWriter writer : writers.values()) {
         try {
            writer.flush();
         } catch (IOException var4) {
            ControlCraft.LOGGER.warn("Failed to flush async debug log writer: {}", var4.toString());
         }
      }
   }

   private static void closeAll(Map<Path, BufferedWriter> writers) {
      for (BufferedWriter writer : writers.values()) {
         closeQuietly(writer);
      }

      writers.clear();
   }

   private static void closeQuietly(@Nullable BufferedWriter writer) {
      if (writer != null) {
         try {
            writer.close();
         } catch (IOException var2) {
            ControlCraft.LOGGER.warn("Failed to close async debug log writer: {}", var2.toString());
         }
      }
   }

   private static record AppendOperation(String fileName, String message) implements AsyncDebugFileLogger.WriteOperation {
   }

   private static record ResetOperation(String fileName) implements AsyncDebugFileLogger.WriteOperation {
   }

   private sealed interface WriteOperation permits AsyncDebugFileLogger.AppendOperation, AsyncDebugFileLogger.ResetOperation {
      String fileName();
   }
}
