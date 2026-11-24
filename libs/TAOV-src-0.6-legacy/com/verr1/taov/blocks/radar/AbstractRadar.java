package com.verr1.taov.blocks.radar;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public abstract class AbstractRadar {
   protected final List<RadarBlockEntity.Acquired> acquired = new ArrayList<>();
   protected IAntennaViewProvider mainPedalDirection = IAntennaViewProvider.EMPTY.get();
   protected double mainPedalWidth = Math.toRadians(120.0);
   protected double maxDistance = 1200.0;
   protected BlockPos antennaPosition = BlockPos.f_121853_;

   protected abstract Matrix4dc transform();

   protected abstract Ship shipOf(long var1);

   protected abstract Vector3dc selfPositionShip();

   protected abstract boolean filter(RadarBlockEntity.Acquired var1, Vector3dc var2, Vector3dc var3);

   protected abstract List<RadarBlockEntity.Acquired> acquireAll();

   public IAntennaViewProvider mainPedalDirection() {
      return this.mainPedalDirection;
   }

   public double mainPedalWidth() {
      return this.mainPedalWidth;
   }

   public void setMainPedalWidth(double mainPedalWidth) {
      this.mainPedalWidth = mainPedalWidth;
   }

   public void setMainPedalDirection(IAntennaViewProvider mainPedalDirection) {
      this.mainPedalDirection = mainPedalDirection;
   }

   public double maxDistance() {
      return this.maxDistance;
   }

   public void setMaxDistance(double maxDistance) {
      this.maxDistance = maxDistance;
   }

   public BlockPos antennaPosition() {
      return this.antennaPosition;
   }

   public void setAntennaPosition(BlockPos antennaPosition) {
      this.antennaPosition = antennaPosition;
   }

   public void acquire() {
      this.acquired.clear();
      this.acquired.addAll(this.acquireAll());
   }

   public Vector3dc viewVector() {
      return this.transform().transformDirection(this.mainPedalDirection.viewVector(), new Vector3d());
   }

   public Vector3dc positionOf(long id) {
      return this.shipOf(id).getTransform().getPositionInWorld();
   }

   public Vector3dc velocityOf(long id) {
      return this.shipOf(id).getVelocity();
   }

   public Vector3dc antennaWorldPosition() {
      return this.transform().transformPosition(this.antennaShipPosition(), new Vector3d());
   }

   public Vector3dc antennaShipPosition() {
      return (Vector3dc)(this.antennaPosition == BlockPos.f_121853_
         ? this.selfPositionShip()
         : VectorConversionsMCKt.toJOML(Vec3.m_82512_(this.antennaPosition)));
   }

   public List<RadarBlockEntity.Acquired> filter(List<RadarBlockEntity.Acquired> acquired) {
      Vector3dc view_sc = this.viewVector();
      Vector3dc ps = this.antennaWorldPosition();
      return acquired.stream().filter(ac -> this.filter(ac, view_sc, ps)).toList();
   }

   public List<RadarBlockEntity.Acquired> visible() {
      return this.filter(this.acquired);
   }
}
