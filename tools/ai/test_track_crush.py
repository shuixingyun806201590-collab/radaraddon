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
CRUSH = ["TrackCrush", "TrackCrushBlock", "TrackCrushVerdict", "TrackCrushCandidate", "TrackCrushQueue", "TrackCrushScan"]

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
    && TrackCrush.restore(2.0, -9.0, 4.0) == 4.0 && TrackCrush.restore(0.0, 9.0, 4.0) == -4.0 && TrackCrush.restore(Double.NaN, 0, 4) == 0.0,
    "补速度：把朝墙速度变成 √(v² − 2C/m)（车已被硬接触刹停 / 弹回就还回去），夹在 ±撞墙速度");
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
  for (int i = 0; i < 40; i++) if (q.offer(cand(100 + i, 1.0))) okN++;
  check(okN == TrackCrush.QUEUE_MAX && q.dropped() == 40 - TrackCrush.QUEUE_MAX && q.offer(cand(100, 5.0)), "队列：上限 32 条（新格丢掉，已有的格还能更新）");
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

 // ---- 仿真：同 test_track_sim 台架 + 生产求解器；主线程这边按 TrackCrushService 同样的顺序用纯 Java 函数 ----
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
 }

 /**
  * 方块世界：地面顶 63（y ≤ 62 泥土 0.5）；墙 = z = WZ 那一排两格高石砖（63、64，硬度 1.5），只在两条履带正前方各一根（full = 整面墙）；
  * back = 1：墙后面（−z）贴一格泥土（y 63，下格双层）；2：墙两层厚（z = WZ − 1 同样两格高）。dirt = 墙是天然泥土（0.5）。
  * eCol = 每列碾掉耗的比能 J/kg（预期剩余速度用）。
  */
 static void sim(String name, WheelKind kind, double mass, int width, int cells, double v0, double yawDeg, int back, boolean dirt, boolean expectCrush,
   double eCol) {
  TrackCrushQueue.clearAll();
  boolean full = yawDeg != 0;
  Set<Integer> pillars = new HashSet<>();
  // 两条履带正前方各一根一格宽的石砖柱（车中线 x = 0；左排方块中心 0.5 − W/2、右排 W − 0.5 − W/2）
  pillars.add((int) Math.floor(0.5 - width / 2.0));
  pillars.add((int) Math.floor(width - 0.5 - width / 2.0));
  Set<Long> gone = new HashSet<>();
  java.util.function.IntPredicate isWallX = x -> full || pillars.contains(x);
  // solid(x, y, z)
  java.util.function.Function<int[], Boolean> solid = p -> {
   if (p[1] <= 62) return true;
   if (gone.contains(TrackCrush.key(p[0], p[1], p[2]))) return false;
   if (!isWallX.test(p[0])) return false;
   if (p[2] == WZ && (p[1] == 63 || p[1] == 64)) return true;
   return p[2] == WZ - 1 && (back == 2 && (p[1] == 63 || p[1] == 64) || back == 1 && p[1] == 63);
  };
  TrackSimProbe.Terrain terr = (x, z) -> {
   int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
   for (int y = 66; y >= 63; y--) if (solid.apply(new int[]{bx, y, bz})) return y + 1.0;
   return 63.0;
  };
  TrackSimProbe p = new TrackSimProbe(kind, mass, width, cells, terr, 0.0);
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
   TrackCrushScan.offer(ship, p.solved, p.specs, p.solver.lastContacts(), TrackSimProbe.DT, System.nanoTime());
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
   List<TrackCrushCandidate> list = TrackCrushQueue.forShip(ship).drain();
   if (list.isEmpty()) continue;
   if (firstTick < 0) firstTick = (int) tick;
   list.sort((x, y) -> Double.compare(TrackCrush.approach(y.vn(), y.velocity(), TrackCrush.axis(y.normal())), TrackCrush.approach(x.vn(), x.velocity(), TrackCrush.axis(x.normal()))));
   double spent = 0; boolean held = false; double[] first = null;
   for (TrackCrushCandidate c : list) {
    cand++;
    if (tick == firstTick) firstVn = Math.max(firstVn, c.vn());
    int[] d = TrackCrush.axis(c.normal());
    // 物理线程算的墙那一格：必须就是墙朝车那一层（z = WZ，y 63 / 64）
    boolean wasWall = c.z() == WZ && (c.y() == 63 || c.y() == 64) && isWallX.test(c.x());
    if (!wasWall) wrongCell++;
    double u = TrackCrush.approach(c.vn(), c.velocity(), d);
    if (!(u > TrackCrush.SPEED_MIN)) continue;
    // 主线程同 TrackCrushService.resolve：沿 d 从车那边找第一格有碰撞的
    int nf = TrackCrush.FACE_BACK + TrackCrush.FACE_AHEAD + 1;
    boolean[] has = new boolean[nf];
    for (int i = 0; i < nf; i++) has[i] = solid.apply(new int[]{c.x() + d[0] * (i - TrackCrush.FACE_BACK), c.y(), c.z() + d[1] * (i - TrackCrush.FACE_BACK)});
    boolean beforeSolid = solid.apply(new int[]{c.x() - d[0] * (TrackCrush.FACE_BACK + 1), c.y(), c.z() - d[1] * (TrackCrush.FACE_BACK + 1)});
    int fi = TrackCrush.firstFace(has, beforeSolid);
    if (fi < 0) continue;  // 已经拆掉了
    int fx = c.x() + d[0] * (fi - TrackCrush.FACE_BACK), fz = c.z() + d[1] * (fi - TrackCrush.FACE_BACK);
    if (fx != c.x() || fz != c.z()) wrongCell++;
    TrackCrushBlock[] col = new TrackCrushBlock[TrackCrush.COLUMN_MAX];
    for (int k = 0; k < col.length; k++) {
     int y = c.y() + k;
     if (k > 0 && !(y < 66)) break;  // 船顶
     int[] at = {fx, y, fz};
     boolean sol = solid.apply(at);
     // 同 TrackCrushService.thickness：沿 d 连续有碰撞的格数，量到 THICK_MAX + 1
     int thick = 0;
     for (int j = 0; j <= TrackCrush.THICK_MAX && solid.apply(new int[]{fx + d[0] * j, y, fz + d[1] * j}); j++) thick++;
     boolean soil = y <= 62 || dirt;
     col[k] = new TrackCrushBlock(true, false, !sol, false, false, sol, soil ? 0.5 : 1.5, thick, soil, false);
    }
    TrackCrushVerdict v = TrackCrush.decide(c.mass(), u, col);
    if (!v.crush()) { held = true; continue; }
    // 同 TrackCrushService.crush：这一行几层拆几层
    for (int k = 0; k < v.count(); k++) for (int j = 0; j < col[k].thick(); j++) gone.add(TrackCrush.key(fx + d[0] * j, c.y() + k, fz + d[1] * j));
    crushed++; spent += v.cost();
    if (crushTick < 0) crushTick = (int) tick;
    if (first == null) first = new double[]{d[0], d[1], c.point().x, c.point().y, c.point().z, 0, u, c.mass()};
   }
   if (first != null && !held) {
    first[5] = TrackCrush.remaining(first[6], first[7], spent);
    imp = first; impAt = tick;
   }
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
    files = {n: (WHEEL / f"{n}.java") for n in CRUSH + ["TrackCrushService"]}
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
    out.append(("TrackCrushQueue.forShip(" in scan and ".offer(" in scan and "drain(" not in scan
                and not re.search(r"getBlockState|setBlock|destroyBlock|Level\b|BlockPos", scan),
                "G2 物理线程 TrackCrushScan：只入队（forShip / offer），不取队列、不读写方块"))
    core = _strip(src["TrackCrush"])
    out.append((not re.search(r"getBlockState|setBlock|destroyBlock|TrackCrushQueue", core),
                "G2 TrackCrush：纯算数（候选 / 判定都不碰方块、不碰队列）"))
    ind = (SRC / "vs2/VsWheelInducer.java").read_text(encoding="utf-8")
    m = re.search(r"private WheelVec\[\] wheelsAndCatapult\(.*?\n\t}\n", ind, re.S)
    body = m.group(0) if m else ""
    out.append(("TrackCrushScan.offer(shipId, state, specs, solver.lastContacts(), dt, now);" in body and "if (r.contacts() > 0)" in body
                and "TrackCrushService" not in _strip(ind) and "destroyBlock" not in ind and ".drain()" not in ind
                and 'logOnce("trackCrush", e);' in body,
                "G2 VsWheelInducer（物理线程）求解后只调 TrackCrushScan.offer 入队；出错记日志不连累车轮力；不拆方块、不取队列"))
    solver = (WHEEL / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    out.append(("lastContacts = contact;" in solver and "public WheelContact[] lastContacts()" in solver,
                "求解器把本步接地交给同线程的候选（lastContacts），只多一个赋值"))
    svc = src["TrackCrushService"]
    sbody = _strip(svc)
    out.append(("@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)" in svc and "TickEvent.ServerTickEvent" in svc
                and "event.phase != TickEvent.Phase.END" in svc and "q.drain()" in svc and "TrackCrush.decide(" in svc
                and "level.destroyBlock(p, false)" in svc,
                "G2 主线程 TrackCrushService：服务端 tick 末尾取队列 → TrackCrush.decide 判定 → destroyBlock(p, false) 拆（不掉落、有粒子声音）"))
    out.append(("TrackCrushQueue.forget(q.shipId)" in svc and "ServerStoppingEvent" in svc and "ServerStoppedEvent" in svc
                and sbody.count("TrackCrushQueue.clearAll()") >= 2,
                "G2 船卸载（各维度都找不到已加载的船）清这艘的队列 / 冷却 / 待补速度；停服全清"))
    out.append(("VsPhysics.isLiveLevel(l)" in svc and "getChunkNow(" in svc and "VsPhysics.shipAt(level, p) != null" in svc
                and "VsPhysics.applyDeltaV(ship" in svc and "VSGameUtils" not in svc and "applyInvariant" not in svc,
                "主线程：FakeLevel 先 isLiveLevel、只读已加载区块、船上的方块不拆、补速度走 VsPhysics.applyDeltaV"))
    out.append(("MiluStrikeOps.mayBreakAt(" in svc and "StrikeZoneOps.protectsBlocks(" in svc
                and 'ModList.get().isLoaded("createbigcannons") && !WeaponDestructionService.mayAlterSurface(level, p)' in svc
                and "CampaignScars.noteBreak(" in svc,
                "破坏保护同项目破坏服务（米卢打击区 / 打击区 / 装了 CBC 才看它的禁止破坏）；战役节点记疤"))
    base = (WHEEL / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
    out.append(("ind.terrainEpoch() == terrainSeen" in base and "terrainSeen = ind.terrainEpoch();" in base
                and "public void touchTerrain()" in ind and "ind.touchTerrain();" in svc,
                "拆完本船车轮下一 tick 重采地形条带（静止也采），补速度等重采完的下一 tick 再给"))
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
        cp = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", folder, *[str(WHEEL / f"{n}.java") for n in pure],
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
