package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.foundation.data.render.CimulinkWireEntry;
import com.verr1.controlcraft.foundation.data.render.RenderableOutline;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Objects;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;

public record RenderCurveKey(BlockPort in, BlockPort out, Vec3 inVec, Vec3 outVec, Direction inDir, Direction outDir, double startOffset, double endOffset) {
   @Override
   public boolean equals(Object object) {
      if (this == object) {
         return true;
      } else {
         return !(object instanceof RenderCurveKey that)
            ? false
            : Vec3Equals(this.inVec, that.inVec)
               && Vec3Equals(this.outVec, that.outVec)
               && Objects.equals(this.in, that.in)
               && Objects.equals(this.out, that.out)
               && this.inDir == that.inDir
               && this.outDir == that.outDir;
      }
   }

   public static boolean Vec3Equals(Vec3 x, Vec3 y) {
      return x.m_82557_(y) < 1.0E-8;
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.in, this.out);
   }

   public RenderableOutline createBezier() {
      Vector3dc inJoml = ValkyrienSkies.toJOML(Vec3.m_82528_(this.inDir.m_122436_()));
      Vector3dc outJoml = ValkyrienSkies.toJOML(Vec3.m_82528_(this.outDir.m_122436_()));
      return new CimulinkWireEntry(
         ValkyrienSkies.toJOML(this.outVec).fma(-this.startOffset, outJoml),
         ValkyrienSkies.toJOML(this.inVec).fma(-this.endOffset, inJoml),
         outJoml,
         inJoml,
         0.067F,
         20
      );
   }
}
