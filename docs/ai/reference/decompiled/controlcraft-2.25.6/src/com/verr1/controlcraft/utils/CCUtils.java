package com.verr1.controlcraft.utils;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.verr1.controlcraft.foundation.data.ShipHitResult;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import dan200.computercraft.shared.computer.core.ServerComputer;
import dan200.computercraft.shared.computer.core.ServerContext;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector4dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class CCUtils {
   public static ServerContext context;
   public static Map<Integer, ServerComputer> computers = Maps.newConcurrentMap();

   public static ServerComputer getComputerById(int id) {
      return computers.getOrDefault(id, null);
   }

   public static Map<String, Double> dumpVec3(Vector3dc vec) {
      return Map.of("x", vec.x(), "y", vec.y(), "z", vec.z());
   }

   public static Map<String, Double> dumpVec3(double x, double y, double z) {
      return Map.of("x", x, "y", y, "z", z);
   }

   public static Map<String, Double> dumpVec4(Vector4dc vec) {
      return Map.of("x", vec.x(), "y", vec.y(), "z", vec.z(), "w", vec.w());
   }

   public static Map<String, Double> dumpVec4(Quaterniondc vec) {
      return Map.of("x", vec.x(), "y", vec.y(), "z", vec.z(), "w", vec.w());
   }

   public static Map<String, Double> dumpVec4(double x, double y, double z, double w) {
      return Map.of("x", x, "y", y, "z", z, "w", w);
   }

   public static Map<String, Map<String, Double>> dumpAABB(AABBic aabb) {
      return aabb == null
         ? Map.of()
         : Map.of(
            "min",
            dumpVec3((double)aabb.minX(), (double)aabb.minY(), (double)aabb.minZ()),
            "max",
            dumpVec3((double)aabb.maxX(), (double)aabb.maxY(), (double)aabb.maxZ())
         );
   }

   public static List<List<Double>> dumpMat3(Matrix3dc mat3) {
      List<List<Double>> mat = Lists.newArrayList();

      for (int i = 0; i < 3; i++) {
         Vector3d row = mat3.getRow(i, new Vector3d());
         mat.add(List.of(row.x, row.y, row.z));
      }

      return mat;
   }

   public static Vec3 getEntityVelocity(Entity entity) {
      return entity instanceof IEntityDuck ea ? ea.controlCraft$velocityObserver() : Vec3.f_82478_;
   }

   public static Map<String, Object> parse(EntityHitResult hitResult) {
      return Map.of(
         "hit",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), hitResult.m_82450_())),
         "type",
         hitResult.m_82443_().m_6095_().toString(),
         "name",
         hitResult.m_82443_().m_7755_().getString(),
         "velocity",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), getEntityVelocity(hitResult.m_82443_()))),
         "position",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), hitResult.m_82443_().m_146892_()))
      );
   }

   public static Map<String, Object> parse(Entity entity) {
      return Map.of(
         "type",
         entity.m_6095_().toString(),
         "name",
         entity.m_7755_().getString(),
         "health",
         entity instanceof LivingEntity lv ? lv.m_21223_() : 0,
         "velocity",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), getEntityVelocity(entity))),
         "position",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), entity.m_146892_()))
      );
   }

   public static Map<String, Object> parse(BlockHitResult hitResult) {
      return Map.of(
         "hit",
         Map.of("x", hitResult.m_82450_().f_82479_, "y", hitResult.m_82450_().f_82480_, "z", hitResult.m_82450_().f_82481_),
         "direction",
         hitResult.m_82434_().m_122433_().toUpperCase()
      );
   }

   public static Map<String, Object> parse(ShipHitResult hitResult) {
      return Map.of(
         "id",
         hitResult.ship().getId(),
         "hit",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), hitResult.hitLocation())),
         "position",
         dumpVec3(hitResult.ship().getTransform().getPositionInWorld()),
         "velocity",
         dumpVec3(hitResult.ship().getVelocity()),
         "AABB",
         dumpAABB(hitResult.ship().getShipAABB())
      );
   }

   public static Map<String, Object> parse(BlockHitResult hitResult, Level level) {
      return Map.of(
         "hit",
         dumpVec3(ValkyrienSkies.set(new Vector3d(), hitResult.m_82450_())),
         "direction",
         hitResult.m_82434_().m_122433_().toUpperCase(),
         "onShip",
         VSGameUtilsKt.isBlockInShipyard(level, hitResult.m_82425_()),
         "shipHitResult",
         parseShipHitResult(hitResult.m_82425_(), level)
      );
   }

   public static Map<String, Object> parseShipHitResult(BlockPos pos, Level level) {
      Ship ship = VSGameUtilsKt.getShipObjectManagingPos(level, pos);
      return ship == null
         ? Map.of()
         : Map.of(
            "id",
            ship.getId(),
            "slug",
            ship.getSlug() == null ? "null" : ship.getSlug(),
            "position",
            dumpVec3(ship.getTransform().getPositionInWorld()),
            "velocity",
            dumpVec3(ship.getVelocity()),
            "AABB",
            dumpAABB(ship.getShipAABB())
         );
   }

   public static Double[] parseAsArray(ShipHitResult hitResult) {
      return List.of(
            hitResult.hitLocation().f_82479_,
            hitResult.hitLocation().f_82480_,
            hitResult.hitLocation().f_82481_,
            hitResult.ship().getTransform().getPositionInWorld().x(),
            hitResult.ship().getTransform().getPositionInWorld().y(),
            hitResult.ship().getTransform().getPositionInWorld().z(),
            hitResult.ship().getVelocity().x(),
            hitResult.ship().getVelocity().y(),
            hitResult.ship().getVelocity().z()
         )
         .toArray(new Double[0]);
   }
}
