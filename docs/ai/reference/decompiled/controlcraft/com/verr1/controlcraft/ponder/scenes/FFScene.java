/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.SceneBuilder
 *  com.simibubi.create.foundation.ponder.SceneBuildingUtil
 *  com.simibubi.create.foundation.ponder.instruction.PonderInstruction
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.instruction.PonderInstruction;
import com.verr1.controlcraft.content.links.ff.FFBlock;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.FFTypes;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public class FFScene {
    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos i0 = BasicScene.of(2, 1, 2);
        BlockPos gate = i0.m_122029_().m_122029_();
        BlockPos o = gate.m_122029_();
        BlockPos lever0 = i0.m_122024_();
        BlockPos nixie = o.m_122029_();
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "ff_0");
        cu.init().setBlock(Constants.INPUT, i0).idle(4).setBlock(Constants.FF, gate).idle(4).setBlock(Constants.OUTPUT, o).idle(4).setBlock(Constants.NIXIE, nixie).idle(4).setBlock(Constants.ANALOG_LEVER, lever0).idle(4).inst((PonderInstruction)BasicScene.addWire("i0", i0, gate)).idle(2).inst((PonderInstruction)BasicScene.addWire("o", gate, o)).idle(4).showPower(nixie, 0).idle(60);
        cu.frame().text("This is a T-Flip-Flop", gate, 60).idle(60).text("It Flips its input every tick, with 1 tick delay", gate, 60).idle(60).power(lever0, 0).power(lever0, 4).showPower(nixie, 0).idle(60).text("i = 4(True)", i0, 30).idle(30).text("o = 0(False)", o, 30).idle(30).power(lever0, 0).power(lever0, 0).showPower(nixie, 1).idle(60).text("i = 0(False)", i0, 30).idle(30).text("o = 1(True)", o, 30).idle(30).showPower(nixie, 0);
        cu.frame().setBlock(s -> (BlockState)s.m_61124_(FFBlock.TYPE, (Comparable)((Object)FFTypes.D_FF)), gate).idle(60).text("This is a D-Flip-Flop", gate, 60).idle(60).text("It transmits its input with 1 tick delay", gate, 60).idle(60).power(lever0, 0).power(lever0, 4).showPower(nixie, 1).idle(60).text("i = 4(True)", i0, 30).idle(30).text("o = 1(True)", o, 30).idle(30).power(lever0, 0).power(lever0, 0).showPower(nixie, 0).idle(60).text("i = 0(False)", i0, 30).idle(30).text("o = 0(False)", o, 30).idle(30);
        cu.end();
    }

    public static void scene_1(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos i0 = BasicScene.of(2, 1, 2);
        BlockPos clk = i0.m_122019_().m_122019_();
        BlockPos gate = i0.m_122019_().m_122029_();
        BlockPos o = gate.m_122029_();
        BlockPos leverIn = i0.m_122024_();
        BlockPos leverClk = clk.m_122024_();
        BlockPos nixie = o.m_122029_();
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "ff_1");
        cu.init().setBlock(Constants.INPUT, i0, clk).idle(4).setBlock(Constants.FF, gate).idle(4).setBlock(Constants.OUTPUT, o).idle(4).setBlock(Constants.NIXIE, nixie).idle(4).setBlock(Constants.ANALOG_LEVER, leverIn, leverClk).idle(4).inst((PonderInstruction)BasicScene.addWire("i", i0, gate).inIndex(0, 2)).idle(2).inst((PonderInstruction)BasicScene.addWire("clk", clk, gate).inIndex(1, 2)).idle(2).inst((PonderInstruction)BasicScene.addWire("o", gate, o)).idle(4).showPower(nixie, 0).idle(60);
        cu.frame().text("This is an Async T-Flip-Flop, It Has a clk input", gate, 60).idle(60).text("This is clk port", clk, 60).idle(60).text("This is input port", i0, 60).idle(60).text("Only When clk is change from False to True, i.e. an positive edge", clk, 60).idle(60).text("Will TFF flip its input", gate, 60).idle(60).frame().power(leverIn, 4).idle(15).text("output = 0.0", o, 30).idle(30).power(leverIn, 0).idle(15).text("output = 0.0", o, 30).idle(30).power(leverIn, 4).idle(15).text("output = 0.0", o, 30).idle(60).power(leverClk, 0).showPower(nixie, 0).idle(60).text("Clk hasn't change", i0, 30).idle(30).text("TFF holds its output (0.0)", o, 30).idle(30).power(leverIn, 0).idle(15).text("Input is 0(False)", i0, 30).idle(60).power(leverClk, 0).idle(4).power(leverClk, 11).showPower(nixie, 1).idle(60).text("A Positive Edge is received", clk, 30).idle(60).text("TFF flip its input and get output 1.0(True)", o, 30).idle(60).power(leverIn, 4).idle(15).text("Input is 4(True)", i0, 30).idle(60).power(leverClk, 0).idle(4).power(leverClk, 11).showPower(nixie, 0).idle(60).text("A Positive Edge is received", clk, 30).idle(60).text("TFF flip its input and get output 0.0(False)", o, 30).idle(60);
        cu.frame().setBlock(s -> (BlockState)s.m_61124_(FFBlock.TYPE, (Comparable)((Object)FFTypes.D_FF)), gate).idle(60).text("This is an Async D-Flip-Flop, It Has a clk input", gate, 60).idle(60).text("Only When clk is change from False to True, i.e. an positive edge", clk, 60).idle(60).text("Will DFF transmit its input", gate, 60).idle(60).frame().power(leverIn, 4).idle(15).text("output = 0.0", o, 30).idle(30).power(leverIn, 0).idle(15).text("output = 0.0", o, 30).idle(30).power(leverIn, 4).idle(15).text("output = 0.0", o, 30).idle(30).power(leverClk, 0).showPower(nixie, 0).idle(60).text("Clk hasn't change", i0, 30).idle(30).text("DFF holds its output (0.0)", o, 30).idle(60).power(leverIn, 4).idle(15).text("Input is 4(True)", i0, 30).idle(60).power(leverClk, 0).idle(4).power(leverClk, 11).showPower(nixie, 1).idle(60).text("A Positive Edge is received", clk, 30).idle(60).text("DFF transmit its input and get output 1.0(True)", o, 30).idle(60).power(leverIn, 0).idle(15).text("Input is 0(False)", i0, 30).idle(60).power(leverClk, 0).idle(4).power(leverClk, 11).showPower(nixie, 0).idle(60).text("A Positive Edge is received", clk, 30).idle(60).text("DFF transmit its input and get output 0.0(False)", o, 30).idle(60);
        cu.end();
    }
}

