package com.verr1.controlcraft.foundation.cimulink.core.components.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPort;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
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
   private final Map<ComponentPortName, Integer> oiMap = new HashMap<>();
   private final Map<ComponentPortName, Integer> ioMap = new HashMap<>();
   private final List<ComponentPortName> trackedPort = new ArrayList<>();

   public CircuitDebugger(Circuit toDebug) {
      this.toDebug = toDebug;
      CircuitValidator.Assert(toDebug);
      Set<CircuitDebugger.ConnectionId> connectionIds = this.observeConnections();
      connectionIds.forEach(cid -> {
         this.oiMap.put(cid.cpo, cid.wireId());
         this.ioMap.put(cid.cpi, cid.wireId());
      });
   }

   public Set<CircuitDebugger.ConnectionId> observeConnections() {
      int wireCount = this.toDebug.wireId2inputComponentPorts.size();
      return IntStream.range(0, wireCount)
         .boxed()
         .flatMap(
            i -> this.toDebug.wireId2inputComponentPorts.get(i).stream().map(cpi -> new Pair(i, new Pair(this.toDebug.wireId2outputComponentPort.get(i), cpi)))
         )
         .map(
            wi_cpi_cpo -> new CircuitDebugger.ConnectionId(
                  this.mapOutput((ComponentPort)((Pair)wi_cpi_cpo.getSecond()).getFirst()),
                  this.mapInput((ComponentPort)((Pair)wi_cpi_cpo.getSecond()).getSecond()),
                  (Integer)wi_cpi_cpo.getFirst()
               )
         )
         .collect(Collectors.toSet());
   }

   public static void PrintOutputs(Circuit c) {
      StringBuilder sb = new StringBuilder();
      c.outputs().forEach(o_name -> sb.append(o_name).append(": ").append(c.output(o_name)).append(" "));
      System.out.println("Outputs: " + sb);
   }

   private int wireIdOf(ComponentPortName cp) {
      if (this.ioMap.containsKey(cp)) {
         return this.ioMap.get(cp);
      } else {
         return this.oiMap.containsKey(cp) ? this.oiMap.get(cp) : this.badPort(cp);
      }
   }

   private int badPort(ComponentPortName cp) {
      throw new IllegalArgumentException("cp: " + cp + " does not exist!, inputs: " + this.ioMap.keySet() + " outputs: " + this.oiMap.keySet());
   }

   public void printOutputs() {
      StringBuilder sb = new StringBuilder();
      this.toDebug.outputs().forEach(o_name -> sb.append(o_name).append(": ").append(this.toDebug.output(o_name)).append(" "));
      System.out.println("Outputs: " + sb);
   }

   public void printOutputs(Function<Double, String> formatter, ComponentPortName... names) {
      StringBuilder sb = new StringBuilder();

      for (ComponentPortName name : names) {
         int wireId = this.wireIdOf(name);
         ComponentPort cp = this.toDebug.wireId2outputComponentPort.get(wireId);
         double out = this.toDebug.components.get(cp.componentId()).peekOutput(cp.portId());
         sb.append(name).append(" ").append(formatter.apply(out)).append("|");
      }

      System.out.println("Port Values: " + sb);
   }

   public void track(ComponentPortName... names) {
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
      this.track(this.toDebug.outputs().stream().map(this.toDebug::__out).toArray(ComponentPortName[]::new));
   }

   public void printTracked(Function<Double, String> formatter) {
      this.printOutputs(formatter, this.trackedPort.toArray(new ComponentPortName[0]));
   }

   public void printTracked() {
      this.printOutputs(d -> d + "", this.trackedPort.toArray(new ComponentPortName[0]));
   }

   public static void PrintConnections(Collection<CircuitDebugger.ConnectionId> connectionIds) {
      System.out.println("Observed Connections: ");
      List<String> prints = new ArrayList<>();

      for (CircuitDebugger.ConnectionId c : connectionIds) {
         prints.add("out: " + c.cpo() + " in: " + c.cpi() + " wid: " + c.wireId);
      }

      prints.stream().sorted().forEach(System.out::println);
   }

   public static List<String> PrintConnectionsAsString(Collection<CircuitDebugger.ConnectionId> connectionIds) {
      List<String> connections = new ArrayList<>();

      for (CircuitDebugger.ConnectionId c : connectionIds) {
         connections.add("out: " + c.cpo() + " in: " + c.cpi() + " wid: " + c.wireId);
      }

      return connections;
   }

   public void printConnections() {
      PrintConnections(this.observeConnections());
   }

   public List<String> printConnectionsAsString() {
      return PrintConnectionsAsString(this.observeConnections());
   }

   public void printPropagation() {
      StringBuilder sb = new StringBuilder();
      IntStream.range(0, this.toDebug.n())
         .mapToObj(i -> new Pair(this.toDebug.__in(i), this.toDebug.propagateTo(i).stream().map(this.toDebug::__out)))
         .forEach(p -> sb.append(p.getFirst()).append("-->").append(((Stream)p.getSecond()).toList()).append("\n"));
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
      double t = 0.0;

      while (t < span) {
         for (int step = 0; (double)step < observePeriod / ts; step++) {
            this.toDebug.cycle();
         }

         System.out.printf("Time: %.4f%n", t);
         this.printTracked(d -> String.format("%.4f", d));
         t += observePeriod;
      }
   }

   public static record ConnectionId(ComponentPortName cpo, ComponentPortName cpi, int wireId) {
   }
}
