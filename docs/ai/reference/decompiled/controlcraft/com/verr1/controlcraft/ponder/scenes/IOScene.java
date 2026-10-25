/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.SceneBuilder
 *  com.simibubi.create.foundation.ponder.SceneBuildingUtil
 *  com.simibubi.create.foundation.ponder.instruction.PonderInstruction
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.instruction.PonderInstruction;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;

public class IOScene {
    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos input = BasicScene.of(2, 1, 2);
        BlockPos analog = input.m_122024_();
        BlockPos output = input.m_122029_().m_122029_();
        BlockPos nixie = output.m_122029_();
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "io");
        cu.init().setBlock(Constants.INPUT, input).idle(4).setBlock(Constants.OUTPUT, output).idle(4).setBlock(Constants.ANALOG_LEVER, analog).idle(4).setBlock(Constants.NIXIE, nixie).idle(4).inst((PonderInstruction)BasicScene.addWire("io", input, output)).idle(60);
        cu.text("Input port accepts surrounding redstone input", input, 60).idle(60).text("Output port applies redstone output to surrounding blocks", input, 60).idle(60).power(analog, 11).showPower(nixie, 11).idle(60).text("You can also manually set values to input port from its ui", input, 60).idle(60).power(analog, 0).showPower(nixie, 0).idle(5).text("Set input to 4", input, 60).idle(60).showPower(nixie, 4).idle(5);
        cu.end();
    }
}

