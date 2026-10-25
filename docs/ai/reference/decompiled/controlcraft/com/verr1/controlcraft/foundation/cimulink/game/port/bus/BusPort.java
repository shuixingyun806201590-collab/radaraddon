/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.collect.Sets
 *  kotlin.Pair
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.bus;

import com.google.common.collect.Sets;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import kotlin.Pair;
import org.jetbrains.annotations.NotNull;

public class BusPort
extends NamedComponent {
    private final IBusContext context;
    private final Set<String> allInNames;
    private final Set<String> allOutNames;
    private final Set<String> allNames;
    private final Map<String, Set<NamedComponent>> cache = new ConcurrentHashMap<String, Set<NamedComponent>>();

    public BusPort(List<String> definedInputs, List<String> definedOutputs, @NotNull IBusContext context) {
        super(definedInputs, definedOutputs);
        this.context = context;
        this.allInNames = definedInputs.stream().map(n -> (String)BusPort.parse(n).getFirst()).collect(Collectors.toSet());
        this.allOutNames = definedOutputs.stream().map(n -> (String)BusPort.parse(n).getFirst()).collect(Collectors.toSet());
        this.allNames = new HashSet<String>(this.allInNames);
        this.allNames.addAll(this.allOutNames);
    }

    public static Pair<String, String> parse(String name) {
        String[] s = name.split(":", 2);
        if (s.length < 2) {
            return new Pair((Object)name, (Object)"");
        }
        return new Pair((Object)s[0], (Object)s[1]);
    }

    public static String compress(String name, String port) {
        return name + ":" + port;
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return List.of();
    }

    @Override
    public void onInputChange(Integer ... inputIndexes) {
    }

    public void updateCache() {
        this.cache.clear();
        this.allNames.forEach(name -> {
            Set<NamedComponent> components = this.context.access((String)name);
            this.cache.put((String)name, Sets.newConcurrentHashSet(components));
        });
    }

    @Override
    public void onPositiveEdge() {
        this.changedInput().forEach(i -> {
            double val = this.retrieveInput((int)i);
            Pair<String, String> parsed = BusPort.parse(this.in((int)i));
            String name = (String)parsed.getFirst();
            String port = (String)parsed.getSecond();
            this.cache.getOrDefault(name, Collections.emptySet()).stream().filter(c -> c.hasInput(port)).forEach(c -> {
                c.input(port, val);
                c.onInputChange(c.in(port));
            });
        });
        this.allOutNames.forEach(s -> this.cache.getOrDefault(s, Collections.emptySet()).forEach(c -> c.outputs().forEach(outPort -> {
            double val = c.peekOutput((String)outPort);
            String compressed = BusPort.compress(s, outPort);
            if (this.hasOutput(compressed)) {
                this.updateOutput(this.out(compressed), val);
            }
        })));
    }
}

