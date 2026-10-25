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
import com.verr1.controlcraft.content.links.logic.LogicGateBlock;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.GateTypes;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public class GatesScene {
    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos i0 = BasicScene.of(2, 1, 2);
        BlockPos i1 = i0.m_122019_().m_122019_();
        BlockPos gate = i0.m_122019_().m_122029_();
        BlockPos o = gate.m_122029_();
        BlockPos analog0 = i0.m_122024_();
        BlockPos analog1 = i1.m_122024_();
        BlockPos nixie = o.m_122029_();
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "gates");
        cu.init().setBlock(Constants.INPUT, i0, i1).idle(4).setBlock(Constants.LOGIC, gate).idle(4).setBlock(Constants.OUTPUT, o).idle(4).setBlock(Constants.NIXIE, nixie).idle(4).setBlock(Constants.ANALOG_LEVER, analog1, analog0).idle(4).inst((PonderInstruction)BasicScene.addWire("i0", i0, gate).inIndex(0, 2)).idle(2).inst((PonderInstruction)BasicScene.addWire("i1", i1, gate).inIndex(1, 2)).idle(2).inst((PonderInstruction)BasicScene.addWire("o", gate, o)).idle(60).frame().text("Logic Gates Do Logical Computations", gate, 60).idle(60).text("Any value > 0.5 is consider a \"True\" input", gate, 60).idle(60).text("Otherwise it is consider a \"False\" input", gate, 60).idle(60).text("Gates output is always either 1.0 or 0.0", gate, 60).idle(60);
        cu.frame().text("This is an AND gate", gate, 60).idle(60).power(analog0, 4).power(analog1, 0).text("i0 = 4(True)", analog0, 20).idle(20).text("i1 = 0(False)", analog1, 20).idle(20).text("o = 0(False)", o, 20).idle(30).power(analog0, 0).power(analog1, 4).text("i0 = 0(False)", analog0, 20).idle(20).text("i1 = 4(True)", analog1, 20).idle(20).text("o = 0(False)", o, 20).idle(30).power(analog0, 0).power(analog1, 0).text("i0 = 0(False)", analog0, 20).idle(20).text("i1 = 0(False)", analog1, 20).idle(20).text("o = 0(False)", o, 20).idle(30).power(analog0, 4).power(analog1, 4).showPower(nixie, 1).text("i0 = 4(True)", analog0, 20).idle(20).text("i1 = 4(True)", analog1, 20).idle(20).text("o = 1(True)", o, 20).idle(30).text("AND Gate Only Output True(1.0) when Both Input are True(>0.5)", gate, 60).idle(60);
        cu.frame().setBlock(s -> (BlockState)s.m_61124_(LogicGateBlock.TYPE, (Comparable)((Object)GateTypes.OR)), gate).idle(20).text("This is an OR gate", gate, 60).idle(60).power(analog0, 4).power(analog1, 0).showPower(nixie, 1).text("i0 = 4(True)", analog0, 20).idle(20).text("i1 = 0(False)", analog1, 20).idle(20).text("o = 1(True)", o, 30).idle(30).power(analog0, 0).power(analog1, 4).showPower(nixie, 1).text("i0 = 0(False)", analog0, 20).idle(20).text("i1 = 4(True)", analog1, 20).idle(20).text("o = 1(True)", o, 20).idle(30).power(analog0, 0).power(analog1, 0).showPower(nixie, 0).text("i0 = 0(False)", analog0, 20).idle(20).text("i1 = 0(False)", analog1, 20).idle(20).text("o = 0(False)", o, 20).idle(30).power(analog0, 4).power(analog1, 4).showPower(nixie, 1).text("i0 = 4(True)", analog0, 20).idle(20).text("i1 = 4(True)", analog1, 20).idle(20).text("o = 1(True)", o, 20).idle(30).text("OR Gate Only Output False(0.0) when Both Input are False(<0.5)", gate, 60).idle(60);
        cu.frame().setBlock(s -> (BlockState)s.m_61124_(LogicGateBlock.TYPE, (Comparable)((Object)GateTypes.XOR)), gate).idle(20).text("This is an XOR gate", gate, 60).idle(60).power(analog0, 4).power(analog1, 0).showPower(nixie, 1).text("i0 = 4(True)", analog0, 20).idle(20).text("i1 = 0(False)", analog1, 20).idle(20).text("o = 1(True)", o, 20).idle(30).power(analog0, 0).power(analog1, 4).showPower(nixie, 1).text("i0 = 0(False)", analog0, 20).idle(20).text("i1 = 4(True)", analog1, 20).idle(20).text("o = 1(True)", o, 20).idle(30).power(analog0, 0).power(analog1, 0).showPower(nixie, 0).text("i0 = 0(False)", analog0, 20).idle(20).text("i1 = 0(False)", analog1, 20).idle(20).text("o = 0(False)", o, 20).idle(30).power(analog0, 4).power(analog1, 4).showPower(nixie, 0).text("i0 = 4(True)", analog0, 20).idle(20).text("i1 = 4(True)", analog1, 20).idle(20).text("o = 0(False)", o, 20).idle(30).text("XOR Gate Only Output True(1.0) when Only 1 Input are True(>0.5)", gate, 60).idle(60);
        cu.frame().inst((PonderInstruction)BasicScene.removeWire("i1")).setBlock(s -> (BlockState)s.m_61124_(LogicGateBlock.TYPE, (Comparable)((Object)GateTypes.NOT)), gate).idle(20).text("This is an NOT gate", gate, 60).idle(60).power(analog0, 4).showPower(nixie, 0).text("i0 = 4(True)", analog0, 20).idle(30).text("o = 0(False)", o, 20).idle(30).power(analog0, 0).showPower(nixie, 1).idle(60).text("i0 = 0(False)", analog0, 20).idle(30).text("o = 1(True)", o, 20).idle(30).text("NOT Gate flips its input", gate, 60).idle(60);
        cu.end();
    }
}

