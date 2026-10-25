/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.LuaError
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.DebugLib
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.DebugLib;

public class WatcherLib
extends DebugLib {
    private volatile boolean interrupted = false;
    private final ThreadMXBean threadMXBean = (ThreadMXBean)ManagementFactory.getThreadMXBean();
    private long startAllocatedBytes = -1L;
    private final long maxAllocatedBytes = 0xA00000L;

    public WatcherLib() {
        if (this.threadMXBean != null && this.threadMXBean.isThreadAllocatedMemorySupported()) {
            this.threadMXBean.setThreadAllocatedMemoryEnabled(true);
        }
    }

    public void startMonitor() {
        if (this.threadMXBean != null && this.threadMXBean.isThreadAllocatedMemoryEnabled()) {
            this.startAllocatedBytes = this.threadMXBean.getThreadAllocatedBytes(Thread.currentThread().getId());
        }
        this.interrupted = false;
    }

    public void onInstruction(int i, Varargs varargs, int i1) {
        long currentAllocatedBytes;
        long allocatedDuringTask;
        if (this.interrupted) {
            this.interrupted = false;
            throw new LuaError("Execution interrupted due to timeout!");
        }
        if (this.threadMXBean != null && this.startAllocatedBytes != -1L && i % 1000 == 0 && (allocatedDuringTask = (currentAllocatedBytes = this.threadMXBean.getThreadAllocatedBytes(Thread.currentThread().getId())) - this.startAllocatedBytes) > 0xA00000L) {
            throw new LuaError("OOM Exception: Script exceeded memory allocation limit (10MB).");
        }
    }

    public void interrupt() {
        this.interrupted = true;
    }
}

