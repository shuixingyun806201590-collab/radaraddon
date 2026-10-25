/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class Plant
extends NamedComponent {
    private final List<Consumer<Double>> inputHandlers;
    private final List<Supplier<Double>> outputHandlers;

    protected Plant(builder initContext) {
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

    @Override
    public void onPositiveEdge() {
        try {
            this.changedInput().forEach(i -> this.inputHandlers.get((int)i).accept(this.retrieveInput((int)i)));
            this.updateOutput(this.outputHandlers.stream().map(Supplier::get).map(Objects::requireNonNull).toList());
        }
        catch (RuntimeException e) {
            ControlCraft.LOGGER.info("error during Plant onPositiveEdge, self class: {}, {}", this.getClass(), (Object)e.getMessage());
            throw e;
        }
    }

    public static class builder {
        List<String> inputs = new ArrayList<String>();
        List<Consumer<Double>> inputHandlers = new ArrayList<Consumer<Double>>();
        List<String> outputs = new ArrayList<String>();
        List<Supplier<Double>> outputHandlers = new ArrayList<Supplier<Double>>();

        public builder in(String name, Consumer<Double> inputHandle) {
            this.inputs.add(name);
            this.inputHandlers.add(inputHandle);
            return this;
        }

        public builder out(String name, Supplier<Double> outputHandle) {
            this.outputs.add(name);
            this.outputHandlers.add(outputHandle);
            return this;
        }
    }
}

