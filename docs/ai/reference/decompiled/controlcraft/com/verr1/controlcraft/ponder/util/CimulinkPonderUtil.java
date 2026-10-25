/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.redstone.analogLever.AnalogLeverBlockEntity
 *  com.simibubi.create.content.redstone.nixieTube.NixieTubeBlockEntity
 *  com.simibubi.create.foundation.ponder.PonderPalette
 *  com.simibubi.create.foundation.ponder.SceneBuilder
 *  com.simibubi.create.foundation.ponder.SceneBuildingUtil
 *  com.simibubi.create.foundation.ponder.Selection
 *  com.simibubi.create.foundation.ponder.element.InputWindowElement
 *  com.simibubi.create.foundation.ponder.instruction.PonderInstruction
 *  com.simibubi.create.foundation.utility.Pointing
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.ponder.util;

import com.simibubi.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import com.simibubi.create.content.redstone.nixieTube.NixieTubeBlockEntity;
import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.ponder.instruction.PonderInstruction;
import com.simibubi.create.foundation.utility.Pointing;
import com.verr1.controlcraft.ponder.Constants;
import com.verr1.controlcraft.ponder.elements.CimulinkPonderOutliner;
import com.verr1.controlcraft.ponder.elements.PlainTextElement;
import com.verr1.controlcraft.ponder.instructions.CimulinkWireInstruction;
import com.verr1.controlcraft.ponder.instructions.PlainTextInstruction;
import com.verr1.controlcraft.ponder.scenes.BasicScene;
import com.verr1.controlcraft.ponder.util.LocalizationCollector;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class CimulinkPonderUtil {
    final SceneBuilder scene;
    final SceneBuildingUtil util;
    final LocalizationCollector collector;

    public CimulinkPonderUtil(SceneBuilder scene, SceneBuildingUtil util, String sceneTitle) {
        this.scene = scene;
        this.util = util;
        this.collector = new LocalizationCollector(sceneTitle);
    }

    public CimulinkPonderUtil setBlock(BlockState block, BlockPos pos) {
        this.scene.addInstruction((PonderInstruction)BasicScene.set(this.util.select.position(pos), block));
        return this;
    }

    public CimulinkPonderUtil setBlock(UnaryOperator<BlockState> blockFunc, BlockPos pos) {
        this.scene.addInstruction((PonderInstruction)BasicScene.set(this.util.select.position(pos), blockFunc));
        return this;
    }

    public CimulinkPonderUtil clearBlock(Selection selection) {
        this.scene.addInstruction((PonderInstruction)BasicScene.set(selection, Blocks.f_50016_.m_49966_()));
        return this;
    }

    public CimulinkPonderUtil clearBlock(BlockPos from, BlockPos to) {
        this.scene.addInstruction((PonderInstruction)BasicScene.set(this.util.select.fromTo(from, to), Blocks.f_50016_.m_49966_()));
        return this;
    }

    public CimulinkPonderUtil setBlock(BlockState block, BlockPos ... poses) {
        for (BlockPos p : poses) {
            this.setBlock(block, p);
        }
        return this;
    }

    public CimulinkPonderUtil selectArea(BlockPos from, BlockPos to, PonderPalette color, Object slot, int duration) {
        this.scene.overlay.showOutline(color, slot, this.util.select.fromTo(from, to), duration);
        return this;
    }

    public CimulinkPonderUtil selectArea(Selection selection, PonderPalette color, Object slot, int duration) {
        this.scene.overlay.showOutline(color, slot, selection, duration);
        return this;
    }

    public CimulinkPonderUtil removeBlock(BlockPos pos) {
        return this.setBlock(Blocks.f_50016_.m_49966_(), pos);
    }

    public CimulinkPonderUtil click(BlockPos pos, int duration) {
        InputWindowElement c = new InputWindowElement(this.util.vector.blockSurface(pos, Direction.WEST), Pointing.LEFT).withItem(Constants.AWE);
        this.scene.overlay.showControls(c, duration);
        return this;
    }

    public CimulinkPonderUtil click(BlockPos pos, ItemStack stack, int duration) {
        InputWindowElement c = new InputWindowElement(this.util.vector.blockSurface(pos, Direction.WEST), Pointing.LEFT).withItem(stack);
        this.scene.overlay.showControls(c, duration);
        return this;
    }

    public CimulinkPonderUtil idle(int ticks) {
        this.scene.idle(ticks);
        return this;
    }

    public CimulinkPonderUtil init() {
        this.scene.title("cimulink/base", "Cimulink");
        this.scene.configureBasePlate(0, 0, 7);
        this.scene.scaleSceneView(0.9f);
        this.scene.showBasePlate();
        this.scene.world.showSection(this.util.select.everywhere(), Direction.UP);
        CimulinkPonderOutliner.getOrCreate().clear();
        return this.initWireRendering();
    }

    public CimulinkPonderUtil initWireRendering() {
        this.scene.addInstruction(CimulinkWireInstruction.initInstruction());
        return this;
    }

    public CimulinkPonderUtil text(String text, Vec3 pointAt, int duration) {
        PlainTextElement textWindowElement = new PlainTextElement();
        textWindowElement.new PlainTextElement.Builder().text(this.collector.collect(text)).pointAt(pointAt).placeNearTarget();
        this.scene.addInstruction((PonderInstruction)new PlainTextInstruction(textWindowElement, duration));
        return this;
    }

    public CimulinkPonderUtil text(String text, BlockPos pointAt, int duration) {
        return this.text(text, pointAt.m_252807_(), duration);
    }

    public CimulinkPonderUtil frame() {
        this.scene.addLazyKeyframe();
        return this;
    }

    public CimulinkPonderUtil inst(PonderInstruction inst) {
        this.scene.addInstruction(inst);
        return this;
    }

    public CimulinkPonderUtil power(BlockPos pos, int level) {
        this.scene.world.modifyBlockEntityNBT(this.util.select.position(pos), AnalogLeverBlockEntity.class, nbt -> nbt.m_128405_("State", level));
        return this;
    }

    public void end() {
        this.collector.end();
    }

    public CimulinkPonderUtil showPower(BlockPos pos, int level) {
        this.scene.world.modifyBlockEntityNBT(this.util.select.position(pos), NixieTubeBlockEntity.class, nbt -> nbt.m_128405_("RedstoneStrength", level));
        return this;
    }
}

