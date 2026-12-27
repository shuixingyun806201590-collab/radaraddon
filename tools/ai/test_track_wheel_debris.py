"""TR-6 H 端轮打坏后脱落：掉下的轮子物理 / 缺轮那头的环带 / 接线检查（不需要 Minecraft）。

- H1（编译生产纯 Java 类 WheelDebris 调用）：轻 / 重 × 诱导轮 / 主动轮，从车上轮心高度（静载）掉到平地 / 1 格台阶边 / 30° 坡
  （× 轮轴两个朝向 × 车速 0 / 3 / 6 m/s × 2 个随机种子，初速 = 车速 + 朝外 1–2 m/s + 往上 0.4、角速度 = 滚动转速 + 随机翻滚：R1 口径，
  留作刚体物理压力测试；H R3 起 ThrownWheelEntity 不加随机翻滚）：穿地 ≤ 1 cm（用 3 倍密的同形状表面点按解析地形量；台阶再量那条棱压进
  轮子圆柱多深）、10 s 内睡下、睡下后 5 s 位移 ≤ 1 mm/s、最后侧躺或停稳（睡着）；存档读回同一状态接着算轨迹一样、睡着的读回还在原处；四元数换算。
- H R3 打飞方向（生产 TrackWheelKick + WheelDebris.kick）：来向扇区（弹道与车头的水平夹角 < 45° / > 135° 顺弹道打飞，45°–135° 含边界只掉下）、
  打飞冲量 = 弹道 × 弹重 × 弹速 × η / 轮重（夹上限，去掉朝车体里的横向、从不朝来弹方向）、顺弹道会撞进本排时只够出侧裙的往外 + 往上、没有弹丸 =
  大口径 200 m/s 外侧车头 30°、偏心只留绕轮轴的翻滚（4000 组随机弹道）；方向扫描（来向 11 档 × 两侧 × 机炮 140 / 大口径 200 / 300 m/s × 车速
  0 / 6 m/s）：静止时飞 / 掉的路上不进本排其余格的负重轮 / 履带 / 侧裙与安装板以内的车体（车速 6 m/s 车照开过去碰上的只记数：轮子实体不与船碰撞）、
  打飞的位移 · 弹道 ≥ 0、侧面停在断轴 1 m 内；扇区表（外侧车头 30° / 正横 / 外侧车尾 30°，轻 / 重 × 诱导轮 / 主动轮）给着地 / 停的位置；
  平地 / 台阶边 / 30° 坡（坡上、坡下）/ 1.5 m 外 3 格墙：穿地 ≤ 1 cm、轮心不进实心（不穿过去）、10 s 内睡下、睡后不动；打飞速度表（大口径 200 m/s
  在 5 m/s 到上限、机炮最后一发冲量 ≤ 1 m/s）；同一发断履带的判定（TrackDamage.knockoffBreaksBelt）与断口（breakOnWheel）。
- H R1 ③ 每块履带板记耐久（TrackPlates）的接线：NBT 只新增 / 老档折算、按板扣与断口、修理、客户端相位跟随与渲染、破甲射流进格点（纯函数与场景在
  test_track_sim.py）。
- H2（同一份生产 TrackLoop / TrackSlackEnd）：缺端轮那头环带不绕被删的轮子（它外上那四分之一圈 ±1 px 没有板；预设 × 格数 × 随机减震 ×
  车头 / 车尾 / 两头）、块数不变、静载环长与原来差不多（节距不挤）、环带折回圆 = 物理接地外形里换上的那个圆、单独一格没有环带；
  仿真里开动中的 drawPen 在 test_track_sim.py（idlerGone_ / sprocketGone_）。
- 接线（资源检查）：新实体 radaraddon:thrown_wheel 只新增、渲染器注册、语言键两种齐全；端格 NBT TrackEndGone（同步）/ TrackEndWheelId
  （只存盘）；端轮打到 0 那一下生成实体（VsPhysics 换世界坐标、车身点速度）；实体只在活世界、脚下区块加载了才算，地面只读已加载区块；
  修理：轮子在 RELAY_RANGE 内同时间修好并删实体、找不到现场拼时间、离太远提示；/trackbreak repair 一并清；车上那格只画断轴、
  地上那只不画轮轴（模型契约：每个端轮骨骼正好一块 2×2 轮轴方块）；落地只放已有的金属声、不冒烟；新类都是单个顶层类型。

Run: python tools/ai/test_track_wheel_debris.py [--jdk <JDK directory>]
（test_track_assets.py 也会调本文件的 run()。）
"""
import argparse
import importlib.util
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
WHEEL = SRC / "vehicle/wheel"
NEW_PURE = ["WheelDebris", "TrackSlackEnd", "TrackWheelKick", "TrackPlates"]

HARNESS = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class WheelDebrisProbe {
 static int total = 0, bad = 0;
 static void check(boolean ok, String label) { total++; if (!ok) bad++; System.out.println((ok ? "C OK " : "C FAIL ") + label); }
 static void data(String label) { System.out.println("M " + label); }
 static String f(double v) { return String.format(Locale.ROOT, "%.4f", v); }

 interface Terrain { double h(double x, double z); double depth(double x, double y, double z); }
 static final double TAN30 = Math.tan(Math.toRadians(30));
 static Terrain flat() {
  return new Terrain() {
   public double h(double x, double z) { return 63.0; }
   public double depth(double x, double y, double z) { return 63.0 - y; }
  };
 }
 /**
  * 1 格台阶：x < 0 高 64、x ≥ 0 低 63（方块面在 x = 0）；在高的那格里 = 竖直往上 / 横着出去取近的；低地面以下、台阶面里侧（墙根那个角）=
  * 竖直往上 / 到墙根棱 (0, 63) 取近的（H R2：原来只取竖直往上，贴着墙根的点进去 1 cm 也记成 1 m）。
  */
 static Terrain step() {
  return new Terrain() {
   public double h(double x, double z) { return x < 0 ? 64.0 : 63.0; }
   public double depth(double x, double y, double z) {
    if (x >= 0) return 63.0 - y;
    double d = 64.0 - y;
    if (y >= 63.0 && y < 64.0) d = Math.min(d, -x);
    else if (y < 63.0) d = Math.min(d, Math.hypot(x, 63.0 - y));
    return d;
   }
  };
 }
 /** 30° 坡：x ∈ [−3, 3] 往 −x 下降（落差 3.46 m），两头平地；穿深 = 到折线剖面的距离。 */
 static Terrain slope() {
  return new Terrain() {
   public double h(double x, double z) { return 63.0 + Math.max(-3.0, Math.min(3.0, x)) * TAN30; }
   public double depth(double x, double y, double z) {
    double below = h(x, z) - y, best = Double.POSITIVE_INFINITY;
    double[][] seg = {{-1e3, 63 - 3 * TAN30, -3, 63 - 3 * TAN30}, {-3, 63 - 3 * TAN30, 3, 63 + 3 * TAN30}, {3, 63 + 3 * TAN30, 1e3, 63 + 3 * TAN30}};
    for (double[] s : seg) {
     double dx = s[2] - s[0], dy = s[3] - s[1], t = Math.max(0, Math.min(1, ((x - s[0]) * dx + (y - s[1]) * dy) / (dx * dx + dy * dy)));
     double ex = x - (s[0] + dx * t), ey = y - (s[1] + dy * t);
     best = Math.min(best, Math.sqrt(ex * ex + ey * ey));
    }
    return below > 0 ? best : -best;
   }
  };
 }
 /** 3 格高的墙：x ≥ wx 高 66、之外 63；穿深 = 到空气（墙外地面以上 / 墙顶以上）最近的距离。 */
 static Terrain wall(double wx) {
  return new Terrain() {
   public double h(double x, double z) { return x >= wx ? 66.0 : 63.0; }
   public double depth(double x, double y, double z) {
    if (x < wx) return 63.0 - y;
    if (y >= 66.0) return 66.0 - y;
    return y >= 63.0 ? Math.min(66.0 - y, x - wx) : Math.min(66.0 - y, Math.hypot(x - wx, 63.0 - y));
   }
  };
 }
 /** 同游戏 WheelLevelProbe 口径：从 top 往下第一块顶面（解析地形高过窗口顶 = 窗口顶），低过窗口底 = 没有。 */
 static WheelHeightProbe probe(Terrain t) {
  return (x, z, top, bottom) -> { double g = t.h(x, z); return g >= bottom ? Math.min(g, top) : Double.NaN; };
 }

 /** 一次掉落：{最大穿深 m, 睡下时刻 s（没睡 NaN）, 睡后 5 s 平均位移 m/s, 末了轮轴朝上分量, 落地声次数}。 */
 static double[] drop(WheelKind kind, boolean idler, Terrain terr, boolean stepEdge, double x0, double hubH, double vf, boolean axleZ, long seed) {
  Random rnd = new Random(seed);
  WheelDebris w = new WheelDebris(kind, idler), dense = new WheelDebris(kind, idler, 3);
  WheelHeightProbe g = probe(terr);
  double y0 = terr.h(x0, 0) + hubH;
  // 车头 −z（axleZ：车头 +x、轮轴 = 外侧 = +z）；R1 口径 ThrownWheelEntity.drop：外侧 1–2 m/s + 往上，转速 = 地速 / 半径，随机翻滚（刚体物理压力测试）
  double[] q = axleZ ? new double[]{Math.cos(-Math.PI / 4), 0, Math.sin(-Math.PI / 4), 0} : new double[]{1, 0, 0, 0};
  double out = 1.0 + rnd.nextDouble();
  double[] v = axleZ ? new double[]{vf, 0.4, out} : new double[]{out, 0.4, -vf};
  double spin = vf / w.radius;
  double[] fwd = axleZ ? new double[]{1, 0, 0} : new double[]{0, 0, -1};
  double[] om = {spin * fwd[2] + (rnd.nextDouble() - 0.5) * 3.0, (rnd.nextDouble() - 0.5) * 3.0, -spin * fwd[0] + (rnd.nextDouble() - 0.5) * 3.0};
  w.place(x0, y0, 0.0, q, v, om, rnd.nextBoolean() ? 1 : -1);
  double maxPen = 0, sleepAt = Double.NaN;
  int sounds = 0, lastSound = -100;
  double[] sx = null;
  for (int t = 0; t < 20 * 25; t++) {
   double imp = w.step(0.05, g);
   if (imp >= ThrownWheelEntity_IMPACT && t - lastSound >= 6) { sounds++; lastSound = t; }
   dense.load(w.save());
   for (int i = 0; i < dense.points(); i++) { double[] p = dense.point(i); maxPen = Math.max(maxPen, terr.depth(p[0], p[1], p[2])); }
   if (stepEdge) maxPen = Math.max(maxPen, w.segmentPenetration(0, 64, w.z() - 2, 0, 64, w.z() + 2));
   if (w.asleep() && Double.isNaN(sleepAt)) { sleepAt = (t + 1) * 0.05; sx = new double[]{w.x(), w.y(), w.z()}; }
   if (!Double.isNaN(sleepAt) && (t + 1) * 0.05 >= sleepAt + 5.0) break;
  }
  double drift = Double.NaN;
  if (sx != null) { double dx = w.x() - sx[0], dy = w.y() - sx[1], dz = w.z() - sx[2]; drift = Math.sqrt(dx * dx + dy * dy + dz * dz) / 5.0; }
  return new double[]{maxPen, sleepAt, drift, w.axisUp(), sounds};
 }
 /** 与 ThrownWheelEntity.IMPACT_SOUND 同值（实体类引 MC，测试不编译它；资源检查核对两边一致）。 */
 static final double ThrownWheelEntity_IMPACT = 2.0;

 /** 掉下来的轮子相对本排：排有几格（测试车）。 */
 static final int ROW_CELLS = 4;
 /** 侧裙下沿 px（方块底面起，art/track/geometry.py SKIRT y0）。 */
 static final double SKIRT_Y0 = 3.0;
 /** H R5 / R7 侧面掉下停在断轴多远以内 m（协调 10-30：轻 1.5、重 1.75）。 */
 static final double SIDE_STOP_MAX = 1.5, SIDE_STOP_MAX_HEAVY = 1.75;
 /** H R7 极端偏航检查：kickDrop 第一次着地那一刻把轮子绕竖直转这么多度、水平速度与角动量清零（NaN = 不做）。 */
 static double FORCE_YAW = Double.NaN;
 /** 绕世界竖直把轮子转 deg 度（四元数左乘），水平速度与角动量清零（= 落地停住、偏航，车照开过去）。 */
 static void forceYaw(WheelDebris w, double deg) {
  double[] s = w.save();
  double a = Math.toRadians(deg) / 2.0, cy = Math.cos(a), sy = Math.sin(a);
  double qw = s[6], qx = s[7], qy = s[8], qz = s[9];
  s[6] = cy * qw - sy * qy; s[7] = cy * qx + sy * qz; s[8] = cy * qy + sy * qw; s[9] = cy * qz - sy * qx;
  s[3] = 0.0; s[5] = 0.0;
  s[10] = s[11] = s[12] = 0.0;
  w.load(s);
 }
 /**
  * TR-6 H R3 一次打掉（同 ThrownWheelEntity.drop）：外侧 out、车头 −z、轮心离地 hubH（端轮在本格中心，dz = 0 最紧），车速 vf 沿车头；
  * 离车初速 TrackWheelKick.launch（shell = 弹丸世界速度），初速 = 车速 + launch 去掉冲量那份，再在命中点（轮心逆着弹道退一个外缘半径、
  * 往上 hitUp 个）WheelDebris.kick 冲量那份。平地时每 tick 用 3 倍密的采样点在车身系（车照 vf 一直往前开）里查有没有进本车：
  * 本排其余格（离开本格往排里、侧裙外侧面以内、方块顶以下：负重轮 / 履带 / 侧裙）或安装板以内（车体）。
  * 返回 {最大穿深 m, 睡下时刻 s（没睡 NaN）, 睡后 5 s 平均位移 m/s, 轮心进了实心 1 / 0, 睡下时水平离开 m, 冲量那份 m/s, 离车速度 m/s,
  * 末了轮轴朝上分量, 进本车的 tick 数, 睡下时横向 m（往外为正）, 睡下时前后 m（往车头为正）, 第一次着地横向 m, 第一次着地前后 m, 第一次进本车的时刻 s,
  * 睡下时最靠里那一点的横向 px（方块中心起、往外为正；没睡 NaN）}。
  */
 static double[] kickDrop(WheelKind kind, boolean idler, Terrain terr, boolean stepEdge, double x0, double hubH, double vf, double outX,
   double[] shell, int round, double hitUp, long seed) {
  WheelDebris w = new WheelDebris(kind, idler), dense = new WheelDebris(kind, idler, 3);
  WheelHeightProbe g = probe(terr);
  double g0 = terr.h(x0, 0), y0 = g0 + hubH;
  double[] out = {outX, 0, 0}, up = {0, 1, 0}, fwd = {0, 0, -1}, ez = {0, 0, -outX};
  double[] kick = TrackWheelKick.launch(shell, round, w, out, fwd, up);
  double[] imp = {kick[0], kick[1], kick[2]}, all = {kick[3], kick[4], kick[5]};
  double[] v = {all[0] - imp[0], all[1] - imp[1], all[2] - imp[2] - vf};
  // 转速 = 地速 / 外缘半径（绕 up × fwd）
  double spin = vf / w.radius;
  // 同 ThrownWheelEntity（H R3）：不加随机翻滚，立着时往外倒（左侧 quat 给的本体 x 朝里，倒向跟着取反）
  double[] om = {-spin, 0.0, 0.0};
  w.place(x0, y0, 0.0, WheelDebris.quat(out, up, ez), v, om, -outX);
  double[] d = TrackWheelKick.shellDir(shell, round, out, fwd);
  double rx = (-d[0] + up[0] * hitUp) * w.radius, ry = (-d[1] + up[1] * hitUp) * w.radius, rz = (-d[2] + up[2] * hitUp) * w.radius, rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
  if (rl > w.radius) { rx *= w.radius / rl; ry *= w.radius / rl; rz *= w.radius / rl; }
  double[] arm = TrackWheelKick.hitArm(new double[]{rx, ry, rz}, imp, out);
  w.kick(arm[0], arm[1], arm[2], imp[0], imp[1], imp[2]);
  boolean flatT = terr.depth(x0 + 3.0, g0 - 0.5, 3.0) > 0 && terr.depth(x0 - 3.0, g0 - 0.5, -3.0) > 0 && terr.h(x0 + 3.0, 3.0) == g0 && terr.h(x0 - 3.0, -3.0) == g0;
  double rowEnd = TrackWheelKick.CELL_HALF_PX + 16.0 * (ROW_CELLS - 1) + 16.0, groundPx = TrackPose.HUB_Y - kind.radius * 16.0;
  double maxPen = 0, sleepAt = Double.NaN, inside = 0, overlap = 0, firstHit = Double.NaN, tdLat = Double.NaN, tdFwd = Double.NaN, restIn = Double.NaN;
  double[] sx = null;
  for (int t = 0; t < 20 * 25; t++) {
   w.step(0.05, g);
   double tt = (t + 1) * 0.05;
   dense.load(w.save());
   boolean hit = false;
   for (int i = 0; i < dense.points(); i++) {
    double[] p = dense.point(i);
    maxPen = Math.max(maxPen, terr.depth(p[0], p[1], p[2]));
    if (!flatT) continue;
    // 车身系（车往 −z 开了 vf·t）：顺排 px（往本排里为正）、横向 px（方块中心起、往外为正）、高 px（方块底面起）
    double zv = p[2] + vf * tt, along = (idler ? zv : -zv) * 16.0, lat = (p[0] - x0) * outX * 16.0 + WheelDebris.hubX(kind), ypx = (p[1] - g0) * 16.0 + groundPx;
    if (ypx <= groundPx + 1e-9) continue;
    // 本排其余格：侧裙下沿（SKIRT_Y0）以上到方块顶、侧裙外侧面以内（侧裙 / 挡泥板 / 上段履带 / 负重轮 / 安装板）；侧裙下沿以下只有
    // 履带 + 负重轮那一条（x0..x1，履带板宽）；安装板以内、方块底面以上是车体（底下是离地间隙）
    double beltOut = kind == WheelKind.TRACK_HEAVY ? WheelDebris.HEAVY_X1 : WheelDebris.LIGHT_X1;
    boolean row = along > TrackWheelKick.CELL_HALF_PX && along < rowEnd
      && (ypx >= SKIRT_Y0 && ypx < 16.0 && lat < TrackWheelKick.ROW_OUT_PX || ypx < SKIRT_Y0 && lat < beltOut);
    boolean hull = lat < TrackPose.plateFace(kind) && ypx > 0.0 && along > -TrackWheelKick.CELL_HALF_PX && along < rowEnd;
    if (row || hull) hit = true;
   }
   if (hit) { overlap++; if (Double.isNaN(firstHit)) firstHit = tt; }
   if (Double.isNaN(tdLat) && w.contacts() > 0) { tdLat = (w.x() - x0) * outX; tdFwd = -w.z(); if (!Double.isNaN(FORCE_YAW)) forceYaw(w, FORCE_YAW); }
   if (stepEdge) maxPen = Math.max(maxPen, w.segmentPenetration(0, 64, w.z() - 2, 0, 64, w.z() + 2));
   if (terr.depth(w.x(), w.y(), w.z()) > 0) inside = 1;
   if (w.asleep() && Double.isNaN(sleepAt)) {
    sleepAt = tt; sx = new double[]{w.x(), w.y(), w.z()};
    // H R5 睡下时轮子最靠里那一点的横向 px（方块中心起、往外为正）
    restIn = Double.POSITIVE_INFINITY;
    for (int i = 0; i < dense.points(); i++) restIn = Math.min(restIn, (dense.point(i)[0] - x0) * outX * 16.0 + WheelDebris.hubX(kind));
   }
   if (!Double.isNaN(sleepAt) && tt >= sleepAt + 5.0) break;
  }
  double drift = Double.NaN, away = Double.NaN, rLat = Double.NaN, rFwd = Double.NaN;
  if (sx != null) {
   double dx = w.x() - sx[0], dy = w.y() - sx[1], dz = w.z() - sx[2];
   drift = Math.sqrt(dx * dx + dy * dy + dz * dz) / 5.0;
   away = Math.hypot(sx[0] - x0, sx[2]);
   rLat = (sx[0] - x0) * outX;
   rFwd = -sx[2];
  }
  return new double[]{maxPen, sleepAt, drift, inside, away, Math.sqrt(imp[0] * imp[0] + imp[1] * imp[1] + imp[2] * imp[2]),
    Math.sqrt(all[0] * all[0] + all[1] * all[1] + all[2] * all[2]), w.axisUp(), overlap, rLat, rFwd, tdLat, tdFwd, firstHit, restIn};
 }
 /**
  * TR-6 H R3 弹丸世界速度：来向角 deg（0° 正前、90° 正横、180° 正后），从外侧（inboard = 从车另一侧）打来，往下 down 度，速度 sp m/s
  * （外侧 = +x × outX、车头 = −z）。
  */
 static double[] shellVel(double outX, double deg, boolean inboard, double down, double sp) {
  double a = Math.toRadians(deg), c = Math.cos(Math.toRadians(down)), s = Math.sin(Math.toRadians(down));
  double fromX = Math.sin(a) * outX * (inboard ? -1.0 : 1.0), fromZ = -Math.cos(a);
  return new double[]{-fromX * c * sp, -s * sp, -fromZ * c * sp};
 }
 static String fm(double v) { return String.format(java.util.Locale.ROOT, "%+.2f", v); }

 /**
  * H1 R3 打掉（用户 10-29「导轮被击飞出去的方向是不是和炮弹飞来的方向相反…从45度到135度飞来时大概率就不会飞导轮了」）：
  * ① 扇区表：轻 / 重 × 诱导轮 / 主动轮 × 外侧车头 30° / 正横 / 外侧车尾 30°（150°）× 大口径 200 m/s 与机炮 140 m/s，平地静止，落点（第一次着地、睡下）与方向；
  * ② 来向 0–180° 11 档 × 从外侧 / 从车另一侧 × 机炮 140 / 大口径 200 / 300 m/s × 车速 0 / 6（侧面来弹再加 3 / −3 / −6）：
  *    静止时飞 / 掉的路上不进本车，打飞扇区顺着弹走（不朝来弹方向）；侧面只掉下、停在断轴 1.5 m 内、停下整个在侧裙外侧面外，车照开也不被开过去
  *    碰上（H R5）；打飞扇区车速 6 m/s 车照开时掉在车旁被整排开过去的只记数；
  * ③ 平地 / 台阶边 / 30° 坡 / 1.5 m 外 3 格墙 × 三个扇区 + 往下 35° × 四档弹速 × 车速 0 / 6：穿地 ≤ 1 cm、不穿过去、10 s 内睡下、睡后不动。
  */
 static void h1Kick() {
  double[] degs = {0, 20, 40, 45, 60, 90, 120, 135, 140, 160, 180};
  int[] rr = {TrackDamage.AUTO_AP, TrackDamage.BIG_AP, TrackDamage.BIG_AP};
  double[] sp = {140.0, 200.0, 300.0};
  for (WheelKind kind : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) for (int e = 0; e < 2; e++) {
   boolean idler = e == 0;
   double hubPx = (idler ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) - (TrackPose.HUB_Y - kind.radius * 16.0);
   String wn = kind.id + " " + (idler ? "idler" : "sprocket");
   WheelDebris wd = new WheelDebris(kind, idler);
   // ① 扇区表
   String[] dn = {"外侧车头 30°", "正横", "外侧车尾 30°"};
   double[] dd = {30.0, 90.0, 150.0};
   for (int k = 0; k < 2; k++) {
    StringBuilder tab = new StringBuilder();
    for (int q = 0; q < 3; q++) {
     double[] r = kickDrop(kind, idler, flat(), false, 0.0, hubPx / 16.0, 0.0, 1.0, shellVel(1.0, dd[q], false, 0.0, k == 0 ? 200.0 : 140.0),
       k == 0 ? TrackDamage.BIG_AP : TrackDamage.AUTO_AP, 0.0, 1);
     tab.append(dn[q]).append(" → 冲量 ").append(f(r[5])).append(" / 离车 ").append(f(r[6])).append(" m/s、着地 (外 ").append(fm(r[11])).append(", 前 ")
       .append(fm(r[12])).append(") m、停在 (外 ").append(fm(r[9])).append(", 前 ").append(fm(r[10])).append(") m = ").append(f(r[4])).append(" m；");
    }
    data("H R3 " + wn + " " + (k == 0 ? "大口径 200 m/s" : "机炮 140 m/s") + "（平地静止，轮重 " + f(wd.mass()) + " kg，横向出侧裙要 "
      + f(TrackWheelKick.clearLateral(wd)) + " m、顺排最多 " + f(TrackWheelKick.alongFree(wd)) + " m）：" + tab);
   }
   // ② 方向 / 不进本车（H R5：侧面来弹车照开 ±3 / ±6 m/s 也不被开过去碰上；打飞扇区车照开只跑 6 m/s、只记数）
   int runs = 0, hits = 0, movHits = 0, movRuns = 0, sideMovHits = 0, sideMovRuns = 0, signBad = 0, sideBad = 0, sideRuns = 0, flyRuns = 0, blockedRuns = 0, weakRuns = 0;
   double sideFar = 0, sideTd = 0, worstSign = 0, weakFar = 0, sideIn = Double.POSITIVE_INFINITY;
   String hitAt = "", movAt = "", signAt = "", sideMovAt = "";
   double[] vfs = {0.0, 6.0, 3.0, -3.0, -6.0};
   double stopMax = kind == WheelKind.TRACK_HEAVY ? SIDE_STOP_MAX_HEAVY : SIDE_STOP_MAX;
   for (int di = 0; di < degs.length; di++) for (int in = 0; in < 2; in++) for (int k = 0; k < 3; k++) for (int s = 0; s < vfs.length; s++) {
    double deg = degs[di];
    boolean inboard = in == 1;
    double vf = vfs[s];
    double[] sh = shellVel(1.0, deg, inboard, 0.0, sp[k]);
    double[] out = {1, 0, 0}, up = {0, 1, 0}, fwd = {0, 0, -1};
    double[] d = TrackWheelKick.shellDir(sh, rr[k], out, fwd);
    int sec = TrackWheelKick.sector(d, fwd, up);
    if (sec != TrackWheelKick.SIDE && s > 1) continue;
    // 种子同 H R3（车速 0 / 6 那两档逐次同号），H R5 加的车速另起
    int base = (di * 2 + in) * 3 + k;
    long seed = 31L * (s < 2 ? base * 2 + s : 100000 + base * 3 + s - 2) + (idler ? 0 : 7001) + kind.ordinal() * 9001L;
    double[] r = kickDrop(kind, idler, flat(), false, 0.0, hubPx / 16.0, vf, 1.0, sh, rr[k], (new Random(seed).nextDouble() - 0.5), seed);
    String at = "来向 " + deg + "°" + (inboard ? "（另一侧）" : "") + " " + sp[k] + " m/s：" + f(r[13]) + " s";
    if (s != 0) {
     if (sec == TrackWheelKick.SIDE) { sideMovRuns++; if (r[8] > 0) { sideMovHits++; if (sideMovAt.isEmpty()) sideMovAt = at + "，车速 " + vf + " m/s"; } }
     else { movRuns++; if (r[8] > 0) { movHits++; if (movAt.isEmpty()) movAt = at; } }
     continue;
    }
    runs++;
    if (r[8] > 0) { hits++; if (hitAt.isEmpty()) hitAt = at; }
    if (sec == TrackWheelKick.SIDE) {
     sideRuns++;
     sideFar = Math.max(sideFar, r[4]); sideTd = Math.max(sideTd, Math.hypot(r[11], r[12])); sideIn = Math.min(sideIn, r[14]);
     // H R5 / R7：停在断轴 1.5 m（重 1.75 m）内、整个在本排外包络（侧裙外侧面）外再留半 px
     if (r[5] > 1e-12 || !(r[4] <= stopMax) || !(r[14] >= TrackWheelKick.ROW_OUT_PX + 0.5)) sideBad++;
     continue;
    }
    // 打飞（冲量那份 ≥ 1 m/s；机炮最后一发不到 1 m/s 是掉下来，只记落点）：顺排方向（往本排里）被挡住时只看前后不朝来弹、横向不往里；
    // 没挡住时整个水平位移 · 弹道 ≥ 0
    if (TrackWheelKick.speed(rr[k], sp[k], wd.mass()) < 1.0) { weakRuns++; weakFar = Math.max(weakFar, r[4]); continue; }
    double rowS = idler ? 1.0 : -1.0;          // 往本排里 = 诱导轮往车尾（+z）/ 主动轮往车头（−z）
    double dRow = d[2] * rowS, dispRow = idler ? -r[10] : r[10];
    boolean blocked = dRow > 1e-9;
    double sgn;
    if (blocked) { blockedRuns++; sgn = Math.min(dispRow * Math.signum(dRow), r[9]); }
    else { flyRuns++; double dl = Math.hypot(d[0], d[2]); sgn = (r[9] * d[0] + (-r[10]) * d[2]) / dl; }
    if (sgn < -0.05) { signBad++; if (signAt.isEmpty()) signAt = "来向 " + deg + "°" + (inboard ? "（另一侧）" : "") + " " + sp[k] + " m/s：" + f(sgn) + " m"; }
    worstSign = Math.min(worstSign, sgn);
   }
   data("H R3 " + wn + " 方向扫描：静止 " + runs + " 次（打飞 " + flyRuns + " + 被本排挡住 " + blockedRuns + "、机炮冲量 < 1 m/s " + weakRuns + "（最远停 "
     + f(weakFar) + " m）、侧面 " + sideRuns + "），"
     + "静止进本车 " + hits + " 次；侧面只掉下最远着地 " + f(sideTd) + " / 停在 " + f(sideFar) + " m、停下最靠里 " + f(sideIn) + " px；顺弹道最差 " + f(worstSign)
     + " m；打飞扇区车速 6 m/s 且车照开时轮子掉在车旁、整排开过去碰上的 " + movHits + " / " + movRuns + " 次" + (movAt.isEmpty() ? "" : "（第一次：" + movAt + "）")
     + "（轮子实体不与船碰撞，只记数）");
   check(hits == 0, "H R3 " + wn + " 打掉后飞 / 掉的路上不穿本车（本排其余格的负重轮 / 履带 / 侧裙、安装板以内的车体；来向 11 档 × 两侧 × 三档弹速，"
     + "平地静止；" + hits + " / " + runs + (hitAt.isEmpty() ? "" : "，" + hitAt) + "）");
   check(signBad == 0 && flyRuns > 0 && blockedRuns > 0, "H R3 " + wn + " 前 / 后方来弹（冲量 ≥ 1 m/s）顺着弹走：没被本排挡住时水平位移 · 弹道 ≥ 0；"
     + "被挡住（诱导轮被往车尾打 / 主动轮被往车头打）时前后不朝来弹、横向只往外（静止，容 5 cm；违例 " + signBad + (signAt.isEmpty() ? "" : "，" + signAt) + "）");
   check(sideBad == 0 && sideRuns > 0, "H R5 " + wn + " 侧面来弹（45°–135°）只掉下：冲量 0、停在断轴 " + f(stopMax) + " m 内、停下整个在侧裙外侧面外 ≥ 0.5 px（着地 ≤ "
     + f(sideTd) + " m、停 ≤ " + f(sideFar) + " m、最靠里 " + f(sideIn) + " px；违例 " + sideBad + " / " + sideRuns + "）");
   check(sideMovHits == 0 && sideMovRuns > 0, "H R5 " + wn + " 侧面来弹、车照开（±3 / ±6 m/s）：掉下的轮子不被本车开过去碰上（本排其余格 / 车体；"
     + sideMovHits + " / " + sideMovRuns + (sideMovAt.isEmpty() ? "" : "，" + sideMovAt) + "）");
   // H R7 极端偏航：正横大口径打掉，第一次着地那一刻强制偏航 ±45°、停住（水平速度 / 角动量清零），车照开 ±3 / ±6 m/s 开过去不碰
   int yawHits = 0, yawRuns = 0;
   String yawAt = "";
   for (double yd : new double[]{45.0, -45.0}) for (double vf : new double[]{3.0, -3.0, 6.0, -6.0}) {
    FORCE_YAW = yd;
    double[] r = kickDrop(kind, idler, flat(), false, 0.0, hubPx / 16.0, vf, 1.0, shellVel(1.0, 90.0, false, 0.0, 200.0), TrackDamage.BIG_AP, 0.0, 1);
    FORCE_YAW = Double.NaN;
    yawRuns++;
    if (r[8] > 0) { yawHits++; if (yawAt.isEmpty()) yawAt = "偏航 " + yd + "°、车速 " + vf + " m/s：" + f(r[13]) + " s"; }
   }
   check(yawHits == 0, "H R7 " + wn + " 侧面掉下落地强制偏航 ±45°（停住）、车照开 ±3 / ±6 m/s：不被本车开过去碰上（偏航余量 " + f(TrackWheelKick.yawSweepPx(wd))
     + " px；" + yawHits + " / " + yawRuns + (yawAt.isEmpty() ? "" : "，" + yawAt) + "）");
   // ③ 地形稳
   String[] tn = {"flat", "step", "slope", "wall"};
   int[] rounds = {TrackDamage.AUTO_AP, TrackDamage.BIG_AP, TrackDamage.BIG_AP, TrackDamage.BIG_AP};
   double[] speeds = {140.0, 80.0, 150.0, 300.0};
   double[][] modes = {{30.0, 0.0}, {90.0, 0.0}, {150.0, 0.0}, {30.0, 35.0}};
   for (int ti = 0; ti < 4; ti++) {
    double pen = 0, sleep = 0, drift = 0, far = 0; int awake = 0, n = 0, inside = 0;
    for (int o = 0; o < (ti == 2 ? 2 : 1); o++) for (int k = 0; k < 4; k++) for (int m = 0; m < 4; m++) for (int s = 0; s < 2; s++) {
     double outX = o == 0 ? 1.0 : -1.0, vf = s * 6.0;
     Terrain terr = ti == 0 ? flat() : ti == 1 ? step() : ti == 2 ? slope() : wall(1.5);
     double x0 = ti == 1 ? -0.3 : 0.0;
     long seed = 977L * ti + 131L * k + 17L * m + s + 7L * o + (idler ? 0 : 5003) + kind.ordinal() * 9001L;
     double hitUp = (new Random(seed).nextDouble() - 0.5);
     double[] r = kickDrop(kind, idler, terr, ti == 1, x0, hubPx / 16.0, vf, outX, shellVel(outX, modes[m][0], false, modes[m][1], speeds[k]), rounds[k], hitUp, seed);
     n++;
     pen = Math.max(pen, r[0]);
     if (Double.isNaN(r[1])) awake++; else sleep = Math.max(sleep, r[1]);
     if (!Double.isNaN(r[2])) drift = Math.max(drift, r[2]);
     if (r[3] > 0) inside++;
     if (!Double.isNaN(r[4])) far = Math.max(far, r[4]);
    }
    String sc = wn + " " + tn[ti];
    data("H1 R3 打掉 " + sc + "：" + n + " 次，最大穿地 " + f(pen * 100) + " cm，最慢睡下 " + f(sleep) + " s，睡后最大位移 " + f(drift * 1000)
      + " mm/s，最远停在 " + f(far) + " m");
    check(pen <= 0.01, "H1 R3 打掉 " + sc + " 穿地 ≤ 1 cm（" + f(pen * 100) + " cm）");
    check(inside == 0, "H1 R3 打掉 " + sc + " 不穿过去（轮心从没进过实心方块；" + inside + " / " + n + "）");
    check(awake == 0 && sleep <= 10.0, "H1 R3 打掉 " + sc + " 10 s 内睡下（最慢 " + f(sleep) + " s，没睡 " + awake + "）");
    check(drift <= 0.001, "H1 R3 打掉 " + sc + " 睡下后不动（≤ 1 mm/s：" + f(drift * 1000) + " mm/s）");
   }
  }
 }

 /** TR-6 H R1 打飞初速 / 同一发断履带的纯函数（生产 TrackWheelKick / TrackDamage）。 */
 static void kickModel() {
  WheelKind[] ks = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
  boolean big = true, auto = true, clamp = true;
  for (WheelKind kind : ks) for (int e = 0; e < 2; e++) {
   WheelDebris wd = new WheelDebris(kind, e == 0);
   double m = wd.mass();
   double sb = TrackWheelKick.speed(TrackDamage.BIG_AP, 200.0, m);
   big &= sb >= 5.0 - 1e-9 && sb <= TrackWheelKick.KICK_MAX + 1e-12;
   double[] out = {1, 0, 0}, up = {0, 1, 0}, fwd = {0, 0, -1};
   double[] l = TrackWheelKick.launch(new double[]{-50, 0, 99}, TrackDamage.AUTO_AP, wd, out, fwd, up);
   auto &= Math.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]) <= 1.0;
   clamp &= TrackWheelKick.speed(TrackDamage.BIG_AP, 1e5, m) == TrackWheelKick.KICK_MAX && TrackWheelKick.speed(TrackDamage.BIG_AP, 0.0, m) == 0.0;
  }
  check(big, "H1 R1 大口径穿甲 200 m/s：四种端轮冲量那份速度都在 5 m/s 到上限 " + TrackWheelKick.KICK_MAX + " m/s 之间");
  check(auto, "H1 R3 机炮穿甲 140 m/s（最后一发）：冲量那份 ≤ 1 m/s（基本是掉下来）");
  check(clamp, "H1 R1 打飞速度夹在 [0, 上限]（弹速 0 → 0、极快 → 上限）");
  // H R3 扇区：来向角边界（45° / 135° 含在侧面）、竖直来弹算侧面
  double[] o1 = {1, 0, 0}, u1 = {0, 1, 0}, f1 = {0, 0, -1};
  double[][] sd = {{0, 1}, {44.9, 1}, {45, 0}, {90, 0}, {135, 0}, {135.1, 2}, {180, 2}};
  boolean secOk = TrackWheelKick.sector(new double[]{0, -1, 0}, f1, u1) == TrackWheelKick.SIDE;
  for (double[] q : sd) for (int sgn = -1; sgn <= 1; sgn += 2) {
   double a = Math.toRadians(q[0]);
   double[] dir = {-Math.sin(a) * sgn, 0, Math.cos(a)};
   secOk &= TrackWheelKick.sector(dir, f1, u1) == (int) q[1];
  }
  check(secOk, "H R3 来向扇区：θ < 45° 前方、45°–135°（含边界）侧面、> 135° 后方，两侧对称；竖直来弹算侧面");
  // H R3 方向：随机弹道 × 诱导轮 / 主动轮 × 两侧 × 轻 / 重：侧面冲量 0、往外只给够立着落地时内侧面到侧裙外侧面边上（H R5）；打飞冲量 = 弹道 × speed() 去掉朝车体里的横向；
  // 冲量从不朝来弹方向；没被本排挡住时离车速度水平 · 弹道 ≥ 0；被挡住时顺排 ≤ alongFree / clearLateral × 往外；往外都 ≥ OUT_BASE
  Random rnd = new Random(3);
  int bad = 0, sides = 0, flies = 0, blocks = 0;
  for (int i = 0; i < 4000; i++) {
   double sgn = i % 2 == 0 ? 1.0 : -1.0;
   double[] out = {sgn, 0, 0}, up = {0, 1, 0}, fwd = {0, 0, -1};
   boolean front = (i / 2) % 2 == 0;
   WheelDebris wd = new WheelDebris((i / 4) % 2 == 0 ? WheelKind.TRACK_LIGHT : WheelKind.TRACK_HEAVY, front);
   double[] sh = {rnd.nextGaussian() * 200, rnd.nextGaussian() * 60, rnd.nextGaussian() * 200};
   int round = i % 3 == 0 ? TrackDamage.AUTO_AP : TrackDamage.BIG_AP;
   double[] l = TrackWheelKick.launch(sh, round, wd, out, fwd, up);
   double[] j = {l[0], l[1], l[2]}, v = {l[3], l[4], l[5]};
   double vs = Math.sqrt(sh[0] * sh[0] + sh[1] * sh[1] + sh[2] * sh[2]), kv = TrackWheelKick.speed(round, vs, wd.mass());
   double[] d = {sh[0] / vs, sh[1] / vs, sh[2] / vs};
   int sec = TrackWheelKick.sector(d, fwd, up);
   double vo = v[0] * sgn, jo = j[0] * sgn, rowS = front ? 1.0 : -1.0;
   boolean ok = vo >= TrackWheelKick.OUT_BASE - 1e-9 && jo >= -1e-9 && j[0] * d[0] + j[1] * d[1] + j[2] * d[2] >= -1e-9;
   if (sec == TrackWheelKick.SIDE) {
    sides++;
    // H R5–R7：往外 = 立着落地时内侧面到 SIDE_LAND_PX + 偏航余量要的速度（至少 OUT_BASE）、往上 SIDE_UP、顺排往排外 SIDE_ALONG_OUT
    double so = Math.max(TrackWheelKick.OUT_BASE, TrackWheelKick.sideLateral(wd) / TrackWheelKick.flightTime(TrackWheelKick.SIDE_UP, TrackWheelKick.dropHeight(wd)));
    double sa = front ? TrackWheelKick.SIDE_ALONG_OUT : -TrackWheelKick.SIDE_ALONG_OUT;
    ok &= j[0] == 0 && j[1] == 0 && j[2] == 0 && Math.abs(v[0] - sgn * so) < 1e-12 && Math.abs(v[1] - TrackWheelKick.SIDE_UP) < 1e-12
      && Math.abs(v[2] + sa) < 1e-12 && so > TrackWheelKick.OUT_BASE;
   } else if (d[2] * rowS > 1e-9) {
    blocks++;
    double kap = TrackWheelKick.alongFree(wd) / TrackWheelKick.clearLateral(wd);
    ok &= v[2] * rowS <= kap * vo + 1e-9 && v[2] * rowS >= -1e-9 && Math.abs(j[1] - d[1] * kv) < 1e-9;
   } else {
    flies++;
    double so = d[0] * sgn;
    double[] e = {(so < 0 ? 0 : d[0]) * kv, d[1] * kv, d[2] * kv};
    ok &= Math.abs(j[0] - e[0]) < 1e-9 && Math.abs(j[1] - e[1]) < 1e-9 && Math.abs(j[2] - e[2]) < 1e-9 && v[0] * d[0] + v[2] * d[2] >= -1e-9;
   }
   if (!ok) bad++;
  }
  check(bad == 0 && sides > 0 && flies > 0 && blocks > 0, "H R3 打掉方向（4000 组随机弹道：侧面 " + sides + "、打飞 " + flies + "、被本排挡住 " + blocks
    + "）：侧面冲量 0、往外只给够立着落地时内侧面到侧裙外侧面边上（H R5 " + TrackWheelKick.SIDE_LAND_PX + " px）；打飞冲量 = 弹道 × 弹重 × 弹速 × η / 轮重（夹上限）、去掉朝车体里的横向、从不朝来弹方向，离车速度水平 · 弹道 ≥ 0；"
    + "被本排挡住时顺排 ≤ 顺排余量 / 横向距离 × 往外（其余撞进履带）；往外 ≥ " + TrackWheelKick.OUT_BASE + " m/s（违例 " + bad + "）");
  double[] out = {1, 0, 0}, fwd = {0, 0, -1}, up0 = {0, 1, 0};
  WheelDebris wh = new WheelDebris(WheelKind.TRACK_HEAVY, false);
  double a30 = Math.toRadians(TrackWheelKick.DEFAULT_FROM_DEG);
  double[] dn = TrackWheelKick.launch(null, TrackDamage.BIG_AP, wh, out, fwd, up0), dh = TrackWheelKick.launch(new double[]{-150, 0, 150}, TrackDamage.HEAT, wh, out, fwd, up0);
  double[] de = TrackWheelKick.launch(new double[]{-Math.sin(a30) * 200, 0, Math.cos(a30) * 200}, TrackDamage.BIG_AP, wh, out, fwd, up0);
  double kd = TrackWheelKick.speed(TrackDamage.BIG_AP, TrackWheelKick.DEFAULT_SPEED, wh.mass());
  boolean same = true;
  for (int i = 0; i < 6; i++) same &= Math.abs(dn[i] - dh[i]) < 1e-9 && Math.abs(dn[i] - de[i]) < 1e-9;
  check(same && Math.abs(dn[2] - kd * Math.cos(a30)) < 1e-9 && Math.abs(dn[0]) < 1e-12,
    "H R3 没有弹丸（调试指令 / 破甲射流）：按大口径 " + TrackWheelKick.DEFAULT_SPEED + " m/s 从外侧车头 " + TrackWheelKick.DEFAULT_FROM_DEG
    + "° 打来（打飞扇区：主动轮顺弹道往车尾飞，朝车体里的横向去掉）");
  // H R3 偏心翻滚只留绕轮轴那份：hitArm(r, J, out) × J = L' 垂直于 J 的部分，L' = ((r × J) · out) out；J ⊥ 轮轴时正好绕轮轴；J = 0 → 力臂 0
  int armBad = 0;
  Random ra = new Random(5);
  for (int i = 0; i < 500; i++) {
   double s = i % 2 == 0 ? 1.0 : -1.0;
   double[] ax = {s, 0, 0}, r = {ra.nextGaussian(), ra.nextGaussian(), ra.nextGaussian()}, j = {i % 4 < 2 ? 0.0 : ra.nextGaussian() * 5, ra.nextGaussian() * 5, ra.nextGaussian() * 5};
   double[] a = TrackWheelKick.hitArm(r, j, ax);
   double lo = (r[1] * j[2] - r[2] * j[1]) * ax[0], jj = j[0] * j[0] + j[1] * j[1] + j[2] * j[2], lj = lo * ax[0] * j[0] / jj;
   double[] t = {a[1] * j[2] - a[2] * j[1], a[2] * j[0] - a[0] * j[2], a[0] * j[1] - a[1] * j[0]};
   if (Math.abs(t[0] - (lo * ax[0] - lj * j[0])) > 1e-9 || Math.abs(t[1] + lj * j[1]) > 1e-9 || Math.abs(t[2] + lj * j[2]) > 1e-9) armBad++;
  }
  double[] a0 = TrackWheelKick.hitArm(new double[]{0.1, 0.2, 0.3}, new double[]{0, 0, 0}, new double[]{1, 0, 0});
  check(armBad == 0 && a0[0] == 0 && a0[1] == 0 && a0[2] == 0, "H R3 命中偏心只留绕轮轴的翻滚（力臂 × 冲量 = (r × J) 在轮轴上那份去掉顺 J 的部分，冲量没有横向时正好绕轮轴；冲量 0 → 力臂 0；违例 " + armBad + " / 500）");
  // 同一发断履带：车头 / 车尾端格、这一排完好才断；单独一格 / 中间格 / 已断 / 已甩掉不断
  check(TrackDamage.knockoffBreaksBelt(TrackPose.FRONT_END, TrackDamage.OK) && TrackDamage.knockoffBreaksBelt(TrackPose.REAR_END, TrackDamage.OK)
    && !TrackDamage.knockoffBreaksBelt(TrackPose.SINGLE, TrackDamage.OK) && !TrackDamage.knockoffBreaksBelt(TrackPose.MID, TrackDamage.OK)
    && !TrackDamage.knockoffBreaksBelt(TrackPose.FRONT_END, TrackDamage.BROKEN) && !TrackDamage.knockoffBreaksBelt(TrackPose.REAR_END, TrackDamage.OFF),
    "H2 R1 端轮被打飞同一发断这一排：车头 / 车尾格、完好的排才断；单独一格（整圈跟着掉）/ 已断 / 已甩掉不再断");
  bad = 0;
  for (int i = 0; i < 500; i++) {
   double cz = rnd.nextGaussian() * 20, cy = rnd.nextGaussian() * 20, rho = 3 + rnd.nextDouble() * 10, hz = cz + rnd.nextGaussian() * 30, hy = cy + rnd.nextGaussian() * 30;
   double[] b = TrackDamage.breakOnWheel(cz, cy, rho, hz, hy);
   double dz = b[0] - cz, dy = b[1] - cy, crs = dz * (hy - cy) - dy * (hz - cz), dot = dz * (hz - cz) + dy * (hy - cy);
   if (Math.abs(Math.hypot(dz, dy) - rho) > 1e-9 || Math.abs(crs) > 1e-6 * Math.hypot(hz - cz, hy - cy) * rho || dot < 0) bad++;
  }
  double[] top = TrackDamage.breakOnWheel(1, 2, 5, 1, 2);
  check(bad == 0 && top[0] == 1 && top[1] == 7, "H2 R1 断口 = 端轮弧上离命中点最近那一点（在圆上、与圆心命中点共线同向；命中点正在圆心 → 圆顶；违例 " + bad + "）");
  // 偏心冲量给翻滚（r × J），夹在上限
  WheelDebris w = new WheelDebris(WheelKind.TRACK_LIGHT, true);
  w.place(0, 70, 0, new double[]{1, 0, 0, 0}, new double[3], new double[3], 1);
  w.kick(0, w.radius, 0, 0, 0, -5);
  double[] om = w.omega();
  WheelDebris w2 = new WheelDebris(WheelKind.TRACK_LIGHT, true);
  w2.place(0, 70, 0, new double[]{1, 0, 0, 0}, new double[3], new double[3], 1);
  w2.kick(0, w2.radius, 0, 0, 0, -1e4);
  double[] om2 = w2.omega();
  check(Math.abs(w.speed() - 5) < 1e-9 && om[0] < -1.0 && Math.abs(om[1]) < 1e-9 && Math.abs(om[2]) < 1e-9
    && Math.abs(Math.sqrt(om2[0] * om2[0] + om2[1] * om2[1] + om2[2] * om2[2]) - WheelDebris.SPIN_MAX) < 1e-9,
    "H1 R1 偏心命中：冲量 J 加速度 J、r × J 给翻滚（方向对），角速度夹在 " + WheelDebris.SPIN_MAX + " rad/s");
 }

 static void h1() {
  String[] tn = {"flat", "step", "slope"};
  Terrain[] ts = {flat(), step(), slope()};
  for (WheelKind kind : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) for (int e = 0; e < 2; e++) {
   boolean idler = e == 0;
   // 轮心离地 = 端轮静止高 − 履带底（静载，扳手默认）
   double hubPx = (idler ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) - (TrackPose.HUB_Y - kind.radius * 16.0);
   for (int ti = 0; ti < 3; ti++) {
    double pen = 0, sleep = 0, drift = 0; int awake = 0, runs = 0, lying = 0, standing = 0, other = 0, sounds = 0;
    for (int sd = 0; sd < 2; sd++) for (int o = 0; o < 2; o++) for (int s = 0; s < 3; s++) {
     double vf = s * 3.0, x0 = ti == 1 ? -0.05 : 0.0;
     double[] r = drop(kind, idler, ts[ti], ti == 1, x0, hubPx / 16.0, vf, o == 1, 1000L * ti + 100 * o + s + 7919L * sd + (idler ? 0 : 31) + kind.ordinal() * 131);
     runs++;
     pen = Math.max(pen, r[0]);
     if (Double.isNaN(r[1])) awake++; else sleep = Math.max(sleep, r[1]);
     if (!Double.isNaN(r[2])) drift = Math.max(drift, r[2]);
     if (r[3] >= 0.85) lying++; else if (r[3] <= 0.3) standing++; else other++;
     sounds += (int) r[4];
    }
    String sc = kind.id + " " + (idler ? "idler" : "sprocket") + " " + tn[ti];
    data("H1 " + sc + "：" + runs + " 次，最大穿地 " + f(pen * 100) + " cm，最慢睡下 " + f(sleep) + " s，睡后最大位移 " + f(drift * 1000) + " mm/s，"
      + "侧躺 " + lying + " / 立着 " + standing + " / 斜靠 " + other + "，落地声共 " + sounds + " 下");
    check(pen <= 0.01, "H1 " + sc + " 穿地 ≤ 1 cm（" + f(pen * 100) + " cm）");
    check(awake == 0 && sleep <= 10.0, "H1 " + sc + " 10 s 内睡下（最慢 " + f(sleep) + " s，没睡 " + awake + "）");
    check(drift <= 0.001, "H1 " + sc + " 睡下后不动（≤ 1 mm/s：" + f(drift * 1000) + " mm/s）");
    check(lying + standing + other == runs && awake == 0, "H1 " + sc + " 最后侧躺或停稳（睡着）");
   }
  }
 }

 /** 存档读回：同一状态接着算轨迹一样；睡着的读回还在原处；四元数换算。 */
 static void persist() {
  WheelKind kind = WheelKind.TRACK_HEAVY;
  WheelDebris a = new WheelDebris(kind, true);
  WheelHeightProbe g = probe(step());
  a.place(-0.1, 65.0, 0.0, new double[]{0.9, 0.1, 0.3, 0.2}, new double[]{2.0, 0.5, -1.0}, new double[]{-8.0, 1.0, 0.5}, -1);
  for (int t = 0; t < 7; t++) a.step(0.05, g);
  WheelDebris b = new WheelDebris(kind, true);
  boolean loaded = b.load(a.save());
  double diff = 0;
  for (int t = 0; t < 200; t++) {
   a.step(0.05, g);
   b.step(0.05, g);
   diff = Math.max(diff, Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z()) + Math.abs(a.qw() - b.qw()) + Math.abs(a.qx() - b.qx()));
  }
  check(loaded && diff == 0.0, "H2 存档读回（飞行中）：同一状态接着算，10 s 轨迹逐值一样（差 " + diff + "）");
  for (int t = 0; t < 400 && !a.asleep(); t++) a.step(0.05, g);
  WheelDebris c = new WheelDebris(kind, true);
  c.load(a.save());
  double x = c.x(), y = c.y(), z = c.z();
  for (int t = 0; t < 200; t++) c.step(0.05, g);
  check(a.asleep() && c.asleep() && x == c.x() && y == c.y() && z == c.z(), "H2 存档读回（睡着）：还在原处、不动");
  check(!new WheelDebris(kind, true).load(new double[]{1, 2, 3}) && !new WheelDebris(kind, true).load(new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}),
    "H2 坏的存档（长度不够 / 四元数 0）不读");
  Random rnd = new Random(5);
  double err = 0;
  for (int i = 0; i < 200; i++) {
   double[] qq = {rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()};
   double n = Math.sqrt(qq[0] * qq[0] + qq[1] * qq[1] + qq[2] * qq[2] + qq[3] * qq[3]);
   for (int k = 0; k < 4; k++) qq[k] /= n;
   double[][] m = mat(qq);
   double[] r = WheelDebris.quat(new double[]{m[0][0], m[1][0], m[2][0]}, new double[]{m[0][1], m[1][1], m[2][1]}, new double[]{m[0][2], m[1][2], m[2][2]});
   double[][] m2 = mat(r);
   for (int u = 0; u < 3; u++) for (int v = 0; v < 3; v++) err = Math.max(err, Math.abs(m[u][v] - m2[u][v]));
  }
  check(err < 1e-9, "生成朝向：本体三轴 → 四元数 → 旋转矩阵逐值一样（" + err + "）");
 }
 static double[][] mat(double[] q) {
  double w = q[0], x = q[1], y = q[2], z = q[3];
  return new double[][]{{1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y)}, {2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x)},
    {2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)}};
 }

 /** H2 缺端轮那头的环带（几何，同一份生产 TrackLoop / TrackSlackEnd）。 */
 static void slackLoop() {
  Random rnd = new Random(11);
  int combos = 0, wrapBad = 0, nanBad = 0, foldBad = 0, oldWrap = Integer.MAX_VALUE;
  double lo = 9, hi = 0;
  for (WheelKind kind : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) {
   int[][] pr = TrackPose.presets(kind);
   double b = TrackPose.beltPx(kind);
   for (int pi = 0; pi < pr.length; pi++) for (int n = 2; n <= 5; n++) for (int mode = 1; mode <= 3; mode++) {
    boolean gf = (mode & 1) != 0, gr = (mode & 2) != 0;
    int dy = pr[pi][0], dz = pr[pi][1], count = TrackLoop.linkCount(kind, n, dy, dz, dy, dz);
    TrackLoop st = TrackLoop.of(kind, new double[n], dy, dz, dy, dz, 0, 0, null, gf, gr);
    double ratio = st.length / (count * TrackPose.LINK_PITCH);
    lo = Math.min(lo, ratio);
    hi = Math.max(hi, ratio);
    for (int it = 0; it < 12; it++) {
     double[] us = new double[n];
     for (int i = 0; i < n; i++) us[i] = it == 0 ? 0.0 : TrackPose.lift(kind, kind.sag * kind.travel + (rnd.nextDouble() * 2 - 1) * 4.0 / 16.0, rnd.nextDouble() < 0.3 ? rnd.nextDouble() * TrackPose.hydroMax(kind) : 0.0);
     boolean skirt = dy <= TrackPose.fenderDyMax(kind);
     double lf = TrackPose.endLift(kind, dy, us[0], skirt), lr = TrackPose.endLift(kind, dy, us[n - 1], skirt);
     TrackLoop lp = TrackLoop.of(kind, us, dy, dz, dy, dz, lf, lr, null, gf, gr);
     double[] ys = new double[count], zs = new double[count], rs = new double[count];
     lp.links(rnd.nextDouble() * 3.0, count, ys, zs, rs);
     combos++;
     for (int k = 0; k < count; k++) if (!Double.isFinite(ys[k]) || !Double.isFinite(zs[k]) || !Double.isFinite(rs[k])) { nanBad++; break; }
     // 被删掉的轮子外上那段弧（离轮心 ρ ± 1 px、比轮心高、往排外超过 0.3 ρ）没有板；同一组用原环带（轮子还在）量必须有板（量法有效）
     TrackLoop full = TrackLoop.of(kind, us, dy, dz, dy, dz, lf, lr, null);
     double[] oy = new double[count], oz = new double[count], oq = new double[count];
     full.links(0.0, count, oy, oz, oq);
     for (int e = 0; e < 2; e++) {
      if (e == 0 ? !gf : !gr) continue;
      boolean fr = e == 0;
      double cz = fr ? -16.0 * (n - 1) - dz : dz, cy = (fr ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + dy + (fr ? lf : lr);
      double rho = fr ? TrackPose.idlerRho(kind) : TrackPose.sprocketRho(kind);
      if (wrapOn(ys, zs, cz, cy, rho, fr) > 0) wrapBad++;
      oldWrap = Math.min(oldWrap, wrapOn(oy, oz, cz, cy, rho, fr));
      // 环带的折回圆 = 物理接地外形里换上的那个圆（相对端格轮心，m；外表面半径 = ρ + 半个板厚）
      int type = fr ? TrackPose.FRONT_END : TrackPose.REAR_END;
      double[] sh = TrackSlackEnd.shoe(kind, type, dy, dz);
      double[] c = fr ? new double[]{sh[sh.length - 3], sh[sh.length - 2], sh[sh.length - 1]} : new double[]{sh[0], sh[1], sh[2]};
      double zc = fr ? -16.0 * (n - 1) : 0.0, yc = TrackPose.HUB_Y + us[fr ? 0 : n - 1];
      double fz = zc - c[0] * 16.0, fy = yc + c[1] * 16.0, fr2 = c[2] * 16.0 - b / 2.0;
      double wantZ = fr ? zc - TrackSlackEnd.reach(kind, true, dy, dz) : zc + TrackSlackEnd.reach(kind, false, dy, dz);
      double wantY = yc - TrackSlackEnd.foldDrop(kind);
      if (Math.abs(fz - wantZ) > 1e-9 || Math.abs(fy - wantY) > 1e-9 || Math.abs(fr2 - TrackSlackEnd.foldRho(kind)) > 1e-9
        || Math.abs(fy - fr2 - b / 2.0 - (yc - kind.radius * 16.0)) > 1e-9) foldBad++;
     }
    }
   }
  }
  data("H2 缺端轮环带：" + combos + " 组（预设 × 2–5 格 × 车头 / 车尾 / 两头 × 随机减震 / 液气），静载环长 / (块数 × 节距) " + f(lo) + " … " + f(hi));
  check(wrapBad == 0, "H2 缺端轮那头环带不绕被删的轮子（外上那段弧没有板；违例 " + wrapBad + " / " + combos + "）");
  check(oldWrap >= 1, "H2 量法有效：同样的组用原环带（轮子还在）外上那段弧至少有 " + oldWrap + " 块板");
  check(nanBad == 0, "H2 缺端轮环带每块板都有限（" + nanBad + "）");
  check(lo * TrackPose.LINK_PITCH >= 2 * TrackLoop.SHOE_HALF && hi <= 1.02,
    "H2 块数不变、静载环长与原来差不多（比 " + f(lo) + " … " + f(hi) + "：挤得最紧的马克外形两头都掉，节距 ≥ 板身长 3.2 px 不叠；不拉长 ≤ 2%）");
  check(foldBad == 0, "H2 环带折回圆 = 物理接地外形换上的圆（同心同径、底与接地圆同高；违例 " + foldBad + "）");
  check(TrackLoop.of(WheelKind.TRACK_LIGHT, new double[1], 0, 0, 0, 0, 0, 0, null, false, true) == null,
    "H2 单独一格主动轮没了 → 没有环带（整圈跟着掉，排尾格甩带）");
  boolean same = true;
  for (WheelKind kind : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) for (int dy = TrackPose.END_DY_MIN; dy <= TrackPose.END_DY_MAX; dy += 7)
   for (int dz = 0; dz <= TrackPose.END_DZ_MAX; dz += 6) for (int fr = 0; fr < 2; fr++) {
    double r = TrackSlackEnd.reach(kind, fr == 1, dy, dz);
    same &= r >= TrackSlackEnd.reachMin(kind) - 1e-12 && r <= TrackSlackEnd.REACH_MAX + 1e-12 && r == TrackSlackEnd.reach(kind, fr == 1, dy, dz);
    double[] sh = TrackSlackEnd.shoe(kind, fr == 1 ? TrackPose.FRONT_END : TrackPose.REAR_END, dy, dz), caps = TrackSlackEnd.shoeCaps(kind, fr == 1 ? TrackPose.FRONT_END : TrackPose.REAR_END, dy, dz, true);
    same &= sh.length == 3 * caps.length;
    for (int i = 3; i < sh.length; i += 3) same &= sh[i] > sh[i - 3];
   }
  check(same, "H2 折回圆离格中心在 [下限, 1.5 格]、记住的值不变；接地外形按前后排序、与上限一一对应");
  check(TrackSlackEnd.wheelless(WheelKind.TRACK_LIGHT, TrackPose.SINGLE, 0, 0, false) && !TrackSlackEnd.wheelless(WheelKind.TRACK_LIGHT, TrackPose.FRONT_END, 0, 0, false)
    && TrackSlackEnd.wheelless(WheelKind.TRACK_LIGHT, TrackPose.FRONT_END, 0, 0, true) && !TrackSlackEnd.wheelless(WheelKind.TRACK_LIGHT, TrackPose.FRONT_END, 2, 11, true)
    && !TrackSlackEnd.wheelless(WheelKind.TRACK_LIGHT, TrackPose.MID, 0, 0, true),
    "H2 端轮掉了以后没剩轮子的格不接地：单独一格；光负重轮时端格没有负重轮（默认外形）；前伸外形的端格还有负重轮");
 }

 /** 端轮圆心 (cz, cy)、履带中心线半径 ρ：离圆心 ρ ± 1 px、比圆心高、往排外（车头 −z / 车尾 +z）超过 0.3 ρ 的板块数。 */
 static int wrapOn(double[] ys, double[] zs, double cz, double cy, double rho, boolean front) {
  int c = 0;
  for (int k = 0; k < ys.length; k++) {
   double ez = zs[k] - cz, ey = ys[k] - cy, out = front ? -ez : ez;
   if (Math.abs(Math.sqrt(ez * ez + ey * ey) - rho) <= 1.0 && ey > 0 && out > 0.3 * rho) c++;
  }
  return c;
 }

 public static void main(String[] a) {
  persist();
  slackLoop();
  kickModel();
  h1();
  h1Kick();
  System.out.println("DONE " + (total - bad) + "/" + total);
 }
}
'''


def _load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    sys.path.insert(0, str(path.parent))
    spec.loader.exec_module(mod)
    return mod


def _strip(t):
    return re.sub(r"//[^\n]*|/\*.*?\*/|\"(?:\\.|[^\"\n])*\"", "", t, flags=re.S)


def _text(p):
    return p.read_text(encoding="utf-8") if p.is_file() else ""


def _method(text, head):
    """从 head 起到第一个方法结尾（换行 + 一个 Tab + 右花括号）；没有 head → 空串。"""
    return text.split(head, 1)[1].split("\n\t}", 1)[0] if head in text else ""


def static_checks():
    """H1 / H2 接线（读源码 / 资源）。返回 [(ok, label)]。"""
    out = []
    files = {"WheelDebris": WHEEL / "WheelDebris.java", "TrackSlackEnd": WHEEL / "TrackSlackEnd.java", "TrackWheelKick": WHEEL / "TrackWheelKick.java",
             "TrackPlates": WHEEL / "TrackPlates.java",
             "WheelDebrisGround": WHEEL / "WheelDebrisGround.java", "ThrownWheelEntity": WHEEL / "ThrownWheelEntity.java",
             "ThrownWheelRenderer": SRC / "client/ThrownWheelRenderer.java", "ThrownWheelGeoModel": SRC / "client/ThrownWheelGeoModel.java",
             "TrackAxleCubes": SRC / "client/TrackAxleCubes.java"}
    missing = [n for n, p in files.items() if not p.is_file()]
    out.append((not missing, "TR-6 H 新类都在：" + " ".join(files) + (f"（缺 {missing}）" if missing else "")))
    src = {n: _text(p) for n, p in files.items()}
    for n in NEW_PURE:
        t = src[n]
        out.append((bool(t) and "import net.minecraft" not in t and "org.valkyrienskies" not in t and "simibubi" not in t and "net.minecraftforge" not in t,
                    f"{n}：纯 Java（不引 MC / VS / Create / Forge）"))
    for n, t in src.items():
        body = _strip(t)
        top = len(re.findall(r"^(?:public\s+)?(?:final\s+)?(?:class|record|interface|enum)\s", body, re.M))
        nested = len(re.findall(r"\b(?:class|record|interface|enum)\s+\w+", body)) - top
        anon = re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body)
        out.append((bool(t) and top == 1 and nested == 0 and not anon and "switch" not in body, f"{n}：只有一个顶层类型、无嵌套 / 匿名类、无 switch"))
    mod = _text(SRC / "RadarAddonMod.java")
    client = _text(SRC / "client/screen/ClientSetup.java")
    out.append(("THROWN_WHEEL = ENTITIES.register(" in mod and mod.count('"thrown_wheel"') == 2 and "ThrownWheelEntity::new, MobCategory.MISC" in mod
                and "THROWN_TRACK = ENTITIES.register(" in mod and "ThrownWheelRenderer::new" in client and "RadarAddonMod.THROWN_WHEEL.get()" in client,
                "注册：新实体 radaraddon:thrown_wheel（只新增，thrown_track 照旧），客户端渲染器注册"))
    langs = {}
    for lang in ("zh_cn", "en_us"):
        try:
            langs[lang] = json.loads(_text(RES / f"assets/radaraddon/lang/{lang}.json"))
        except ValueError:
            langs[lang] = {}
    keys = ("entity.radaraddon.thrown_wheel", "radaraddon.track.repair.wheel_far", "radaraddon.track.repair.wheel",
            "radaraddon.track.repair.hud_wheel", "radaraddon.track.repair.hud_wheel_new")
    out.append((all(all(k in langs[l] for k in keys) for l in langs), "语言键两种齐全：实体名、轮子离太远 / 装回去、修理进度（装回 / 现场配）"))
    be = _text(WHEEL / "TrackBlockEntity.java")
    out.append(('tag.putBoolean("TrackEndGone", endGone);' in be and 'if (!clientPacket && endWheelId != null) tag.putUUID("TrackEndWheelId", endWheelId);' in be
                and 'endGone = tag.getBoolean("TrackEndGone");' in be
                and 'if (!clientPacket) endWheelId = tag.hasUUID("TrackEndWheelId") ? tag.getUUID("TrackEndWheelId") : null;' in be,
                "端格新 NBT：TrackEndGone（存盘 + 同步，老档缺 = 在车上）、TrackEndWheelId（只存盘）"))
    hit5 = _method(be, "public boolean applyHit(int part, double dmg, Vec3 at, boolean heat, boolean small)")
    hit = _method(be, "public boolean applyHit(int part, double dmg, Vec3 at, boolean heat, boolean small, @Nullable Vec3 shellVel, int round)")
    drop = _method(be, "private void dropEndWheel(ServerLevel sl, Vec3 at, @Nullable Vec3 shellVel, int round)")
    arc = _method(be, "private Vec3 endArcPoint(Vec3 at)")
    out.append(("return applyHit(part, dmg, at, heat, small, null, heat ? TrackDamage.HEAT : small ? TrackDamage.AUTO_AP : TrackDamage.BIG_AP);" in hit5
                and "if (broke && !endGone) {" in hit and "dropEndWheel(sl, at, shellVel, round);" in hit
                and bool(hit) and hit.index("dropEndWheel") < hit.index("} else if (part == TrackDamage.ROAD")
                and "ThrownWheelEntity.drop(sl, this, at, shellVel, round)" in drop and "endGone = true;" in drop
                and "endWheelId = e == null ? null : e.getUUID();" in drop,
                "H1 端轮（端格 END）耐久打到 0 那一下生成一只 thrown_wheel（带这一发的命中点 / 弹速 / 弹种），记下 UUID；已经掉了的不再生成；"
                "老的 5 参数入口按弹种、弹速不知道（默认）"))
    out.append(("if (TrackDamage.knockoffBreaksBelt(cellType(), rowState())) {" in hit and "beltHp = 0.0;" in hit and "breakHint = endArcPoint(at);" in hit
                and hit.index("dropEndWheel") < hit.index("knockoffBreaksBelt")
                and "TrackDamage.breakOnWheel(c[1], c[0], front ? TrackPose.idlerRho(kind) : TrackPose.sprocketRho(kind), hz, hy)" in arc
                and "double[] c = endHubPx();" in arc and "TrackUnwind.nearestFraction(lp, n, y, z)" in be,
                "H2 R1 同一发断履带：本格履带耐久清零、断口提示 = 这只端轮弧上离命中点最近处（船坞坐标），排尾格照 TR-5 换到环带上最近的板开始断带"))
    ent = src["ThrownWheelEntity"]
    dropm = _method(ent, "public static ThrownWheelEntity drop(ServerLevel level, TrackBlockEntity cell, @Nullable Vec3 hitShip, @Nullable Vec3 shellVel, int round)")
    out.append(("return drop(level, cell, null, null, TrackDamage.BIG_AP);" in _method(ent, "public static ThrownWheelEntity drop(ServerLevel level, TrackBlockEntity cell)")
                and "VsPhysics.isLiveLevel(level)" in dropm and "VsPhysics.pointToWorld(sh, local, false)" in dropm and "VsPhysics.directionToWorld(sh, outS, false)" in dropm
                and "VsPhysics.pointVelocity(sh, w)" in dropm and "VsPhysics.pointToWorld(sh, hitShip, false)" in dropm and "cell.endHubPx()" in dropm
                and "TrackWheelKick.launch(" in dropm and "round, d, outW," in dropm and "double[] imp = {kick[0], kick[1], kick[2]};" in dropm
                and "Vec3 v = vel.add(kick[3] - imp[0], kick[4] - imp[1], kick[5] - imp[2]);" in dropm
                and "TrackWheelKick.hitArm(new double[]{r.x, r.y, r.z}, imp, outW)" in dropm and "d.kick(arm[0], arm[1], arm[2], imp[0], imp[1], imp[2]);" in dropm
                and "if (r.length() > d.radius)" in dropm and "Vec3 om = spin;" in dropm and "new double[]{om.x, om.y, om.z}, -1.0);" in dropm
                and "cell.beltSpeed() / rc" in dropm and "level.addFreshEntity(e)" in dropm,
                "H1 R3 生成：轮心（端轮偏移 / 减震 / 液气，同画面）船坞 → 世界走 VsPhysics；初速 = 车身点速度 + TrackWheelKick.launch（侧面来弹只掉下、"
                "前 / 后方来弹顺弹道打飞、横向出侧裙）；命中点偏心 → 按真正给到的冲量只留绕轮轴的翻滚；转速 = 履带线速度 / 端轮半径（不加随机翻滚、立着往外倒）"))
    arm, bridge = _text(WHEEL / "TrackArmor.java"), _text(WHEEL / "TrackArmorBridge.java")
    scope, nap = _text(WHEEL / "TrackShellScope.java"), _text(SRC / "munitions/big_cannon/NavalApImpact.java")
    rcws = _text(SRC / "rcws/RcwsShellFlight.java")
    mixins = [_text(SRC / f"mixin/cbc/{n}.java") for n in ("MixinAbstractBigCannonProjectile", "MixinAbstractAutocannonProjectile")]
    out.append(("return hit(level, pos, at, round, fast, null);" in arm
                and "public static boolean hit(Level level, BlockPos pos, @Nullable Vec3 at, int round, boolean fast, @Nullable Vec3 vel)" in arm
                and "round == TrackDamage.AUTO_AP, vel, round);" in arm
                and "public static int cbc(Entity projectile, BlockPos pos, Vec3 at, boolean big)" in bridge
                and "projectile.getDeltaMovement().scale(20.0));" in bridge and "p.getDeltaMovement().scale(20.0));" in scope
                and "self.getDeltaMovement().add(accel).scale(20.0));" in nap and "shell.vel == null ? null : shell.vel.scale(20.0));" in rcws
                and all('.getMethod("cbc", net.minecraft.world.entity.Entity.class, BlockPos.class, ' in m and "Vec3.class, boolean.class);" in m for m in mixins),
                "H1 R1 弹丸世界速度（格 / tick × 20 = m/s）从每条穿甲命中路径带进来：CBC 大炮 / 机炮（桥里读，反射签名不变）、CBC 弹丸作用域、本模组舰炮穿甲、"
                "RCWS 机炮；老入口不带速度 = 默认"))
    tick = _method(ent, "public void tick()")
    out.append(("if (!VsPhysics.isLiveLevel(level()) || !level().hasChunkAt(blockPosition())) return;" in tick and "ground.clear();" in tick
                and "body.step(0.05, ground)" in tick and "setPos(body.x(), body.y(), body.z());" in tick and "syncPose();" in tick
                and "new WheelLevelProbe(level)" in src["WheelDebrisGround"],
                "H1 服务端权威：FakeLevel 先判活、脚下区块加载了才算；地面 = WheelLevelProbe（只读已加载区块），每 tick 清列缓存"))
    out.append(("impact >= IMPACT_SOUND && soundWait == 0" in tick and "ModSounds.TRACK_HIT_BIG" in tick and "IMPACT_SOUND = 2.0" in ent
                and "ThrownWheelEntity_IMPACT = 2.0" in HARNESS and "Particle" not in _strip(ent) and "sendParticles" not in ent,
                "落地声：接近速度 ≥ 2 m/s 才放、隔 6 tick 以上，用已有的大口径命中金属声；不冒烟（不发粒子）"))
    out.append(('tag.put("Body", list);' in ent and 'tag.getList("Body", Tag.TAG_DOUBLE)' in ent and 'tag.putBoolean("Idler", idler);' in ent
                and 'tag.putLong("Row", rowKey);' in ent and 'tag.putLong("Ship", ship);' in ent and "public boolean shouldBeSaved() { return true; }" in ent
                and "SynchedEntityData.defineId(ThrownWheelEntity.class, EntityDataSerializers.FLOAT)" in ent and "public void lerpTo(" in ent
                and "slerp(" in ent and "writeSpawnData" in ent,
                "H2 存档：位姿 / 速度 / 角动量 / 睡没睡、种类 / 哪一头、船 / 排 / 格；同步四元数（原版 FLOAT 序列化器，不新增注册）+ 位置插值"))
    rep = _method(be, "public String repairTick(ServerPlayer player)")
    out.append(("wheel = endWheelId != null && sl.getEntity(endWheelId) instanceof ThrownWheelEntity w ? w : null;" in rep
                and "wheel.position().distanceTo(here) > RELAY_RANGE) return \"radaraddon.track.repair.wheel_far\";" in rep
                and "if (wheel == null) need = SPLICE_SECONDS;" in rep and "if (wheel != null) wheel.discard();" in rep
                and "endGone = false;" in rep and "endWheelId = null;" in rep and '"radaraddon.track.repair.wheel"' in rep
                and "REPAIR_SECONDS = 8.0, SPLICE_SECONDS = 16.0, RELAY_RANGE = 6.0" in be,
                "H2 修理：地上那只在 6 m 内 → 8 s 修好并删实体；找不到 → 16 s 现场配；离太远 → 提示开回去；修好清 TrackEndGone"))
    now = _method(be, "public void repairRowNow()")
    out.append(("c.endGone = false;" in now and "instanceof ThrownWheelEntity w) w.discard();" in now, "/trackbreak repair 整排修好也捡回掉下的端轮"))
    shoe, flags = _method(be, "public double[] shoe()"), _method(be, "protected int trackFlags()") + _method(be, "private int goneLost(TrackBlockEntity l)")
    out.append(("if (endGone && big == 0) return TrackSlackEnd.shoe(kind, type, ld, endDz);" in shoe and "int ld = TrackPose.loopDy(endDy, gearDrop());" in shoe
                and "if (endGone && big == 0) return TrackSlackEnd.shoeCaps(kind, type, TrackPose.loopDy(endDy, gearDrop()), endDz, skirt);" in be
                and "| goneLost(l) | bogieRole();" in flags and "TrackSlackEnd.wheelless(kind, cellType(), TrackPose.loopDy(endDy, gearDrop()), endDz, bare) ? WheelCommand.TRACK_LOST : 0" in flags
                and "if (be instanceof TrackBlockEntity t && t.endGone && code == 0) return WheelTuning.STEP_ASSIST_MAX;" in be
                and "else if (n == 1 && endGone && state == TrackDamage.OK) throwTrack(null);" in be
                and "else if (slackMove >= TrackDamage.SLACK_THROW) throwTrack(null);" in be,
                "H2 物理（TU-1 A′ 端轮按环带系 dy = loopDy）：端轮掉了那格的接地外形换成环带同一个折回圆、越障回到 1 格、没剩轮子的格不接地；单独一格整圈甩掉；诱导轮坏开 4 m 甩带照旧"))
    rend, bones = _text(SRC / "client/TrackRenderer.java"), _text(WHEEL / "TrackBones.java")
    # M1 断轴骨骼由 TrackBones 定（臂对准断轴那段轴，test_track_assets 按模型几何核对）
    out.append(("if (p.type != TrackPose.MID && endGone && p.big == 0) b.stub = front ? IDLER : SPROCKET;" in bones
                and "be.endGone()," in rend and "stubBone = b.stub < 0 ? null : TrackBones.NAMES[b.stub];" in rend
                and "public void renderCubesOfBone(" in rend and "if (!TrackAxleCubes.axle(cube)) continue;" in rend
                and "lost, goneF, goneR);" in rend and "if (loop == null) return 0;" in rend and "if (goneR) idlerDead = true;" in rend,
                "H1/H2 车上：端轮掉了那格只画断轴（轮轴方块）、环带用缺端轮那一版（那头松垂）、上段塌不跟驱动张力"))
    twr = src["ThrownWheelRenderer"]
    out.append(("if (TrackAxleCubes.axle(cube)) continue;" in twr and "b.setHidden(!show);" in twr and "e.renderQuat(partialTick)" in twr
                and "WheelDebris.hubX(kind)" in twr and "RenderType.entityCutoutNoCull" in twr,
                "地上的轮子：只画那个端轮骨骼（不画轮轴：断轴留在车上），按物理朝向插值转、轮心对到实体位置"))
    # TR-6 H R1 ③ 每块履带板记耐久、跟着履带转（纯函数 / 场景在 test_track_sim.py 的 platesunit_ / autohits_ / plateBreak_）
    write, read = _method(be, "protected void write(CompoundTag tag, boolean clientPacket)"), _method(be, "protected void read(CompoundTag tag, boolean clientPacket)")
    step, cli = _method(be, "private void stepPlates()"), _method(be, "private void clientPlates()")
    bph = _method(be, "private boolean beltPlateHit(Vec3 at, double dmg)")
    out.append(('tag.putIntArray("TrackPlateDmg", plates.pack());' in write and 'tag.putFloat("TrackBeltPhase", (float) plates.phase());' in write
                and 'tag.putDouble("TrackBeltHp", beltHp);' in write and 'tag.getIntArray("TrackPlateDmg")' in read
                and 'tag.getFloat("TrackBeltPhase")' in read and 'beltHp = hp(tag, "TrackBeltHp");' in read
                and "p.fold(lp, i, c.beltHp);" in step and "c.beltHp = TrackDamage.FULL;" in step,
                "③ NBT 只新增（排尾格 TrackPlateDmg 受损板 / TrackBeltPhase 相位，存盘 + 同步）；老键 TrackBeltHp 照写照读，老档按格耐久由排尾格折到当时在那格的板上"))
    out.append(("broke = beltPlateHit(at, dmg);" in hit and "p.hit(lp, (at.y - y0) * 16.0, ((at.x - a.x) * bx + (at.z - a.z) * bz) * 16.0, dmg)" in bph
                and "p.position(lp, k, q);" in bph and "c.beltHp = 0.0;" in bph and "c.breakHint = new Vec3(" in bph
                and "TrackPlates.cellOf(q[1], lp.cells)" in bph and "if (rowState == TrackDamage.OK) p.advance(rowBelt() * HYDRO_TICK, restStepPx);" in step,
                "③ 打在履带板上：排尾格按命中点扣那块（离销近两块分）；某块到 0 → 它此刻所在的格记断、断口提示 = 它此刻的位置（排尾格照 TR-5 断带）；"
                "相位按这一排履带线速度走（S1 起整排带速 rowBelt，原来只看排尾格），断了 / 甩掉不走"))
    out.append(("repairPlatesHere(brokenHere);" in rep and "p.repairDeadNear(lp, rowIndex())" in be and "if (lead.plates != null) lead.plates.repairAll();" in rep
                and "if (lead.plates != null) lead.plates.repairAll();" in now and "|| plateHp() < TrackDamage.FULL;" in be
                and "Math.min(beltHp, plateHp())" in be,
                "③ 修理：同一个时间修好此刻在本格的板（+ 负重轮 / 端轮）；接回甩掉的 / 测试指令整排板修好；本格有受损板算要修；护目镜显示本格最差那块"))
    chainc = _text(SRC / "client/TrackChainClient.java")
    hud = _text(SRC / "client/TrackDriveState.java")
    out.append(("p.follow(phaseSync, phaseSnap, PHASE_SNAP)" in cli and "p.blend(PHASE_BLEND);" in cli and "p.unpack(plateSync);" in cli
                and "double phase = be.renderPhase(partial);" in rend and "double dist = TrackPlates.distance(loop, count, phase);" in rend
                and "loop.links(dist,n,y,z,a,il);" in _text(SRC / "client/TrackPlateCache.java")
                and rend.index("double dist = TrackPlates.distance(") < rend.index("TrackPlateCache.layout(plates,loop,dist,count,linkY,linkZ,linkRot,il);")
                and "shade(Math.min(be.leaderPlateHp(k), cellBelt[cellOf(linkZ[k], n)]))" in rend and "be.sprocketTurn(partialTick)" in rend
                and "double dist = be.wheelDistance(partialTick);" in rend and "lead.wheelDistance(partial), hp[0], hp[1]);" in chainc
                and "lead.plateWorst() / TrackDamage.FULL" in hud
                and "TrackPlates.distance(lp, lead.plates.count(), lead.renderPhase(partial))" in _method(be, "public double renderDistance(float partial)"),
                "③ 客户端：板相位两次同步之间按同一线速度走、同步来的差平滑跟（差大直接对齐）；渲染器按板相位摆板（第 k 块 = 记耐久的第 k 块）、"
                "按各块耐久变暗跟着走、主动轮跟板咬合；轮子转角 / 上段松紧差分仍按连续行驶距离；断带链条起铺按板相位；HUD 这一侧 = 最差那块"))
    wds, job = _text(SRC / "destruction/WeaponDestructionService.java"), _text(SRC / "destruction/DestructionJob.java")
    arm = _text(WHEEL / "TrackArmor.java")
    out.append(("TrackArmor.heat(level,pos,job.jetEntry(cell));" in wds and "Vec3 jetEntry(DestructionCell cell){" in job
                and "Vec3 o=frame.origin,d=frame.vector(wd.normalize());" in job
                and "public static boolean heat(Level level, BlockPos pos, @Nullable Vec3 entry)" in arm and "return heat(level, pos, null);" in arm,
                "③ 破甲射流：带射流进这一格的点（射流线从这一域原点沿方向进格处，船坞坐标）找打在哪块板上；没有射流线 / 没穿过这格（绝对区）= 格中心"))
    loop = _text(WHEEL / "TrackLoop.java")
    out.append(("public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,\n\t\t\tboolean goneF, boolean goneR)" in loop
                and "if (!goneF && !goneR) return of(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, opts);" in loop,
                "TrackLoop：缺端轮是新重载，原来的环带（Python / JS 同式那几个）一字不变"))
    # 模型契约：两种履带的 idler / sprocket 骨骼各正好一块 2×2 轮轴方块（车上只画它 = 断轴；地上不画它）
    ok = True
    for kind in ("light", "heavy"):
        try:
            g = json.loads(_text(RES / f"assets/radaraddon/geo/track_{kind}.geo.json"))
            bones = {b["name"]: b for b in g["minecraft:geometry"][0]["bones"]}
        except (ValueError, KeyError, IndexError):
            ok = False
            continue
        for name in ("idler", "sprocket"):
            cubes = bones.get(name, {}).get("cubes", [])
            ax = [c for c in cubes if abs(c["size"][1] - 2.0) < 1e-4 and abs(c["size"][2] - 2.0) < 1e-4 and c["size"][0] > 2.0
                  and not any(abs(v) > 1e-9 for v in c.get("rotation", [0, 0, 0]))]
            ok &= len(ax) == 1 and len(cubes) > 1
    out.append((ok and "AXLE_SIDE = 2.0" in src["TrackAxleCubes"], "模型契约：轻 / 重履带的 idler / sprocket 骨骼各正好一块 2×2 px 不转的轮轴方块"))
    # 形状同 art/track/geometry.py（两片轮 x 范围、导向缝、齿高）
    try:
        G = _load("tr_geometry_debris", ROOT / "art/track/geometry.py")
        deb = src["WheelDebris"]
        nums = dict(re.findall(r"\b(LIGHT_X0|LIGHT_X1|HEAVY_X0|HEAVY_X1|GAP|LIGHT_TOOTH|HEAVY_TOOTH) = (-?[0-9.]+)", deb))
        want = {"LIGHT_X0": G.KINDS["light"]["x0"], "LIGHT_X1": G.KINDS["light"]["x1"], "HEAVY_X0": G.KINDS["heavy"]["x0"],
                "HEAVY_X1": G.KINDS["heavy"]["x1"], "GAP": G.GAP, "LIGHT_TOOTH": G.KINDS["light"]["tooth"], "HEAVY_TOOTH": G.KINDS["heavy"]["tooth"]}
        same = len(nums) == len(want) and all(abs(float(nums[k]) - v) < 1e-12 for k, v in want.items())
        same &= all(G.discs(k) == ((G.KINDS[k]["x0"] + 0.5, G.x_c(k) - G.GAP), (G.x_c(k) + G.GAP, G.KINDS[k]["x1"] - 0.5)) for k in ("light", "heavy"))
        out.append((same, "掉下的轮子形状同 art/track/geometry.py（两片轮 x 范围、导向缝、主动轮齿高）"))
    except Exception as e:  # noqa: BLE001 — 报成一条失败的检查，不让脚本中断
        out.append((False, f"读 art/track/geometry.py 失败：{e}"))
    return out


def run(jdk=None):
    """返回 [(ok, label)]：H2 接线检查 + Java 测试（H1 掉落 / 存档 / 缺端轮环带）。"""
    results = static_checks()
    if not all((WHEEL / f"{n}.java").is_file() for n in NEW_PURE):
        results.append((False, "WheelDebris / TrackSlackEnd 生产类不存在：H1 / H2 测试无法编译"))
        return results
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        results.append((False, "javac available for WheelDebris tests"))
        return results
    java = str(Path(javac).with_name("java" + suffix))
    sim = _load("tr_track_sim_for_debris", ROOT / "tools/ai/test_track_sim.py")
    pure = list(dict.fromkeys(list(sim.PURE) + NEW_PURE))
    with tempfile.TemporaryDirectory(prefix="radar-track-debris-") as folder:
        (Path(folder) / "WheelDebrisProbe.java").write_text(HARNESS, encoding="utf-8")
        cp = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", folder, *[str(WHEEL / f"{n}.java") for n in pure],
                             str(Path(folder) / "WheelDebrisProbe.java")], capture_output=True, text=True)
        if cp.returncode != 0:
            results.append((False, "WheelDebris 测试编译失败：\n" + (cp.stdout + cp.stderr)[-3000:]))
            return results
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("*$*.class") if c.name.split("$")[0] in NEW_PURE]
        results.append((not nested, "WheelDebris / TrackSlackEnd 编译后无嵌套类" + (f"：{nested}" if nested else "")))
        rr = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.WheelDebrisProbe"], capture_output=True, text=True)
    out = rr.stdout
    for line in out.splitlines():
        if line.startswith("C OK "):
            results.append((True, line[5:]))
        elif line.startswith("C FAIL "):
            results.append((False, line[7:]))
        elif line.startswith("M "):
            results.append((True, "（数据）" + line[2:]))
    if rr.returncode != 0 or "DONE" not in out:
        results.append((False, "WheelDebrisProbe 没跑完：\n" + (rr.stdout + rr.stderr)[-3000:]))
    return results


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    args = ap.parse_args()
    res = run(args.jdk or os.environ.get("JAVA_HOME"))
    for ok, label in res:
        print(("OK   " if ok else "FAIL ") + label)
    fails = [l for ok, l in res if not ok]
    print(f"track wheel debris: {len(res) - len(fails)}/{len(res)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
