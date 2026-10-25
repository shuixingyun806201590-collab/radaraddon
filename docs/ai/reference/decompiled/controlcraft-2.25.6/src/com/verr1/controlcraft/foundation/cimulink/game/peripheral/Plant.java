package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class Plant extends NamedComponent {
   private final List<Consumer<Double>> inputHandlers;
   private final List<Supplier<Double>> outputHandlers;

   protected Plant(Plant.builder initContext) {
      super(initContext.inputs, initContext.outputs);
      this.inputHandlers = List.copyOf(initContext.inputHandlers);
      this.outputHandlers = List.copyOf(initContext.outputHandlers);
   }

   @Override
   public List<Integer> propagateTo(int inputIndex) {
      return List.of();
   }

   @Override
   public void onInputChange(Integer... inputIndexes) {
   }

   @Override
   public void onPositiveEdge() {
      try {
         this.changedInput().forEach(i -> this.inputHandlers.get(i).accept(this.retrieveInput(i)));
         this.updateOutput(this.outputHandlers.stream().map(Supplier::get).map(Objects::requireNonNull).toList());
      } catch (RuntimeException var2) {
         ControlCraft.LOGGER.info("error during Plant onPositiveEdge, self class: {}, {}", this.getClass(), var2.getMessage());
         throw var2;
      }
   }

   public static class builder {
      List<String> inputs = new ArrayList<>();
      List<Consumer<Double>> inputHandlers = new ArrayList<>();
      List<String> outputs = new ArrayList<>();
      List<Supplier<Double>> outputHandlers = new ArrayList<>();

      public Plant.builder in(String name, Consumer<Double> inputHandle) {
         this.inputs.add(name);
         this.inputHandlers.add(inputHandle);
         return this;
      }

      public Plant.builder out(String name, Supplier<Double> outputHandle) {
         this.outputs.add(name);
         this.outputHandlers.add(outputHandle);
         return this;
      }
   }
}
