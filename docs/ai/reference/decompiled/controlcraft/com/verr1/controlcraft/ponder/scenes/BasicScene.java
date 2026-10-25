/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.PonderPalette
 *  com.simibubi.create.foundation.ponder.SceneBuilder
 *  com.simibubi.create.foundation.ponder.SceneBuildingUtil
 *  com.simibubi.create.foundation.ponder.Selection
 *  com.simibubi.create.foundation.ponder.instruction.PonderInstruction
 *  com.simibubi.create.foundation.ponder.instruction.ReplaceBlocksInstruction
 *  com.simibubi.create.foundation.ponder.instruction.WorldModifyInstruction
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.LeverBlock
 *  net.minecraft.world.level.block.RedstoneLampBlock
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.instruction.PonderInstruction;
import com.simibubi.create.foundation.ponder.instruction.ReplaceBlocksInstruction;
import com.simibubi.create.foundation.ponder.instruction.WorldModifyInstruction;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.instructions.CimulinkWireInstruction;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public class BasicScene {
    public static final String EMPTY = "cimulink/base";
    public static final int READING_TIME = 60;
    public static final int READING_TIME_133 = 79;
    public static final int READING_TIME_80 = 48;
    public static final int READING_TIME_50 = 30;
    public static final int READING_TIME_33 = 19;
    public static final int READING_TIME_25 = 15;
    public static final int READING_TIME_20 = 12;

    public static void scene_0(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos input = BasicScene.of(2, 1, 2);
        BlockPos output = BasicScene.of(4, 1, 2);
        BlockPos air = BasicScene.of(6, 1, 2);
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "basic_0");
        cu.init().setBlock(Constants.INPUT, input).setBlock(Constants.OUTPUT, output);
        cu.frame().text("Every component has input ports or output ports", input, 60).idle(60).text("Every component has input ports or output ports", output, 60).idle(60).text("link components with wand", input, 60).idle(60).click(input, 20).idle(20).click(output, 20).idle(20).text("click air to confirm", air, 60).idle(60).inst((PonderInstruction)CimulinkWireInstruction.add("w0").fromTo(input, output)).idle(60).frame();
        cu.end();
    }

    public static void scene_1(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos input_0 = BasicScene.of(2, 1, 2);
        BlockPos input_1 = BasicScene.of(2, 1, 4);
        BlockPos output_0 = BasicScene.of(4, 1, 2);
        BlockPos output_1 = BasicScene.of(4, 1, 3);
        BlockPos output_2 = BasicScene.of(4, 1, 4);
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "basic_1");
        cu.init().setBlock(Constants.INPUT, input_0, input_1).setBlock(Constants.OUTPUT, output_0, output_1, output_2);
        cu.text("An output port can link to multiple input ports", input_0, 60).idle(60).inst((PonderInstruction)BasicScene.addWire("i0", input_0, output_0)).idle(10).inst((PonderInstruction)BasicScene.addWire("i1", input_0, output_1)).idle(10).inst((PonderInstruction)BasicScene.addWire("i2", input_0, output_2)).idle(30).frame().text("But an input port can only link to one output port", output_1, 60).idle(60).inst((PonderInstruction)BasicScene.addWire("i3", input_1, output_0)).idle(10).inst((PonderInstruction)BasicScene.removeWire("i0")).idle(10).inst((PonderInstruction)BasicScene.addWire("i4", input_1, output_1)).idle(10).inst((PonderInstruction)BasicScene.removeWire("i1")).idle(10).inst((PonderInstruction)BasicScene.addWire("i5", input_1, output_2)).idle(10).inst((PonderInstruction)BasicScene.removeWire("i2")).idle(10);
        cu.end();
    }

    public static void scene_2(SceneBuilder scene, SceneBuildingUtil util) {
        int startZ = 1;
        int startX = 1;
        BlockPos ff = BasicScene.of(startX, 1, startZ);
        BlockPos shifter = ff.m_122019_();
        BlockPos logic = ff.m_122029_().m_122029_().m_122029_();
        BlockPos fma = logic.m_122019_();
        BlockPos mux = fma.m_122019_();
        BlockPos cmp = logic.m_122029_();
        BlockPos dc = cmp.m_122019_();
        BlockPos func = dc.m_122019_();
        BlockPos in = cmp.m_122029_();
        BlockPos out = in.m_122019_();
        BlockPos empty = ff.m_122029_().m_122029_();
        BlockPos circuit = mux.m_122019_().m_122024_();
        BlockPos imu = circuit.m_122024_();
        BlockPos proxy = imu.m_122019_();
        BlockPos[] chains = new BlockPos[4];
        BlockPos chain_i = BasicScene.of(0, 1, 1);
        BlockPos lever = chain_i.m_122019_();
        chains[0] = chain_i.m_122029_().m_122029_();
        for (int i = 1; i < chains.length; ++i) {
            chains[i] = chains[i - 1].m_122029_();
        }
        BlockPos chain_o = chains[chains.length - 1].m_122029_().m_122019_();
        BlockPos lamp = chain_o.m_122019_();
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "basic_2");
        cu.init().setBlock(Constants.FF, ff).setBlock(Constants.SHIFTER, shifter).setBlock(Constants.LOGIC, logic).setBlock(Constants.FMA, fma).setBlock(Constants.MUX, mux).setBlock(Constants.CMP, cmp).setBlock(Constants.DC, dc).setBlock(Constants.FUNCTION, func).setBlock(Constants.CIRCUIT, circuit).setBlock(Constants.IMU, imu).setBlock(Constants.PROXY, proxy).setBlock(Constants.OUTPUT, out).setBlock(Constants.INPUT, in);
        cu.text("There Are 3 Kinds Of Components", empty, 60).idle(60).text("Combinational Components (Yellow Panel)", fma, 60).idle(60).text("Temporal Components (Blue Panel)", shifter, 60).idle(60).text("Special Components (Other Color)", proxy, 60).idle(60).frame().clearBlock(BasicScene.of(0, 1, 0), BasicScene.of(7, 1, 7)).idle(10);
        cu.setBlock(Constants.FMA, chains).setBlock(Constants.INPUT, chain_i).setBlock(Constants.OUTPUT, chain_o).setBlock(Constants.LEVER, lever).setBlock(Constants.LAMP, lamp);
        for (BlockPos chain : chains) {
            cu.setBlock(Constants.FMA, chain);
        }
        cu.inst((PonderInstruction)BasicScene.addWire("chain_i", chain_i, chains[0])).idle(4).inst((PonderInstruction)BasicScene.addWire("chain_o", chains[chains.length - 1], chain_o)).idle(4);
        for (int i = 0; i < chains.length - 1; ++i) {
            cu.inst((PonderInstruction)BasicScene.addWire("chain_" + i, chains[i], chains[i + 1])).idle(4);
        }
        cu.frame().text("Combinational Components are components that do not have any internal state", chains[0], 60).idle(60).text("They Transmits Signals Without Any Delay", chains[0], 60).idle(60).setBlock(s -> (BlockState)s.m_61124_((Property)LeverBlock.f_54622_, (Comparable)Boolean.valueOf(true)), lever).setBlock(s -> (BlockState)s.m_61124_((Property)RedstoneLampBlock.f_55654_, (Comparable)Boolean.valueOf(true)), lamp).idle(20).setBlock(s -> (BlockState)s.m_61124_((Property)LeverBlock.f_54622_, (Comparable)Boolean.valueOf(false)), lever).setBlock(s -> (BlockState)s.m_61124_((Property)RedstoneLampBlock.f_55654_, (Comparable)Boolean.valueOf(false)), lamp).idle(20);
        for (BlockPos chain : chains) {
            cu.setBlock(Constants.FF, chain).idle(5);
        }
        cu.idle(60).frame().text("Temporal Components has internal state", chains[0], 60).idle(60).text("They takes time to transit between states", chains[0], 60).idle(60).setBlock(s -> (BlockState)s.m_61124_((Property)LeverBlock.f_54622_, (Comparable)Boolean.valueOf(true)), lever).idle(20).setBlock(s -> (BlockState)s.m_61124_((Property)RedstoneLampBlock.f_55654_, (Comparable)Boolean.valueOf(true)), lamp).idle(20).text("The delay is decided by specific settings", chains[0], 60).idle(60);
        cu.end();
    }

    public static void scene_3(SceneBuilder scene, SceneBuildingUtil util) {
        int i;
        int size = 4;
        BlockPos[] chains = new BlockPos[size];
        BlockPos chain_i = BasicScene.of(1, 1, 1);
        BlockPos lever = chain_i.m_122024_();
        chains[0] = chain_i.m_122029_().m_122029_();
        for (int i2 = 1; i2 < chains.length; ++i2) {
            chains[i2] = chains[i2 - 1].m_122019_();
        }
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "basic_3");
        cu.init().setBlock(Constants.INPUT, chain_i).idle(20).setBlock(Constants.LEVER, lever).idle(20);
        for (BlockPos chain : chains) {
            cu.setBlock(Constants.SHIFTER, chain).idle(10);
        }
        cu.inst((PonderInstruction)BasicScene.addWire("chain_i", chain_i, chains[0]).inIndex(1, 2)).idle(4);
        for (i = 0; i < size - 1; ++i) {
            cu.inst((PonderInstruction)BasicScene.addWire("chain_" + i, chains[i], chains[i + 1])).idle(4);
        }
        cu.inst((PonderInstruction)BasicScene.addWire("chain_loop", chains[size - 1], chains[0]).inIndex(0, 2)).idle(60);
        cu.selectArea(chains[0], chains[size - 1], PonderPalette.GREEN, "loop", 120).idle(30).text("This is a loop", chains[0], 90).idle(90).text("A loop must contain at least 1 temporal component", chains[0], 60).idle(60);
        for (i = 0; i < size - 1; ++i) {
            cu.setBlock(Constants.LOGIC, chains[i]).idle(10);
        }
        cu.text("This is still a valid loop", chains[0], 60).idle(60);
        cu.setBlock(Constants.LOGIC, chains[size - 1]).idle(10);
        cu.text("This is not a valid loop", chains[0], 60).idle(60).text("If you input something...", chains[0], 30).idle(30);
        cu.setBlock(BasicScene.power(true), lever).idle(15).inst((PonderInstruction)BasicScene.removeWire("chain_loop")).idle(20).text("the loop will disconnect automatically", chains[0], 60).idle(60);
        cu.end();
    }

    public static UnaryOperator<BlockState> power(boolean on) {
        return s -> (BlockState)s.m_61124_((Property)LeverBlock.f_54622_, (Comparable)Boolean.valueOf(on));
    }

    public static UnaryOperator<BlockState> lit(boolean on) {
        return s -> (BlockState)s.m_61124_((Property)RedstoneLampBlock.f_55654_, (Comparable)Boolean.valueOf(on));
    }

    public static CimulinkWireInstruction addWire(Object slot, BlockPos from, BlockPos to) {
        return CimulinkWireInstruction.add(slot).fromTo(from, to).eternal();
    }

    public static CimulinkWireInstruction.Remove removeWire(Object slot) {
        return CimulinkWireInstruction.remove(slot);
    }

    public static BlockPos of(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    public static WorldModifyInstruction set(Selection selection, BlockState block) {
        return new ReplaceBlocksInstruction(selection, $ -> block, true, false);
    }

    public static WorldModifyInstruction set(Selection selection, UnaryOperator<BlockState> block) {
        return new ReplaceBlocksInstruction(selection, block, true, true);
    }
}

