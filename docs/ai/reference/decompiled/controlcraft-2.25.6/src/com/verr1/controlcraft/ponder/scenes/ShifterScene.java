package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;

public class ShifterScene {
   public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos i = BasicScene.of(1, 1, 2);
      BlockPos shifter = i.m_122029_().m_122029_();
      BlockPos o = shifter.m_122029_().m_122029_();
      BlockPos lever = i.m_122024_();
      BlockPos nixie = o.m_122029_();
      BlockPos nixieIn = lever.m_122012_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "shifter_0");
      cu.init()
         .setBlock(Constants.INPUT, i)
         .idle(4)
         .setBlock(Constants.SHIFTER, shifter)
         .idle(4)
         .setBlock(Constants.OUTPUT, o)
         .idle(4)
         .setBlock(Constants.NIXIE, nixie, nixieIn)
         .idle(4)
         .setBlock(Constants.ANALOG_LEVER, lever)
         .idle(4)
         .inst(BasicScene.addWire("i", i, shifter))
         .idle(2)
         .inst(BasicScene.addWire("o", shifter, o))
         .idle(60);
      cu.frame()
         .text("This is a Shifter", shifter, 60)
         .idle(60)
         .text("It shifts its input by DELAY tick, which is configurable in its ui", shifter, 60)
         .idle(60)
         .text("Let's say DELAY is now 40", shifter, 48)
         .idle(79)
         .frame()
         .power(lever, 4)
         .showPower(nixieIn, 4)
         .idle(5)
         .power(lever, 12)
         .showPower(nixieIn, 12)
         .idle(5)
         .power(lever, 8)
         .showPower(nixieIn, 8)
         .idle(5)
         .idle(25)
         .showPower(nixie, 4)
         .idle(5)
         .showPower(nixie, 12)
         .idle(5)
         .showPower(nixie, 8)
         .idle(60);
      cu.end();
   }

   public static void scene_1(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos i = BasicScene.of(1, 1, 2);
      BlockPos clk = i.m_122019_().m_122019_();
      BlockPos shifter = i.m_122029_().m_122029_();
      BlockPos o = shifter.m_122029_().m_122029_();
      BlockPos lever = i.m_122024_();
      BlockPos leverClk = clk.m_122024_();
      BlockPos nixie = o.m_122029_();
      BlockPos nixieIn = lever.m_122012_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "shifter_1");
      cu.init()
         .setBlock(Constants.INPUT, i, clk)
         .idle(4)
         .setBlock(Constants.SHIFTER, shifter)
         .idle(4)
         .setBlock(Constants.OUTPUT, o)
         .idle(4)
         .setBlock(Constants.NIXIE, nixie, nixieIn)
         .idle(4)
         .setBlock(Constants.ANALOG_LEVER, lever, leverClk)
         .idle(4)
         .inst(BasicScene.addWire("i", i, shifter).inIndex(0, 2))
         .idle(2)
         .inst(BasicScene.addWire("clk", clk, shifter).inIndex(1, 2))
         .idle(2)
         .inst(BasicScene.addWire("o", shifter, o))
         .idle(30);
      cu.frame()
         .text("This is an Async Shifter", shifter, 60)
         .idle(60)
         .text("It only shift its input", shifter, 48)
         .idle(48)
         .text("when a positive edge is received at clk port", shifter, 60)
         .idle(60)
         .text("Let's say DELAY is now 4", shifter, 60)
         .idle(60)
         .frame()
         .power(lever, 4)
         .showPower(nixieIn, 4)
         .idle(5)
         .text("4-[0-0-0-0]-->0", shifter, 60)
         .idle(60)
         .power(leverClk, 11)
         .idle(5)
         .power(leverClk, 0)
         .idle(5)
         .text("4-[4-0-0-0]-->0", shifter, 60)
         .idle(60)
         .power(lever, 8)
         .showPower(nixieIn, 8)
         .idle(5)
         .text("8-[4-0-0-0]-->0", shifter, 60)
         .idle(60)
         .power(lever, 12)
         .showPower(nixieIn, 12)
         .idle(5)
         .text("12-[4-0-0-0]-->0", shifter, 60)
         .idle(60)
         .power(leverClk, 11)
         .idle(5)
         .power(leverClk, 0)
         .idle(5)
         .text("12-[12-4-0-0]-->0", shifter, 60)
         .idle(60)
         .power(leverClk, 11)
         .idle(5)
         .power(leverClk, 0)
         .idle(5)
         .text("12-[12-12-4-0]-->0", shifter, 60)
         .idle(60)
         .power(leverClk, 11)
         .showPower(nixie, 4)
         .idle(5)
         .power(leverClk, 0)
         .idle(5)
         .text("12-[12-12-12-4]-->4", shifter, 60)
         .idle(60)
         .power(leverClk, 11)
         .showPower(nixie, 12)
         .idle(5)
         .power(leverClk, 0)
         .idle(5)
         .text("12-[12-12-12-12]-->12", shifter, 60)
         .idle(60);
      cu.end();
   }
}
