/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

public class MutablePlant
extends NamedComponent {
    private final List<BiConsumer<MutablePlant, Double>> inputHandlers;
    private final List<Function<MutablePlant, Double>> outputHandlers;

    protected MutablePlant(builder initContext) {
        super(initContext.inputs, initContext.outputs);
        this.inputHandlers = List.copyOf(initContext.inputHandlers);
        this.outputHandlers = List.copyOf(initContext.outputHandlers);
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return List.of();
    }

    @Override
    public void onInputChange(Integer ... inputIndexes) {
    }

    protected void prePositiveEdge() {
    }

    protected void postPositiveEdge() {
    }

    @Override
    public void onPositiveEdge() {
        try {
            this.prePositiveEdge();
            this.changedInput().forEach(i -> this.inputHandlers.get((int)i).accept(this, this.retrieveInput((int)i)));
            this.updateOutput(this.outputHandlers.stream().map(h -> (Double)h.apply(this)).toList());
            this.postPositiveEdge();
        }
        catch (RuntimeException e) {
            ControlCraft.LOGGER.info("error during MutablePlant onPositiveEdge: self class: {}, {}", this.getClass(), (Object)e.getMessage());
            throw e;
        }
    }

    public static class builder {
        List<String> inputs = new ArrayList<String>();
        List<BiConsumer<MutablePlant, Double>> inputHandlers = new ArrayList<BiConsumer<MutablePlant, Double>>();
        List<String> outputs = new ArrayList<String>();
        List<Function<MutablePlant, Double>> outputHandlers = new ArrayList<Function<MutablePlant, Double>>();

        public builder in(String name, BiConsumer<MutablePlant, Double> inputHandle) {
            this.inputs.add(name);
            this.inputHandlers.add(inputHandle);
            return this;
        }

        public builder out(String name, Function<MutablePlant, Double> outputHandle) {
            this.outputs.add(name);
            this.outputHandlers.add(outputHandle);
            return this;
        }
    }
}

