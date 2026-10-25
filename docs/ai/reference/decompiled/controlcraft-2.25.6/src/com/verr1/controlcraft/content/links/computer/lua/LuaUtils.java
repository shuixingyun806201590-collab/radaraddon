package com.verr1.controlcraft.content.links.computer.lua;

import com.sun.management.ThreadMXBean;
import com.verr1.controlcraft.content.links.computer.lua.libs.ComputerWatcherLib;
import com.verr1.controlcraft.foundation.cimulink.core.components.lua.WatcherLib;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.LuaOvertimeException;
import com.verr1.controlcraft.foundation.cimulink.game.exceptions.UndefineMethodException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;

public class LuaUtils {
   public static final int DEFAULT_LOAD_MAX_INSTRUCTIONS = Integer.MAX_VALUE;
   public static final long DEFAULT_LOAD_MAX_TIME_MILLIS = 1000L;
   public static final long DEFAULT_LOAD_MAX_ALLOCATED_BYTES = 2305843009213693951L;
   private static final Pattern LUA_ERROR_CLASS_PREFIX = Pattern.compile("^org\\.luaj\\.vm2\\.LuaError:\\s*");
   private static final Pattern EMBEDDED_CHUNK_SOURCE = Pattern.compile("(?s)\\[string\\s+\".*?\"\\]");
   private static final Pattern LINE_AND_MESSAGE = Pattern.compile("(?m)(?:\\[script\\]|[^\\r\\n:]+):(\\d+):\\s*([^\\r\\n]+)");
   private static final ThreadMXBean THREAD_MX_BEAN;

   public static LuaTable makeTable(Map<String, Object> map) {
      LuaTable table = new LuaTable();

      for (Entry<String, Object> entry : map.entrySet()) {
         table.set(entry.getKey(), toLuaValue(entry.getValue()));
      }

      return table;
   }

   public static LuaValue toLuaValue(Object value) {
      if (value == null) {
         return LuaValue.NIL;
      } else if (value instanceof LuaValue) {
         return (LuaValue)value;
      } else if (value instanceof Boolean bool) {
         return LuaValue.valueOf(bool);
      } else if (value instanceof Number number) {
         return LuaValue.valueOf(number.doubleValue());
      } else if (value instanceof CharSequence text) {
         return LuaValue.valueOf(text.toString());
      } else if (value instanceof Map<?, ?> map) {
         LuaTable table = new LuaTable();
         map.forEach((key, nestedValue) -> {
            if (key != null) {
               table.set(String.valueOf(key), toLuaValue(nestedValue));
            }
         });
         return table;
      } else if (value instanceof Collection<?> collection) {
         LuaTable table = new LuaTable();
         int index = 1;

         for (Object item : collection) {
            table.set(index++, toLuaValue(item));
         }

         return table;
      } else if (!value.getClass().isArray()) {
         return (LuaValue)(value.getClass().isEnum() ? LuaValue.valueOf(((Enum)value).name().toLowerCase()) : CoerceJavaToLua.coerce(value));
      } else {
         LuaTable table = new LuaTable();
         int length = Array.getLength(value);

         for (int i = 0; i < length; i++) {
            table.set(i + 1, toLuaValue(Array.get(value, i)));
         }

         return table;
      }
   }

   public static Object toJavaValue(LuaValue value) {
      return toJavaValue(value, 0, new IdentityHashMap<>());
   }

   private static Object toJavaValue(LuaValue value, int depth, IdentityHashMap<Object, Boolean> visited) {
      if (value == null || value.isnil()) {
         return null;
      } else if (depth > 32) {
         return value.tojstring();
      } else if (value.isboolean()) {
         return value.toboolean();
      } else if (value.isnumber()) {
         return value.checkdouble();
      } else if (value.isstring()) {
         return value.checkjstring();
      } else if (value.istable()) {
         LuaTable table = value.checktable();
         if (visited.containsKey(table)) {
            return "<cycle>";
         } else {
            visited.put(table, Boolean.TRUE);

            Object var4;
            try {
               var4 = luaTableToJava(table, depth + 1, visited);
            } finally {
               visited.remove(table);
            }

            return var4;
         }
      } else if (value.isuserdata()) {
         Object userdata = value.touserdata();
         return userdata == null ? value.tojstring() : userdata;
      } else {
         return value.tojstring();
      }
   }

   private static Object luaTableToJava(LuaTable table, int depth, IdentityHashMap<Object, Boolean> visited) {
      List<LuaValue> keys = collectLuaTableKeys(table);
      boolean contiguousArray = !keys.isEmpty();
      int arrayLength = 0;

      for (LuaValue key : keys) {
         int index = positiveIntegerKey(key);
         if (index <= 0) {
            contiguousArray = false;
            break;
         }

         arrayLength = Math.max(arrayLength, index);
      }

      if (contiguousArray) {
         for (int index = 1; index <= arrayLength; index++) {
            if (table.get(index).isnil()) {
               contiguousArray = false;
               break;
            }
         }
      }

      if (contiguousArray) {
         List<Object> list = new ArrayList<>(arrayLength);

         for (int indexx = 1; indexx <= arrayLength; indexx++) {
            list.add(toJavaValue(table.get(indexx), depth, visited));
         }

         return list;
      } else {
         Map<String, Object> map = new LinkedHashMap<>();

         for (LuaValue key : keys) {
            map.put(keyToJavaString(key), toJavaValue(table.get(key), depth, visited));
         }

         return map;
      }
   }

   private static List<LuaValue> collectLuaTableKeys(LuaTable table) {
      List<LuaValue> keys = new ArrayList<>();
      LuaValue key = LuaValue.NIL;

      while (true) {
         Varargs next = table.next(key);
         key = next.arg1();
         if (key.isnil()) {
            return keys;
         }

         keys.add(key);
      }
   }

   private static int positiveIntegerKey(LuaValue value) {
      if (!value.isnumber()) {
         return -1;
      } else {
         double number = value.checkdouble();
         int integer = (int)number;
         return integer > 0 && number == (double)integer ? integer : -1;
      }
   }

   private static String keyToJavaString(LuaValue key) {
      if (key.isstring()) {
         return key.checkjstring();
      } else if (key.isnumber()) {
         double number = key.checkdouble();
         long integral = (long)number;
         return (double)integral == number ? Long.toString(integral) : Double.toString(number);
      } else {
         return key.isboolean() ? Boolean.toString(key.toboolean()) : key.tojstring();
      }
   }

   public static LuaValue loadFunctionBlock(String code, String functionName, Globals luaGlobal) throws UndefineMethodException, LuaOvertimeException, CompletionException {
      return loadFunctionBlock(code, functionName, luaGlobal, Integer.MAX_VALUE, 1000L, 2305843009213693951L);
   }

   public static LuaValue loadFunctionBlock(
      String code, String functionName, Globals luaGlobal, int maxInstructions, long maxTimeMillis, long maxAllocatedBytes
   ) throws UndefineMethodException, LuaOvertimeException, CompletionException {
      long timeoutMillis = Math.max(1L, maxTimeMillis);
      CompletableFuture<LuaValue> future = CompletableFuture.<LuaValue>supplyAsync(() -> {
         LuaUtils.LoadMonitor monitor = LuaUtils.LoadMonitor.start(timeoutMillis, maxAllocatedBytes);
         prepareLoadWatcher(luaGlobal, maxInstructions, timeoutMillis, maxAllocatedBytes);
         LuaValue chunk = luaGlobal.load(code, "computer_" + functionName + ".lua");
         monitor.checkNow("load");
         chunk.call();
         monitor.checkNow("initialization");
         return luaGlobal.get(functionName);
      }).completeOnTimeout(LuaValue.NIL, timeoutMillis, TimeUnit.MILLISECONDS);

      try {
         LuaValue loopFunc = future.join();
         if (loopFunc == LuaValue.NIL) {
            if (future.isDone()) {
               throw new UndefineMethodException(functionName + " is not present!");
            } else {
               throw new LuaOvertimeException("Compiling Lua script overtime!");
            }
         } else {
            return loopFunc;
         }
      } catch (CompletionException var15) {
         Throwable cause = var15.getCause();
         if (cause instanceof LuaError luaError) {
            throw luaError;
         } else if (cause instanceof LuaOvertimeException luaOvertimeException) {
            throw luaOvertimeException;
         } else {
            throw new RuntimeException(var15);
         }
      }
   }

   public static Optional<LuaValue> safeLoadValue(String code, String functionName, Globals luaGlobal) {
      return safeLoadValue(code, functionName, luaGlobal, Integer.MAX_VALUE, 1000L, 2305843009213693951L);
   }

   public static Optional<LuaValue> safeLoadValue(
      String code, String functionName, Globals luaGlobal, int maxInstructions, long maxTimeMillis, long maxAllocatedBytes
   ) {
      try {
         return Optional.of(loadFunctionBlock(code, functionName, luaGlobal, maxInstructions, maxTimeMillis, maxAllocatedBytes));
      } catch (Exception var9) {
         return Optional.empty();
      }
   }

   private static void prepareLoadWatcher(Globals luaGlobal, int maxInstructions, long maxTimeMillis, long maxAllocatedBytes) {
      DebugLib debugLib = luaGlobal.debuglib;
      if (debugLib instanceof ComputerWatcherLib watcher) {
         watcher.setLimits(maxInstructions, maxTimeMillis, maxAllocatedBytes);
         watcher.resetForNewExecution();
      } else {
         if (debugLib instanceof WatcherLib watcher) {
            watcher.setLimits(maxInstructions, maxTimeMillis, maxAllocatedBytes);
            watcher.resetForNewExecution();
         }
      }
   }

   public static String sanitizeLuaError(LuaError message) {
      return sanitizeLuaError(message.getMessage());
   }

   public static String sanitizeLuaError(LuaError message, int maxLen) {
      String err = sanitizeLuaError(message.getMessage());
      return err.substring(0, Math.min(err.length(), maxLen));
   }

   public static String sanitizeLuaError(String message) {
      if (message != null && !message.isBlank()) {
         String normalized = message.replace("\r\n", "\n").replace('\r', '\n').trim();
         normalized = LUA_ERROR_CLASS_PREFIX.matcher(normalized).replaceFirst("");
         String compact = EMBEDDED_CHUNK_SOURCE.matcher(normalized).replaceAll("[script]");
         Matcher matcher = LINE_AND_MESSAGE.matcher(compact);
         if (matcher.find()) {
            return "line " + matcher.group(1) + ": " + matcher.group(2).trim();
         } else {
            int lineBreak = compact.indexOf(10);
            String firstLine = lineBreak >= 0 ? compact.substring(0, lineBreak) : compact;
            return firstLine.trim();
         }
      } else {
         return "Unknown Lua error";
      }
   }

   static {
      ThreadMXBean threadMxBean = null;

      try {
         threadMxBean = (ThreadMXBean)ManagementFactory.getThreadMXBean();
         if (threadMxBean.isThreadAllocatedMemorySupported()) {
            threadMxBean.setThreadAllocatedMemoryEnabled(true);
         }
      } catch (RuntimeException var2) {
         threadMxBean = null;
      }

      THREAD_MX_BEAN = threadMxBean;
   }

   private static record LoadMonitor(long startTimeNanos, long maxTimeMillis, long startAllocatedBytes, long maxAllocatedBytes) {
      static LuaUtils.LoadMonitor start(long maxTimeMillis, long maxAllocatedBytes) {
         long startAllocatedBytes = -1L;
         if (LuaUtils.THREAD_MX_BEAN != null && LuaUtils.THREAD_MX_BEAN.isThreadAllocatedMemoryEnabled()) {
            startAllocatedBytes = LuaUtils.THREAD_MX_BEAN.getThreadAllocatedBytes(Thread.currentThread().getId());
         }

         return new LuaUtils.LoadMonitor(System.nanoTime(), maxTimeMillis, startAllocatedBytes, maxAllocatedBytes);
      }

      void checkNow(String stage) {
         long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - this.startTimeNanos);
         if (elapsedMillis > this.maxTimeMillis) {
            throw new LuaOvertimeException("Loading Lua script overtime during " + stage + "!");
         } else {
            if (LuaUtils.THREAD_MX_BEAN != null && this.startAllocatedBytes >= 0L) {
               long allocatedDuringTask = LuaUtils.THREAD_MX_BEAN.getThreadAllocatedBytes(Thread.currentThread().getId()) - this.startAllocatedBytes;
               if (allocatedDuringTask > this.maxAllocatedBytes) {
                  throw new LuaError(
                     String.format(
                        "OOM Exception: Loading Lua script exceeded memory allocation limit (%.2f MB).", (double)this.maxAllocatedBytes / 1024.0 / 1024.0
                     )
                  );
               }
            }
         }
      }
   }
}
