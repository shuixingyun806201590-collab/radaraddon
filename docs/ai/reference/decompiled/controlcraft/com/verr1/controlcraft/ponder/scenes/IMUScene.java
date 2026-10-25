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

public class IMUScene {
    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos imu = BasicScene.of(3, 1, 3);
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "imu");
        cu.init().setBlock(Constants.IMU, imu).idle(4).text("This is imu", imu, 60).idle(60).text("You can get velocity/omega/.. values of the vs ship its located on", imu, 62).idle(62);
        cu.end();
    }
}

