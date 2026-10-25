/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.executor;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.api.operatable.Executable;
import com.verr1.controlcraft.foundation.executor.executables.DeferralExecutable;
import com.verr1.controlcraft.foundation.executor.executables.IntervalExecutable;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

public class Executor {
    private final ConcurrentLinkedDeque<Executable> common = new ConcurrentLinkedDeque();
    private final ConcurrentHashMap<Object, Executable> named = new ConcurrentHashMap();

    public void tick() {
        Executable r;
        Iterator<Executable> it = this.common.iterator();
        while (it.hasNext()) {
            r = it.next();
            r.tick();
            if (r.shouldRun()) {
                r.run();
            }
            if (!r.shouldRemove()) continue;
            r.onRemove();
            it.remove();
        }
        it = this.named.values().iterator();
        while (it.hasNext()) {
            r = it.next();
            r.tick();
            if (r.shouldRun()) {
                r.run();
            }
            if (!r.shouldRemove()) continue;
            r.onRemove();
            it.remove();
        }
    }

    public void execute(Executable task) {
        this.common.add(task);
    }

    public void execute(Object name, Executable task) {
        this.named.put(name, task);
    }

    public void executeIfAbsent(Object name, Executable task) {
        this.named.putIfAbsent(name, task);
    }

    public void executeLater(Runnable task, int tick) {
        if (tick <= 0) {
            ControlCraft.LOGGER.warn("task will probably be neglected because deferral tick is <= 0, set tick = 1 if you want it to execute next tick");
        }
        this.common.add(new DeferralExecutable(task, tick));
    }

    public void executeOnSchedule(Runnable task, int interval, int cycles) {
        this.common.add(new IntervalExecutable(task, interval, cycles));
    }

    public void executeLater(Object name, Runnable task, int tick) {
        if (tick <= 0) {
            ControlCraft.LOGGER.warn("task will probably be neglected because deferral tick is <= 0, set tick = 1 if you want it to execute next tick task key: {}", name);
        }
        this.named.put(name, new DeferralExecutable(task, tick));
    }

    public void executeLaterIfAbsent(Object name, Runnable task, int tick) {
        if (tick <= 0) {
            ControlCraft.LOGGER.warn("a task will probably be neglected because deferral tick is <= 0, set tick = 1 if you want it to execute next tick task key: {}", name);
        }
        this.named.putIfAbsent(name, new DeferralExecutable(task, tick));
    }

    public void execute(Object name, Runnable task) {
        this.executeLater(name, task, 1);
    }

    public void executeIfAbsent(Object name, Runnable task) {
        this.executeLaterIfAbsent(name, task, 1);
    }

    public void execute(Runnable task) {
        this.executeLater(task, 1);
    }

    public void executeOnSchedule(Object name, Runnable task, int interval, int cycles) {
        this.named.put(name, new IntervalExecutable(task, interval, cycles));
    }

    public void executeOnScheduleIfAbsent(Object name, Runnable task, int interval, int cycles) {
        this.named.putIfAbsent(name, new IntervalExecutable(task, interval, cycles));
    }
}

