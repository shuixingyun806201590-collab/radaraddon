package com.verr1.controlcraft.foundation.cimulink.game.circuit;

import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ISummarizable;
import com.verr1.controlcraft.foundation.cimulink.game.port.inout.InputLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.inout.OutputLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;

public class CircuitWorldBuilder {
   Set<String> existName = new HashSet<>();
   Map<WorldBlockPos, BlockLinkPort> normals = new HashMap<>();
   Map<WorldBlockPos, BlockLinkPort> inputs = new HashMap<>();
   Map<WorldBlockPos, BlockLinkPort> outputs = new HashMap<>();
   List<ComponentNbt> componentSummaries;
   List<ConnectionNbt> connectionNbts;
   List<IoNbt> inOuts;

   public static CircuitWorldBuilder of(List<BlockLinkPort> blps) {
      return new CircuitWorldBuilder(blps);
   }

   public CircuitWorldBuilder(List<BlockLinkPort> blps) {
      blps.forEach(blp -> {
         if (blp instanceof ISummarizable) {
            this.normals.put(blp.pos(), this.convertName(blp));
         } else if (blp instanceof InputLinkPort input) {
            this.inputs.put(blp.pos(), this.convertName(input));
         } else if (blp instanceof OutputLinkPort output) {
            this.outputs.put(output.pos(), this.convertName(output));
         }
      });
      ArrayUtils.AssertDifferent(this.normals.keySet(), this.inputs.keySet());
      ArrayUtils.AssertDifferent(this.outputs.keySet(), this.inputs.keySet());
      ArrayUtils.AssertDifferent(this.normals.keySet(), this.outputs.keySet());
   }

   @NotNull
   public static CircuitNbt compile(ServerLevel level, BlockPos ul, BlockPos lr) throws IllegalArgumentException {
      int x1 = Math.min(ul.m_123341_(), lr.m_123341_());
      int y1 = Math.min(ul.m_123342_(), lr.m_123342_());
      int z1 = Math.min(ul.m_123343_(), lr.m_123343_());
      int x2 = Math.max(ul.m_123341_(), lr.m_123341_());
      int y2 = Math.max(ul.m_123342_(), lr.m_123342_());
      int z2 = Math.max(ul.m_123343_(), lr.m_123343_());
      List<BlockLinkPort> blps = new ArrayList<>();

      for (int x = x1; x <= x2; x++) {
         for (int y = y1; y <= y2; y++) {
            for (int z = z1; z <= z2; z++) {
               WorldBlockPos wbp = WorldBlockPos.of(level, new BlockPos(x, y, z));
               BlockLinkPort.of(wbp).ifPresent(blps::add);
            }
         }
      }

      return of(blps).buildNbt();
   }

   public CircuitNbt buildNbt() throws IllegalArgumentException {
      this.connectionNbts = new ArrayList<>();
      this.inOuts = new ArrayList<>();
      this.componentSummaries = new ArrayList<>();
      this.normals.forEach((pos, blp) -> {
         String inName = blp.name();
         this.componentSummaries.add(new ComponentNbt(inName, ((ISummarizable)blp).summary()));
         blp.backwardLinks().forEach((inPortName, bp) -> {
            String outPortName = bp.portName();
            if (this.normals.containsKey(bp.pos())) {
               String outName = this.normals.get(bp.pos()).name();
               this.connectionNbts.add(new ConnectionNbt(outName, outPortName, inName, inPortName));
            } else {
               if (!this.inputs.containsKey(bp.pos())) {
                  throw new IllegalArgumentException("BlockLinkPort: " + bp + " is not connected to any port!");
               }

               String circuitInName = this.inputs.get(bp.pos()).name();
               this.inOuts.add(new IoNbt(true, circuitInName, inName, inPortName));
            }
         });
      });
      this.outputs.forEach((pos, blp) -> {
         String outputName = blp.name();
         blp.backwardLinks().forEach((inName, bp) -> {
            if (this.normals.containsKey(bp.pos())) {
               String outPortName = bp.portName();
               String outName = this.normals.get(bp.pos()).name();
               this.inOuts.add(new IoNbt(false, outputName, outName, outPortName));
            } else if (this.inputs.containsKey(bp.pos())) {
               throw new IllegalArgumentException("OutputLinkPort: " + bp + " is connected by input directly! Which makes no sense!");
            }
         });
      });
      return new CircuitNbt(this.componentSummaries, this.connectionNbts, this.inOuts);
   }

   public BlockLinkPort convertName(BlockLinkPort blp) {
      if (this.existName.contains(blp.name())) {
         int count = 1;

         while (this.existName.contains(blp.name() + "(" + count + ")")) {
            count++;
         }

         blp.setName(blp.name() + "(" + count + ")");
      }

      this.existName.add(blp.name());
      return blp;
   }
}
