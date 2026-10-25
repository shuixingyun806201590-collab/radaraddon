package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.DebugLib;

public class ComputerWatcherLib extends DebugLib {
   private int maxInstructions = 10000;
   private int instructionCount = 0;
   private long maxNanos = 2000000L;
   private long startTime = 0L;
   private final ThreadMXBean threadMXBean;
   private long startAllocatedBytes = -1L;
   private long maxAllocatedBytes = 5242880L;

   public ComputerWatcherLib() {
      this.threadMXBean = (ThreadMXBean)ManagementFactory.getThreadMXBean();
      if (this.threadMXBean != null && this.threadMXBean.isThreadAllocatedMemorySupported()) {
         this.threadMXBean.setThreadAllocatedMemoryEnabled(true);
      }
   }

   public void resetForNewExecution() {
      this.instructionCount = 0;
      this.startTime = System.nanoTime();
      if (this.threadMXBean != null && this.threadMXBean.isThreadAllocatedMemoryEnabled()) {
         this.startAllocatedBytes = this.threadMXBean.getThreadAllocatedBytes(Thread.currentThread().getId());
      } else {
         this.startAllocatedBytes = -1L;
      }
   }

   public void setLimits(int maxInstructions, long maxTimeMillis, long maxMemoryBytes) {
      this.maxInstructions = maxInstructions;
      this.maxNanos = maxTimeMillis >= 9223372036854L ? Long.MAX_VALUE : maxTimeMillis * 1000000L;
      this.maxAllocatedBytes = maxMemoryBytes;
   }

   public void onInstruction(int pc, Varargs v, int top) {
      super.onInstruction(pc, v, top);
      this.instructionCount++;
      if (this.instructionCount > this.maxInstructions) {
         throw new LuaError(String.format("Execution Timeout: Script exceeded the maximum allowed instructions (%d steps).", this.maxInstructions));
      } else {
         if (this.instructionCount % 100 == 0) {
            long elapsed = System.nanoTime() - this.startTime;
            if (elapsed > this.maxNanos) {
               throw new LuaError(String.format("Execution Timeout: Script took too long to execute (limit is %.1f ms).", (double)this.maxNanos / 1000000.0));
            }

            if (this.threadMXBean != null && this.startAllocatedBytes != -1L) {
               long currentAllocatedBytes = this.threadMXBean.getThreadAllocatedBytes(Thread.currentThread().getId());
               long allocatedDuringTask = currentAllocatedBytes - this.startAllocatedBytes;
               if (allocatedDuringTask > this.maxAllocatedBytes) {
                  throw new LuaError(
                     String.format("OOM Exception: Script exceeded memory allocation limit (%.2f MB).", (double)this.maxAllocatedBytes / 1024.0 / 1024.0)
                  );
               }
            }
         }
      }
   }
}
