#!/usr/bin/env python3
"""GT-1 R3 巨型履带开过真实 MC 地形（含树）离线仿真（用户 11-16「你找 mc 里面的地形 包括树木 你模拟一下能不能运行」）。

地形：tools/ai/giant-terrain/*.bin.gz —— 原版 1.20.1 服务端（种子 8675309）真生成的世界里切出的 6 条路（森林 / 平原 / 针叶林 / 热带草原高原 /
风袭丘陵 / 草甸；32 格宽、96–144 格长，树、草、花、水、蜂巢都在），方块事实（碰撞箱、硬度、方块实体、天然地形标签）取自原版代码 / 数据
（tools/ai/giant-terrain/extract.py）。
车：同 test_track_giant_sim（两条标准摆法巨型履带 + 甲板，728 t；生产 WheelVehicleSolver / WheelGround / GiantShoe）。
- 车轮接地：同 WheelLevelProbe（从上往下第一块有碰撞箱的方块，树叶 / 原木也算），两侧各采 1.9 m；
- 车体方块碰撞（游戏里是 VS 整格碰撞）：进 VS 碰撞的格（GiantKind.noShipCollision；对照 = 全进）+ 甲板，各角点在方块里 = 往最近的空处推：
  往上 = 罚函数托着，横向 / 往下 = 刚性约束（冲量）；
- 碾压：生产 TrackCrushScan（履带接地 + 车体正面 TrackHullShape / TrackHullFace，巨型档）→ TrackCrushQueue → TrackCrushPlan（拆 + 补速度）；
- 开法：南头起步往北（−Z），起步那块当空地（树清掉），目标 5 m/s，司机只把车头摆正（偏航 PD）；每条路三条车道；卡住（10 s 走不到 1 m）/
  翻车（> 50°）/ 出路即停。
门（每条路，改后）：碾压补速度不把重心补过撞墙时的速度（R3 四参）；没有车道只被树叶 / 被树（原木、蜂巢）挡住（R3 / R4 推平 / 推倒）；
没有弹射（0.1 s 水平速率涨幅、竖直速度都 ≤ 4 m/s，R4）；停下来的车道前面是碾不动的方块或 ≥ 2.5 格的天然墙；翻车的车道车底下的地面陡过 30°
（超出履带抓地 / 稳定的真实地形，R4）。全局：R3 前三参补速度在森林复现越补越快（对照，树干不推倒）；改后总里程 ≥ 改前 3 倍。
改前（所有巨型格进 VS 碰撞、不推平）只报数对照。GT-1 R4：平原条带换成离出生点远的那片真平原（extract.py 文档串）。
GT-1 R5 玩家开法（route_*.bin.gz，同一片世界 96 格宽）：直线车道停下 / 翻车的地方（热带草原 14–18 格高的台地墙、针叶林斜切车道的 10–17 格断崖、
风袭丘陵立着的废弃传送门黑曜石门框 + 9 格石砖塔 + 岩浆池）任何车都直线过不去；玩家会看着地形绕开。规划：车身中心每 2 m 一排往北、每排横移
≤ 2 格，车身下天然地面斜面（去坑重拟）坡度 ≤ 25°（找不到放宽到 28 / 31°）、凸出 ≤ 2.25 格、没有巨型档碾不动的东西 / 岩浆、深水 ≤ 1 / 10；
司机盯前方 10 m 的路线点按偏差要偏航角速度、两侧履带差速去追（不加摆正车头的假力矩），起步前拉红石刹车。门：每片规划得出、开到头、离路线 ≤ 3 m、
无弹射、补速度不超；至少一片转过 20°。

用法：python tools/ai/test_track_giant_terrain.py [--jdk <JDK>] [--verbose]
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
TERRAIN = ROOT / "tools/ai/giant-terrain"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_track_sim  # noqa: E402
import test_track_crush  # noqa: E402

PURE = list(dict.fromkeys(list(test_track_sim.PURE) + ["GiantKind", "GiantShoe", "TrackFoliage"] + list(test_track_crush.CRUSH)))
STRIPS = ["forest", "plains", "taiga", "savanna", "windswept_hills", "meadow"]
# GT-1 R5 玩家开法：同一片世界切 96 格宽的图（extract.py box 模式；森林 112 长对齐原条带，其余 144），按地形图规划路线、两侧履带差速跟线
ROUTES = ["route_" + s for s in STRIPS]

SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

public class GiantTerrainProbe {
 static final double DT = 1.0 / 60.0, BY = 64.0;
 static final int ROADS = 5, GAP = 4, W = 2 * GiantKind.WIDTH + GAP;
 static final WheelKind K = WheelKind.TRACK_GIANT;
 static final GiantKind[] KINDS = new GiantKind[2 + 2 * ROADS];
 static final int[] ALONG = new int[KINDS.length], Y = new int[KINDS.length];
 static final int LEN;
 static {
  int n = 0;
  KINDS[n] = GiantKind.IDLER; ALONG[n] = 0; Y[n++] = 1;
  for (int i = 0; i < ROADS; i++) { KINDS[n] = GiantKind.ROAD; ALONG[n] = 3 + 2 * i; Y[n++] = 0; }
  KINDS[n] = GiantKind.SPROCKET; ALONG[n] = 3 + 2 * ROADS; Y[n++] = 1;
  for (int i = 0; i < ROADS; i++) { KINDS[n] = GiantKind.SUSP; ALONG[n] = 3 + 2 * i; Y[n++] = 2; }
  LEN = 3 + 2 * ROADS + 3;
 }

 /** 真实地形体素 + 方块事实；拆掉的格记在 gone。碾压要的 TrackCrushWorld 与车轮探针同一份。 */
 static final class Terrain implements TrackCrushWorld {
  final int ox, oy, oz, nx, ny, nz;
  final byte[] vox;
  final int[] flags;
  final double[] hard, top;
  final String[] names;
  final Set<Long> gone = new HashSet<>();
  /** 对照（ratchet，R3 前）：树干不当树（TrackFoliage 不推倒，照碾压规则碾——三参补速度的棘轮靠碾树复现）。 */
  boolean noTrees;
  Terrain(String path) throws IOException {
   try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(path))))) {
    byte[] magic = new byte[4]; in.readFully(magic);
    if (!new String(magic, "US-ASCII").equals("GTR1")) throw new IOException("bad terrain file " + path);
    ox = in.readInt(); oy = in.readInt(); oz = in.readInt(); nx = in.readInt(); ny = in.readInt(); nz = in.readInt();
    int n = in.readInt();
    flags = new int[n]; hard = new double[n]; top = new double[n]; names = new String[n];
    for (int i = 0; i < n; i++) { names[i] = in.readUTF(); flags[i] = in.readUnsignedByte(); hard[i] = in.readFloat(); top[i] = in.readFloat(); }
    vox = new byte[nx * ny * nz]; in.readFully(vox);
   }
  }
  boolean inside(int x, int z) { return x >= ox && x < ox + nx && z >= oz && z < oz + nz; }
  /** 调色板下标；−2 = 体素块以下（实心地层）、−3 = 以上（空气）、−1 = 路外。 */
  int idx(int x, int y, int z) {
   if (!inside(x, z)) return -1;
   if (y < oy) return -2;
   if (y >= oy + ny) return -3;
   return vox[((y - oy) * nz + (z - oz)) * nx + (x - ox)] & 0xFF;
  }
  String name(int x, int y, int z) {
   if (gone.contains(TrackCrush.key(x, y, z))) return "(crushed)";
   int i = idx(x, y, z);
   return i == -2 ? "minecraft:stone" : i < 0 ? "minecraft:air" : names[i];
  }
  public boolean loaded(int x, int y, int z) { return inside(x, z); }
  public boolean solid(int x, int y, int z) {
   int i = idx(x, y, z);
   if (i == -2) return true;
   if (i < 0) return false;
   return (flags[i] & 2) != 0 && !gone.contains(TrackCrush.key(x, y, z));
  }
  public double top(int x, int y, int z) {
   if (!solid(x, y, z)) return 0.0;
   int i = idx(x, y, z);
   return i == -2 ? 1.0 : top[i];
  }
  public TrackCrushBlock block(int x, int y, int z, int thick) {
   if (!loaded(x, y, z)) return new TrackCrushBlock(false, false, false, false, false, false, -1.0, TrackCrush.THICK_MAX + 1, false, true);
   int i = idx(x, y, z);
   if (gone.contains(TrackCrush.key(x, y, z)) || i == -3) return new TrackCrushBlock(true, false, true, false, false, false, 0.0, thick, false, false);
   if (i == -2) return new TrackCrushBlock(true, false, false, false, false, true, 1.5, thick, true, false);
   int f = flags[i];
   return new TrackCrushBlock(true, false, (f & 1) != 0, (f & 4) != 0, (f & 8) != 0, (f & 2) != 0, hard[i], thick, (f & 16) != 0, false, !noTrees && log(names[i]));
  }
  /** TrackCrushBlock.tree：原版 #minecraft:logs（原木 / 木头 / 去皮 / 菌柄 / 菌核；不含蘑菇柄）+ 天然蜂巢（同 TrackCrushLevel）。 */
  static boolean log(String n) { return (n.contains("_log") || n.contains("_wood") || n.contains("_stem") || n.contains("_hyphae")) && !n.contains("mushroom_stem") || n.startsWith("minecraft:bee_nest"); }
  /** 同 WheelLevelProbe.top：从 yTop 往下第一块有碰撞箱的方块的碰撞箱顶。 */
  double probe(double x, double z, double yTop, double yBottom) {
   int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
   if (!inside(bx, bz)) return Double.NaN;
   for (int y = (int) Math.floor(yTop); y >= (int) Math.floor(yBottom); y--) if (solid(bx, y, bz)) return y + top(bx, y, bz);
   return Double.NaN;
  }
  boolean inSolid(double x, double y, double z) {
   int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
   return solid(bx, by, bz) && y < by + top(bx, by, bz);
  }
  /** 这一列最高的碰撞箱顶（从体素块顶往下）。 */
  double surface(int x, int z) {
   for (int y = oy + ny; y >= oy - 2; y--) if (solid(x, y, z)) return y + top(x, y, z);
   return oy;
  }
  static boolean tree(String n) { return n.contains("_log") || n.contains("_wood") || n.contains("leaves") || n.contains("stem") || n.contains("bee_nest"); }
  /** 这一列的地面（跳过树：原木 / 树叶 / 蜂巢）。 */
  double ground(int x, int z) {
   for (int y = oy + ny; y >= oy - 2; y--) if (solid(x, y, z) && !tree(name(x, y, z))) return y + top(x, y, z);
   return oy;
  }
 }

 final boolean oldCollision;
 final Terrain terrain;
 final double mass, ix, iy, iz;
 final WheelVec comShip;
 WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
 double qx = 0, qy = 0, qz = 0, qw = 1;
 final WheelVec[] anchors = new WheelVec[2 * ROADS];
 final GiantShoe[] shoes = new GiantShoe[2 * ROADS];
 final WheelSpec[] specs = new WheelSpec[2 * ROADS];
 final WheelVec[] hullPts, deckPts, topPts;
 final TrackHullShape shape;
 final WheelVehicleSolver solver = new WheelVehicleSolver();
 final long ship;
 long step = 0;
 double rpm = 0, accel = 6.0, headHold = 0.0;
 TrackHullFace face;
 double[] imp; long impAt = -1;
 int crushed = 0, crushLog = 0, crushLeaf = 0, crushTerrain = 0, crushOther = 0, foliage = 0;
 /** 推平软方块（TrackFoliage）：改后开，改前（对照）关。 */
 boolean foliageOn;
 /** 对照：R3 前的三参补速度。 */
 boolean ratchet;
 /** GT-1 R5 玩家开法：按地形图规划好的路线（车身中心每 ROW m 一排、从南往北；pathX = 每排中心世界 x，pathZ0 = 第一排中心世界 z），
  *  两侧履带差速跟线（司机不再给车身加摆正车头的假力矩 / 偏航阻尼：转向全靠生产求解器里两侧履带的速度差）。 */
 boolean route;
 double[] pathX;
 double pathZ0, steerDv = 0, vCmd = 0, turnMax = 0, xtrack = 0;
 static final double ROW = 2.0, LOOK = 10.0;
 /** 补完重心速度最多比撞墙时的朝墙速度快多少 m/s（R3：≤ 0）。 */
 double restoreOver = -1e9;
 double wallTime = 0, minDeck = 99;
 /** 卡住时车头前面碾不动的非天然方块数（巨型档不合格：黑曜石、铁栏杆、方块实体……）。 */
 int hard = 0;

 GiantTerrainProbe(boolean oldCollision, Terrain terrain, long ship) {
  this.oldCollision = oldCollision; this.terrain = terrain; this.ship = ship;
  double m = 0;
  for (GiantKind k : KINDS) m += k.parts() * k.massPerBlock;
  m *= 2;
  mass = m + W * LEN * 1000.0;
  double h = 4.0, l = LEN, w = W;
  ix = mass / 12 * (h * h + l * l); iy = mass / 12 * (w * w + l * l); iz = mass / 12 * (w * w + h * h);
  comShip = new WheelVec(W / 2.0, BY + 2.0, LEN / 2.0);
  int r = 0;
  List<Integer> blocks = new ArrayList<>();
  Set<String> seen = new HashSet<>();
  List<WheelVec> pts = new ArrayList<>();
  for (int side = 0; side < 2; side++) {
   int x0 = side == 0 ? 0 : W - GiantKind.WIDTH;
   for (int i = 0; i < KINDS.length; i++) {
    GiantKind k = KINDS[i];
    if (k == GiantKind.ROAD) {
     anchors[r] = new WheelVec(x0 + GiantKind.WIDTH / 2.0, BY + Y[i] + K.anchorY, ALONG[i] + GiantKind.ROAD.along / 2.0);
     shoes[r] = GiantShoe.of(KINDS, ALONG, Y, new boolean[KINDS.length], i, K);
     r++;
    }
    for (int p = 0; p < k.parts(); p++) {
     int cx = x0 + k.c(p), cy = (int) BY + Y[i] + k.b(p), cz = ALONG[i] + k.a(p);
     blocks.add(cx); blocks.add(cy); blocks.add(cz);   // 碾压用的车形 = 原版有碰撞箱的格（巨型部件格都算，同 TrackHullSampler）
     if (!oldCollision && k.noShipCollision(p)) continue;
     corners(cx, cy, cz, seen, pts);
    }
   }
  }
  List<WheelVec> deck = new ArrayList<>(), tops = new ArrayList<>();
  for (int x = 0; x < W; x++) for (int z = 0; z < LEN; z++) {
   blocks.add(x); blocks.add((int) BY + 3); blocks.add(z);
   corners(x, (int) BY + 3, z, seen, pts);
  }
  for (int x = 0; x <= W; x++) for (int z = 0; z <= LEN; z++) { deck.add(new WheelVec(x, BY + 3, z)); tops.add(new WheelVec(x, BY + 4, z)); }
  hullPts = pts.toArray(new WheelVec[0]);
  deckPts = deck.toArray(new WheelVec[0]);
  topPts = tops.toArray(new WheelVec[0]);
  int[] b = new int[blocks.size()];
  for (int i = 0; i < b.length; i++) b[i] = blocks.get(i);
  shape = TrackHullShape.of(b, 0, -1, new int[]{0, (int) BY, 0, W - 1, (int) BY + 3, LEN - 1}, 0);
  pos = WheelVec.ZERO;
 }

 static void corners(int cx, int cy, int cz, Set<String> seen, List<WheelVec> pts) {
  // 角点往格里收 2 cm：正好在格边上的点按 floor 会算到隔壁格（隔壁是山坡时一开始就"陷"在里面）
  for (int dx = 0; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = 0; dz <= 1; dz++) {
   String key = cx + "," + cy + "," + cz + "," + dx + dy + dz;
   if (seen.add(key)) pts.add(new WheelVec(cx + dx + (dx == 0 ? 0.02 : -0.02), cy + dy + (dy == 0 ? 0.02 : -0.02), cz + dz + (dz == 0 ? 0.02 : -0.02)));
  }
 }

 WheelFrame rot() { return WheelFrame.fromQuaternion(qx, qy, qz, qw); }
 WheelVec invI(WheelFrame m, WheelVec x) { WheelVec l = m.unapply(x); return m.apply(new WheelVec(l.x / ix, l.y / iy, l.z / iz)); }
 WheelBodyState state() { return new WheelBodyState(pos, comShip, rot(), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz}); }
 long nanos() { return Math.round(step * DT * 1e9); }
 WheelVec fwdW() { return rot().apply(new WheelVec(0, 0, -1)); }
 double speed() { return vel.dot(fwdW()); }
 double yaw() { WheelVec f = fwdW(); return Math.atan2(f.x, -f.z); }
 double rollDeg() { WheelVec r = rot().apply(new WheelVec(1, 0, 0)); return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, r.y)))); }
 double pitchDeg() { WheelVec f = fwdW(); return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, f.y)))); }
 double rpmFor(double v) { return -v / K.speedPerRpm; }
 double driveSpeed() { return WheelTuning.driveSpeed(K, rpm * CarTireMount.driveSign(new WheelVec(1, 0, 0), new WheelVec(0, 0, -1))); }
 WheelCommand cmd() { return new WheelCommand(0, 0, 1, driveSpeed(), accel, 0.0, Double.NaN, 0); }
 /** GT-1 R5：玩家开法两侧履带各给一个目标地速（左 = 前 ROADS 只：车头朝 −z 时 +x 是右）；直线车道照旧一个转速。
  *  起步前（rpm = 0）拉着红石刹车停在坡上（0 RPM 在生产里是自由滚动，驻车靠刹车）。 */
 WheelCommand cmd(int i) {
  if (!route) return cmd();
  if (rpm == 0) return new WheelCommand(1, 0, 1, Double.NaN, 0, 0.0, Double.NaN, 0);
  return new WheelCommand(0, 0, 1, vCmd + (i < ROADS ? steerDv : -steerDv), accel, 0.0, Double.NaN, 0);
 }

 /** 路线上世界 z 处的中心 x（排间线性插值，两头按端点）。 */
 double pathAt(double z) {
  double r = (pathZ0 - z) / ROW;
  if (r <= 0) return pathX[0];
  if (r >= pathX.length - 1) return pathX[pathX.length - 1];
  int i = (int) Math.floor(r);
  double f = r - i;
  return pathX[i] * (1 - f) + pathX[i + 1] * f;
 }

 /** 玩家：盯着车身中心前 LOOK m 的路线点，按偏差要一个偏航角速度（≤ 0.3 rad/s），两侧履带差速去追；偏得多 / 车头朝下的陡坡就慢下来。 */
 void steer() {
  WheelVec c = world(W / 2.0, BY, LEN / 2.0);
  double tz = c.z - LOOK, want = Math.atan2(pathAt(tz) - c.x, LOOK), e = want - yaw();
  while (e > Math.PI) e -= 2 * Math.PI;
  while (e < -Math.PI) e += 2 * Math.PI;
  double rate = -omega.y;   // 偏航角速度（右转为正，同 yaw()）
  double rd = Math.max(-0.3, Math.min(0.3, 1.2 * e));
  steerDv = Math.max(-2.5, Math.min(2.5, 4.0 * rd + 6.0 * (rd - rate)));
  double v = 5.0 * Math.max(0.4, 1.0 - Math.abs(e) / 0.8);
  if (pitchDeg() < -15) v = Math.min(v, 3.0);
  vCmd = v;
  turnMax = Math.max(turnMax, Math.abs(yaw()));
  xtrack = Math.max(xtrack, Math.abs(c.x - pathAt(c.z)));
 }

 /**
  * GT-1 R5 路线规划（像玩家选路）：车身中心每 ROW m 一排、往北，每排横移 ≤ 2 格（偏航 ≤ 45°），起步排可在南头 40 m 内挑。
  * 能走 = 车身（含转过一点角度，18 × 20 格）下面天然地面的斜面（去掉坑重拟）坡度 ≤ maxDeg、凸出斜面 ≤ 2.25 格（越障高度；坑跨得过去），
  * 没有巨型档碾不动的非天然方块（树 / 软方块不算：推平推倒）、不进岩浆、深过 1 格的水不到车底的 1 / 10（小水坑跨得过去）；代价 = 距离 + 坡度 + 起伏 + 横移 + 晚起步。
  * 返回 {第一排中心世界 z, 每排中心世界 x...}；找不到 = null。
  */
 static double[] plan(Terrain t, double maxDeg) {
  final int nx = t.nx, nz = t.nz, HW = 9, HL = 10;
  double[] top = new double[nx * nz];
  boolean[] bad = new boolean[nx * nz], wet = new boolean[nx * nz];
  for (int x = 0; x < nx; x++) for (int z = 0; z < nz; z++) {
   int wx = t.ox + x, wz = t.oz + z, water = 0;
   double g = t.oy;
   boolean ob = false;
   for (int y = t.oy + t.ny - 1; y >= t.oy - 1; y--) {
    TrackCrushBlock b = t.block(wx, y, wz, 1);
    String n = t.name(wx, y, wz);
    if (b.fluid()) { if (n.contains("lava")) ob = true; water++; }
    if (!b.solid()) continue;
    if (b.terrain()) { g = y + t.top(wx, y, wz); break; }
    if (Terrain.tree(n) || TrackFoliage.soft(b)) continue;
    if (!TrackCrush.eligible(b, TrackCrushTier.GIANT)) ob = true;
   }
   top[z * nx + x] = g;
   bad[z * nx + x] = ob;
   wet[z * nx + x] = water >= 2;
  }
  double tan = Math.tan(Math.toRadians(maxDeg)), INF = 1e18;
  double[] cost = new double[nx * nz];
  Arrays.fill(cost, INF);
  for (int cx = HW; cx < nx - HW; cx++) for (int cz = HL; cz < nz - HL; cz++) {
   int n = 0, wn = 0;
   boolean ok = true;
   for (int x = cx - HW; x < cx + HW && ok; x++) for (int z = cz - HL; z < cz + HL; z++) {
    if (bad[z * nx + x]) { ok = false; break; }
    if (wet[z * nx + x]) wn++;
    n++;
   }
   if (!ok || wn > n / 10) continue;
   // 履带搁在高处：斜面按最小二乘拟合，再去掉低于斜面 1 格以上的坑（和水面）重拟两次；坡度 = 斜面，越障 = 凸出斜面多少
   double a0 = 0, b0 = 0, c0 = 0, dev = 0;
   for (int it = 0; it < 3; it++) {
    double s1 = 0, sx = 0, sz = 0, sg = 0, sxx = 0, szz = 0, sxz = 0, sxg = 0, szg = 0;
    for (int x = cx - HW; x < cx + HW; x++) for (int z = cz - HL; z < cz + HL; z++) {
     double lx = x + 0.5 - cx, lz = z + 0.5 - cz, g = top[z * nx + x];
     if (wet[z * nx + x] || it > 0 && g < a0 + b0 * lx + c0 * lz - 1.0) continue;
     s1++; sx += lx; sz += lz; sg += g; sxx += lx * lx; szz += lz * lz; sxz += lx * lz; sxg += lx * g; szg += lz * g;
    }
    // 3 × 3 正规方程（克拉默）：[s1 sx sz; sx sxx sxz; sz sxz szz] · (a b c) = (sg sxg szg)
    double det = s1 * (sxx * szz - sxz * sxz) - sx * (sx * szz - sxz * sz) + sz * (sx * sxz - sxx * sz);
    if (Math.abs(det) < 1e-9) break;
    a0 = (sg * (sxx * szz - sxz * sxz) - sx * (sxg * szz - sxz * szg) + sz * (sxg * sxz - sxx * szg)) / det;
    b0 = (s1 * (sxg * szz - szg * sxz) - sg * (sx * szz - sxz * sz) + sz * (sx * szg - sxg * sz)) / det;
    c0 = (s1 * (sxx * szg - sxz * sxg) - sx * (sx * szg - sxg * sz) + sg * (sx * sxz - sxx * sz)) / det;
   }
   for (int x = cx - HW; x < cx + HW; x++) for (int z = cz - HL; z < cz + HL; z++)
    if (!wet[z * nx + x]) dev = Math.max(dev, top[z * nx + x] - (a0 + b0 * (x + 0.5 - cx) + c0 * (z + 0.5 - cz)));
   double sl = Math.hypot(b0, c0);
   if (sl > tan || dev > 2.25) continue;
   cost[cz * nx + cx] = 1.0 + 6.0 * sl * sl + 0.3 * dev;
  }
  // 排：中心 z（格内坐标）从南头 nz − 1 − HL 往北每 ROW 一排，到车头过终点线（车头 = 中心 − LEN / 2 < 3）
  int rows = 0;
  while (nz - 1 - HL - (int) ROW * rows > LEN / 2 + 2 && nz - 1 - HL - (int) ROW * rows >= HL) rows++;
  double[][] d = new double[rows][nx];
  int[][] from = new int[rows][nx];
  for (int r = 0; r < rows; r++) {
   int cz = nz - 1 - HL - (int) ROW * r;
   for (int x = 0; x < nx; x++) {
    d[r][x] = INF; from[r][x] = -1;
    double c = cost[cz * nx + x];
    if (c >= INF) continue;
    if (r < 20) d[r][x] = c + 5.0 * r;   // 南头 40 m 内都可以起步（晚起步罚）
    if (r > 0) for (int dx = -2; dx <= 2; dx++) {
     int px = x - dx;
     if (px < 0 || px >= nx || d[r - 1][px] >= INF) continue;
     double v = d[r - 1][px] + c + 0.5 * dx * dx;
     if (v < d[r][x]) { d[r][x] = v; from[r][x] = px; }
    }
   }
  }
  int bx = -1;
  for (int x = 0; x < nx; x++) if (d[rows - 1][x] < INF && (bx < 0 || d[rows - 1][x] < d[rows - 1][bx])) bx = x;
  if (bx < 0) return null;
  int[] xs = new int[rows];
  int r0 = rows - 1;
  for (int r = rows - 1, x = bx; ; r--) { xs[r] = x; r0 = r; if (from[r][x] < 0) break; x = from[r][x]; }
  double[] out = new double[1 + rows - r0];
  out[0] = t.oz + (nz - 1 - HL - (int) ROW * r0) + 0.5;
  for (int r = r0; r < rows; r++) {
   double sum = 0; int k = 0;
   for (int j = Math.max(r0, r - 2); j <= Math.min(rows - 1, r + 2); j++) { sum += xs[j]; k++; }
   out[1 + r - r0] = t.ox + sum / k + 0.5;
  }
  return out;
 }
 WheelVec world(double x, double y, double z) { return state().toWorld(new WheelVec(x, y, z)); }

 /** 车底下（世界 x = laneX ± W/2、z = zFront .. zFront + LEN）地面的最小二乘斜面 g = a + b·x + c·z（局部坐标）：{a, b, c, 最大偏差}。 */
 static double[] plane(Terrain t, double laneX, double zFront) {
  double sx = 0, sz = 0, sg = 0, sxx = 0, szz = 0, sxz = 0, sxg = 0, szg = 0; int n = 0;
  for (int x = 0; x < W; x++) for (int z = 0; z < LEN; z++) {
   double g = t.ground((int) Math.floor(laneX - W / 2.0 + x + 0.5), (int) Math.floor(zFront + z + 0.5));
   double lx = x + 0.5 - W / 2.0, lz = z + 0.5 - LEN / 2.0;
   sx += lx; sz += lz; sg += g; sxx += lx * lx; szz += lz * lz; sxz += lx * lz; sxg += lx * g; szg += lz * g; n++;
  }
  // 局部坐标对称（Σx = Σz = Σxz = 0）：解耦
  double a0 = sg / n, b0 = sxg / sxx, c0 = szg / szz, dev = 0;
  for (int x = 0; x < W; x++) for (int z = 0; z < LEN; z++) {
   double g = t.ground((int) Math.floor(laneX - W / 2.0 + x + 0.5), (int) Math.floor(zFront + z + 0.5));
   dev = Math.max(dev, Math.abs(g - (a0 + b0 * (x + 0.5 - W / 2.0) + c0 * (z + 0.5 - LEN / 2.0))));
  }
  return new double[]{a0, b0, c0, dev};
 }

 /** 放到路上：车头在世界 z = zFront、车宽中线在 x = laneX，车身按脚下地面的斜面摆好俯仰 / 侧倾，负重轮底刚好着地。 */
 void place(double laneX, double zFront) {
  // 起步那块（车身 + 四周 1 格）当空地：树清掉（玩家在空地上造的车）
  for (int x = -1; x <= W; x++) for (int z = -1; z <= LEN; z++) {
   int wx = (int) Math.floor(laneX - W / 2.0 + x + 0.5), wz = (int) Math.floor(zFront + z + 0.5);
   for (int y = terrain.oy; y < terrain.oy + terrain.ny; y++) if (Terrain.tree(terrain.name(wx, y, wz))) terrain.gone.add(TrackCrush.key(wx, y, wz));
  }
  double[] pl = plane(terrain, laneX, zFront);
  double pitch = Math.atan(-pl[2]), roll = Math.atan(pl[1]);
  // q = q俯仰（绕 x）· q侧倾（绕 z）
  double cp = Math.cos(pitch / 2), sp = Math.sin(pitch / 2), cr = Math.cos(roll / 2), sr = Math.sin(roll / 2);
  qw = cp * cr; qx = sp * cr; qy = sp * sr; qz = cp * sr;
  pos = new WheelVec(laneX - W / 2.0 + comShip.x, pl[0] + (comShip.y - BY), zFront + comShip.z);
  for (int it = 0; it < 4; it++) {
   double d = 1e9;
   for (int x = 0; x < W; x++) for (int z = 0; z < LEN; z++) {
    WheelVec q = world(x + 0.5, BY, z + 0.5);
    d = Math.min(d, q.y - terrain.ground((int) Math.floor(q.x), (int) Math.floor(q.z)));
   }
   pos = pos.add(new WheelVec(0, 0.05 - d, 0));
  }
  refresh();
 }

 void refresh() {
  WheelBodyState b = state();
  WheelVec fwd = fwdW();
  for (int i = 0; i < specs.length; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   double along = b.pointVelocity(a).dot(fwd);
   GiantShoe s = shoes[i];
   WheelGround g = WheelGround.sample(terrain::probe, a, fwd, along, s.reach, K.travel, nanos(), along >= 0 ? s.climbFwd : s.climbBack, K.isTrack(), 1.9);
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), K, s.shoe == null ? g : g.withShoe(s.shoe, s.caps), cmd(i), nanos());
  }
 }

 void tick() {
  if (route && rpm != 0) steer();
  if (step % 3 == 0) {
   long tick = step / 3;
   refresh();
   crushTick(tick);
  }
  WheelBodyState b = state();
  for (int i = 0; i < specs.length; i++) specs[i] = specs[i].withCmd(cmd(i));
  WheelStepResult r = solver.step(b, specs, DT, nanos());
  // 物理线程：履带接地 / 车体正面的碾压候选（同 VsWheelInducer：本步接地 + 主线程上一 tick 采的车体正面，巨型档）
  TrackCrushScan.offer(ship, b, specs, solver.lastContacts(), DT, nanos());
  if (face != null) TrackCrushScan.offerHull(ship, b, face, DT, nanos(), true);
  WheelVec contactF = r.force(), t = r.torque();
  double kh = mass * WheelTuning.G / (0.003 * hullPts.length), mh = mass / hullPts.length, ch = 1.5 * Math.sqrt(kh * mh);
  List<double[]> walls = new ArrayList<>();
  for (WheelVec hp : hullPts) {
   WheelVec p = b.toWorld(hp);
   if (!terrain.inSolid(p.x, p.y, p.z)) continue;
   int bx = (int) Math.floor(p.x), by = (int) Math.floor(p.y), bz = (int) Math.floor(p.z);
   // 往最近的空处推：上（踩着）、下（顶着头上的）、±x、±z（墙）
   int yy = by;
   while (yy - by < 6 && terrain.solid(bx, yy + 1, bz)) yy++;
   double dUp = yy + terrain.top(bx, yy, bz) - p.y;
   double dDown = terrain.solid(bx, by - 1, bz) ? 99 : p.y - by;
   double dPx = esc(bx, by, bz, 1, 0, (bx + 1) - p.x), dNx = esc(bx, by, bz, -1, 0, p.x - bx);
   double dPz = esc(bx, by, bz, 0, 1, (bz + 1) - p.z), dNz = esc(bx, by, bz, 0, -1, p.z - bz);
   double best = Math.min(Math.min(dUp, dDown), Math.min(Math.min(dPx, dNx), Math.min(dPz, dNz)));
   if (best == dUp) {
    WheelVec pv = b.pointVelocity(p);
    double fn = Math.max(0, kh * dUp - ch * pv.y);
    WheelVec vt = new WheelVec(pv.x, 0, pv.z);
    double vtl = vt.length();
    WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
    WheelVec hf = new WheelVec(0, fn, 0).add(ft);
    contactF = contactF.add(hf);
    t = t.add(p.sub(pos).cross(hf));
   } else {
    double nx = best == dPx ? 1 : best == dNx ? -1 : 0, nz = best == dPz ? 1 : best == dNz ? -1 : 0, ny = best == dDown ? -1 : 0;
    walls.add(new double[]{p.x, p.y, p.z, nx, ny, nz, best});
   }
  }
  if (!walls.isEmpty()) wallTime += DT;
  if (!route) {   // 直线车道：司机把车头摆正（偏航 PD）；玩家开法（R5）不加，转向全靠履带差速
   t = t.add(new WheelVec(0, -4.0 * iy * omega.y, 0));
   double e = yaw() - headHold;
   if (e > Math.PI) e -= 2 * Math.PI;
   if (e < -Math.PI) e += 2 * Math.PI;
   t = t.add(new WheelVec(0, iy * (8.0 * e - 3.0 * omega.y), 0));
  }
  WheelVec total = contactF.add(new WheelVec(0, -mass * WheelTuning.G, 0));
  WheelFrame m = rot();
  WheelVec wb = m.unapply(omega);
  WheelVec lb = new WheelVec(ix * wb.x, iy * wb.y, iz * wb.z);
  WheelVec tb = m.unapply(t).sub(wb.cross(lb));
  omega = omega.add(m.apply(new WheelVec(tb.x / ix, tb.y / iy, tb.z / iz)).mul(DT));
  vel = vel.add(total.mul(DT / mass));
  double[] acc = new double[walls.size()];
  for (int it = 0; it < 8; it++) for (int c = 0; c < walls.size(); c++) {
   double[] w = walls.get(c);
   WheelVec n = new WheelVec(w[3], w[4], w[5]), rr = new WheelVec(w[0], w[1], w[2]).sub(pos);
   double vn = vel.add(omega.cross(rr)).dot(n);
   double k = 1 / mass + invI(m, rr.cross(n)).cross(rr).dot(n);
   // 推出速度封顶 0.5 m/s（穿深大时 20 % / 步会给出十几 m/s，把车弹飞）
   double j = (Math.min(0.5, 0.2 * Math.max(0, w[6] - 0.005) / DT) - vn) / k, old = acc[c];
   acc[c] = Math.max(0, old + j);
   j = acc[c] - old;
   vel = vel.add(n.mul(j / mass));
   omega = omega.add(invI(m, rr.cross(n.mul(j))));
  }
  pos = pos.add(vel.mul(DT));
  double ox = omega.x, oy = omega.y, oz = omega.z;
  double nx = qx + 0.5 * DT * (ox * qw + oy * qz - oz * qy);
  double ny = qy + 0.5 * DT * (oy * qw + oz * qx - ox * qz);
  double nz = qz + 0.5 * DT * (oz * qw + ox * qy - oy * qx);
  double nw = qw + 0.5 * DT * (-ox * qx - oy * qy - oz * qz);
  double nl = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
  qx = nx / nl; qy = ny / nl; qz = nz / nl; qw = nw / nl;
  step++;
  WheelBodyState s2 = state();
  for (WheelVec d : deckPts) {
   WheelVec p = s2.toWorld(d);
   double g = terrain.probe(p.x, p.z, p.y, p.y - 8);
   if (Double.isFinite(g)) minDeck = Math.min(minDeck, p.y - g);
  }
 }

 /** 沿 (dx, dz) 出这一格要多远：隔壁空 = d，再隔一格空 = d + 1，否则当推不出去。 */
 double esc(int bx, int by, int bz, int dx, int dz, double d) {
  if (!terrain.solid(bx + dx, by, bz + dz)) return d;
  if (!terrain.solid(bx + 2 * dx, by, bz + 2 * dz)) return d + 1;
  return 99;
 }

 /** 主线程一 tick（同 TrackCrushService）：补上一 tick 拆完的速度 → 采车体正面 → 取候选出拆除方案 → 拆。 */
 void crushTick(long tick) {
  if (imp != null && tick > impAt) {
   WheelBodyState st = state();
   WheelVec pv = st.pointVelocity(new WheelVec(imp[2], imp[3], imp[4]));
   double before = pv.x * imp[0] + pv.z * imp[1];
   // 同 TrackCrushService.restore：重心速度一起给（补速度不把整车推过 target）；ratchet = 对照：R3 前的三参（按接触点补整车平动）
   double com = vel.x * imp[0] + vel.z * imp[1];
   double dv = ratchet ? TrackCrush.restore(imp[5], before, imp[6]) : TrackCrush.restore(imp[5], before, imp[6], com);
   vel = vel.add(new WheelVec(imp[0] * dv, 0, imp[1] * dv));
   if (dv > 0) restoreOver = Math.max(restoreOver, com + dv - imp[6]);   // 往前补的那几次：补完重心速度比撞墙时的朝墙速度还快多少
   imp = null;
  }
  WheelBodyState pose = state();
  face = TrackHullFace.sample(shape, pose, terrain, nanos());
  // GT-1 R3 巨型履带推平软方块（同 TrackHullSampler：TrackFoliage，车身贴着的 + 运动方向前方的）
  if (foliageOn) for (int[] c : TrackFoliage.cells(terrain, shape.extent, shape.fx, shape.fz, pose)) { terrain.gone.add(TrackCrush.key(c[0], c[1], c[2])); foliage++; }
  TrackCrushQueue q = TrackCrushQueue.forShip(ship);
  List<TrackCrushCandidate> list = q.drain();
  if (list.isEmpty()) return;
  double shipTop = -1e9;
  for (WheelVec tp : topPts) shipTop = Math.max(shipTop, pose.toWorld(tp).y);
  TrackCrushPlan plan = TrackCrushPlan.plan(terrain, q, tick, list, nanos(), shipTop, shape, pose);
  for (int[] bk : plan.breaks) {
   String n = terrain.name(bk[0], bk[1], bk[2]);
   if (n.contains("_log") || n.contains("_wood") || n.contains("stem")) crushLog++;
   else if (n.contains("leaves")) crushLeaf++;
   else if (terrain.block(bk[0], bk[1], bk[2], 1).terrain()) crushTerrain++;
   else crushOther++;
   terrain.gone.add(TrackCrush.key(bk[0], bk[1], bk[2]));
  }
  crushed += plan.crushed;
  if (plan.impulse != null) { imp = plan.impulse; impAt = tick; }
 }

 double frontZ() { return world(W / 2.0, BY, 0).z; }
 double rearZ() { return world(W / 2.0, BY, LEN).z; }
 double centreX() { return world(W / 2.0, BY, LEN / 2.0).x; }

 /** 车头前 0.5–2 m、车宽内、负重轮底往上 0–6 格挡着的方块（卡住时报原因）。 */
 String blocking() {
  Map<String, Integer> c = new TreeMap<>();
  WheelBodyState s = state();
  for (double x = 0.5; x < W; x += 1.0) for (double ahead = 0.5; ahead <= 2.0; ahead += 0.5) for (int up = 0; up <= 6; up++) {
   WheelVec p = s.toWorld(new WheelVec(x, BY + up + 0.5, -ahead));
   int bx = (int) Math.floor(p.x), by = (int) Math.floor(p.y), bz = (int) Math.floor(p.z);
   if (!terrain.solid(bx, by, bz)) continue;
   c.merge(terrain.name(bx, by, bz).replace("minecraft:", "").replaceAll("\\[.*", ""), 1, Integer::sum);
   TrackCrushBlock k = terrain.block(bx, by, bz, 1);
   if (!k.terrain() && !TrackCrush.eligible(k, TrackCrushTier.GIANT)) hard++;
  }
  StringBuilder sb = new StringBuilder();
  c.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(4).forEach(en -> sb.append(en.getKey()).append("x").append(en.getValue()).append(","));
  return sb.length() == 0 ? "-" : sb.toString();
 }

 /** 南头起步往北开到头：done / stuck / flip / out / timeout。 */
 static void run(String strip, String path, int lane, boolean old, long ship) throws IOException { run(strip, path, lane, old, false, ship); }
 static void run(String strip, String path, int lane, boolean old, boolean ratchet, long ship) throws IOException {
  Terrain ter = new Terrain(path);
  ter.noTrees = ratchet;
  boolean route = lane < 0;   // GT-1 R5 玩家开法（route_*.bin.gz 宽地图）
  double laneX = ter.ox + 4 + W / 2.0 + lane * 4;   // 32 宽：三条车道 x 中线 = 起点 + 10 / 14 / 18
  GiantTerrainProbe p = new GiantTerrainProbe(old, ter, ship);
  p.foliageOn = !old;
  p.ratchet = ratchet;
  // 起步点：从南头往北找第一处脚下地面接近一个斜面（偏差 ≤ 1.5 格、坡 ≤ 25°）的地方（玩家在那儿造车）；找不到 = 这条车道不跑
  double zEnd = ter.oz + 3.0, zFront = Double.NaN, planDeg = 0;
  String var = route ? "route" : old ? "old" : ratchet ? "ratchet" : "new";
  if (route) {
   // 玩家开法：先按地形图规划（坡度 25° 找不到就放宽到 28 / 31°），起步 = 路线第一排
   double[] pl = null;
   for (double deg : new double[]{25, 28, 31}) { pl = plan(ter, deg); planDeg = deg; if (pl != null) break; }
   if (pl != null) {
    p.route = true;
    p.pathZ0 = pl[0];
    p.pathX = Arrays.copyOfRange(pl, 1, pl.length);
    laneX = p.pathX[0];
    zFront = p.pathZ0 - LEN / 2.0;
   }
  } else {
   for (double zf = ter.oz + ter.nz - 1 - LEN - 1.0; zf > zEnd + 20; zf -= 1.0) {
    double[] pl = plane(ter, laneX, zf);
    if (pl[3] <= 1.5 && Math.hypot(pl[1], pl[2]) <= Math.tan(Math.toRadians(25))) { zFront = zf; break; }
   }
  }
  if (Double.isNaN(zFront)) { System.out.println("R " + strip + " " + lane + " " + var + " nostart prog=0 of=0 t=0 pitch=0 roll=0 crushed=0 log=0 leaf=0 terr=0 other=0 wall=0 deck=0 rise=0 why=-"); return; }
  p.place(laneX, zFront);
  for (int i = 0; i < 180; i++) p.tick();   // 落稳 3 s（玩家开法：两侧目标地速 0）
  p.wallTime = 0; p.minDeck = 99; p.turnMax = 0; p.xtrack = 0;
  p.rpm = p.rpmFor(5.0);
  double startF = p.frontZ(), best = 0, bestAt = 0, t = 0;
  double pitch0 = Math.abs(p.pitchDeg()), roll0 = Math.abs(p.rollDeg()), maxPitch = pitch0, maxRoll = roll0, vmax = 0, vsum = 0;
  double[] vwin = new double[30];
  // R4 弹射：0.1 s 里水平速率涨了多少（kick；接触冲量把车推飞——撞上土坡减速不算）、竖直往上最快多少（vyMax）
  double[] hwin = new double[6];
  double kick = 0, vyMax = 0;
  double limit = (zFront - zEnd) / 2.0 + 30.0;
  String result = "timeout";
  int n = (int) Math.round(limit / DT);
  for (int i = 0; i < n; i++) {
   p.tick();
   t = (i + 1) * DT;
   double prog = startF - p.frontZ();
   if (prog > best + 1.0) { best = prog; bestAt = t; }
   // 沿车头的水平速度 0.5 s 滑动平均（接触冲量那一两步的尖峰不算），只在车还正着开（俯仰 / 侧倾 < 35°）时算（翻滚 / 往下掉不算）
   WheelVec f = p.fwdW();
   double h = Math.hypot(f.x, f.z), vh = h > 1e-6 ? (p.vel.x * f.x + p.vel.z * f.z) / h : 0.0;
   vsum += vh - vwin[i % 30]; vwin[i % 30] = vh;
   if (i >= 30 && Math.abs(p.pitchDeg()) < 35 && Math.abs(p.rollDeg()) < 35) vmax = Math.max(vmax, vsum / 30);
   double hs = Math.hypot(p.vel.x, p.vel.z);
   if (i >= 6) kick = Math.max(kick, hs - hwin[i % 6]);
   hwin[i % 6] = hs;
   vyMax = Math.max(vyMax, p.vel.y);
   maxPitch = Math.max(maxPitch, Math.abs(p.pitchDeg()));
   maxRoll = Math.max(maxRoll, Math.abs(p.rollDeg()));
   if (p.frontZ() < zEnd) { result = "done"; break; }
   if (maxPitch > 50 || maxRoll > 50) { result = "flip"; break; }
   double cx = p.centreX();
   if (cx < ter.ox + W / 2.0 - 2 || cx > ter.ox + ter.nx - W / 2.0 + 2) { result = "out"; break; }
   if (t - bestAt > 10.0) { result = "stuck"; break; }
  }
  String why = result.equals("done") ? "-" : p.blocking();
  // 卡住的地方前面 2.5 格以上的天然山体（越障 2.25 格以上）= 真开不过去
  // 车头脚下的地面 vs 前面 3 m 内最高的地面（都不算树）
  double ground = -1e9, ahead = -1e9;
  for (double x = 0.5; x < W; x += 1.0) {
   WheelVec q0 = p.world(x, BY, 1.0);
   ground = Math.max(ground, ter.ground((int) Math.floor(q0.x), (int) Math.floor(q0.z)));
   for (double a = 0.5; a <= 3.0; a += 0.5) {
    WheelVec q = p.world(x, BY, -a);
    ahead = Math.max(ahead, ter.ground((int) Math.floor(q.x), (int) Math.floor(q.z)));
   }
  }
  // 结束时车底下地面的斜面坡度（翻车时：车压着的那片地有多陡；车宽中线 / 车头按当前位置）
  double[] plEnd = plane(ter, p.centreX(), p.frontZ());
  double slopeEnd = Math.toDegrees(Math.atan(Math.hypot(plEnd[1], plEnd[2])));
  System.out.println("R " + strip + " " + lane + " " + var + " " + result + " prog=" + String.format("%.1f", startF - p.frontZ())
    + " of=" + String.format("%.1f", zFront - zEnd) + " t=" + String.format("%.1f", t) + " pitch=" + String.format("%.1f", maxPitch)
    + " roll=" + String.format("%.1f", maxRoll) + " crushed=" + p.crushed + " log=" + p.crushLog + " leaf=" + p.crushLeaf + " terr=" + p.crushTerrain
    + " other=" + p.crushOther + " fol=" + p.foliage + " wall=" + String.format("%.1f", p.wallTime) + " deck=" + String.format("%.2f", p.minDeck)
    + " rise=" + String.format("%.1f", ahead - ground) + " hard=" + p.hard + " vmax=" + String.format("%.2f", vmax) + " over=" + String.format("%.2f", p.restoreOver) + " kick=" + String.format("%.2f", kick) + " vy=" + String.format("%.2f", vyMax)
    + " slope=" + String.format("%.1f", slopeEnd) + " turn=" + String.format("%.1f", Math.toDegrees(p.turnMax)) + " xtrack=" + String.format("%.2f", p.xtrack)
    + " plan=" + String.format("%.0f", planDeg) + (route ? " px=" + String.format("%.0f..%.0f", Arrays.stream(p.pathX).min().getAsDouble(), Arrays.stream(p.pathX).max().getAsDouble()) : "") + " why=" + why);
  TrackCrushQueue.forget(ship);
 }

 public static void main(String[] a) throws Exception {
  String dir = a[0];
  long ship = 7000;
  for (int k = 1; k < a.length; k++) {
   String strip = a[k], path = dir + "/" + strip + ".bin.gz";
   if (strip.startsWith("route_")) { run(strip, path, -1, false, false, ship++); continue; }
   for (int o = 0; o < 2; o++) for (int lane = 0; lane < 3; lane++) run(strip, path, lane, o == 1, ship++);
   if (strip.equals("forest")) for (int lane = 0; lane < 3; lane++) run(strip, path, lane, false, true, ship++);
  }
 }
}
'''


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("strips", nargs="*")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    strips = args.strips or STRIPS + ROUTES
    t = re.search(r"static final double T = ([0-9.]+)", (SRC / "GiantGeom.java").read_text(encoding="utf-8")).group(1)
    with tempfile.TemporaryDirectory(prefix="radar-giant-terrain-") as folder:
        stub = Path(folder) / "GiantGeom.java"
        stub.write_text("package com.yourname.radaraddon.vehicle.wheel;\nfinal class GiantGeom {\n static final double T = %s;\n}\n" % t, encoding="utf-8")
        h = Path(folder) / "GiantTerrainProbe.java"
        h.write_text(SOURCE, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", folder, *[str(SRC / f"{n}.java") for n in PURE], *map(str, test_track_crush.TREE_SOURCES), str(stub), str(h)],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout + r.stderr)
            print("FAIL compile")
            return 1
        r = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.GiantTerrainProbe", str(TERRAIN), *strips],
                           capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            print(r.stdout[-3000:] + r.stderr[-3000:])
            print("FAIL run")
            return 1
    rows = []
    for line in r.stdout.splitlines():
        if not line.startswith("R "):
            continue
        f = line.split()
        kv = dict(x.split("=", 1) for x in f[5:])
        rows.append({"strip": f[1], "lane": int(f[2]), "var": f[3], "res": f[4], **kv})
        if args.verbose:
            print(line)
    results = []

    def check(ok, label):
        results.append((bool(ok), label))

    tot_new = tot_old = 0.0
    for s in [x for x in strips if not x.startswith("route_")]:
        new = [x for x in rows if x["strip"] == s and x["var"] == "new" and x["res"] != "nostart"]
        old = [x for x in rows if x["strip"] == s and x["var"] == "old" and x["res"] != "nostart"]
        if not new:
            print(f"  {s:16s} 没有一条车道找得到起步的地方（整条是陡坡）")
            continue
        tot_new += sum(float(x["prog"]) for x in new)
        tot_old += sum(float(x["prog"]) for x in old)
        over = max(float(x.get("over", "-1")) for x in new)
        check(over <= 0.01, f"{s}：改后碾压往前补速度从不把重心补得比撞墙时还快（超出最多 {max(over, 0):.2f} m/s；TrackCrush.restore 四参）")
        hard = [x for x in new if x["res"] == "stuck" and int(x.get("hard", "0")) > 0]
        check(all(int(x["hard"]) > 0 for x in hard), f"{s}：停在碾不动方块前的车道，前面确实是碾不动的（黑曜石 / 铁栏杆 / 方块实体）")
        leafy = [x for x in new if x["res"] == "stuck" and x["why"] != "-" and all(("leaves" in w or not w) for w in x["why"].split(","))
                 and int(x.get("hard", "0")) == 0]
        check(not leafy, f"{s}：改后没有一条车道是只被树叶挡住的（TrackFoliage 推平）"
              + ("" if not leafy else "：" + "; ".join(f"车道 {x['lane']} {x['why']}" for x in leafy)))
        # R4：没有一条车道是被树（原木 / 树叶 / 蜂巢）挡住的——树干碰到车身就推倒（TrackFoliage.trunk）
        treeish = lambda w: (not w) or any(t in w for t in ("_log", "_wood", "leaves", "bee_nest", "_stem"))
        trees = [x for x in new if x["res"] == "stuck" and x["why"] != "-" and all(treeish(w) for w in x["why"].split(","))]
        check(not trees, f"{s}：改后没有一条车道被树挡住（树干 / 蜂巢碰到车身整棵推倒）"
              + ("" if not trees else "：" + "; ".join(f"车道 {x['lane']} {x['why']}" for x in trees)))
        # R4：没有弹射——0.1 s 里水平速率涨不过 4 m/s（碾压后补速度至多把撞墙前的车速还回去 ≈ 3）、竖直往上不过 4 m/s（5 m/s 爬 45° 坡 3.5）
        kicks = [x for x in new if float(x.get("kick", "0")) > 4.0 or float(x.get("vy", "0")) > 4.0]
        check(not kicks, f"{s}：改后没有弹射（0.1 s 水平速率涨幅最多 {max(float(x.get('kick', '0')) for x in new):.2f} m/s、竖直最快 "
              f"{max(float(x.get('vy', '0')) for x in new):.2f} m/s，都 ≤ 4）")
        # R4：停下来的车道前面确实是开不过去的（碾不动的方块 / ≥ 2.5 格的天然墙），翻车的车道车底下的地面确实陡过履带抓得住的坡（≥ 30°）
        bad_stop = [x for x in new if x["res"] == "stuck" and int(x.get("hard", "0")) == 0 and float(x["rise"]) < 2.5]
        check(not bad_stop, f"{s}：停下来的车道前面都是碾不动的方块或 ≥ 2.5 格的天然墙"
              + ("" if not bad_stop else "：" + "; ".join(f"车道 {x['lane']} 前方高 {x['rise']} 卡因 {x['why']}" for x in bad_stop)))
        bad_flip = [x for x in new if x["res"] == "flip" and float(x.get("slope", "0")) < 30.0]
        check(not bad_flip, f"{s}：翻车的车道车底下的地面都陡过 30°（超出履带抓地 / 稳定的真实地形）"
              + ("" if not bad_flip else "：" + "; ".join(f"车道 {x['lane']} 坡 {x['slope']}°" for x in bad_flip)))
        done = sum(1 for x in new if x["res"] == "done")
        od = sum(1 for x in old if x["res"] == "done")
        print(f"  {s:16s} 改后到头 {done}/{len(new)}、里程 {sum(float(x['prog']) for x in new):.0f} m；改前到头 {od}/{len(old)}、里程 {sum(float(x['prog']) for x in old):.0f} m")
        for x in new + old:
            if args.verbose or x["res"] != "done":
                print(f"    [{x['var']} 车道{x['lane']} {x['res']} {x['prog']}/{x['of']} m 最高 {x.get('vmax', '?')} m/s 俯仰 {x['pitch']}° 侧倾 {x['roll']}°"
                      f" 碾 {x['crushed']} 段（木 {x['log']} 叶 {x['leaf']} 土石 {x['terr']}）推平 {x.get('fol', '0')} 格 顶墙 {x['wall']} s"
                      f" 卡因 {x['why']} 前方高 {x['rise']} 碾不动 {x.get('hard', '0')} 弹 {x.get('kick', '?')}/{x.get('vy', '?')} 车底坡 {x.get('slope', '?')}°]")
    # GT-1 R5 玩家开法：直线车道停在台地墙 / 断崖边 / 废弃传送门前是真过不去；像玩家那样看着地形图选路、两侧履带差速转向绕开，每片都要开到头
    routes = [x for x in rows if x["var"] == "route"]
    for x in routes:
        s = x["strip"]
        check(x["res"] != "nostart", f"{s}：按地形图规划得出路线（坡度上限 {x.get('plan', '?')}°）")
        if x["res"] == "nostart":
            continue
        check(x["res"] == "done", f"{s}：玩家开法开到头（{x['res']} {x['prog']}/{x['of']} m，用时 {x['t']} s，路线 x {x.get('px', '?')}）"
              + ("" if x["res"] == "done" else f"：卡因 {x['why']} 前方高 {x['rise']} 俯仰 {x['pitch']}° 侧倾 {x['roll']}°"))
        check(float(x["xtrack"]) <= 3.0, f"{s}：两侧履带差速跟得上路线（车身中心离路线最多 {x['xtrack']} m ≤ 3；最大偏航 {x['turn']}°）")
        check(float(x["kick"]) <= 4.0 and float(x["vy"]) <= 4.0, f"{s}：玩家开法没有弹射（0.1 s 水平速率涨幅 {x['kick']}、竖直最快 {x['vy']} m/s，都 ≤ 4）")
        check(float(x.get("over", "-1")) <= 0.01, f"{s}：玩家开法碾压补速度不把重心补过撞墙时的速度")
        print(f"  {s:22s} 玩家开法 {x['res']} {x['prog']}/{x['of']} m {x['t']} s 最大偏航 {x['turn']}° 离线 {x['xtrack']} m 俯仰 {x['pitch']}° 侧倾 {x['roll']}°"
              f" 推平 {x.get('fol', '0')} 格 碾 {x['crushed']} 段 路线 x {x.get('px', '?')}（坡度上限 {x.get('plan', '?')}°）")
    if routes:
        tm = max(float(x.get("turn", "0")) for x in routes if x["res"] != "nostart")
        check(tm >= 20.0, f"玩家开法真的在转向（最大偏航 {tm:.1f}° ≥ 20°：转向全靠两侧履带速度差，没有摆正车头的假力矩）")
    rat = [x for x in rows if x["var"] == "ratchet" and x["res"] != "nostart"]
    if rat:
        rv = max(float(x["vmax"]) for x in rat)
        ro = max(float(x["over"]) for x in rat)
        check(ro > 1.0 and rv > 8.5, f"复现（森林，R3 前三参补速度）：补完重心比撞墙时快 {ro:.1f} m/s、0.5 s 平均车速冲到 {rv:.1f} m/s（目标 5、顶速 8）——越补越快")
    if tot_old > 0:
        check(tot_new >= 3 * tot_old, f"改后总里程 {tot_new:.0f} m ≥ 改前 {tot_old:.0f} m 的 3 倍（负重轮不进 VS 碰撞 + 推平树叶 + 整根倒）")
    bad = [l for ok, l in results if not ok]
    for ok, l in results:
        print(("PASS " if ok else "FAIL ") + l)
    print(f"track giant terrain: {len(results) - len(bad)}/{len(results)} checks passed")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
