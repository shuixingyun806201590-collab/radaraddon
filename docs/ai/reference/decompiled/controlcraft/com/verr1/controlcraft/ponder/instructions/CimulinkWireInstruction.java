/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.ponder.PonderScene
 *  com.simibubi.create.foundation.ponder.element.PonderElement
 *  com.simibubi.create.foundation.ponder.instruction.PonderInstruction
 *  com.simibubi.create.foundation.ponder.instruction.TickingInstruction
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.ponder.instructions;

import com.simibubi.create.foundation.ponder.PonderScene;
import com.simibubi.create.foundation.ponder.element.PonderElement;
import com.simibubi.create.foundation.ponder.instruction.PonderInstruction;
import com.simibubi.create.foundation.ponder.instruction.TickingInstruction;
import com.verr1.controlcraft.content.links.CimulinkRenderer;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.ponder.elements.CimulinkPonderOutliner;
import com.verr1.controlcraft.ponder.render.CimulinkPonderWireEntry;
import com.verr1.controlcraft.utils.MinecraftUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CimulinkWireInstruction
extends TickingInstruction {
    private BlockPos start = BlockPos.f_121853_;
    private BlockPos end = BlockPos.f_121853_.m_7918_(1, 0, 0);
    private Direction startDir = Direction.UP;
    private Direction endDir = Direction.UP;
    private double startOffset = 0.4;
    private double endOffset = 0.4;
    private final Object slot;
    private int inIndex = 0;
    private int inSize = 1;
    private int outIndex = 0;
    private int outSize = 1;
    private boolean eternal = false;

    private CimulinkWireInstruction(Object slot) {
        super(false, 1);
        this.slot = slot;
        this.eternal();
    }

    public static CimulinkWireInstruction add(Object slot) {
        return new CimulinkWireInstruction(slot);
    }

    public static Remove remove(Object slot) {
        return new Remove(slot);
    }

    public CimulinkWireInstruction time(int ticks) {
        this.remainingTicks = this.totalTicks = ticks;
        this.eternal = false;
        return this;
    }

    public CimulinkWireInstruction eternal() {
        this.time(1);
        this.eternal = true;
        return this;
    }

    public CimulinkWireInstruction fromTo(BlockPos start, BlockPos end) {
        this.start = start;
        this.end = end;
        return this;
    }

    public CimulinkWireInstruction inIndex(int index, int size) {
        this.inIndex = index;
        this.inSize = size;
        return this;
    }

    public CimulinkWireInstruction startOffset(double offset) {
        this.startOffset = offset;
        return this;
    }

    public CimulinkWireInstruction endOffset(double offset) {
        this.endOffset = offset;
        return this;
    }

    public CimulinkWireInstruction outIndex(int index, int size) {
        this.outIndex = index;
        this.outSize = size;
        return this;
    }

    public CimulinkWireInstruction directions(Direction start, Direction end) {
        this.startDir = start;
        this.endDir = end;
        return this;
    }

    public CimulinkWireInstruction startDirection(Direction start) {
        this.startDir = start;
        return this;
    }

    public CimulinkWireInstruction endDirection(Direction end) {
        this.endDir = end;
        return this;
    }

    private static Direction getVertical(Direction dir) {
        return MinecraftUtils.getVerticalDirectionSimple(dir);
    }

    private static Direction getHorizontal(Direction dir) {
        return CimulinkWireInstruction.getVertical(dir).m_175362_(dir.m_122434_());
    }

    public void reset(PonderScene scene) {
        super.reset(scene);
        CimulinkPonderOutliner.getOrCreate().remove(this.slot);
    }

    public Vec3 computeInputPortOffset() {
        double x = -CimulinkRenderer.deltaX(this.inIndex, this.inSize);
        double y = CimulinkRenderer.deltaY(this.inIndex, this.inSize);
        Vec3 h = MinecraftUtils.toVec3(CimulinkWireInstruction.getHorizontal(this.startDir).m_122436_());
        Vec3 v = MinecraftUtils.toVec3(CimulinkWireInstruction.getVertical(this.startDir).m_122436_());
        return h.m_82490_(x).m_82549_(v.m_82490_(y));
    }

    public Vec3 computeOutputPortOffset() {
        double x = CimulinkRenderer.deltaX(this.outIndex, this.outSize);
        double y = CimulinkRenderer.deltaY(this.outIndex, this.outSize);
        Vec3 h = MinecraftUtils.toVec3(CimulinkWireInstruction.getHorizontal(this.endDir).m_122436_());
        Vec3 v = MinecraftUtils.toVec3(CimulinkWireInstruction.getVertical(this.endDir).m_122436_());
        return h.m_82490_(x).m_82549_(v.m_82490_(y));
    }

    public void tick(PonderScene scene) {
        super.tick(scene);
        CimulinkPonderOutliner.getOrCreate().showLine(this.slot, this::createWire).eternal(this.eternal);
    }

    private CimulinkPonderWireEntry createWire() {
        Vector3d startVec = ValkyrienSkies.toJOML(MinecraftUtils.toVec3(this.startDir.m_122436_()));
        Vector3d endVec = ValkyrienSkies.toJOML(MinecraftUtils.toVec3(this.endDir.m_122436_()));
        return new CimulinkPonderWireEntry((Vector3dc)ValkyrienSkies.toJOML(this.start.m_252807_().m_82549_(this.computeOutputPortOffset())).fma(-this.startOffset, (Vector3dc)startVec), (Vector3dc)ValkyrienSkies.toJOML(this.end.m_252807_().m_82549_(this.computeInputPortOffset())).fma(-this.endOffset, (Vector3dc)endVec), (Vector3dc)ValkyrienSkies.toJOML(MinecraftUtils.toVec3(this.startDir.m_122436_())), (Vector3dc)ValkyrienSkies.toJOML(MinecraftUtils.toVec3(this.endDir.m_122436_())));
    }

    public static PonderInstruction initInstruction() {
        return PonderInstruction.simple(scene -> scene.addElement((PonderElement)CimulinkPonderOutliner.getOrCreate().resetVisibility()));
    }

    public static class Remove
    extends TickingInstruction {
        private final Object slot;

        public Remove(Object slot) {
            super(false, 1);
            this.slot = slot;
        }

        protected void firstTick(PonderScene scene) {
            CimulinkPonderOutliner.getOrCreate().remove(this.slot);
        }
    }
}

