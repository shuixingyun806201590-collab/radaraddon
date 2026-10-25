package com.verr1.controlcraft.foundation.cimulink.game.port.bus;

import com.google.common.collect.Sets;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import kotlin.Pair;
import org.jetbrains.annotations.NotNull;

public class BusPort extends NamedComponent {
   private final IBusContext context;
   private final Set<String> allInNames;
   private final Set<String> allOutNames;
   private final Set<String> allNames;
   private final Map<String, Set<NamedComponent>> cache = new ConcurrentHashMap<>();

   public BusPort(List<String> definedInputs, List<String> definedOutputs, @NotNull IBusContext context) {
      super(definedInputs, definedOutputs);
      this.context = context;
      this.allInNames = definedInputs.stream().map(n -> (String)parse(n).getFirst()).collect(Collectors.toSet());
      this.allOutNames = definedOutputs.stream().map(n -> (String)parse(n).getFirst()).collect(Collectors.toSet());
      this.allNames = new HashSet<>(this.allInNames);
      this.allNames.addAll(this.allOutNames);
   }

   public static Pair<String, String> parse(String name) {
      String[] s = name.split(":", 2);
      return s.length < 2 ? new Pair(name, "") : new Pair(s[0], s[1]);
   }

   public static String compress(String name, String port) {
      return name + ":" + port;
   }

   @Override
   public List<Integer> propagateTo(int inputIndex) {
      return List.of();
   }

   @Override
   public void onInputChange(Integer... inputIndexes) {
   }

   public void updateCache() {
      this.cache.clear();
      this.allNames.forEach(name -> {
         Set<NamedComponent> components = this.context.access(name);
         this.cache.put(name, Sets.newConcurrentHashSet(components));
      });
   }

   @Override
   public void onPositiveEdge() {
      this.changedInput().forEach(i -> {
         double val = this.retrieveInput(i);
         Pair<String, String> parsed = parse(this.in(i));
         String name = (String)parsed.getFirst();
         String port = (String)parsed.getSecond();
         this.cache.getOrDefault(name, Collections.emptySet()).stream().filter(c -> c.hasInput(port)).forEach(c -> {
            c.input(port, val);
            c.onInputChange(new Integer[]{c.in(port)});
         });
      });
      this.allOutNames.forEach(s -> this.cache.getOrDefault(s, Collections.emptySet()).forEach(c -> c.outputs().forEach(outPort -> {
               double val = c.peekOutput(outPort);
               String compressed = compress(s, outPort);
               if (this.hasOutput(compressed)) {
                  this.updateOutput(this.out(compressed), val);
               }
            })));
   }
}
