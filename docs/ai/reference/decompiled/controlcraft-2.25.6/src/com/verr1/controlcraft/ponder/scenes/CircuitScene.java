package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.ElementLink;
import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.element.EntityElement;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public class CircuitScene {
   public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos circuit = BasicScene.of(4, 1, 5);
      BlockPos circuitI = circuit.m_122024_();
      BlockPos circuitO = circuit.m_122029_();
      BlockPos in = BasicScene.of(2, 1, 2);
      BlockPos d_shift = in.m_122029_().m_122019_();
      BlockPos d_fma = d_shift.m_122029_();
      BlockPos pid_fma = d_fma.m_122012_();
      BlockPos i_shift = pid_fma.m_122012_();
      BlockPos i_fma = i_shift.m_122024_();
      BlockPos out = pid_fma.m_122029_();
      BlockPos lu = in.m_122012_();
      BlockPos rd = out.m_122019_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "circuit_0");
      cu.init()
         .setBlock(Constants.INPUT, in)
         .idle(4)
         .setBlock(Constants.OUTPUT, out)
         .idle(4)
         .setBlock(Constants.SHIFTER, d_shift, i_shift)
         .idle(4)
         .setBlock(Constants.FMA, d_fma, pid_fma, i_fma)
         .idle(15)
         .inst(BasicScene.addWire("id", in, d_shift))
         .idle(4)
         .inst(BasicScene.addWire("ds_df", d_shift, d_fma).inIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("df_pid_s", d_fma, pid_fma).inIndex(0, 3))
         .idle(4)
         .inst(BasicScene.addWire("if_is", i_fma, i_shift))
         .idle(4)
         .inst(BasicScene.addWire("is_if", i_shift, i_fma).inIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("is_pid_s", i_shift, pid_fma).inIndex(1, 3))
         .idle(4)
         .inst(BasicScene.addWire("i_ds", in, d_fma).inIndex(1, 2))
         .idle(4)
         .inst(BasicScene.addWire("i_pid_s", in, pid_fma).inIndex(2, 3))
         .idle(4)
         .inst(BasicScene.addWire("i_if", in, i_fma).inIndex(1, 2))
         .inst(BasicScene.addWire("o", pid_fma, out))
         .idle(30);
      cu.text("This is a working circuit", pid_fma, 30)
         .idle(30)
         .text("But it is too big...", pid_fma, 30)
         .idle(30)
         .text("Compiler is design for this case", pid_fma, 60)
         .idle(60);
      cu.frame()
         .text("use wand in compiler mode", pid_fma, 48)
         .idle(48)
         .text("select an area to include circuit", pid_fma, 60)
         .idle(60)
         .click(lu, 15)
         .idle(15)
         .click(rd, 15)
         .idle(15)
         .selectArea(lu, rd, PonderPalette.GREEN, "circuit area", 60)
         .idle(60)
         .text("right-click air to confirm", rd, 60)
         .idle(60)
         .click(rd, 15)
         .idle(15);
      ElementLink<EntityElement> e = scene.world.createItemEntity(pid_fma.m_252807_(), new Vec3(0.0, 0.2, 0.0), Constants.COMPILER);
      cu.text("Now you get a compiler, which stores the circuit", pid_fma, 60).idle(60);
      scene.world.modifyEntity(e, Entity::m_146870_);
      cu.frame()
         .setBlock(Constants.CIRCUIT, circuit)
         .idle(15)
         .text("Place a uncompiled circuit block", circuit, 48)
         .idle(48)
         .text("Click with compiler you just got", circuit, 48)
         .idle(48)
         .click(circuit, Constants.COMPILER, 15)
         .idle(30)
         .text("Now it copies the circuit you just store", circuit, 60)
         .idle(60);
      cu.frame()
         .setBlock(Constants.INPUT, circuitI)
         .idle(4)
         .setBlock(Constants.OUTPUT, circuitO)
         .idle(4)
         .inst(BasicScene.addWire("ci", circuitI, circuit))
         .idle(4)
         .inst(BasicScene.addWire("co", circuit, circuitO))
         .idle(60)
         .text("Input Link Port blocks of the original circuit", in, 48)
         .idle(48)
         .text("Is converted to circuit block's input ports", circuit, 48)
         .idle(48)
         .text("Output Link Port blocks of the original circuit", out, 48)
         .idle(48)
         .text("Is converted to circuit block's output ports", circuit, 48)
         .idle(48);
      cu.end();
   }

   public static void scene_1(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos circuit0 = BasicScene.of(3, 1, 3);
      BlockPos circuit1 = circuit0.m_122024_();
      BlockPos fma = circuit0.m_122012_();
      BlockPos circuitI0 = circuit1.m_122024_();
      BlockPos circuitI1 = circuitI0.m_122019_();
      BlockPos circuitO0 = circuit0.m_122029_();
      BlockPos circuitO1 = circuitO0.m_122019_();
      BlockPos compiled = circuit0.m_122019_().m_122019_();
      BlockPos compiled_i0 = compiled.m_122024_();
      BlockPos compiled_i1 = compiled_i0.m_122019_();
      BlockPos compiled_o0 = compiled.m_122029_();
      BlockPos compiled_o1 = compiled_o0.m_122019_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "circuit_1");
      cu.init()
         .setBlock(Constants.CIRCUIT, circuit0, circuit1)
         .idle(4)
         .setBlock(Constants.FMA, fma)
         .idle(4)
         .setBlock(Constants.INPUT, circuitI0, circuitI1)
         .idle(4)
         .setBlock(Constants.OUTPUT, circuitO0, circuitO1)
         .idle(4)
         .inst(BasicScene.addWire("i0", circuitI0, fma).inIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("i1", circuitI1, fma).inIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("f0", fma, circuit0))
         .idle(4)
         .inst(BasicScene.addWire("f1", circuit0, circuit1))
         .idle(4)
         .inst(BasicScene.addWire("c0", circuit1, circuitO0).outIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("c1", circuit1, circuitO1).outIndex(1, 2))
         .idle(60);
      cu.frame()
         .text("Compiled Circuit Can Be Further Compiled.", circuit0, 60)
         .idle(60)
         .selectArea(circuitI0.m_122012_(), circuitO1, PonderPalette.GREEN, "circuit area", 60)
         .idle(60)
         .setBlock(Constants.CIRCUIT, compiled)
         .idle(30)
         .click(compiled, Constants.COMPILER, 15)
         .idle(30)
         .setBlock(Constants.INPUT, compiled_i0, compiled_i1)
         .idle(4)
         .setBlock(Constants.OUTPUT, compiled_o0, compiled_o1)
         .idle(4)
         .inst(BasicScene.addWire("ci0", compiled_i0, compiled).inIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("ci1", compiled_i1, compiled).inIndex(1, 2))
         .idle(4)
         .inst(BasicScene.addWire("co0", compiled, compiled_o0).outIndex(0, 2))
         .idle(4)
         .inst(BasicScene.addWire("co1", compiled, compiled_o1).outIndex(1, 2))
         .idle(60);
      cu.text("This circuit behaves just the same as the original one", compiled, 60).idle(60);
      cu.end();
   }
}
