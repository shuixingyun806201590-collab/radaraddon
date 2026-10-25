/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Vec3i
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.data.render.CimulinkWireEntry;
import com.verr1.controlcraft.foundation.data.render.RenderableOutline;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Objects;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record RenderCurveKey(BlockPort in, BlockPort out, Vec3 inVec, Vec3 outVec, Direction inDir, Direction outDir, double startOffset, double endOffset) {
    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof RenderCurveKey)) {
            return false;
        }
        RenderCurveKey that = (RenderCurveKey)object;
        return RenderCurveKey.Vec3Equals(this.inVec, that.inVec) && RenderCurveKey.Vec3Equals(this.outVec, that.outVec) && Objects.equals(this.in, that.in) && Objects.equals(this.out, that.out) && this.inDir == that.inDir && this.outDir == that.outDir;
    }

    public static boolean Vec3Equals(Vec3 x, Vec3 y) {
        return x.m_82557_(y) < 1.0E-8;
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.in, this.out);
    }

    public RenderableOutline createBezier() {
        Vector3d inJoml = ValkyrienSkies.toJOML(Vec3.m_82528_((Vec3i)this.inDir.m_122436_()));
        Vector3d outJoml = ValkyrienSkies.toJOML(Vec3.m_82528_((Vec3i)this.outDir.m_122436_()));
        return new CimulinkWireEntry((Vector3dc)ValkyrienSkies.toJOML(this.outVec).fma(-this.startOffset, (Vector3dc)outJoml), (Vector3dc)ValkyrienSkies.toJOML(this.inVec).fma(-this.endOffset, (Vector3dc)inJoml), (Vector3dc)outJoml, (Vector3dc)inJoml, 0.067f, 20);
    }
}

