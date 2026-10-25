/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllBlocks
 *  com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
 *  dan200.computercraft.shared.ModRegistry$Blocks
 *  dan200.computercraft.shared.computer.blocks.ComputerBlock
 *  net.minecraft.core.Direction
 *  net.minecraft.world.item.DyeColor
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock
 *  net.minecraft.world.level.block.HorizontalDirectionalBlock
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.AttachFace
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.ponder;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.verr1.controlcraft.registry.CimulinkBlocks;
import com.verr1.controlcraft.registry.ControlCraftItems;
import dan200.computercraft.shared.ModRegistry;
import dan200.computercraft.shared.computer.blocks.ComputerBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.Property;

public class Constants {
    public static final BlockState INPUT = (BlockState)CimulinkBlocks.INPUT.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState OUTPUT = (BlockState)CimulinkBlocks.OUTPUT.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState LOGIC = (BlockState)CimulinkBlocks.LOGIC_GATE.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState FF = (BlockState)CimulinkBlocks.FF.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState SHIFTER = (BlockState)CimulinkBlocks.SHIFTER.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState FMA = (BlockState)CimulinkBlocks.FMA.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState MUX = (BlockState)CimulinkBlocks.MUX.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState CMP = (BlockState)CimulinkBlocks.COMPARATOR.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState PROXY = (BlockState)CimulinkBlocks.PROXY.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState CIRCUIT = (BlockState)CimulinkBlocks.CIRCUIT.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState DC = (BlockState)CimulinkBlocks.DC.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState FUNCTION = (BlockState)CimulinkBlocks.FUNCTIONS.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState IMU = (BlockState)CimulinkBlocks.SENSOR.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState CC_BRIDGE = (BlockState)CimulinkBlocks.CC_BRIDGE.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState SCOPE = (BlockState)CimulinkBlocks.SCOPE.getDefaultState().m_61124_((Property)DirectionalKineticBlock.FACING, (Comparable)Direction.UP);
    public static final BlockState LEVER = (BlockState)Blocks.f_50164_.m_49966_().m_61124_((Property)FaceAttachedHorizontalDirectionalBlock.f_53179_, (Comparable)AttachFace.FLOOR);
    public static final BlockState LAMP = Blocks.f_50261_.m_49966_();
    public static final BlockState ANALOG_LEVER = AllBlocks.ANALOG_LEVER.getDefaultState();
    public static final BlockState NIXIE = (BlockState)AllBlocks.NIXIE_TUBES.get(DyeColor.RED).getDefaultState().m_61124_((Property)HorizontalDirectionalBlock.f_54117_, (Comparable)Direction.WEST);
    public static final BlockState COMPUTER = ((ComputerBlock)ModRegistry.Blocks.COMPUTER_ADVANCED.get()).m_49966_();
    public static final ItemStack AWE = ControlCraftItems.ALL_IN_WAND.asStack();
    public static final ItemStack COMPILER = ControlCraftItems.CIRCUIT_COMPILER.asStack();
}

