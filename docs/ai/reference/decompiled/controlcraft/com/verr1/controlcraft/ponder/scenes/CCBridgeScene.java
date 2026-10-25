/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.SceneBuilder
 *  com.simibubi.create.foundation.ponder.SceneBuildingUtil
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import net.minecraft.core.BlockPos;

public class CCBridgeScene {
    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos computer = BasicScene.of(2, 1, 2);
        BlockPos bridge = BasicScene.of(2, 2, 2);
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "ccBridge");
        cu.init().setBlock(Constants.COMPUTER, computer).idle(4).setBlock(Constants.CC_BRIDGE, bridge).idle(30);
        cu.text("ComputerCraft is a mod adds programmable computers", computer, 120).idle(60).text("CC-Bridge block can connect Cimulink circuits to ComputerCraft computers", bridge, 180).idle(60).text("It can read and write values to/from circuits", bridge, 120).idle(60).text("You can use Lua language to program the computer", computer, 120).idle(60).frame().text("Find CC Bridge peripheral by calling: peripheral.find(\"cc_link_bridge\")", computer, 120).idle(60).frame().text("Call setInput(index, value) to set input values", computer, 120).idle(60).frame().text("Call getOutput(index) to get output values", computer, 120).idle(60).frame().text("Index can not be greater than 7 or lower than 0", computer, 60).idle(60);
        cu.end();
    }
}

