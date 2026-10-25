package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;

public class CombinationalScene {
   public static void fma(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos i0 = BasicScene.of(2, 1, 2);
      BlockPos i1 = i0.m_122019_().m_122019_();
      BlockPos fma = i0.m_122029_().m_122029_();
      BlockPos o = fma.m_122029_().m_122029_();
      BlockPos lever0 = i0.m_122024_();
      BlockPos lever1 = i1.m_122024_();
      BlockPos nixieO = o.m_122012_();
      BlockPos nixieI0 = lever0.m_122024_();
      BlockPos nixieI1 = lever1.m_122024_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "fma");
      cu.init()
         .setBlock(Constants.INPUT, i0, i1)
         .idle(4)
         .setBlock(Constants.FMA, fma)
         .idle(4)
         .setBlock(Constants.OUTPUT, o)
         .idle(4)
         .setBlock(Constants.NIXIE, nixieO, nixieI0, nixieI1)
         .idle(4)
         .setBlock(Constants.ANALOG_LEVER, lever0, lever1)
         .idle(4)
         .inst(BasicScene.addWire("i0", i0, fma).inIndex(0, 2))
         .idle(2)
         .inst(BasicScene.addWire("i1", i1, fma).inIndex(1, 2))
         .idle(2)
         .inst(BasicScene.addWire("o", fma, o))
         .idle(30);
      cu.frame()
         .text("This is a linear adder", fma, 60)
         .idle(60)
         .text("It multiply its input with coefficients", fma, 60)
         .idle(60)
         .text("And add them together", fma, 60)
         .idle(60)
         .text("default coeffs are all 1.0", fma, 60)
         .idle(60)
         .frame()
         .power(lever0, 4)
         .showPower(nixieI0, 4)
         .idle(15)
         .power(lever1, 2)
         .showPower(nixieI1, 2)
         .idle(15)
         .showPower(nixieO, 6)
         .showPower(nixieO, 6)
         .idle(15)
         .text("i0 = 4", i0, 20)
         .idle(20)
         .text("i1 = 2", i1, 20)
         .idle(20)
         .text("o = 4 * 1.0 + 2 * 1.0 = 6", o, 30)
         .idle(60)
         .power(lever0, 0)
         .showPower(nixieI0, 0)
         .idle(5)
         .power(lever1, 0)
         .showPower(nixieI1, 0)
         .idle(5)
         .showPower(nixieO, 0)
         .showPower(nixieO, 0)
         .idle(15);
      cu.frame()
         .text("coefficients can be changed", fma, 60)
         .idle(60)
         .text("Let's change i0 coefficient to -1.0", fma, 60)
         .idle(60)
         .frame()
         .power(lever0, 2)
         .showPower(nixieI0, 2)
         .idle(15)
         .power(lever1, 4)
         .showPower(nixieI1, 4)
         .idle(15)
         .showPower(nixieO, 2)
         .showPower(nixieO, 2)
         .idle(15)
         .text("i0 = 2", i0, 20)
         .idle(20)
         .text("i1 = 4", i1, 20)
         .idle(20)
         .text("o = 2 * -1.0 + 4 * 1.0 = 2", o, 30)
         .idle(60)
         .text("A Subtractor!", fma, 60)
         .idle(60);
      cu.end();
   }

   public static void mux(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos i0 = BasicScene.of(2, 1, 2);
      BlockPos i1 = i0.m_122019_().m_122019_();
      BlockPos mux = i0.m_122029_().m_122019_();
      BlockPos sel = mux.m_122019_();
      BlockPos o = mux.m_122029_();
      BlockPos lever0 = i0.m_122024_();
      BlockPos lever1 = i1.m_122024_();
      BlockPos leverSel = sel.m_122019_();
      BlockPos nixieO = o.m_122029_();
      BlockPos nixieI0 = lever0.m_122024_();
      BlockPos nixieI1 = lever1.m_122024_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "mux");
      cu.init()
         .setBlock(Constants.INPUT, i0, i1, sel)
         .idle(4)
         .setBlock(Constants.MUX, mux)
         .idle(4)
         .setBlock(Constants.OUTPUT, o)
         .idle(4)
         .setBlock(Constants.NIXIE, nixieO, nixieI0, nixieI1)
         .idle(4)
         .setBlock(Constants.ANALOG_LEVER, lever0, lever1, leverSel)
         .idle(4)
         .inst(BasicScene.addWire("i0", i0, mux).inIndex(0, 3))
         .idle(2)
         .inst(BasicScene.addWire("i1", i1, mux).inIndex(1, 3))
         .idle(2)
         .inst(BasicScene.addWire("sel", sel, mux).inIndex(2, 3))
         .idle(2)
         .inst(BasicScene.addWire("o", mux, o))
         .idle(30);
      cu.frame()
         .text("This is a Selector", mux, 60)
         .idle(60)
         .text("It selects one of its inputs based on a selector", mux, 60)
         .idle(60)
         .text("If selector is False, it outputs i0", sel, 60)
         .idle(60)
         .text("If selector is True, it outputs i1", sel, 60)
         .idle(60)
         .power(lever0, 4)
         .showPower(nixieI0, 4)
         .idle(15)
         .power(lever1, 2)
         .showPower(nixieI1, 2)
         .idle(15)
         .power(leverSel, 0)
         .showPower(nixieO, 4)
         .idle(15)
         .text("i0 = 4", i0, 20)
         .idle(20)
         .text("i1 = 2", i1, 20)
         .idle(20)
         .text("sel = 0(False)", sel, 20)
         .idle(20)
         .text("o = 4", o, 30)
         .idle(30)
         .power(leverSel, 11)
         .showPower(nixieO, 2)
         .idle(30)
         .text("sel = 1(True)", sel, 20)
         .idle(20)
         .text("o = 2", o, 30)
         .idle(30);
      cu.end();
   }

   public static void cmp(SceneBuilder scene, SceneBuildingUtil util) {
      BlockPos i0 = BasicScene.of(2, 1, 2);
      BlockPos i1 = i0.m_122019_().m_122019_();
      BlockPos cmp = i0.m_122029_().m_122019_();
      BlockPos eq = cmp.m_122029_();
      BlockPos ge = eq.m_122019_();
      BlockPos le = eq.m_122012_();
      BlockPos lever0 = i0.m_122024_();
      BlockPos lever1 = i1.m_122024_();
      BlockPos lampEq = eq.m_122029_();
      BlockPos lampGe = ge.m_122029_();
      BlockPos lampLe = le.m_122029_();
      BlockPos nixieI0 = lever0.m_122024_();
      BlockPos nixieI1 = lever1.m_122024_();
      CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "cmp");
      cu.init()
         .setBlock(Constants.INPUT, i0, i1)
         .idle(4)
         .setBlock(Constants.CMP, cmp)
         .idle(4)
         .setBlock(Constants.OUTPUT, eq, ge, le)
         .idle(4)
         .setBlock(Constants.LAMP, lampEq, lampGe, lampLe)
         .idle(4)
         .setBlock(Constants.NIXIE, nixieI0, nixieI1)
         .idle(4)
         .setBlock(Constants.ANALOG_LEVER, lever0, lever1)
         .idle(4)
         .inst(BasicScene.addWire("i0", i0, cmp).inIndex(0, 2))
         .idle(2)
         .inst(BasicScene.addWire("i1", i1, cmp).inIndex(1, 2))
         .idle(2)
         .inst(BasicScene.addWire("eq", cmp, eq).outIndex(2, 3))
         .idle(2)
         .inst(BasicScene.addWire("ge", cmp, ge).outIndex(3, 3))
         .idle(2)
         .inst(BasicScene.addWire("le", cmp, le).outIndex(4, 3))
         .idle(30);
      cu.frame()
         .text("This is a Comparator", cmp, 60)
         .idle(60)
         .text("It compares its inputs", cmp, 60)
         .idle(60)
         .text("A", i0, 12)
         .idle(12)
         .text("B", i1, 12)
         .idle(12)
         .text("The result is its three outputs", cmp, 60)
         .idle(60)
         .text("A > B(Ge)", ge, 30)
         .idle(30)
         .text("A < B(Le)", le, 30)
         .idle(30)
         .text("A = B(Eq)", eq, 30)
         .idle(30)
         .frame()
         .power(lever0, 4)
         .showPower(nixieI0, 4)
         .power(lever1, 2)
         .showPower(nixieI1, 2)
         .setBlock(BasicScene.lit(true), lampGe)
         .setBlock(BasicScene.lit(false), lampEq)
         .setBlock(BasicScene.lit(false), lampLe)
         .idle(10)
         .text("i0(4) > i1(2), Ge = true, other = false", ge, 60)
         .idle(60)
         .frame()
         .power(lever0, 2)
         .showPower(nixieI0, 2)
         .power(lever1, 4)
         .showPower(nixieI1, 4)
         .setBlock(BasicScene.lit(false), lampGe)
         .setBlock(BasicScene.lit(false), lampEq)
         .setBlock(BasicScene.lit(true), lampLe)
         .idle(10)
         .text("i0(2) < i1(4), Le = true, other = false", le, 60)
         .idle(60)
         .frame()
         .power(lever0, 4)
         .showPower(nixieI0, 4)
         .power(lever1, 4)
         .showPower(nixieI1, 4)
         .setBlock(BasicScene.lit(false), lampGe)
         .setBlock(BasicScene.lit(true), lampEq)
         .setBlock(BasicScene.lit(false), lampLe)
         .idle(10)
         .text("|i0(4) - i1(4)| < 1e-3, Eq = true, other = false", eq, 60)
         .idle(60);
      cu.end();
   }
}
