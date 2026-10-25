/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.content.links.computer;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class ComputerNetworkHandler {
    private final Map<String, Object> slots = new HashMap<String, Object>();
    private final Set<String> dirtyFlags = new HashSet<String>();

    public void set(String slot, Object value) {
        this.slots.put(slot, value);
        this.dirtyFlags.add(slot);
    }

    public boolean isDirty(String slot) {
        return this.dirtyFlags.contains(slot);
    }

    public boolean isAnyDirty() {
        return !this.dirtyFlags.isEmpty();
    }

    public Object peek(String slot) {
        return this.slots.get(slot);
    }

    public Object retrieve(String slot) {
        this.dirtyFlags.remove(slot);
        return this.peek(slot);
    }

    public Map<String, Object> allData() {
        return Collections.unmodifiableMap(this.slots);
    }

    public Map<String, Object> collectData() {
        if (this.dirtyFlags.isEmpty()) {
            return null;
        }
        HashMap<String, Object> delta = new HashMap<String, Object>();
        for (String slot : this.dirtyFlags) {
            delta.put(slot, this.slots.get(slot));
        }
        this.dirtyFlags.clear();
        return delta;
    }
}

