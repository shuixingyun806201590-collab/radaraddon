package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PlantProxy extends NamedComponent {
   NamedComponent plant;
   List<Integer> inputMapping;
   List<Integer> outputMapping;
   List<Integer> reverseOutputMapping;

   public PlantProxy(NamedComponent plant, List<Integer> enabledInput, List<Integer> enabledOutput) {
      super(enabledInput.stream().map(plant::in).toList(), enabledOutput.stream().map(plant::out).toList());
      this.plant = plant;
      this.inputMapping = List.copyOf(enabledInput);
      this.outputMapping = List.copyOf(enabledOutput);
      this.reverseOutputMapping = new ArrayList<>(ArrayUtils.ListOf(plant.m(), -1));

      for (int i = 0; i < this.outputMapping.size(); i++) {
         this.reverseOutputMapping.set(this.outputMapping.get(i), i);
      }
   }

   public static PlantProxy of(NamedComponent plant, List<String> enabledInput, List<String> enabledOutput) {
      return new PlantProxy(plant, enabledInput.stream().map(plant::in).toList(), enabledOutput.stream().map(plant::out).toList());
   }

   public NamedComponent plant() {
      return this.plant;
   }

   @Override
   public List<Integer> propagateTo(int proxyIn) {
      return this.plant.propagateTo(this.mapIn(proxyIn)).stream().map(this::mapOut).toList();
   }

   private int mapIn(int proxyIn) {
      ArrayUtils.AssertRange(proxyIn, this.n());
      return this.inputMapping.get(proxyIn);
   }

   private int mapOut(int plantOut) {
      ArrayUtils.AssertRange(plantOut, this.plant.m());
      int res = this.reverseOutputMapping.get(plantOut);
      if (res == -1) {
         throw new IllegalStateException("mapping is incorrect: r:" + this.reverseOutputMapping + "--" + this.outputMapping + " in: " + plantOut);
      } else {
         return res;
      }
   }

   @Override
   public void onInputChange(Integer... inputIndexes) {
      Arrays.stream(inputIndexes).forEach(i -> this.plant.input(this.mapIn(i), this.retrieveInput(i)));
      this.plant.onInputChange(Arrays.stream(inputIndexes).map(this::mapIn).toArray(Integer[]::new));
      this.updateOutput();
   }

   private void updateOutput() {
      this.plant
         .changedOutput()
         .stream()
         .filter(i -> this.reverseOutputMapping.get(i) != -1)
         .forEach(co -> this.updateOutput(this.mapOut(co), this.plant.retrieveOutput(co)));
   }

   @Override
   public void onPositiveEdge() {
      try {
         this.plant.onPositiveEdge();
         this.updateOutput();
      } catch (RuntimeException var2) {
         ControlCraft.LOGGER.info("error during PlantProxy onPositiveEdge: plant class: {}, {}", this.plant.getClass(), var2.getMessage());
         throw var2;
      }
   }
}
