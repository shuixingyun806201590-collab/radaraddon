/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.Circuit;
import com.verr1.controlcraft.foundation.cimulink.core.components.circuit.CircuitValidator;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPort;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import java.lang.invoke.CallSite;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import kotlin.Pair;

public class CircuitDebugger {
    private final Circuit toDebug;
    private final Map<ComponentPortName, Integer> oiMap = new HashMap<ComponentPortName, Integer>();
    private final Map<ComponentPortName, Integer> ioMap = new HashMap<ComponentPortName, Integer>();
    private final List<ComponentPortName> trackedPort = new ArrayList<ComponentPortName>();

    public CircuitDebugger(Circuit toDebug) {
        this.toDebug = toDebug;
        CircuitValidator.Assert(toDebug);
        Set<ConnectionId> connectionIds = this.observeConnections();
        connectionIds.forEach(cid -> {
            this.oiMap.put(cid.cpo, cid.wireId());
            this.ioMap.put(cid.cpi, cid.wireId());
        });
    }

    public Set<ConnectionId> observeConnections() {
        int wireCount = this.toDebug.wireId2inputComponentPorts.size();
        return IntStream.range(0, wireCount).boxed().flatMap(i -> this.toDebug.wireId2inputComponentPorts.get((int)i).stream().map(cpi -> new Pair(i, (Object)new Pair((Object)this.toDebug.wireId2outputComponentPort.get((int)i), cpi)))).map(wi_cpi_cpo -> new ConnectionId(this.mapOutput((ComponentPort)((Pair)wi_cpi_cpo.getSecond()).getFirst()), this.mapInput((ComponentPort)((Pair)wi_cpi_cpo.getSecond()).getSecond()), (Integer)wi_cpi_cpo.getFirst())).collect(Collectors.toSet());
    }

    public static void PrintOutputs(Circuit c) {
        StringBuilder sb = new StringBuilder();
        c.outputs().forEach(o_name -> sb.append((String)o_name).append(": ").append(c.output((String)o_name)).append(" "));
        System.out.println("Outputs: " + String.valueOf(sb));
    }

    private int wireIdOf(ComponentPortName cp) {
        if (this.ioMap.containsKey(cp)) {
            return this.ioMap.get(cp);
        }
        if (this.oiMap.containsKey(cp)) {
            return this.oiMap.get(cp);
        }
        return this.badPort(cp);
    }

    private int badPort(ComponentPortName cp) {
        throw new IllegalArgumentException("cp: " + String.valueOf(cp) + " does not exist!, inputs: " + String.valueOf(this.ioMap.keySet()) + " outputs: " + String.valueOf(this.oiMap.keySet()));
    }

    public void printOutputs() {
        StringBuilder sb = new StringBuilder();
        this.toDebug.outputs().forEach(o_name -> sb.append((String)o_name).append(": ").append(this.toDebug.output((String)o_name)).append(" "));
        System.out.println("Outputs: " + String.valueOf(sb));
    }

    public void printOutputs(Function<Double, String> formatter, ComponentPortName ... names) {
        StringBuilder sb = new StringBuilder();
        for (ComponentPortName name : names) {
            int wireId = this.wireIdOf(name);
            ComponentPort cp = this.toDebug.wireId2outputComponentPort.get(wireId);
            double out = this.toDebug.components.get(cp.componentId()).peekOutput(cp.portId());
            sb.append(name).append(" ").append(formatter.apply(out)).append("|");
        }
        System.out.println("Port Values: " + String.valueOf(sb));
    }

    public void track(ComponentPortName ... names) {
        this.trackedPort.clear();
        for (ComponentPortName name : names) {
            if (!this.ioMap.containsKey(name) && !this.oiMap.containsKey(name)) {
                this.badPort(name);
            }
            this.trackedPort.add(name);
        }
    }

    public void trackAllOut() {
        this.trackedPort.clear();
        this.trackedPort.addAll(this.oiMap.keySet());
    }

    public void trackOut() {
        this.track((ComponentPortName[])this.toDebug.outputs().stream().map(this.toDebug::__out).toArray(ComponentPortName[]::new));
    }

    public void printTracked(Function<Double, String> formatter) {
        this.printOutputs(formatter, this.trackedPort.toArray(new ComponentPortName[0]));
    }

    public void printTracked() {
        this.printOutputs(d -> "" + d, this.trackedPort.toArray(new ComponentPortName[0]));
    }

    public static void PrintConnections(Collection<ConnectionId> connectionIds) {
        System.out.println("Observed Connections: ");
        ArrayList<CallSite> prints = new ArrayList<CallSite>();
        for (ConnectionId c : connectionIds) {
            prints.add((CallSite)((Object)("out: " + String.valueOf(c.cpo()) + " in: " + String.valueOf(c.cpi()) + " wid: " + c.wireId)));
        }
        prints.stream().sorted().forEach(System.out::println);
    }

    public static List<String> PrintConnectionsAsString(Collection<ConnectionId> connectionIds) {
        ArrayList<String> connections = new ArrayList<String>();
        for (ConnectionId c : connectionIds) {
            connections.add("out: " + String.valueOf(c.cpo()) + " in: " + String.valueOf(c.cpi()) + " wid: " + c.wireId);
        }
        return connections;
    }

    public void printConnections() {
        CircuitDebugger.PrintConnections(this.observeConnections());
    }

    public List<String> printConnectionsAsString() {
        return CircuitDebugger.PrintConnectionsAsString(this.observeConnections());
    }

    public void printPropagation() {
        StringBuilder sb = new StringBuilder();
        IntStream.range(0, this.toDebug.n()).mapToObj(i -> new Pair((Object)this.toDebug.__in(i), this.toDebug.propagateTo(i).stream().map(this.toDebug::__out))).forEach(p -> sb.append(p.getFirst()).append("-->").append(((Stream)p.getSecond()).toList()).append("\n"));
        System.out.println(sb);
    }

    private ComponentPortName mapOutput(ComponentPort cp) {
        NamedComponent nc = (NamedComponent)this.toDebug.components.get(cp.componentId());
        return new ComponentPortName(nc.name(), nc.outputs().get(cp.portId()));
    }

    private ComponentPortName mapInput(ComponentPort cp) {
        NamedComponent nc = (NamedComponent)this.toDebug.components.get(cp.componentId());
        return new ComponentPortName(nc.name(), nc.inputs().get(cp.portId()));
    }

    public void trackWithPeriod(double ts, double observePeriod, double span) {
        for (double t = 0.0; t < span; t += observePeriod) {
            int step = 0;
            while ((double)step < observePeriod / ts) {
                this.toDebug.cycle();
                ++step;
            }
            System.out.printf("Time: %.4f%n", t);
            this.printTracked(d -> String.format("%.4f", d));
        }
    }

    public record ConnectionId(ComponentPortName cpo, ComponentPortName cpi, int wireId) {
    }
}

