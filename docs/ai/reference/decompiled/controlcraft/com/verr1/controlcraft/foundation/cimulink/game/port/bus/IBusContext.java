/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.bus;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

public interface IBusContext {
    @NotNull
    public Set<NamedComponent> access(String var1);

    @NotNull
    public Set<String> allNames();

    default public Map<String, Set<String>> allOutputPorts() {
        HashMap<String, Set<String>> result = new HashMap<String, Set<String>>();
        this.allNames().forEach(n -> result.put((String)n, this.access((String)n).stream().flatMap(c -> c.outputs().stream()).collect(Collectors.toSet())));
        return result;
    }

    default public Map<String, Set<String>> allInputPorts() {
        HashMap<String, Set<String>> result = new HashMap<String, Set<String>>();
        this.allNames().forEach(n -> result.put((String)n, this.access((String)n).stream().flatMap(c -> c.inputs().stream()).collect(Collectors.toSet())));
        return result;
    }
}

