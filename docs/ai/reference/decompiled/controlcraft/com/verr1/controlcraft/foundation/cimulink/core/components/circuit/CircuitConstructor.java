/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.components.Component;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.SignalGenerator;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPort;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.core.utils.GraphUtils;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.ComponentNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.ConnectionNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.IoNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import kotlin.Pair;

public class CircuitConstructor {
    private static final String INPUT_NAME = "input@#$%^";
    private static final String OUTPUT_NAME = "output@#$%^";
    boolean used = false;
    Map<String, NamedComponent> components = new HashMap<String, NamedComponent>();
    Map<ComponentPortName, Set<ComponentPortName>> connections = new HashMap<ComponentPortName, Set<ComponentPortName>>();
    Map<ComponentPortName, ComponentPortName> reverseConnections = new HashMap<ComponentPortName, ComponentPortName>();
    Set<ComponentPortName> assigned = new HashSet<ComponentPortName>();
    Map<String, Set<ComponentPortName>> inputs = new HashMap<String, Set<ComponentPortName>>();
    Map<String, ComponentPortName> outputs = new HashMap<String, ComponentPortName>();
    List<ComponentPortName> ordinal2outputPorts;
    List<String> inputNames;
    List<String> outputNames;

    public Circuit build(String name) {
        return (Circuit)this.build().withName(name);
    }

    public CircuitNbt buildContext() {
        if (this.used) {
            throw new IllegalStateException("constructor is already used to build non-context circuit!");
        }
        List<ComponentNbt> componentSummaries = this.components.entrySet().stream().map(e -> {
            String name = (String)e.getKey();
            NamedComponent component = (NamedComponent)e.getValue();
            Summary sum = component.summary();
            return new ComponentNbt(name, sum);
        }).toList();
        List<ConnectionNbt> connectionNbts = this.reverseConnections.entrySet().stream().map(e -> {
            ComponentPortName outputPort = (ComponentPortName)e.getValue();
            ComponentPortName inputPort = (ComponentPortName)e.getKey();
            return new ConnectionNbt(outputPort.componentName(), outputPort.portName(), inputPort.componentName(), inputPort.portName());
        }).toList();
        List<IoNbt> inOuts = Stream.concat(this.inputs.entrySet().stream().flatMap(is -> ((Set)is.getValue()).stream().map(in -> new Pair((Object)((String)is.getKey()), in))).map(cpn -> new IoNbt(true, (String)cpn.getFirst(), ((ComponentPortName)cpn.getSecond()).componentName(), ((ComponentPortName)cpn.getSecond()).portName())), this.outputs.entrySet().stream().map(e -> new IoNbt(false, (String)e.getKey(), ((ComponentPortName)e.getValue()).componentName(), ((ComponentPortName)e.getValue()).portName()))).toList();
        return new CircuitNbt(componentSummaries, connectionNbts, inOuts);
    }

    public Circuit build() {
        this.used = true;
        this.addComponent(INPUT_NAME, (NamedComponent)new Circuit.NamedInput(this.inputs.keySet().stream().toList()));
        this.addComponent(OUTPUT_NAME, (NamedComponent)new Circuit.NamedOutput(this.outputs.keySet().stream().toList()));
        Consumer<Pair> connect = cp_cp -> this.connect((ComponentPortName)cp_cp.getFirst(), (ComponentPortName)cp_cp.getSecond());
        this.inputNames = this.inputs.keySet().stream().toList();
        this.outputNames = this.outputs.keySet().stream().toList();
        this.inputNames.stream().flatMap(e -> this.inputs.get(e).stream().map(cp -> new Pair((Object)new ComponentPortName(INPUT_NAME, (String)e), cp))).forEach(connect);
        this.outputNames.stream().map(e -> new Pair((Object)this.outputs.get(e), (Object)new ComponentPortName(OUTPUT_NAME, (String)e))).forEach(connect);
        this.computeOrdinal();
        HashMap<String, Integer> componentName2componentId = new HashMap<String, Integer>();
        HashMap<ComponentPortName, Integer> outputPort2wireId = new HashMap<ComponentPortName, Integer>();
        AtomicInteger componentId = new AtomicInteger(0);
        this.components.keySet().forEach(k -> componentName2componentId.put((String)k, componentId.getAndIncrement()));
        AtomicInteger wireId = new AtomicInteger(0);
        this.connections.keySet().forEach(k -> outputPort2wireId.put((ComponentPortName)k, wireId.getAndIncrement()));
        HashMap wireId2inputComponentIds = new HashMap();
        this.connections.forEach((cpo, cpi) -> wireId2inputComponentIds.put((Integer)outputPort2wireId.get(cpo), cpi.stream().map(cpin -> new ComponentPort((Integer)componentName2componentId.get(cpin.componentName()), this.components.get(cpin.componentName()).namedInputs().get(cpin.portName()))).toList()));
        HashMap componentId2componentName = new HashMap();
        componentName2componentId.forEach((k, v) -> componentId2componentName.put(v, k));
        HashMap wireId2outputPort = new HashMap();
        outputPort2wireId.forEach((k, v) -> {
            int cid = (Integer)componentName2componentId.get(k.componentName());
            int pid = this.components.get(k.componentName()).namedOutputs().get(k.portName());
            wireId2outputPort.put(v, new ComponentPort(cid, pid));
        });
        List<ComponentPort> wireId2outputComponentPort = IntStream.range(0, wireId.get()).mapToObj(wireId2outputPort::get).toList();
        List<List<ComponentPort>> wire2inputComponentIds = IntStream.range(0, wireId.get()).mapToObj(wireId2inputComponentIds::get).toList();
        List<Component> allComponents = IntStream.range(0, componentId.get()).mapToObj(i -> this.components.get(componentId2componentName.get(i))).toList();
        List<Integer> ordinal2wireId = this.ordinal2outputPorts.stream().map(outputPort2wireId::get).filter(Objects::nonNull).toList();
        int inputId = (Integer)componentName2componentId.get(INPUT_NAME);
        int outputId = (Integer)componentName2componentId.get(OUTPUT_NAME);
        return new Circuit(this.inputNames, this.outputNames, inputId, outputId, allComponents, wireId2outputComponentPort, wire2inputComponentIds, ordinal2wireId);
    }

    public void computeOrdinal() {
        HashMap graph = new HashMap();
        this.connections.keySet().forEach(k -> graph.computeIfAbsent(k, $ -> new HashSet()));
        this.connections.forEach((cpo, cpis) -> cpis.stream().flatMap(cpi -> this.components.get(cpi.componentName()).propagateTo(cpi.portName()).stream().map(outputPortName -> new ComponentPortName(cpi.componentName(), (String)outputPortName))).forEach(subCpo -> graph.computeIfAbsent(cpo, $ -> new HashSet()).add(subCpo)));
        this.ordinal2outputPorts = GraphUtils.TopologySort(graph);
    }

    public CircuitConstructor addComponent(String name, NamedComponent component) {
        if (this.components.containsKey(name)) {
            throw new IllegalArgumentException("component name already exist! : " + name);
        }
        this.components.put(name, component);
        if (component instanceof SignalGenerator) {
            SignalGenerator signalGenerator = (SignalGenerator)component;
            this.defineInput("@" + signalGenerator.name(), signalGenerator.__in(0));
        }
        return this;
    }

    public CircuitConstructor addComponent(NamedComponent ... component) {
        for (NamedComponent comp : component) {
            comp.withName(this.convertedName(comp.name()));
            this.addComponent(comp.name(), comp);
        }
        return this;
    }

    public String convertedName(String name) {
        if (this.components.containsKey(name)) {
            int count = 1;
            while (this.components.containsKey(name + "(" + count + ")")) {
                ++count;
            }
            return name + "(" + count + ")";
        }
        return name;
    }

    public CircuitConstructor connect(String outputComponentName, String outputComponentPortName, String inputComponentName, String inputComponentPortName) {
        this.checkOutputExistence(outputComponentName, outputComponentPortName);
        this.checkInputExistence(inputComponentName, inputComponentPortName);
        this.checkAssigned(inputComponentName, inputComponentPortName);
        this.assign(inputComponentName, inputComponentPortName);
        this.connections.computeIfAbsent(new ComponentPortName(outputComponentName, outputComponentPortName), $ -> new HashSet()).add(new ComponentPortName(inputComponentName, inputComponentPortName));
        this.reverseConnections.put(new ComponentPortName(inputComponentName, inputComponentPortName), new ComponentPortName(outputComponentName, outputComponentPortName));
        return this;
    }

    public CircuitConstructor connect(ComponentPortName cpo, ComponentPortName cpi) {
        return this.connect(cpo.componentName(), cpo.portName(), cpi.componentName(), cpi.portName());
    }

    private void checkOutputExistence(String componentName, String portName) {
        if (!this.components.containsKey(componentName)) {
            throw new IllegalArgumentException("Component not found: " + componentName);
        }
        NamedComponent component = this.components.get(componentName);
        if (!component.namedOutputs().containsKey(portName)) {
            throw new IllegalArgumentException("Output Port not found: " + portName + " in component " + componentName + " valid names: " + String.valueOf(component.outputs()));
        }
    }

    private void checkInputExistence(String componentName, String portName) {
        if (!this.components.containsKey(componentName)) {
            throw new IllegalArgumentException("Component not found: " + componentName);
        }
        NamedComponent component = this.components.get(componentName);
        if (!component.namedInputs().containsKey(portName)) {
            throw new IllegalArgumentException("Input Port not found: " + portName + " in component " + componentName + " valid names: " + String.valueOf(component.inputs()));
        }
    }

    private void checkAssigned(String componentName, String portName) {
        if (this.assigned.contains(new ComponentPortName(componentName, portName)) || ((Set)this.inputs.getOrDefault(componentName, new HashSet())).contains(new ComponentPortName(componentName, portName))) {
            throw new IllegalArgumentException("Input port " + portName + " of component " + componentName + " is already assigned to input.");
        }
    }

    private void assign(String componentName, String portName) {
        this.assigned.add(new ComponentPortName(componentName, portName));
    }

    public CircuitConstructor defineInput(String name, ComponentPortName cp) {
        return this.defineInput(name, cp.componentName(), cp.portName());
    }

    public CircuitConstructor defineInput(String name, ComponentPortName ... cp) {
        for (ComponentPortName c : cp) {
            this.defineInput(name, c.componentName(), c.portName());
        }
        return this;
    }

    public CircuitConstructor connect(ComponentPortName cpo, ComponentPortName ... cpis) {
        for (ComponentPortName cpi : cpis) {
            this.connect(cpo, cpi);
        }
        return this;
    }

    public CircuitConstructor defineOutput(String name, ComponentPortName cp) {
        return this.defineOutput(name, cp.componentName(), cp.portName());
    }

    public CircuitConstructor defineInput(String name, String componentName, String portName) {
        this.checkInputExistence(componentName, portName);
        this.checkAssigned(componentName, portName);
        this.inputs.computeIfAbsent(name, $ -> new HashSet()).add(new ComponentPortName(componentName, portName));
        return this;
    }

    public CircuitConstructor defineOutput(String name, String componentName, String portName) {
        this.checkOutputExistence(componentName, portName);
        this.outputs.put(name, new ComponentPortName(componentName, portName));
        return this;
    }
}

