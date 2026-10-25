package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.DebugLib;

public class WatcherLib extends DebugLib {
   private volatile boolean interrupted = false;
   private final ThreadMXBean threadMXBean;
   private int maxInstructions = Integer.MAX_VALUE;
   private int instructionCount = 0;
   private long maxNanos = Long.MAX_VALUE;
   private long startTime = 0L;
   private long startAllocatedBytes = -1L;
   private long maxAllocatedBytes = 10485760L;

   public WatcherLib() {
      this.threadMXBean = (ThreadMXBean)ManagementFactory.getThreadMXBean();
      if (this.threadMXBean != null && this.threadMXBean.isThreadAllocatedMemorySupported()) {
         this.threadMXBean.setThreadAllocatedMemoryEnabled(true);
      }
   }

   public void startMonitor() {
      this.resetForNewExecution();
   }

   public void resetForNewExecution() {
      this.instructionCount = 0;
      this.startTime = System.nanoTime();
      if (this.threadMXBean != null && this.threadMXBean.isThreadAllocatedMemoryEnabled()) {
         this.startAllocatedBytes = this.threadMXBean.getThreadAllocatedBytes(Thread.currentThread().getId());
      } else {
         this.startAllocatedBytes = -1L;
      }

      this.interrupted = false;
   }

   public void setLimits(int maxInstructions, long maxTimeMillis, long maxAllocatedBytes) {
      this.maxInstructions = maxInstructions;
      this.maxNanos = maxTimeMillis >= 9223372036854L ? Long.MAX_VALUE : maxTimeMillis * 1000000L;
      this.maxAllocatedBytes = maxAllocatedBytes;
   }

   public void onInstruction(int pc, Varargs varargs, int top) {
      if (this.interrupted) {
         this.interrupted = false;
         throw new LuaError("Execution interrupted due to timeout!");
      } else {
         this.instructionCount++;
         if (this.instructionCount > this.maxInstructions) {
            throw new LuaError(String.format("Execution Timeout: Script exceeded the maximum allowed instructions (%d steps).", this.maxInstructions));
         } else {
            if (this.instructionCount % 100 == 0) {
               long elapsed = System.nanoTime() - this.startTime;
               if (elapsed > this.maxNanos) {
                  throw new LuaError(String.format("Execution Timeout: Script took too long to execute (limit is %.1f ms).", (double)this.maxNanos / 1000000.0));
               }
            }

            if (this.threadMXBean != null && this.startAllocatedBytes != -1L && this.instructionCount % 1000 == 0) {
               long currentAllocatedBytes = this.threadMXBean.getThreadAllocatedBytes(Thread.currentThread().getId());
               long allocatedDuringTask = currentAllocatedBytes - this.startAllocatedBytes;
               if (allocatedDuringTask > this.maxAllocatedBytes) {
                  throw new LuaError("OOM Exception: Script exceeded memory allocation limit (" + this.maxAllocatedBytes / 1024L / 1024L + "MB).");
               }
            }
         }
      }
   }

   public void interrupt() {
      this.interrupted = true;
   }
}
