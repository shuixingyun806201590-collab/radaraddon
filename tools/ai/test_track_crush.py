"""TR-6 G 履带碾压薄墙：判定函数 / 候选 / 队列 / 物理接线检查（不需要 Minecraft）。

- G1（TR-6 G R1 按墙厚分级，用户 10-29「一层的不需要什么速度就能碾 但是那种双层以上的就要根据速度了」）：编译生产纯 Java 类
  TrackCrush* 调 TrackCrush.decide：单层两格高石砖墙 0.6 m/s 就碎；20 t 双层 3 m/s、三层 5.2 m/s 门槛；四层 / 两层泥土（土堆）
  任何速度不碎；单层泥土墙、玻璃 0.6 m/s 碎；黑曜石、有方块实体的不碎；车重 10–60 t 夹；碎后剩余速度 = √(v² − 2C/m)。
  另：门槛 / 合格条件逐项、一列封顶、候选（物理线程）与墙那一格的坐标、队列去重 / 上限 / 冷却。
- 仿真（同 test_track_sim 的台架 TrackSimProbe + 生产求解器）：轻 / 重型履带开向两格高石砖柱（正对两条履带），候选的方块坐标就是
  墙朝车那一格；单层 6 / 1 m/s 都碎（快的穿过去）；下格后贴泥土 / 双层 6 m/s 碎、2 m/s 不碎；两层泥土 6 m/s 不碎；斜 30° 撞上整面墙
  候选都落在墙那一排。
- G2（资源检查）：物理线程（VsWheelInducer → TrackCrushScan）只入队、不读写方块；主线程 TrackCrushService 在服务端 tick 末尾取队列判定 + 拆；
  船卸载（找不到）/ 停服清队列；纯 Java 类不引 MC；新类都是单个顶层类型。

Run: python tools/ai/test_track_crush.py [--jdk <JDK directory>]
（test_track_assets.py 也会调本文件的 run()。）
"""
import argparse
import importlib.util
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
WHEEL = SRC / "vehicle/wheel"
# TC-1 碾树：TrackCrushPlan 认树用的纯 Java 类（vehicle/tree，不引 MC），编译 TrackCrushPlan 要带上
TREE_DIR = SRC / "vehicle/tree"
TREE_PURE = ["TreePart", "TreeWorld", "TreeShape", "TreeLimits", "TreeIntList", "TreeScan", "TreeFell", "TreeVerdict", "TreeFallSim", "TreeFall", "TreeTouch"]
TREE_SOURCES = [TREE_DIR / f"{n}.java" for n in TREE_PURE]
CRUSH = ["TrackCrush", "TrackCrushTier", "TrackCrushBlock", "TrackCrushVerdict", "TrackCrushCandidate", "TrackCrushQueue", "TrackCrushScan",
         "TrackCrushWorld", "TrackCrushPlan", "TrackHullShape", "TrackHullFace"]

HARNESS = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class CrushProbe {
 static int total = 0, bad = 0;
 static void check(boolean ok, String label) { total++; if (!ok) bad++; System.out.println((ok ? "C OK " : "C FAIL ") + label); }
 static String f(double v) { return String.format(Locale.ROOT, "%.3f", v); }
 static boolean near(double a, double b) { return Math.abs(a - b) <= 1e-9 * Math.max(1.0, Math.abs(b)); }
 static final TrackCrushBlock AIR = new TrackCrushBlock(true, false, true, false, false, false, 0.0, 0, false, false);
 static final double M = 20000.0;

 public static void main(String[] a) {
  g1();
  rules();
  geometry();
  queue();
  scan();
  hullShape();
  hullG1();
  sims();
  System.out.println("DONE " + total + " " + bad);
 }

 // ---- G1（卡第 4 段；TR-6 G R1 变更申请：用户 10-29「一层的不需要什么速度就能碾 但是那种双层以上的就要根据速度了」） ----
 static TrackCrushBlock[] col(TrackCrushBlock b, int h) {
  TrackCrushBlock[] c = new TrackCrushBlock[h + 1];
  Arrays.fill(c, b); c[h] = AIR;
  return c;
 }
 static void g1() {
  TrackCrushBlock brick = TrackCrushBlock.of(1.5, 1), brick2 = TrackCrushBlock.of(1.5, 2), brick3 = TrackCrushBlock.of(1.5, 3);
  TrackCrushVerdict t06 = TrackCrush.decide(M, 0.6, col(brick, 2)), t1 = TrackCrush.decide(M, 1.0, col(brick, 2));
  check(t06.crush() && t06.count() == 2 && t1.crush() && near(t1.cost(), 3.0 * TrackCrush.THIN_LOSS * M) && near(t1.after(), Math.sqrt(1.0 - 2 * 3.0 * TrackCrush.THIN_LOSS))
    && t1.after() > 0.8, "G1 单层两格高石砖墙：0.6 m/s 就碎（不要什么速度），1 m/s 碎后还剩 " + f(t1.after()) + " m/s");
  TrackCrushVerdict d29 = TrackCrush.decide(M, 2.9, col(brick2, 2)), d31 = TrackCrush.decide(M, 3.1, col(brick2, 2));
  check(!d29.crush() && d29.count() == 2 && d31.crush() && near(d31.after(), Math.sqrt(3.1 * 3.1 - 2 * 4.5)),
    "G1 20 t 双层两格高石砖墙：2.9 m/s 不碎、3.1 m/s 碎（要 ½u² ≥ 4.5 J/kg），剩 " + f(d31.after()) + " m/s");
  TrackCrushVerdict r51 = TrackCrush.decide(M, 5.1, col(brick3, 2)), r53 = TrackCrush.decide(M, 5.3, col(brick3, 2));
  check(!r51.crush() && r53.crush(), "G1 20 t 三层两格高石砖墙：5.1 m/s 不碎、5.3 m/s 碎（要 13.5 J/kg ≈ 5.2 m/s）");
  boolean four = true, hill = true;
  for (double v : new double[]{0.6, 2, 6, 20, 100}) {
   four &= !TrackCrush.decide(M, v, col(TrackCrushBlock.of(1.5, 4), 2)).crush();
   hill &= !TrackCrush.decide(M, v, col(TrackCrushBlock.of(0.5, 2, true), 2)).crush() && !TrackCrush.decide(M, v, col(TrackCrushBlock.of(0.5, 3, true), 1)).crush();
  }
  check(four, "G1 四层以上石砖墙 0.6–100 m/s 都不碎");
  check(hill, "G1 土堆（天然泥土两 / 三层）0.6–100 m/s 都不碎");
  TrackCrushVerdict dirt = TrackCrush.decide(M, 0.6, col(TrackCrushBlock.of(0.5, 1, true), 1));
  check(dirt.crush() && dirt.count() == 1, "G1 单层一格高泥土墙 0.6 m/s 就碎（天然地形单层也能碾）");
  TrackCrushVerdict glass = TrackCrush.decide(M, 0.6, col(TrackCrushBlock.of(0.3, 1), 1));
  check(glass.crush(), "G1 单层玻璃 0.6 m/s 碎");
  TrackCrushVerdict obs = TrackCrush.decide(M, 20.0, col(TrackCrushBlock.of(50.0, 1), 1));
  check(!obs.crush() && obs.count() == 0, "G1 黑曜石 20 m/s 不碎（硬度 50 > 4）");
  TrackCrushBlock chest = new TrackCrushBlock(true, false, false, false, true, true, 2.5, 1, false, false);
  TrackCrushBlock glassBe = new TrackCrushBlock(true, false, false, false, true, true, 0.3, 1, false, false);
  boolean be = true;
  for (double v : new double[]{1, 4, 20, 100}) be &= !TrackCrush.decide(M, v, new TrackCrushBlock[]{chest, AIR}).crush() && !TrackCrush.decide(M, v, new TrackCrushBlock[]{glassBe, AIR}).crush();
  check(be, "G1 有方块实体的不碎（1–100 m/s）");
  // 车重：双层两格高石砖墙要的速度 √(2 × 4.5 × 20 t / m)，车重夹在 10–60 t
  double v60 = Math.sqrt(2 * 4.5 * 20000 / 60000), v10 = Math.sqrt(2 * 4.5 * 2);
  check(TrackCrush.decide(60000, v60 + 0.01, col(brick2, 2)).crush() && !TrackCrush.decide(60000, v60 - 0.01, col(brick2, 2)).crush()
    && TrackCrush.decide(10000, v10 + 0.01, col(brick2, 2)).crush() && !TrackCrush.decide(10000, v10 - 0.01, col(brick2, 2)).crush()
    && !TrackCrush.decide(4000, v10 - 0.01, col(brick2, 2)).crush() && TrackCrush.decide(4000, v10 + 0.01, col(brick2, 2)).crush(),
    "G1 车重：双层墙 60 t 要 " + f(v60) + " m/s、10 t 要 " + f(v10) + " m/s，4 t 按 10 t 算（不要逆天速度）");
  boolean rem = true;
  for (double[] c : new double[][]{{1.5, 1, 2, 2.0}, {0.5, 1, 1, 1.0}, {1.5, 2, 2, 4.0}, {2.0, 2, 3, 5.0}, {1.5, 3, 1, 6.0}, {0.0, 2, 2, 0.7}}) {
   TrackCrushBlock[] cc = col(TrackCrushBlock.of(c[0], (int) c[1]), (int) c[2]);
   TrackCrushVerdict v = TrackCrush.decide(M, c[3], cc);
   double cost = TrackCrush.specific(cc, (int) c[2], M) * M;
   rem &= v.crush() && near(v.cost(), cost) && near(v.after(), Math.sqrt(Math.max(0, c[3] * c[3] - 2 * cost / M))) && near(TrackCrush.remaining(c[3], M, cost), v.after());
  }
  check(rem, "G1 碎后剩余速度 = √(v² − 2C/m)（6 组硬度 / 层数 / 高度 / 速度）");
 }

 // ---- 门槛与合格条件 ----
 static void rules() {
  TrackCrushBlock brick = TrackCrushBlock.of(1.5, 1), brick2 = TrackCrushBlock.of(1.5, 2);
  check(TrackCrush.decide(M, 3.0, col(brick2, 2)).crush() && !TrackCrush.decide(M, 2.999, col(brick2, 2)).crush(), "门槛：20 t 双层两格高石砖墙 3 m/s 碎、2.999 m/s 不碎");
  TrackCrushBlock zero = TrackCrushBlock.of(0.0, 1);
  check(!TrackCrush.decide(M, 0.5, new TrackCrushBlock[]{zero}).crush() && TrackCrush.decide(M, 0.51, new TrackCrushBlock[]{zero}).crush()
    && !TrackCrush.decide(M, 0.5, col(brick, 2)).crush(), "朝墙速度 ≤ 0.5 m/s 一律不碎（单层、硬度 0 的也不碎）");
  check(!TrackCrush.decide(0.0, 10, col(brick, 2)).crush() && !TrackCrush.decide(Double.NaN, 10, col(brick, 2)).crush() && !TrackCrush.decide(M, Double.NaN, col(brick, 2)).crush(),
    "质量 / 速度非法不碎");
  check(TrackCrush.eligible(TrackCrushBlock.of(4.0, 1)) && !TrackCrush.eligible(TrackCrushBlock.of(4.01, 1))
    && !TrackCrush.eligible(TrackCrushBlock.of(-1.0, 1)) && !TrackCrush.eligible(TrackCrushBlock.of(Double.NaN, 1)),
    "硬度 ∈ [0, 4]：4.0 能碾，4.01 / 基岩 −1 / NaN 不能");
  check(TrackCrush.eligible(TrackCrushBlock.of(1.5, 3)) && !TrackCrush.eligible(TrackCrushBlock.of(1.5, 4)) && TrackCrush.eligible(TrackCrushBlock.of(0.5, 1, true))
    && !TrackCrush.eligible(TrackCrushBlock.of(0.5, 2, true)) && !TrackCrush.eligible(TrackCrushBlock.of(1.5, 0)),
    "层数：建筑 1–3 层能碾、4 层不能；天然地形只能 1 层；0 层（没东西）不能");
  TrackCrushBlock[] bad = {
   new TrackCrushBlock(false, false, false, false, false, true, 1.5, 1, false, false),
   new TrackCrushBlock(true, true, false, false, false, true, 1.5, 1, false, false),
   new TrackCrushBlock(true, false, true, false, false, false, 0.0, 1, false, false),
   new TrackCrushBlock(true, false, false, true, false, true, 1.5, 1, false, false),
   new TrackCrushBlock(true, false, false, false, true, true, 1.5, 1, false, false),
   new TrackCrushBlock(true, false, false, false, false, false, 0.0, 1, false, false),
   new TrackCrushBlock(true, false, false, false, false, true, 1.5, 4, false, false),
   new TrackCrushBlock(true, false, false, false, false, true, 0.5, 2, true, false),
   new TrackCrushBlock(true, false, false, false, false, true, 1.5, 1, false, true)};
  boolean all = true;
  for (TrackCrushBlock b : bad) all &= !TrackCrush.eligible(b) && !TrackCrush.decide(M, 50, new TrackCrushBlock[]{b}).crush();
  check(all && TrackCrush.eligible(brick), "不合格逐项：没加载 / 在船上 / 空气 / 流体 / 方块实体 / 没碰撞箱 / 四层厚 / 两层土堆 / 受保护 都不碎");
  TrackCrushBlock d = TrackCrushBlock.of(0.5, 1);
  check(TrackCrush.column(new TrackCrushBlock[]{d, d, d, d, d, d}) == 4, "一列至多 4 格（6 格高的单层泥土墙只算 4 格）");
  check(TrackCrush.column(new TrackCrushBlock[]{d, TrackCrushBlock.of(0.5, 4), d}) == 1, "一列：上面那格太厚 → 只算到它下面");
  check(TrackCrush.column(new TrackCrushBlock[]{d, null, d}) == 1, "一列：船顶以上（null）不算");
  check(TrackCrush.column(new TrackCrushBlock[]{TrackCrushBlock.of(50, 1), d, d}) == 0 && !TrackCrush.decide(M, 100, new TrackCrushBlock[]{TrackCrushBlock.of(50, 1), d}).crush(),
    "一列：接触那格不合格 = 0 格，上面的再软也不碎");
  TrackCrushBlock[] mixed = {brick2, brick, AIR};
  check(!TrackCrush.thin(mixed, 2) && near(TrackCrush.specific(mixed, 2, M), 1.5 * 1.5 + 1.5 * 0.1 * 1.5) && TrackCrush.thin(col(brick, 3), 3),
    "下面双层、上面单层：按有双层算（下格权重 1、上格 0.1）；全单层才算单层");
  TrackCrushVerdict tall = TrackCrush.decide(M, 1.0, new TrackCrushBlock[]{brick, brick, brick, brick, brick});
  check(tall.crush() && tall.count() == 4, "单层墙 5 格高：1 m/s 下面 4 格一起碎（一列封顶 4 格 / 船顶）");
 }

 // ---- 候选、墙那一格的坐标、去重键 ----
 static WheelBodyState body(WheelVec vel) {
  return new WheelBodyState(new WheelVec(0.5, 64.5, 3.5), new WheelVec(0.5, 64.5, 3.5), WheelFrame.IDENTITY, vel, WheelVec.ZERO, M);
 }
 static void geometry() {
  // 四个朝向正撞：墙那一格的面在整数坐标上，接触点在面外 0.1 m / 正好在面上 / 压进去 0.3 m，高度 63.7
  boolean ok = true;
  int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
  for (int[] dd : dirs) for (double off : new double[]{0.1, 0.0, -0.3}) {
   // 墙那一格 (5, 63, 7)；车从 −d 那边来：面在 d 指向的那一格的近侧
   int wx = 5, wz = 7;
   double fx = dd[0] > 0 ? wx : dd[0] < 0 ? wx + 1 : wx + 0.37, fz = dd[1] > 0 ? wz : dd[1] < 0 ? wz + 1 : wz + 0.62;
   WheelVec n = new WheelVec(-dd[0] * 0.993, 0.12, -dd[1] * 0.993);
   WheelVec p = new WheelVec(fx - dd[0] * off, 63.7, fz - dd[1] * off);
   int[] c = TrackCrush.cell(p, n), ax = TrackCrush.axis(n);
   ok &= c[0] == wx && c[1] == 63 && c[2] == wz && ax[0] == dd[0] && ax[1] == dd[1];
  }
  check(ok, "墙那一格：四个朝向、接触点在面外 0.1 m / 面上 / 压进 0.3 m → 都是朝车那一格（沿 d 挪 0.4 m）");
  // 墙顶棱角接触：法线斜向上（竖直分量 0.45），接触点在两格高墙顶（y = 65）
  WheelVec nc = new WheelVec(0, 0.45, 0.893);
  int[] corner = TrackCrush.cell(new WheelVec(5.4, 65.0, 8.0), nc);
  check(corner[0] == 5 && corner[1] == 64 && corner[2] == 7, "墙顶棱角接触：往下挪进墙顶那一格 (5, 64, 7)，不是上面的空气");
  // 斜着撞：条带法线顺车头（偏 30°）→ 轴取 −z；朝墙速度取沿真墙面法线的分量
  WheelVec no = new WheelVec(0.5, 0.0, Math.sqrt(3) / 2);
  int[] ao = TrackCrush.axis(no);
  WheelVec vo = new WheelVec(-2.0, 0, -2 * Math.sqrt(3));
  double vn = -vo.dot(no), u = TrackCrush.approach(vn, vo, ao);
  check(ao[0] == 0 && ao[1] == -1 && near(vn, 4.0) && near(u, 2 * Math.sqrt(3)), "斜 30° 撞：轴 −z，朝墙速度 vn " + f(vn) + " → 取沿墙面法线 " + f(u));
  check(TrackCrush.wall(new WheelVec(0, 0.49, 0.87)) && !TrackCrush.wall(new WheelVec(0, 0.5, 0.866)) && !TrackCrush.wall(WheelVec.UP),
    "墙面 = 接地法线竖直分量 < TRACK_CLIMB_NORMAL_UP（0.5，同求解器）");
  // 候选：朝墙 / 离墙 / 太慢 / 不是墙 / 硬接触压不到
  WheelVec nz = new WheelVec(0, 0.12, 0.993), pt = new WheelVec(0.5, 63.7, 1.9);
  TrackCrushCandidate c4 = TrackCrush.candidate(body(new WheelVec(0, 0, -4)), pt, nz, 0.0, 1 / 60.0, 1L);
  check(c4 != null && c4.x() == 0 && c4.y() == 63 && c4.z() == 1 && Math.abs(c4.vn() - 3.972) < 1e-3 && c4.mass() == M,
    "候选：4 m/s 正撞 → 墙那一格 (0, 63, 1)、vn = −v·n、整车质量");
  check(TrackCrush.candidate(body(new WheelVec(0, 0, 4)), pt, nz, 0.0, 1 / 60.0, 1L) == null
    && TrackCrush.candidate(body(new WheelVec(0, 0, -0.5)), pt, nz, 0.0, 1 / 60.0, 1L) == null
    && TrackCrush.candidate(body(new WheelVec(0, 0, -4)), pt, WheelVec.UP, 0.0, 1 / 60.0, 1L) == null,
    "候选：离墙 / 朝墙 ≤ 0.5 m/s / 地面法线 都不记");
  check(TrackCrush.candidate(body(new WheelVec(0, 0, -4)), pt, nz, 0.14, 1 / 60.0, 1L) != null
    && TrackCrush.candidate(body(new WheelVec(0, 0, -4)), pt, nz, 0.15, 1 / 60.0, 1L) == null
    && TrackCrush.candidate(body(new WheelVec(0, 0, -4)), pt, nz, -0.02, 1 / 60.0, 1L) != null,
    "候选：硬接触离墙 < vn·dt + 方块碰撞箱多出的 0.08 m（4 m/s：0.146 m）才算");
  // 墙朝车那一层（从车那边数：往回 2 格 … 接触那格 … 往前 1 格）
  check(TrackCrush.firstFace(new boolean[]{false, false, true, true}, false) == 2
    && TrackCrush.firstFace(new boolean[]{true, true, false, false}, false) == 0
    && TrackCrush.firstFace(new boolean[]{true, true, true, true}, true) == -1
    && TrackCrush.firstFace(new boolean[]{false, false, false, true}, true) == 3
    && TrackCrush.firstFace(new boolean[]{false, false, false, false}, false) == -1,
    "朝车那一层：正常 = 接触那格；压进墙后 = 往回找到第一层；接触点在墙外 = 往前一格；整块实心 / 全空 = 不判");
  // 去重键 = BlockPos.asLong 同一种打包（按 MC 的解包式逆回来）
  boolean keys = true;
  int[][] pts = {{0, 0, 0}, {5, 63, 7}, {-1, -64, -1}, {29999999, 319, -29999999}, {-12345, 70, 67890}};
  for (int[] q : pts) {
   long k = TrackCrush.key(q[0], q[1], q[2]);
   int x = (int) (k >> 38), y = (int) (k << 52 >> 52), z = (int) (k << 26 >> 38);
   keys &= x == q[0] && y == q[1] && z == q[2];
  }
  check(keys, "去重键与 BlockPos.asLong 同一种打包（x 26 / z 26 / y 12 位，逆回来坐标一致）");
  check(TrackCrush.touchesBelow(64.3, 64, 1.5) && !TrackCrush.touchesBelow(64.7, 64, 1.5) && TrackCrush.touchesBelow(64.1, 64, 1.0)
    && !TrackCrush.touchesBelow(64.3, 64, 0.0), "围墙 / 栅栏 1.5 格高碰撞箱：接触点在上面那格的下半截算碰的是它");
  check(near(TrackCrush.restore(Math.sqrt(7), -0.8, 4.0), Math.sqrt(7) + 0.8) && near(TrackCrush.restore(Math.sqrt(7), 4.0, 4.0), Math.sqrt(7) - 4.0)
    && near(TrackCrush.restore(3.768, -1.231, 4.0), 3.768 + 1.231) && TrackCrush.restore(2.0, -9.0, 4.0) == 6.0
    && TrackCrush.restore(0.0, 9.0, 4.0) == -4.0 && TrackCrush.restore(Double.NaN, 0, 4) == 0.0,
    "补速度：把朝墙速度变成 √(v² − 2C/m)（车已被硬接触 / 车体碰撞刹停、弹回就还回去），夹在 [−撞墙速度, 目标 + 撞墙速度]");
 }

 // ---- 队列 ----
 static TrackCrushCandidate cand(int x, double vn) {
  return new TrackCrushCandidate(x, 63, 7, new WheelVec(x + 0.5, 63.7, 8.0), new WheelVec(0, 0, 1), new WheelVec(0, 0, -vn), vn, M, System.nanoTime());
 }
 static void queue() {
  TrackCrushQueue.clearAll();
  TrackCrushQueue q = TrackCrushQueue.forShip(42);
  q.offer(cand(1, 1.0)); q.offer(cand(1, 3.0)); q.offer(cand(1, 2.0)); q.offer(cand(2, 1.5));
  List<TrackCrushCandidate> got = q.drain();
  double v1 = got.stream().filter(c -> c.x() == 1).mapToDouble(TrackCrushCandidate::vn).sum();
  check(got.size() == 2 && v1 == 3.0 && q.pendingCount() == 0, "队列：同一格一 tick 内只留朝墙最快的那次，取完就空");
  int okN = 0;
  for (int i = 0; i < TrackCrush.QUEUE_MAX + 8; i++) if (q.offer(cand(100 + i, 1.0))) okN++;
  check(okN == TrackCrush.QUEUE_MAX && q.dropped() == 8 && q.offer(cand(100, 5.0)), "队列：上限 " + TrackCrush.QUEUE_MAX + " 条（新格丢掉，已有的格还能更新）");
  q.drain();
  q.cool(TrackCrush.key(1, 63, 7), 100);
  check(q.cooling(TrackCrush.key(1, 63, 7), 119) && !q.cooling(TrackCrush.key(1, 63, 7), 120) && !q.cooling(TrackCrush.key(2, 63, 7), 110), "冷却：同一格 20 tick");
  q.prune(120);
  q.cool(TrackCrush.key(3, 63, 7), 5000);
  q.prune(10);  // tick 计数重来过（换存档）：远在将来的冷却丢掉
  check(q.coolingCount() == 0, "冷却到期 / tick 计数重来过都清掉");
  q.setImpulse(new double[]{0, -1, 0, 0, 0, 1, 2}, 50);
  check(q.hasWork(), "待补速度算有活");
  q.prune(40);
  check(q.impulse() == null, "待补速度的 tick 在将来（计数重来过）→ 丢掉");
  check(q.dueCheck(200, 100) && !q.dueCheck(250, 100) && q.dueCheck(300, 100) && q.dueCheck(5, 100), "没活的船隔 100 tick 查一次在不在（tick 倒回也查）");
  TrackCrushQueue.forShip(43).offer(cand(1, 2.0));
  TrackCrushQueue.forget(42);
  check(TrackCrushQueue.shipCount() == 1, "船卸载：forget 只丢这一艘");
  TrackCrushQueue.clearAll();
  check(TrackCrushQueue.shipCount() == 0, "停服：clearAll 全清");
 }

 // ---- 物理线程入口 ----
 static void scan() {
  TrackCrushQueue.clearAll();
  WheelBodyState b = body(new WheelVec(0, 0, -4));
  WheelVec nz = new WheelVec(0, 0.12, 0.993), pt = new WheelVec(0.5, 63.7, 1.9);
  WheelContact wall = new WheelContact(true, 0.1, nz, pt);
  WheelContact ground = new WheelContact(true, 0.1, WheelVec.UP, new WheelVec(0.5, 63.0, 2.5));
  WheelContact capWall = new WheelContact(true, 0.1, WheelVec.UP, new WheelVec(0.5, 63.0, 2.5), 0.3, -0.02, pt, nz);
  WheelSpec track = new WheelSpec(1, WheelVec.ZERO, new WheelVec(0, 0, -1), WheelKind.TRACK_HEAVY, null, null, 0L);
  WheelSpec tire = new WheelSpec(2, WheelVec.ZERO, new WheelVec(0, 0, -1), WheelKind.STANDARD, null, null, 0L);
  WheelSpec deck = new WheelSpec(3, WheelVec.ZERO, new WheelVec(0, 0, -1), WheelKind.TRACK_LIGHT, null, null, 0L, 77L);
  int n1 = TrackCrushScan.offer(7, b, new WheelSpec[]{track}, new WheelContact[]{wall}, 1 / 60.0, System.nanoTime());
  int n2 = TrackCrushScan.offer(8, b, new WheelSpec[]{track}, new WheelContact[]{capWall}, 1 / 60.0, System.nanoTime());
  int n3 = TrackCrushScan.offer(9, b, new WheelSpec[]{tire, deck, track}, new WheelContact[]{wall, wall, ground}, 1 / 60.0, System.nanoTime());
  int n4 = TrackCrushScan.offer(10, b, new WheelSpec[]{track}, new WheelContact[]{WheelContact.MISS}, 1 / 60.0, System.nanoTime());
  int n5 = TrackCrushScan.offer(0, b, new WheelSpec[]{track}, new WheelContact[]{wall}, 1 / 60.0, System.nanoTime());
  check(n1 == 1 && n2 == 1 && n3 == 0 && n4 == 0 && n5 == 0 && TrackCrushQueue.shipCount() == 2,
    "物理线程：履带格轮子接地是墙 / 硬接触顶墙 → 入队；车轮、站在别的船上的履带、地面、没接地、船 id 0 → 不入队（也不建队列）");
  TrackCrushQueue.clearAll();
 }

 // ---- 方块世界（同 TrackCrushWorld，解析式）----
 /**
  * 地面顶 63（y ≤ 62 天然泥土 0.5）；z ∈ (wz − layers, wz]、y ∈ [63, 63 + height) 且 wallX(x) 是墙（dirt = 天然泥土 0.5，否则硬度 hard 的建筑块）；
  * backDirt = 墙后面（沿 −z）下面那行贴一格泥土；special = 个别格换成给定事实（黑曜石 / 箱子 / 保护区 / 船上）；gone = 已拆。
  */
 static final class MiniWorld implements TrackCrushWorld {
  int wz = -8, layers = 1, height = 2, y0 = 63; boolean dirt, backDirt; double hard = 1.5;
  java.util.function.IntPredicate wallX = x -> true;
  final Set<Long> gone = new HashSet<>();
  final Map<Long, TrackCrushBlock> special = new HashMap<>();
  boolean wall(int x, int y, int z) { return wallX.test(x) && y >= y0 && y < y0 + height && z <= wz && z > wz - layers; }
  boolean back(int x, int y, int z) { return backDirt && wallX.test(x) && y == 63 && z == wz - layers; }
  public boolean loaded(int x, int y, int z) { return true; }
  public boolean solid(int x, int y, int z) {
   long k = TrackCrush.key(x, y, z);
   if (gone.contains(k)) return false;
   TrackCrushBlock s = special.get(k);
   if (s != null) return s.solid();
   return y <= 62 || wall(x, y, z) || back(x, y, z);
  }
  public double top(int x, int y, int z) { return solid(x, y, z) ? 1.0 : 0.0; }
  public TrackCrushBlock block(int x, int y, int z, int thick) {
   long k = TrackCrush.key(x, y, z);
   TrackCrushBlock s = gone.contains(k) ? null : special.get(k);
   if (s != null) return new TrackCrushBlock(s.loaded(), s.onShip(), s.air(), s.fluid(), s.blockEntity(), s.solid(), s.hardness(), thick, s.terrain(), s.guarded());
   if (!solid(x, y, z)) return new TrackCrushBlock(true, false, true, false, false, false, 0.0, thick, false, false);
   boolean soil = y <= 62 || back(x, y, z) || dirt;
   return TrackCrushBlock.of(soil ? 0.5 : hard, thick, soil);
  }
  double h(double x, double z) {
   int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
   for (int y = 70; y >= 63; y--) if (solid(bx, y, bz)) return y + 1.0;
   return 63.0;
  }
  void apply(TrackCrushPlan plan) { for (int[] b : plan.breaks) gone.add(TrackCrush.key(b[0], b[1], b[2])); }
 }

 /** 船坞方块：两排履带（x 0 / W − 1，y 64 一格高）+ 中间车体（x 1..W − 2，y 64..63 + hullH），z 0..N − 1（车头 −Z），同 TrackSimProbe 的格子。 */
 static int[] shipBlocks(int width, int cells, int hullH) {
  List<Integer> b = new ArrayList<>();
  for (int x = 0; x < width; x++) for (int z = 0; z < cells; z++) {
   int h = x == 0 || x == width - 1 ? 1 : hullH;
   for (int y = 64; y < 64 + h; y++) { b.add(x); b.add(y); b.add(z); }
  }
  int[] out = new int[b.size()];
  for (int i = 0; i < out.length; i++) out[i] = b.get(i);
  return out;
 }

 // ---- G R2 车体正面：船形 / 快照 / 物理线程入队 ----
 static void hullShape() {
  TrackHullShape s = TrackHullShape.of(shipBlocks(5, 5, 2), 0, -1, null, 0);
  boolean front = true, rear = true;
  for (int i = 0; i < s.front.length; i += 3) front &= s.front[i + 2] == 0.0;
  for (int i = 0; i < s.rear.length; i += 3) rear &= s.rear[i + 2] == 5.0;
  check(s.front.length == 8 * 4 * 3 && s.rear.length == 8 * 4 * 3 && front && rear,
    "车体正面船形：5 宽（两排履带 1 高 + 中间 2 高）= 8 条方块线，车头面 / 车尾面各 32 个采样点，在 z = 0 / 5 面上");
  TrackHullShape sx = TrackHullShape.of(shipBlocks(5, 5, 2), 1, 0, null, 0);
  boolean fx = sx != null;
  // 履带那两行（y 64 整行 x 0..4）车头面在 x = 5；中间车体上层（y 65 只有 x 1..3）在 x = 4
  for (int i = 0; fx && i < sx.front.length; i += 3) fx &= sx.front[i] == (sx.front[i + 1] < 65 ? 5.0 : 4.0);
  check(fx && TrackHullShape.of(new int[0], 0, -1, null, 0) == null && TrackHullShape.of(shipBlocks(2, 2, 1), 1, 1, null, 0) == null,
    "车体正面船形：车头 +X 时车头面在 x = 最前那格 + 1；没方块 / 车头不是轴向 → 不建");
 }

 /** 5 宽 5 长车（两排履带 + 中间 2 高车体，20 t），车头面离 wz 那层墙 gap m、朝 −z 以 u m/s 开（u < 0 倒车：车尾朝 +z 那层墙）。 */
 static WheelBodyState hullPose(MiniWorld w, double gap, double u) {
  double faceZ = u >= 0 ? w.wz + 1 + gap : w.wz - w.layers + 1 - gap;
  // 车头面 = 船坞 z 0、车尾面 = z 5；质心船坞 (2.5, 64.9, 2.5)
  double comZ = u >= 0 ? faceZ + 2.5 : faceZ - 2.5;
  return new WheelBodyState(new WheelVec(0.0, 64.05, comZ), new WheelVec(2.5, 64.9, 2.5), WheelFrame.IDENTITY, new WheelVec(0, 0, -u), WheelVec.ZERO, M);
 }
 static final TrackHullShape SHAPE5 = TrackHullShape.of(shipBlocks(5, 5, 2), 0, -1, null, 0);
 /** 一次车体正面撞墙：主线程采快照 → 物理线程 offerHull 入队 → 主线程 plan。 */
 static TrackCrushPlan hullHit(MiniWorld w, double u) {
  TrackCrushQueue.clearAll();
  WheelBodyState pose = hullPose(w, 0.05, u);
  TrackHullFace face = TrackHullFace.sample(SHAPE5, pose, w, 1000L);
  TrackCrushScan.offerHull(5, pose, face, 1 / 60.0, 1000L);
  TrackCrushQueue q = TrackCrushQueue.forShip(5);
  TrackCrushPlan plan = TrackCrushPlan.plan(w, q, 100, q.drain(), 1000L, 65.15, SHAPE5, pose);
  w.apply(plan);
  return plan;
 }
 static MiniWorld wall(int layers, double hard, boolean dirt) {
  MiniWorld w = new MiniWorld(); w.layers = layers; w.hard = hard; w.dirt = dirt; w.wallX = x -> x >= -12 && x <= 12;
  return w;
 }
 /** 一列（rows 行、每行 layers 层）的代价 J/kg（同 G R1 式）。 */
 static double colCost(int layers, double hard, boolean dirt, int rows) {
  TrackCrushBlock[] c = new TrackCrushBlock[rows];
  Arrays.fill(c, TrackCrushBlock.of(dirt ? 0.5 : hard, layers, dirt));
  return TrackCrush.specific(c, rows, M);
 }
 static void hullG1() {
  // 采样 / 入队
  MiniWorld w0 = wall(1, 1.5, false);
  WheelBodyState slow = hullPose(w0, 0.05, 0.3), mid = hullPose(w0, 0.05, 2.0);
  TrackHullFace f0 = TrackHullFace.sample(SHAPE5, slow, w0, 1000L), f2 = TrackHullFace.sample(SHAPE5, mid, w0, 1000L);
  TrackCrushQueue.clearAll();
  int nStale = TrackCrushScan.offerHull(6, mid, f2, 1 / 60.0, 1000L + TrackCrush.STALE_NANOS + 1);
  int nOk = TrackCrushScan.offerHull(6, mid, f2, 1 / 60.0, 1000L);
  List<TrackCrushCandidate> got = TrackCrushQueue.forShip(6).drain();
  boolean cells = !got.isEmpty();
  Set<Integer> xs = new TreeSet<>();
  for (TrackCrushCandidate c : got) { cells &= c.z() == w0.wz && (c.y() == 63 || c.y() == 64); xs.add(c.x()); }
  check(f0 == null && f2 != null && f2.front && nStale == 0 && nOk > 0 && cells && xs.equals(new TreeSet<>(Arrays.asList(-3, -2, -1, 0, 1, 2))),
    "车体正面：≤ 0.5 m/s 不采；过期快照不入队；2 m/s 离墙 5 cm → 车前 6 列（x −3..2）墙朝车那层 63 / 64 入队（只读快照，" + nOk + " 条）");
  TrackCrushQueue.clearAll();
  // G1 各例对车体列（20 t、车前 6 列两格高墙，整段一个结论）
  double thin = colCost(1, 1.5, false, 2);
  TrackCrushPlan a = hullHit(wall(1, 1.5, false), 0.6), b = hullHit(wall(1, 1.5, false), 4.0);
  check(a.crushed == 1 && a.breaks.size() == 12 && a.impulse != null && near(a.impulse[5], TrackCrush.remaining(0.6, M, 6 * thin * M))
    && b.breaks.size() == 12 && b.impulse != null && near(b.impulse[5], Math.sqrt(16 - 2 * 6 * thin)),
    "G R2 单层两格高石砖墙：车体 + 两排履带前 6 列 0.6 m/s 就整段碎（12 格），4 m/s 碎后剩 " + (b.impulse == null ? "?" : f(b.impulse[5])) + " = √(v² − 2ΣC/m)");
  TrackCrushPlan d29 = hullHit(wall(2, 1.5, false), 2.9), d31 = hullHit(wall(2, 1.5, false), 3.1);
  check(d29.breaks.isEmpty() && d29.held && d31.breaks.size() == 24 && d31.impulse != null
    && near(d31.impulse[5], TrackCrush.remaining(3.1, M, 6 * colCost(2, 1.5, false, 2) * M)),
    "G R2 20 t 双层两格高石砖墙：2.9 m/s 整段不碎、3.1 m/s 整段碎（24 格，每列同 G R1 门槛），扣速 √(u² − 2ΣC/m)");
  TrackCrushPlan r51 = hullHit(wall(3, 1.5, false), 5.1), r53 = hullHit(wall(3, 1.5, false), 5.3);
  check(r51.breaks.isEmpty() && r53.breaks.size() == 36, "G R2 三层两格高石砖墙：5.1 m/s 不碎、5.3 m/s 整段碎（36 格）");
  boolean never = true;
  for (double v : new double[]{0.6, 4, 20}) {
   never &= hullHit(wall(4, 1.5, false), v).breaks.isEmpty();
   never &= hullHit(wall(2, 0.5, true), v).breaks.isEmpty() && hullHit(wall(3, 0.5, true), v).breaks.isEmpty();
  }
  check(never, "G R2 四层石砖墙 / 两三层天然泥土（土堆）车体顶上 0.6–20 m/s 都不碎");
  check(hullHit(wall(1, 0.5, true), 0.6).breaks.size() == 12 && hullHit(wall(1, 0.3, false), 0.6).breaks.size() == 12
    && hullHit(wall(1, 50, false), 20).breaks.isEmpty(),
    "G R2 单层泥土墙、单层玻璃：车体 0.6 m/s 就整段碎；黑曜石墙 20 m/s 不碎");
  // 一段里有一列碾不动 → 整段都不拆（用户：两边碾开中间推不倒没意义）
  TrackCrushBlock[] odd = {TrackCrushBlock.of(50, 1), new TrackCrushBlock(true, false, false, false, true, true, 2.5, 1, false, false),
    new TrackCrushBlock(true, false, false, false, false, true, 1.5, 1, false, true), new TrackCrushBlock(true, true, false, false, false, true, 1.5, 1, false, false)};
  boolean holds = true;
  for (TrackCrushBlock o : odd) {
   MiniWorld w = wall(1, 1.5, false);
   w.special.put(TrackCrush.key(0, 63, w.wz), o);
   TrackCrushPlan pl = hullHit(w, 8.0);
   holds &= pl.breaks.isEmpty() && pl.held && pl.impulse == null;
  }
  check(holds, "G R2 车前一段墙里夹一格黑曜石 / 箱子（方块实体）/ 保护区 / 船上的方块：8 m/s 整段都不拆（不在两边开洞）");
  // GT-1 R4 巨型档：一段墙里有一列墙脚是两层天然泥土（土坡）→ 那列是地面不是墙：普通档整段不拆（原式不变）；巨型档其余各列照拆、
  // 土坡顶上那格砖也当墙脚拆，车还顶着土坡不补速度
  TrackCrushPlan[] slope = new TrackCrushPlan[2];
  for (int g = 0; g < 2; g++) {
   MiniWorld ws = wall(1, 1.5, false);
   ws.special.put(TrackCrush.key(0, 63, ws.wz), TrackCrushBlock.of(0.5, 1, true));
   ws.special.put(TrackCrush.key(0, 63, ws.wz - 1), TrackCrushBlock.of(0.5, 1, true));
   TrackCrushQueue.clearAll();
   WheelBodyState pose = hullPose(ws, 0.05, 4.0);
   TrackCrushScan.offerHull(5, pose, TrackHullFace.sample(SHAPE5, pose, ws, 1000L), 1 / 60.0, 1000L, g == 1);
   TrackCrushQueue q = TrackCrushQueue.forShip(5);
   slope[g] = TrackCrushPlan.plan(ws, q, 100, q.drain(), 1000L, 65.15, SHAPE5, pose);
  }
  boolean dirtKept = true, brickOnDirt = false;
  for (int[] bk : slope[1].breaks) { dirtKept &= !(bk[0] == 0 && bk[1] == 63); brickOnDirt |= bk[0] == 0 && bk[1] == 64; }
  check(slope[0].breaks.isEmpty() && slope[0].held && slope[1].breaks.size() == 11 && dirtKept && brickOnDirt && slope[1].held && slope[1].impulse == null,
    "GT-1 R4 车前一段墙里有一列墙脚是土坡：普通档整段不拆（原式）；巨型档其余 5 列 + 土坡顶上那格砖照拆（11 格）、土坡留着、不补速度");
  TrackCrushQueue.clearAll();
  // 履带先撞上（只有左履带那一列的候选）→ 车体前那几列同一段一起判
  TrackCrushQueue.clearAll();
  MiniWorld wt = wall(1, 1.5, false);
  WheelBodyState pose = hullPose(wt, 0.05, 4.0);
  TrackCrushCandidate left = new TrackCrushCandidate(-3, 63, wt.wz, new WheelVec(-2.0, 63.7, wt.wz + 1.0), new WheelVec(0, 0.12, 0.993),
    new WheelVec(0, 0, -4), 3.97, M, 1000L);
  TrackCrushPlan tp = TrackCrushPlan.plan(wt, TrackCrushQueue.forShip(7), 100, List.of(left), 1000L, 65.15, SHAPE5, pose);
  TrackCrushPlan tpOld = TrackCrushPlan.plan(wall(1, 1.5, false), TrackCrushQueue.forShip(8), 100, List.of(left), 1000L, 65.15, null, null);
  check(tp.breaks.size() == 12 && tp.segments == 1 && tpOld.breaks.size() == 2,
    "G R2 同一段一个结论：只有左履带那列的候选 → 车体 + 右履带前那几列一起碎（12 格）；不给船形（G 原式）只碎那一列（2 格）");
  // 只在两条履带前各一根柱子、中间空：只碎两根柱子
  MiniWorld wp = wall(1, 1.5, false);
  wp.wallX = x -> x == -3 || x == 2;
  check(hullHit(wp, 4.0).breaks.size() == 4, "G R2 墙段只算车前真有墙的列：两根柱子 + 中间空 → 只拆柱子 4 格");
  // 横梁只在 y 64（下面空）：中间车体上排采样点撞上；两排履带方块顶伸进 64 那 0.15 m 也算挡着 → 6 列一起碎
  MiniWorld wb = wall(1, 1.5, false);
  wb.y0 = 64; wb.height = 1;
  TrackCrushPlan bp = hullHit(wb, 4.0);
  boolean beam = bp.breaks.size() == 6;
  for (int[] c : bp.breaks) beam &= c[1] == 64;
  check(beam, "G R2 墙段高度按整块面算：只在 y 64 的横梁，车体撞上后连两排履带前（方块顶伸进 64 那 0.15 m）一起碎（6 格）");
  // 倒车：车尾面
  MiniWorld wr = wall(1, 1.5, false);
  wr.wz = 6;
  WheelBodyState rev = hullPose(wr, 0.05, -2.0);
  TrackHullFace fr = TrackHullFace.sample(SHAPE5, rev, wr, 1000L);
  TrackCrushQueue.clearAll();
  TrackCrushScan.offerHull(9, rev, fr, 1 / 60.0, 1000L);
  TrackCrushQueue q9 = TrackCrushQueue.forShip(9);
  TrackCrushPlan rp = TrackCrushPlan.plan(wr, q9, 100, q9.drain(), 1000L, 65.15, SHAPE5, rev);
  boolean back = rp.breaks.size() == 12;
  for (int[] c : rp.breaks) back &= c[2] == wr.wz;
  check(fr != null && !fr.front && back, "G R2 倒车：车尾面顶上身后的单层墙 2 m/s 整段碎（12 格）");
  // 车头离墙还远（> vn·dt + 0.08）不入队
  TrackCrushQueue.clearAll();
  WheelBodyState far = hullPose(w0, 0.3, 2.0);
  check(TrackCrushScan.offerHull(10, far, TrackHullFace.sample(SHAPE5, far, w0, 1000L), 1 / 60.0, 1000L) == 0,
    "车体正面：离墙 0.3 m（> vn·dt + 0.08）还不记");
  TrackCrushQueue.clearAll();
 }

 // ---- 仿真：同 test_track_sim 台架 + 生产求解器；主线程这边就是 TrackCrushService 用的 TrackCrushPlan ----
 static final int WZ = -8;  // 墙那一排方块 z（车头 −Z 开过去）
 static void sims() {
  // TR-6 G R1：单层不要什么速度（6 / 1 m/s 都碎）；下格后面贴泥土（下格双层）6 m/s 碎、2 m/s 不碎；双层墙 6 m/s 碎、2 m/s 不碎；
  // 两层泥土（土堆）6 m/s 也不碎
  sim("light6", WheelKind.TRACK_LIGHT, 20000, 4, 5, 6.0, 0.0, 0, false, true, 0.15);
  sim("light1", WheelKind.TRACK_LIGHT, 20000, 4, 5, 1.0, 0.0, 0, false, true, 0.15);
  sim("lightBacked6", WheelKind.TRACK_LIGHT, 20000, 4, 5, 6.0, 0.0, 1, false, true, 2.475);
  sim("lightBacked2", WheelKind.TRACK_LIGHT, 20000, 4, 5, 2.0, 0.0, 1, false, false, 0);
  sim("lightDouble6", WheelKind.TRACK_LIGHT, 20000, 4, 5, 6.0, 0.0, 2, false, true, 4.5);
  sim("lightDouble2", WheelKind.TRACK_LIGHT, 20000, 4, 5, 2.0, 0.0, 2, false, false, 0);
  sim("dirtHill6", WheelKind.TRACK_LIGHT, 20000, 4, 5, 6.0, 0.0, 2, true, false, 0);
  // 重型 30 t（诱导轮撞墙时墙只在硬接触里）：单层 4 m/s 碎
  sim("heavy4", WheelKind.TRACK_HEAVY, 30000, 6, 6, 4.0, 0.0, 0, false, true, 0.15);
  // 斜 30° 撞整面墙（两层泥土，碾不动，只看几何）：候选都落在墙朝车那一排
  sim("oblique", WheelKind.TRACK_LIGHT, 20000, 4, 5, 6.0, 30.0, 2, true, false, 0);
  // TR-6 G R2：两排履带 + 中间 2 格高车体顶整面墙（1 / 4 m/s × 单 / 双层石砖；土堆、四层墙 4 m/s）
  r2("r2Brick1x1", 1, 1.5, false, 1.0, true);
  r2("r2Brick1x4", 1, 1.5, false, 4.0, true);
  r2("r2Brick2x1", 2, 1.5, false, 1.0, false);
  r2("r2Brick2x4", 2, 1.5, false, 4.0, true);
  r2("r2DirtHill4", 3, 0.5, true, 4.0, false);
  r2("r2Brick4x4", 4, 1.5, false, 4.0, false);
 }

 /**
  * 方块世界见 MiniWorld：wz = WZ；back = 1：墙后面（−z）贴一格泥土（y 63，下格双层）；2：墙两层厚。dirt = 墙是天然泥土（0.5）。
  * 只在两条履带正前方各一根（full = 整面墙）。eCol = 每列碾掉耗的比能 J/kg（预期剩余速度用）。
  */
 static void sim(String name, WheelKind kind, double mass, int width, int cells, double v0, double yawDeg, int back, boolean dirt, boolean expectCrush,
   double eCol) {
  TrackCrushQueue.clearAll();
  boolean full = yawDeg != 0;
  Set<Integer> pillars = new HashSet<>();
  // 两条履带正前方各一根一格宽的石砖柱（车中线 x = 0；左排方块中心 0.5 − W/2、右排 W − 0.5 − W/2）
  pillars.add((int) Math.floor(0.5 - width / 2.0));
  pillars.add((int) Math.floor(width - 0.5 - width / 2.0));
  MiniWorld w = new MiniWorld();
  w.wz = WZ; w.layers = back == 2 ? 2 : 1; w.backDirt = back == 1; w.dirt = dirt;
  w.wallX = x -> full || pillars.contains(x);
  TrackSimProbe p = new TrackSimProbe(kind, mass, width, cells, w::h, 0.0);
  p.boxHull = true;
  double th = Math.toRadians(yawDeg);
  p.qy = Math.sin(th / 2); p.qw = Math.cos(th / 2);
  p.run(1.0);
  p.vel = p.fwdW().mul(v0); p.rpmL = p.rpmR = p.rpmFor(v0); p.accel = 4.0;
  long ship = 900 + Math.abs(name.hashCode() % 1000);
  int cand = 0, wrongCell = 0, crushed = 0, firstTick = -1, crushTick = -1, impTick = -1;
  double firstVn = 0, before = Double.NaN, after = Double.NaN, target = Double.NaN, later = Double.NaN;
  double[] imp = null; long impAt = -1;
  for (int s = 0; s < 60 * 6; s++) {
   p.tick();
   TrackCrushScan.offer(ship, p.solved, p.specs, p.solver.lastContacts(), TrackSimProbe.DT, p.nanos());
   if (p.step % 3 != 0) continue;
   long tick = p.step / 3;
   if (impTick >= 0 && tick == impTick + 5) later = p.speed();
   // 上一 tick 拆完待补的速度（同 TrackCrushService.restore）
   if (imp != null && tick > impAt) {
    WheelBodyState st = p.state();
    WheelVec pv = st.pointVelocity(new WheelVec(imp[2], imp[3], imp[4]));
    before = pv.x * imp[0] + pv.z * imp[1];
    double dv = TrackCrush.restore(imp[5], before, imp[6]);
    p.vel = p.vel.add(new WheelVec(imp[0] * dv, 0, imp[1] * dv));
    WheelVec pv2 = p.state().pointVelocity(new WheelVec(imp[2], imp[3], imp[4]));
    after = pv2.x * imp[0] + pv2.z * imp[1];
    target = imp[5]; impTick = (int) tick;
    imp = null;
   }
   TrackCrushQueue q = TrackCrushQueue.forShip(ship);
   List<TrackCrushCandidate> list = q.drain();
   if (list.isEmpty()) continue;
   if (firstTick < 0) firstTick = (int) tick;
   for (TrackCrushCandidate c : list) {
    cand++;
    if (tick == firstTick) firstVn = Math.max(firstVn, c.vn());
    // 物理线程算的墙那一格：必须就是墙朝车那一层（z = WZ，y 63 / 64）；主线程找朝车那一层也是它
    boolean wasWall = c.z() == WZ && (c.y() == 63 || c.y() == 64) && w.wallX.test(c.x());
    if (!wasWall) wrongCell++;
    int[] rc = TrackCrushPlan.resolve(w, new HashSet<>(), c.x(), c.y(), c.z(), c.point().y, TrackCrush.axis(c.normal()));
    if (rc != null && (rc[0] != c.x() || rc[2] != c.z())) wrongCell++;
   }
   // 船顶：台架车身就是一行方块
   TrackCrushPlan plan = TrackCrushPlan.plan(w, q, tick, list, p.nanos(), 66.0, null, null);
   w.apply(plan);
   crushed += plan.crushed;
   if (plan.crushed > 0 && crushTick < 0) crushTick = (int) tick;
   if (plan.impulse != null) { imp = plan.impulse; impAt = tick; }
  }
  double front = p.pos.z - cells / 2.0;  // 车头前沿 z（车头 −Z）
  boolean through = front < WZ - 0.5;
  System.out.println("M " + name + " cand=" + cand + " wrongCell=" + wrongCell + " crushed=" + crushed + " firstVn=" + f(firstVn) + " firstTick=" + firstTick
    + " crushTick=" + crushTick + " before=" + f(before) + " after=" + f(after) + " target=" + f(target) + " later=" + f(later) + " front=" + f(front));
  check(cand > 0 && wrongCell == 0, "仿真 " + name + "：候选 " + cand + " 条，物理线程算的墙那一格都对（墙朝车那一层，主线程找朝车那一层也是它）");
  if (full) return;
  check(firstVn > 0.9 * v0, "仿真 " + name + "：第一次撞上就记下（朝墙 " + f(firstVn) + " m/s ≈ 撞墙速度 " + f(v0) + "）");
  if (expectCrush) {
   check(crushed == 2 && crushTick == firstTick, "仿真 " + name + "：第一次撞上那一 tick 两列都拆掉");
   double expect = Math.sqrt(Math.max(0, v0 * v0 - 2 * 2 * eCol));
   check(Math.abs(after - target) < 0.02 && Math.abs(target - expect) < 0.1 * v0, "仿真 " + name + "：拆完下一 tick 朝墙速度 " + f(before) + " → " + f(after)
     + " m/s = √(v² − 2ΣC/m)（两列各 " + f(eCol) + " J/kg，撞墙速度算 " + f(expect) + "）");
   // 慢速撞碎的开不到墙后面（台架只跑 6 s），只看拆没拆 / 补速度
   if (v0 >= 3) check(through && later > 0.8 * target, "仿真 " + name + "：穿过去（车头 z " + f(front) + "），补完 5 tick 仍 " + f(later) + " m/s（没被旧条带里的墙挡住）");
  } else {
   check(crushed == 0 && !through, "仿真 " + name + "：撞不碎，车过不去（车头 z " + f(front) + "）");
  }
 }

 static final int R2Z = -6;
 /** 方块车体（罚函数点）：底面网格 + 车头 / 车尾面（履带那两列 1 格高、中间车体 hullH 格高），同 TrackSimProbe 船坞格子。 */
 static WheelVec[] hullBox(int width, int cells, int hullH) {
  List<WheelVec> pts = new ArrayList<>();
  double by = TrackSimProbe.BY;
  for (int i = 0; i <= width; i++) for (int k = 0; k <= cells; k++) pts.add(new WheelVec(i, by, k));
  for (int i = 0; i <= 2 * width; i++) {
   double x = i * 0.5;
   double h = x <= 1.0 || x >= width - 1.0 ? 1.0 : hullH;
   for (double y = 0.25; y <= h + 1e-9; y += 0.25) for (int k : new int[]{0, cells}) pts.add(new WheelVec(x, by + y, k));
  }
  return pts.toArray(new WheelVec[0]);
 }

 /**
  * G R2 仿真：两排履带（轻型）+ 中间 2 格高车体（5 宽 5 长 20 t）以 v0 开向整面墙（z ≤ R2Z 往后 layers 层、两格高，硬度 hard / dirt 泥土）。
  * 物理线程：TrackCrushScan.offer（履带接地）+ offerHull（车体正面快照）；主线程每 tick：补上一 tick 的速度、TrackCrushPlan、采下一份快照。
  */
 static void r2(String name, int layers, double hard, boolean dirt, double v0, boolean expectCrush) {
  TrackCrushQueue.clearAll();
  int width = 5, cells = 5, hullH = 2;
  double mass = 20000;
  MiniWorld w = new MiniWorld();
  w.wz = R2Z; w.layers = layers; w.hard = hard; w.dirt = dirt; w.wallX = x -> x >= -12 && x <= 12;
  TrackSimProbe p = new TrackSimProbe(WheelKind.TRACK_LIGHT, mass, width, cells, w::h, 0.0);
  p.boxHull = true;
  p.hullPts = hullBox(width, cells, hullH);
  TrackHullShape shape = TrackHullShape.of(shipBlocks(width, cells, hullH), 0, -1, null, 0);
  p.run(1.0);
  p.vel = p.fwdW().mul(v0); p.rpmL = p.rpmR = p.rpmFor(v0); p.accel = 4.0;
  long ship = 700 + Math.abs(name.hashCode() % 100);
  TrackHullFace face = null;
  double[] imp = null; long impAt = -1;
  int crushTick = -1, hullCand = 0, segs = 0, held = 0;
  double target = Double.NaN, after = Double.NaN, before = Double.NaN, minAfter = Double.POSITIVE_INFINITY;
  for (int s = 0; s < 60 * 10; s++) {
   p.tick();
   TrackCrushScan.offer(ship, p.solved, p.specs, p.solver.lastContacts(), TrackSimProbe.DT, p.nanos());
   if (face != null) hullCand += TrackCrushScan.offerHull(ship, p.solved, face, TrackSimProbe.DT, p.nanos());
   if (p.step % 3 != 0) continue;
   long tick = p.step / 3;
   if (imp != null && tick > impAt) {
    WheelVec pv = p.state().pointVelocity(new WheelVec(imp[2], imp[3], imp[4]));
    before = pv.x * imp[0] + pv.z * imp[1];
    double dv = TrackCrush.restore(imp[5], before, imp[6]);
    p.vel = p.vel.add(new WheelVec(imp[0] * dv, 0, imp[1] * dv));
    WheelVec pv2 = p.state().pointVelocity(new WheelVec(imp[2], imp[3], imp[4]));
    after = pv2.x * imp[0] + pv2.z * imp[1];
    imp = null;
   }
   TrackCrushQueue q = TrackCrushQueue.forShip(ship);
   List<TrackCrushCandidate> list = q.drain();
   if (!list.isEmpty()) {
    double shipTop = p.state().toWorld(new WheelVec(2.5, TrackSimProbe.BY + hullH, 2.5)).y;
    TrackCrushPlan plan = TrackCrushPlan.plan(w, q, tick, list, p.nanos(), shipTop, shape, p.state());
    w.apply(plan);
    segs += plan.segments; held += plan.held ? 1 : 0;
    if (plan.crushed > 0 && crushTick < 0) crushTick = (int) tick;
    if (plan.impulse != null) { imp = plan.impulse; impAt = tick; target = plan.impulse[5]; }
   }
   if (crushTick >= 0 && tick > crushTick + 2) minAfter = Math.min(minAfter, p.speed());
   face = TrackHullFace.sample(shape, p.state(), w, p.nanos());
  }
  // 车前 6 列（x −3..2）× 两行 × layers 层应该全拆、别处一格不动
  int expected = 0, missing = 0, extra = 0;
  for (int x = -12; x <= 12; x++) for (int y = 63; y <= 64; y++) for (int z = R2Z - layers + 1; z <= R2Z; z++) {
   boolean inFront = x >= -3 && x <= 2, gone = w.gone.contains(TrackCrush.key(x, y, z));
   if (inFront) { expected++; if (!gone) missing++; } else if (gone) extra++;
  }
  double front = p.pos.z - cells / 2.0;
  boolean through = front < R2Z - layers - 0.5;
  System.out.println("M " + name + " hullCand=" + hullCand + " segs=" + segs + " held=" + held + " broken=" + w.gone.size() + " missing=" + missing
    + " extra=" + extra + " crushTick=" + crushTick + " target=" + f(target) + " before=" + f(before) + " after=" + f(after) + " minAfter=" + f(minAfter) + " front=" + f(front));
  if (expectCrush) {
   check(missing == 0 && extra == 0 && w.gone.size() == expected,
     "仿真 " + name + "：车体 + 两排履带前整段墙（6 列 × 2 行 × " + layers + " 层 = " + expected + " 格）一起碎、别处不动");
   check(through, "仿真 " + name + "：开过去，没被中间那段挡住（车头 z " + f(front) + "，墙后沿 " + (R2Z - layers + 1) + "）");
   if (v0 >= 3) check(Math.abs(after - target) < 0.02, "仿真 " + name + "：碎后朝墙速度 " + f(after) + " = √(u² − 2ΣC/m) = " + f(target));
  } else {
   check(w.gone.isEmpty() && !through && held > 0, "仿真 " + name + "：整段不碎、车被挡住（车头 z " + f(front) + "）");
  }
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


def static_checks():
    """G2 线程边界 + 接线 + 顶层类型（读源码）。返回 [(ok, label)]。"""
    out = []
    files = {n: (WHEEL / f"{n}.java") for n in CRUSH + ["TrackCrushService", "TrackCrushLevel", "TrackHullSampler"]}
    missing = [n for n, p in files.items() if not p.is_file()]
    out.append((not missing, "TR-6 G 新类都在：" + " ".join(files) + (f"（缺 {missing}）" if missing else "")))
    if missing:
        return out
    src = {n: p.read_text(encoding="utf-8") for n, p in files.items()}
    for n in CRUSH:
        t = src[n]
        out.append(("import net.minecraft" not in t and "org.valkyrienskies" not in t and "simibubi" not in t and "net.minecraftforge" not in t,
                    f"{n}：纯 Java（不引 MC / VS / Create / Forge）"))
    for n, t in src.items():
        body = _strip(t)
        top = len(re.findall(r"^(?:public\s+)?(?:final\s+)?(?:class|record|interface|enum)\s", body, re.M))
        nested = len(re.findall(r"\b(?:class|record|interface|enum)\s+\w+", body)) - top
        anon = re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body)
        out.append((top == 1 and nested == 0 and not anon, f"{n}：只有一个顶层类型、无嵌套 / 匿名类"))
    scan = _strip(src["TrackCrushScan"])
    out.append(("TrackCrushQueue.forShip(" in scan and ".offer(" in scan and "drain(" not in scan and "face.solid(" in scan
                and not re.search(r"getBlockState|setBlock|destroyBlock|Level\b|BlockPos|TrackCrushWorld", scan),
                "G2 物理线程 TrackCrushScan（履带接地 + G R2 车体正面）：只入队（forShip / offer），车体正面只读主线程快照，不取队列、不读写方块"))
    core = _strip(src["TrackCrush"]) + _strip(src["TrackHullShape"])
    out.append((not re.search(r"getBlockState|setBlock|destroyBlock|TrackCrushQueue", core),
                "G2 TrackCrush / TrackHullShape：纯算数（不碰方块、不碰队列）"))
    plan = _strip(src["TrackCrushPlan"])
    out.append(("TrackCrush.decide(" in plan and "w.block(" in plan and not re.search(r"setBlock|destroyBlock|getBlockState", plan),
                "G2 TrackCrushPlan（主线程安排）：方块事实只经 TrackCrushWorld 读、按 TrackCrush.decide 判，自己不拆（拆在 TrackCrushService）"))
    ind = (SRC / "vs2/VsWheelInducer.java").read_text(encoding="utf-8")
    m = re.search(r"private WheelVec\[\] wheelsAndCatapult\(.*?\n\t}\n", ind, re.S)
    body = m.group(0) if m else ""
    out.append(("if (r.contacts() > 0) TrackCrushScan.offer(shipId, state, specs, solver.lastContacts(), dt, now);" in body
                and "TrackHullFace hull = hullFace;" in body and ("if (hull != null) TrackCrushScan.offerHull(shipId, state, hull, dt, now);" in body
                     # GT-1 R2：装着巨型履带的车体正面按巨型档次判
                     or "if (hull != null) TrackCrushScan.offerHull(shipId, state, hull, dt, now, hasGiantTrack(specs));" in body)
                and "TrackCrushService" not in _strip(ind) and "destroyBlock" not in ind and ".drain()" not in ind
                and "TrackCrushLevel" not in ind and 'logOnce("trackCrush", e);' in body
                and "private transient volatile TrackHullFace hullFace;" in ind,
                "G2 VsWheelInducer（物理线程）求解后只调 TrackCrushScan.offer / offerHull 入队（快照 volatile）；出错记日志不连累车轮力；不拆方块、不取队列"))
    solver = (WHEEL / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    out.append(("lastContacts = contact;" in solver and "public WheelContact[] lastContacts()" in solver,
                "求解器把本步接地交给同线程的候选（lastContacts），只多一个赋值"))
    svc = src["TrackCrushService"]
    sbody = _strip(svc)
    out.append(("@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)" in svc and "TickEvent.ServerTickEvent" in svc
                and "event.phase != TickEvent.Phase.END" in svc and "q.drain()" in svc
                and "TrackCrushLevel view = new TrackCrushLevel(level)" in sbody and "TrackCrushPlan.plan(view, q, tick, list," in sbody
                and "plan.giantBreak(c) && view.structure(p, state)" in sbody and "level.destroyBlock(p, false) && breach" in sbody
                and "ind.hullShape()" in svc and "level.destroyBlock(p, false)" in svc,
                "G2 主线程 TrackCrushService：服务端 tick 末尾取队列 → TrackCrushPlan（墙段 / TrackCrush.decide）→ destroyBlock(p, false) 拆（不掉落、有粒子声音）"))
    out.append(("TrackCrushQueue.forget(q.shipId)" in svc and "ServerStoppingEvent" in svc and "ServerStoppedEvent" in svc
                and sbody.count("TrackCrushQueue.clearAll()") >= 2,
                "G2 船卸载（各维度都找不到已加载的船）清这艘的队列 / 冷却 / 待补速度；停服全清（车体快照挂在船的附件上，随船没）"))
    lvl = src["TrackCrushLevel"]
    out.append(("VsPhysics.isLiveLevel(l)" in svc and "getChunkNow(" in lvl and "VsPhysics.shipAt(level, p) != null" in lvl
                and "VsPhysics.applyDeltaV(ship" in svc and "VSGameUtils" not in svc + lvl and "applyInvariant" not in svc,
                "主线程：FakeLevel 先 isLiveLevel、只读已加载区块、船坞里的方块（本船 / 别的船）不拆、补速度走 VsPhysics.applyDeltaV"))
    out.append(("MiluStrikeOps.mayBreakAt(" in lvl and "StrikeZoneOps.protectsBlocks(" in lvl
                and 'ModList.get().isLoaded("createbigcannons") && !WeaponDestructionService.mayAlterSurface(level, p)' in lvl
                and "CampaignScars.noteBreak(" in svc,
                "破坏保护同项目破坏服务（米卢打击区 / 打击区 / 装了 CBC 才看它的禁止破坏）；战役节点记疤"))
    base = (WHEEL / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
    out.append(("ind.terrainEpoch() == terrainSeen" in base and "terrainSeen = ind.terrainEpoch();" in base
                and "public void touchTerrain()" in ind and "ind.touchTerrain();" in svc,
                "拆完本船车轮下一 tick 重采地形条带（静止也采），补速度等重采完的下一 tick 再给"))
    smp = src["TrackHullSampler"]
    out.append(("if (kind.isTrack()) TrackHullSampler.tick(level, ship, ind, forward, gameTime);" in base
                and "VsPhysics.isLiveLevel(level)" in smp and "ind.claimHullTick(gameTime)" in smp
                and "TrackHullFace.sample(shape, pose, new TrackCrushLevel(sl)" in smp and "ind.setHullFace(" in smp
                and "TrackHullShape.SCAN_MAX" in smp and "VsPhysics.localBounds(ship)" in smp,
                "G R2 主线程采样：履带方块实体每船每 tick 一次，船形按船坞外框扫（超 SCAN_MAX 不做）、前方世界格只读已加载区块，快照交物理线程"))
    return out


def run(jdk=None):
    """返回 [(ok, label)]：G2 静态检查 + Java 测试（G1 / 规则 / 候选 / 队列 / 仿真）。"""
    results = static_checks()
    if not all((WHEEL / f"{n}.java").is_file() for n in CRUSH):
        results.append((False, "TrackCrush 生产类不存在：G1 测试无法编译"))
        return results
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        results.append((False, "javac available for TrackCrush tests"))
        return results
    java = str(Path(javac).with_name("java" + suffix))
    sim = _load("tr_track_sim_for_crush", ROOT / "tools/ai/test_track_sim.py")
    pure = list(dict.fromkeys(list(sim.PURE) + CRUSH))
    with tempfile.TemporaryDirectory(prefix="radar-track-crush-") as folder:
        (Path(folder) / "TrackSimProbe.java").write_text(sim.SOURCE, encoding="utf-8")
        (Path(folder) / "CrushProbe.java").write_text(HARNESS, encoding="utf-8")
        cp = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", folder, *[str(WHEEL / f"{n}.java") for n in pure], *map(str, TREE_SOURCES),
                             str(Path(folder) / "TrackSimProbe.java"), str(Path(folder) / "CrushProbe.java")], capture_output=True, text=True)
        if cp.returncode != 0:
            results.append((False, "TrackCrush 测试编译失败：\n" + (cp.stdout + cp.stderr)[-3000:]))
            return results
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("TrackCrush*$*.class")]
        results.append((not nested, "TrackCrush* 编译后无嵌套类" + (f"：{nested}" if nested else "")))
        rr = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.CrushProbe"], capture_output=True, text=True)
    out = rr.stdout
    for line in out.splitlines():
        if line.startswith("C OK "):
            results.append((True, line[5:]))
        elif line.startswith("C FAIL "):
            results.append((False, line[7:]))
        elif line.startswith("M "):
            results.append((True, "（数据）" + line[2:]))
    if rr.returncode != 0 or "DONE" not in out:
        results.append((False, "CrushProbe 没跑完：\n" + (rr.stdout + rr.stderr)[-3000:]))
    return results


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    args = ap.parse_args()
    res = run(args.jdk or os.environ.get("JAVA_HOME"))
    for ok, label in res:
        print(("OK   " if ok else "FAIL ") + label)
    fails = [l for ok, l in res if not ok]
    print(f"track crush: {len(res) - len(fails)}/{len(res)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
