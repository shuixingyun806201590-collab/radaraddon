/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.standalone.eval;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Evaluator;
import com.verr1.controlcraft.foundation.cimulink.standalone.eval.Val;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public class ValTransit {
    private final Evaluator evaluator;
    private final Map<String, Val> outs;
    private final Map<String, Val> ins;
    private final NamedComponent component;

    public ValTransit(List<Val> inputs, NamedComponent component, Evaluator evaluator) {
        this.outs = component.outputs().stream().map(name -> new Val(this, (String)name)).collect(Collectors.toMap(Val::portName, v -> v));
        this.ins = IntStream.range(0, inputs.size()).collect(HashMap::new, (map, i) -> map.put(component.in(i), (Val)inputs.get(i)), HashMap::putAll);
        this.component = component;
        this.evaluator = evaluator;
    }

    public ValTransit(Map<String, Val> inputs, NamedComponent component, Evaluator evaluator) {
        this.outs = component.outputs().stream().map(name -> new Val(this, (String)name)).collect(Collectors.toMap(Val::portName, v -> v));
        inputs.keySet().forEach(component::in);
        this.ins = inputs;
        this.component = component;
        this.evaluator = evaluator;
    }

    public Evaluator evaluator() {
        return this.evaluator;
    }

    public Map<String, Val> outs() {
        return this.outs;
    }

    public Map<String, Val> ins() {
        return this.ins;
    }

    public NamedComponent component() {
        return this.component;
    }

    public Val out() {
        return this.outs().values().stream().findFirst().orElseThrow();
    }
}

