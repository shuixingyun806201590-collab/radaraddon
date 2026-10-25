/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllBlocks
 *  com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
 *  com.simibubi.create.content.kinetics.simpleRelays.CogWheelBlock
 *  com.simibubi.create.foundation.ponder.SceneBuilder
 *  com.simibubi.create.foundation.ponder.SceneBuildingUtil
 *  com.simibubi.create.foundation.ponder.instruction.PonderInstruction
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.ponder.scenes;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.simpleRelays.CogWheelBlock;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.instruction.PonderInstruction;
import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import com.verr1.controlcraft.content.compact.tweak.TweakControllerCompact;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.util.CimulinkPonderUtil;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public class ProxyScene {
    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        BlockPos proxy = BasicScene.of(3, 1, 3);
        BlockPos plant = proxy.m_122019_();
        BlockPos plantTop = plant.m_7494_();
        BlockPos in = proxy.m_122024_().m_122024_();
        BlockPos out = proxy.m_122029_().m_122029_();
        CimulinkPonderUtil cu = new CimulinkPonderUtil(scene, util, "proxy");
        cu.init().setBlock((BlockState)Constants.PROXY.m_61124_((Property)CimulinkBlock.f_52588_, (Comparable)Direction.NORTH), proxy).idle(4).setBlock((BlockState)AllBlocks.LARGE_COGWHEEL.getDefaultState().m_61124_((Property)CogWheelBlock.AXIS, (Comparable)Direction.Axis.Z), plantTop).idle(4).setBlock(AllBlocks.ROTATION_SPEED_CONTROLLER.getDefaultState(), plant).idle(4).setBlock(Constants.INPUT, in).setBlock(Constants.OUTPUT, out).inst((PonderInstruction)BasicScene.addWire("i", in, proxy).endDirection(Direction.NORTH)).idle(4).inst((PonderInstruction)BasicScene.addWire("o", proxy, out).startDirection(Direction.NORTH)).idle(60);
        cu.frame().text("This is a Proxy", proxy, 60).idle(60).text("It is used to expose machine input and output ports", proxy, 60).idle(60).text("Let's say it's attached to a speed controller", plant, 30).idle(30).text("You can now set speed and get speed from proxy ports", plant, 30).idle(30).text("set input to 32", in, 15).idle(20);
        scene.world.setKineticSpeed(util.select.position(plant), 32.0f);
        scene.world.setKineticSpeed(util.select.position(plantTop), 32.0f);
        cu.text("now speed is set to 32", plant, 20).idle(20).text("you can get speed = 32 here", out, 20).idle(30);
        cu.frame().clearBlock(util.select.position(plantTop)).setBlock((BlockState)ControlCraftBlocks.KINETIC_RESISTOR_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).text("For resistor, you can get and set RATIO in proxy port", proxy, 60).idle(60);
        cu.frame().setBlock((BlockState)ControlCraftBlocks.PROPELLER_CONTROLLER.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).setBlock((BlockState)ControlCraftBlocks.PROPELLER_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plantTop).idle(30).text("For propeller, you can get and set SPEED in proxy port", proxy, 60).idle(60).clearBlock(util.select.position(plantTop));
        BlockState mount_0 = CreateBigCannonsCompact.cannonMountBlock(0);
        BlockState mount_1 = CreateBigCannonsCompact.cannonMountBlock(1);
        BlockState lectern = TweakControllerCompact.lecternBlock();
        if (mount_0 != null) {
            cu.setBlock(mount_0, plant).idle(19);
            if (mount_1 != null) {
                cu.setBlock(mount_1, plant).idle(19);
            }
            cu.text("For cannons, you can get PITCH and YAW in proxy port", proxy, 60).idle(79);
        }
        if (lectern != null) {
            cu.setBlock(lectern, plant).idle(19).text("For tweaked lectern controller, you can get player INPUT AXIS in proxy port", proxy, 60).idle(79);
        }
        cu.setBlock((BlockState)ControlCraftBlocks.JET_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).idle(20).setBlock((BlockState)ControlCraftBlocks.SERVO_MOTOR_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).idle(20).setBlock((BlockState)ControlCraftBlocks.JOINT_MOTOR_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).idle(20).setBlock((BlockState)ControlCraftBlocks.CAMERA_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).idle(20).setBlock((BlockState)ControlCraftBlocks.COMPACT_FLAP_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).idle(20).setBlock((BlockState)ControlCraftBlocks.WING_CONTROLLER_BLOCK.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP), plant).idle(20);
        cu.text("Just try it yourself to see what you can get/set!", proxy, 30).idle(60);
        cu.end();
    }
}

