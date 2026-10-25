package com.verr1.taov.util;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.TaovTradeInfoData;
import com.verr1.taov.foundation.data.TaovTradeInfoStorage;
import com.verr1.taov.foundation.type.world.WorldStatus;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;

public class TaovMathUtils {
   public static double rand(double min, double max) {
      return (min - max) / 2.0 * Math.random() + (min + max) / 2.0;
   }

   public static double nonNan(double v) {
      return !Double.isNaN(v) && !Double.isInfinite(v) ? v : 0.0;
   }

   public static double nextGaussian(double sigma) {
      Random rand = new Random();
      double spread = sigma * rand.nextGaussian();
      if (spread < -1.0) {
         spread = -1.0;
      } else if (spread > 1.0) {
         spread = 1.0;
      }

      return spread;
   }

   public static double volume(AABB aabb) {
      return (aabb.f_82291_ - aabb.f_82288_) * (aabb.f_82292_ - aabb.f_82289_) * (aabb.f_82293_ - aabb.f_82290_);
   }

   public static double volume(AABBic aabb) {
      return (double)((aabb.maxX() - aabb.minX()) * (aabb.maxY() - aabb.minY()) * (aabb.maxZ() - aabb.minZ()));
   }

   public static AABBd nonNan(AABBdc aabBdc) {
      return new AABBd(nonNan(aabBdc.minX()), nonNan(aabBdc.minY()), nonNan(aabBdc.minZ()), nonNan(aabBdc.maxX()), nonNan(aabBdc.maxY()), nonNan(aabBdc.maxZ()));
   }

   public static Vector3d slerp(Vector3dc src, Vector3dc dst, double t) {
      return rotateTo(src, dst, -src.angle(dst) * t);
   }

   public static Vector3d rotateTo(Vector3dc src, Vector3dc dst, double t) {
      Vector3dc axis = new Vector3d(dst).cross(src);
      Vector3dc axisNorm = safeNormalize(axis, () -> safeNormalize(new Vector3d(0.0, 1.0, 0.0).cross(src), () -> new Vector3d(1.0, 0.0, 0.0)));
      return src.rotateAxis(t, axisNorm.x(), axisNorm.y(), axisNorm.z(), new Vector3d());
   }

   public static Vector3d rotateAlign(Vector3dc src, Vector3dc dst, double t) {
      return rotateTo(src, dst, -Math.min(Math.abs(t), src.angle(dst)));
   }

   public static Vector3d mirror(Vector3dc src, Vector3dc ref) {
      return slerp(src, ref, 2.0);
   }

   public static Vector3d safeNormalize(Vector3dc src, Supplier<Vector3d> orElseGet) {
      double len = src.length();
      return len < 1.0E-10 ? orElseGet.get() : new Vector3d(src).div(len);
   }

   public static double saturateDouble(double input, double max, double min) {
      if (input > max) {
         input = max;
      } else if (input < min) {
         input = min;
      }

      return input;
   }

   public static double saturateDoublePositive(double input, double limit) {
      if (input > limit) {
         input = limit;
      } else if (input < 0.0) {
         input = 0.0;
      }

      return input;
   }

   public static AABB toAABB(AABBdc i) {
      return new AABB(i.minX(), i.minY(), i.minZ(), i.maxX(), i.maxY(), i.maxZ());
   }

   public static Vector3dc clampTo(Vector3dc v, Vector3dc max) {
      double x = v.x();
      double y = v.y();
      double z = v.z();
      return new Vector3d(MathUtils.clamp(x, max.x()), MathUtils.clamp(y, max.y()), MathUtils.clamp(z, max.z()));
   }

   public static int randIntInclusive(int min, int max) {
      if (min > max) {
         int t = min;
         min = max;
         max = t;
      }

      if (min == max) {
         return min;
      } else {
         long span = (long)max - (long)min + 1L;
         long r = (long)Math.floor(Math.random() * (double)span);
         return (int)((long)min + r);
      }
   }

   public static <T> T getRandomFromList(List<T> list) {
      return list.get(ThreadLocalRandom.current().nextInt(list.size()));
   }

   public static double stripe(double x, double z, double A, double lambda, double phase, double rotRad) {
      if (A == 0.0) {
         return 0.0;
      } else {
         double xr = x * Math.cos(rotRad) - z * Math.sin(rotRad);
         double arg = (Math.PI * 2) * xr / lambda + phase;
         return A * Math.sin(arg);
      }
   }

   public static double checker(double x, double z, double A, double lambdaX, double lambdaZ, double phaseX, double phaseZ, double rotRad) {
      if (A == 0.0) {
         return 0.0;
      } else {
         double xr = x * Math.cos(rotRad) - z * Math.sin(rotRad);
         double zr = x * Math.sin(rotRad) + z * Math.cos(rotRad);
         double sx = Math.sin((Math.PI * 2) * xr / lambdaX + phaseX);
         double sz = Math.sin((Math.PI * 2) * zr / lambdaZ + phaseZ);
         return A * sx * sz;
      }
   }

   public static double radial(double x, double z, double A, double lambda, double phase) {
      if (A == 0.0) {
         return 0.0;
      } else {
         double r = Math.hypot(x, z);
         double arg = (Math.PI * 2) * r / lambda + phase;
         return A * Math.sin(arg);
      }
   }

   public static List<HarborShopOffersV1> weightedSampleUnique(List<HarborShopOffersV1> src, int k) {
      if (src != null && !src.isEmpty() && k > 0) {
         ArrayList<HarborShopOffersV1> pool = new ArrayList<>(src);
         int need = Math.min(k, pool.size());
         ArrayList<HarborShopOffersV1> out = new ArrayList<>(need);
         ThreadLocalRandom rnd = ThreadLocalRandom.current();

         for (int t = 0; t < need; t++) {
            int total = 0;

            for (HarborShopOffersV1 o : pool) {
               total += Math.max(1, o.weight);
            }

            int r = rnd.nextInt(total);
            int acc = 0;
            int idx = -1;

            for (int i = 0; i < pool.size(); i++) {
               acc += Math.max(1, pool.get(i).weight);
               if (r < acc) {
                  idx = i;
                  break;
               }
            }

            HarborShopOffersV1 pick = pool.remove(idx);
            out.add(pick.copy());
         }

         return out;
      } else {
         return List.of();
      }
   }

   public static WorldStatus selectWorldEventByWeight(List<WorldStatus> src) {
      ArrayList<WorldStatus> pool = new ArrayList<>(src);
      int need = 1;
      ThreadLocalRandom rnd = ThreadLocalRandom.current();
      int total = 0;

      for (WorldStatus e : pool) {
         total += Math.max(1, e.getStatusWeight());
      }

      int r = rnd.nextInt(total);
      int acc = 0;
      int idx = -1;

      for (int i = 0; i < pool.size(); i++) {
         acc += Math.max(1, pool.get(i).getStatusWeight());
         if (r < acc) {
            idx = i;
            break;
         }
      }

      return pool.remove(idx);
   }

   private static HarborShopOffersV1 copyOffer(HarborShopOffersV1 o) {
      return new HarborShopOffersV1(o.itemPurchase, o.itemSold, o.stock, o.emeraldPrice, o.isCharging, o.customsCheck, o.requiredLevel, o.weight);
   }

   public static int getCurrentStockPrice(
      BlockPos pos, ServerLevel level, double AStripe, double AChecker, double ARadial, double period, Item item, TaovTradeInfoStorage tradeInfo, int basePrice
   ) {
      String itemName = item.toString();
      double phaseS;
      double rotS;
      double phaseC;
      double rotC;
      double phaseR;
      if (!tradeInfo.contains(itemName)) {
         phaseS = 2.0 * Math.random() * Math.PI;
         rotS = 2.0 * Math.random() * Math.PI;
         phaseC = 2.0 * Math.random() * Math.PI;
         rotC = 2.0 * Math.random() * Math.PI;
         phaseR = 2.0 * Math.random() * Math.PI;
         double rotR = 2.0 * Math.random() * Math.PI;
         TaovTradeInfoData newData = new TaovTradeInfoData(phaseS, rotS, phaseC, rotC, phaseR, rotR);
         tradeInfo.put(itemName, newData);
      } else {
         TaovTradeInfoData tradeData = tradeInfo.get(itemName);
         phaseS = tradeData.phaseS;
         rotS = tradeData.rotS;
         phaseC = tradeData.phaseC;
         rotC = tradeData.rotC;
         phaseR = tradeData.phaseR;
         double rotR = tradeData.rotR;
      }

      double posX = (double)pos.m_123341_();
      double posZ = (double)pos.m_123343_();
      double randStripe = stripe(posX, posZ, AStripe, period, phaseS, rotS);
      double randChecker = checker(posX, posZ, AChecker, period, period, phaseC, phaseC, rotC);
      double randRadial = radial(posX, posZ, ARadial, period, phaseR);
      int priceOut = (int)((double)basePrice + (randStripe + randChecker + randRadial) / 3.0);
      return Math.max(10, priceOut);
   }

   public static double getCurrentStockPricingLevel(BlockPos pos, double period, String itemName, TaovTradeInfoStorage tradeInfo) {
      double phaseS;
      double rotS;
      double phaseC;
      double rotC;
      double phaseR;
      if (!tradeInfo.contains(itemName)) {
         phaseS = 2.0 * Math.random() * Math.PI;
         rotS = 2.0 * Math.random() * Math.PI;
         phaseC = 2.0 * Math.random() * Math.PI;
         rotC = 2.0 * Math.random() * Math.PI;
         phaseR = 2.0 * Math.random() * Math.PI;
         double rotR = 2.0 * Math.random() * Math.PI;
         TaovTradeInfoData newData = new TaovTradeInfoData(phaseS, rotS, phaseC, rotC, phaseR, rotR);
         tradeInfo.put(itemName, newData);
      } else {
         TaovTradeInfoData tradeData = tradeInfo.get(itemName);
         phaseS = tradeData.phaseS;
         rotS = tradeData.rotS;
         phaseC = tradeData.phaseC;
         rotC = tradeData.rotC;
         phaseR = tradeData.phaseR;
         double rotR = tradeData.rotR;
      }

      double posX = (double)pos.m_123341_();
      double posZ = (double)pos.m_123343_();
      double randStripe = stripe(posX, posZ, 1.0, period, phaseS, rotS);
      double randChecker = checker(posX, posZ, 1.0, period, period, phaseC, phaseC, rotC);
      double randRadial = radial(posX, posZ, 1.0, period, phaseR);
      return (randStripe + randChecker + randRadial) / 3.0;
   }

   public static double getCurrentStockPricingLevelFromType(BlockPos pos, double period, TaovTradeInfoData tradeData) {
      double phaseS = tradeData.phaseS;
      double rotS = tradeData.rotS;
      double phaseC = tradeData.phaseC;
      double rotC = tradeData.rotC;
      double phaseR = tradeData.phaseR;
      double rotR = tradeData.rotR;
      double posX = (double)pos.m_123341_();
      double posZ = (double)pos.m_123343_();
      double randStripe = stripe(posX, posZ, 1.0, period, phaseS, rotS);
      double randChecker = checker(posX, posZ, 1.0, period, period, phaseC, phaseC, rotC);
      double randRadial = radial(posX, posZ, 1.0, period, phaseR);
      return (randStripe + randChecker + randRadial) / 3.0;
   }

   public static double reputationToPriceModifier(double reputation) {
      double modifier = 1.0;
      if (reputation < 0.8) {
         modifier = 0.9;
      } else if (reputation > 1.1) {
         modifier = 1.04;
      }

      return modifier;
   }

   public static boolean segmentIntersectsAABB(AABB aabb, Vec3 start, Vec3 end) {
      double dx = end.f_82479_ - start.f_82479_;
      double dy = end.f_82480_ - start.f_82480_;
      double dz = end.f_82481_ - start.f_82481_;
      double tMin = 0.0;
      double tMax = 1.0;
      if (Math.abs(dx) < 1.0E-10) {
         if (start.f_82479_ < aabb.f_82288_ || start.f_82479_ > aabb.f_82291_) {
            return false;
         }
      } else {
         double t1 = (aabb.f_82288_ - start.f_82479_) / dx;
         double t2 = (aabb.f_82291_ - start.f_82479_) / dx;
         tMin = Math.max(tMin, Math.min(t1, t2));
         tMax = Math.min(tMax, Math.max(t1, t2));
         if (tMin > tMax) {
            return false;
         }
      }

      if (Math.abs(dy) < 1.0E-10) {
         if (start.f_82480_ < aabb.f_82289_ || start.f_82480_ > aabb.f_82292_) {
            return false;
         }
      } else {
         double t1x = (aabb.f_82289_ - start.f_82480_) / dy;
         double t2x = (aabb.f_82292_ - start.f_82480_) / dy;
         tMin = Math.max(tMin, Math.min(t1x, t2x));
         tMax = Math.min(tMax, Math.max(t1x, t2x));
         if (tMin > tMax) {
            return false;
         }
      }

      if (Math.abs(dz) < 1.0E-10) {
         if (start.f_82481_ < aabb.f_82290_ || start.f_82481_ > aabb.f_82293_) {
            return false;
         }
      } else {
         double t1xx = (aabb.f_82290_ - start.f_82481_) / dz;
         double t2xx = (aabb.f_82293_ - start.f_82481_) / dz;
         tMin = Math.max(tMin, Math.min(t1xx, t2xx));
         tMax = Math.min(tMax, Math.max(t1xx, t2xx));
         if (tMin > tMax) {
            return false;
         }
      }

      return true;
   }

   public static double distanceToAABB(AABB aabb, Vec3 p) {
      double dx = Math.max(Math.max(aabb.f_82288_ - p.f_82479_, 0.0), p.f_82479_ - aabb.f_82291_);
      double dy = Math.max(Math.max(aabb.f_82289_ - p.f_82480_, 0.0), p.f_82480_ - aabb.f_82292_);
      double dz = Math.max(Math.max(aabb.f_82290_ - p.f_82481_, 0.0), p.f_82481_ - aabb.f_82293_);
      return Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   public static Vector3d closeTo(Vector3dc a, Vector3dc b, Vector3dc p) {
      Vector3d ab = new Vector3d(b).sub(a);
      Vector3d ap = new Vector3d(p).sub(a);
      double t = ap.dot(ab) / ab.dot(ab);
      t = MathUtils.clamp(t, 0.0, 1.0);
      return new Vector3d(a).add(ab.mul(t));
   }

   public static Matrix3dc rotationXZ(Vector3dc z, Vector3dc x) {
      Vector3dc zNorm = safeNormalize(z, () -> new Vector3d(0.0, 0.0, 1.0));
      Vector3dc xProj = new Vector3d(x).sub(new Vector3d(zNorm).mul(zNorm.dot(x)));
      Vector3dc xNorm = safeNormalize(
         xProj, () -> safeNormalize(new Vector3d(1.0, 0.0, 0.0).sub(new Vector3d(zNorm).mul(zNorm.x())), () -> new Vector3d(1.0, 0.0, 0.0))
      );
      Vector3dc yNorm = new Vector3d(zNorm).cross(xNorm);
      return new Matrix3d(xNorm.x(), yNorm.x(), zNorm.x(), xNorm.y(), yNorm.y(), zNorm.y(), xNorm.z(), yNorm.z(), zNorm.z());
   }

   public static Quaterniondc rotateAlign(Vector3dc x0, Vector3dc z0, Vector3dc x1, Vector3dc z1) {
      Matrix3dc r0 = rotationXZ(z0, x0);
      Matrix3dc r1 = rotationXZ(z1, x1);
      Quaterniondc q0 = new Quaterniond().setFromUnnormalized(r0);
      Quaterniondc q1 = new Quaterniond().setFromUnnormalized(r1);
      return q0.slerp(q1, 1.0, new Quaterniond());
   }

   public static <T> List<T> sampleWithoutReplacement(List<T> src, int n) {
      ArrayList<T> copy = new ArrayList<>(src);
      Collections.shuffle(copy, ThreadLocalRandom.current());
      return copy.subList(0, Math.min(n, copy.size()));
   }

   public static <T> List<T> pickRandom(List<T> list, int k) {
      List<T> copy = new ArrayList<>(list);
      Collections.shuffle(copy);
      return new ArrayList<>(copy.subList(0, Math.min(k, copy.size())));
   }

   public static long randomKey(int digits) {
      long min = (long)Math.pow(10.0, (double)(digits - 1));
      long max = (long)Math.pow(10.0, (double)digits) - 1L;
      return min + (long)(Math.random() * (double)(max - min + 1L));
   }

   public static double updateValueWithInfluence(double previous, double influence, double max, double min, double neutral) {
      previous = Mth.m_14008_(previous, min, max);
      influence = Mth.m_14008_(influence, 0.0, 1.0);
      double mode = neutral + (previous - neutral) * influence;
      mode = Mth.m_14008_(mode, min, max);
      return randomTriangular(min, max, mode);
   }

   private static double randomTriangular(double min, double max, double mode) {
      double u = Math.random();
      double c = (mode - min) / (max - min);
      return u < c ? min + Math.sqrt(u * (max - min) * (mode - min)) : max - Math.sqrt((1.0 - u) * (max - min) * (max - mode));
   }
}
