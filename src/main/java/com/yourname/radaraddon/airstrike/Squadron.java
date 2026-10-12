package com.yourname.radaraddon.airstrike;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * 飞行中队——RTS核心数据单位
 *
 * 借鉴MC RTS Carrier设计：
 * - 航点队列：最多5个，依次执行，到达后remove
 * - 盘旋点：到达最后一个航点后原地盘旋
 * - 状态机：简单计数器驱动
 * - 纯数据：位置/航向/状态，无物理实体
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/Squadron.java
 */
public class Squadron {

    public static final int PLANES_PER_SQUADRON = 10;
    public static final double CRUISE_SPEED = 0.4D; // 约8m/s
    public static final double TURN_SPEED = 2.0D;   // 度/tick
    public static final double ORBIT_RADIUS = 60.0D; // 盘旋半径
    public static final double FORMATION_SPACING = 20.0D;
    public static final int MAX_WAYPOINTS = 5;

    public static final double LAUNCH_TICKS = 40;    // 2秒起飞
    public static final double FORM_UP_TICKS = 40;   // 2秒编队
    public static final double LANDING_TICKS = 60;   // 3秒降落

    // 唯一ID
    public final UUID id;
    public final int squadronIndex;
    public String callsign;

    // 维度
    public final ResourceKey<Level> dimension;

    // 10架飞机
    public final List<SquadronPlane> planes = new ArrayList<>();

    // 状态
    public State state = State.STANDBY;
    public int stateTicks = 0; // 当前状态tick计数器

    // 位置（XZ平面，Y固定）
    public double x, z;
    public double y = 120.0D; // 巡航高度

    // 盘旋点（到达航点后的盘旋中心）
    public double holdX, holdZ;
    public double orbitAngle = 0.0D;

    // 航点队列
    public final List<Waypoint> waypoints = new ArrayList<>();

    // 跑道信息
    public final BlockPos runwayPos;
    public final Vec3 runwayWorldPos;
    public final float runwayFacing;

    // 编队中心（用于渲染和同步）
    public Vec3 formationCenter = Vec3.ZERO;

    public enum State {
        STANDBY,      // 待命（地面）
        TAKING_OFF,   // 起飞中
        FORMING_UP,   // 编队中
        CRUISING,     // 巡航（有航点时移动，无航点时盘旋）
        RETURNING,    // 返航
        LANDING,      // 降落中
        LOST          // 失联
    }

    // ── 构造 ──

    public Squadron(UUID id, String callsign, int squadronIndex,
                    ResourceKey<Level> dimension,
                    BlockPos runwayPos, Vec3 runwayWorldPos, float runwayFacing) {
        this.id = id;
        this.callsign = callsign;
        this.squadronIndex = squadronIndex;
        this.dimension = dimension;
        this.runwayPos = runwayPos;
        this.runwayWorldPos = runwayWorldPos;
        this.runwayFacing = runwayFacing;

        // 初始化飞机
        for (int i = 0; i < PLANES_PER_SQUADRON; i++) {
            planes.add(new SquadronPlane(UUID.randomUUID(), callsign + "-" + (i + 1), i));
        }

        // 初始位置
        this.x = runwayWorldPos.x;
        this.z = runwayWorldPos.z;
        this.holdX = x;
        this.holdZ = z;
    }

    // ── 航点管理 ──

    public boolean addWaypoint(Waypoint wp) {
        if (waypoints.size() >= MAX_WAYPOINTS) return false;
        waypoints.add(wp);
        return true;
    }

    public void clearWaypoints() {
        waypoints.clear();
    }

    /**
     * 从当前位置无缝开始盘旋
     */
    public void beginOrbitFromCurrentPosition() {
        orbitAngle = Math.atan2(z - holdZ, x - holdX);
        if (Math.hypot(x - holdX, z - holdZ) < 1.0D) {
            orbitAngle = 0.0D;
        }
        holdX = x - Math.cos(orbitAngle) * ORBIT_RADIUS;
        holdZ = z - Math.sin(orbitAngle) * ORBIT_RADIUS;
    }

    // ── 状态检查 ──

    public boolean isReady() {
        return state == State.CRUISING || state == State.FORMING_UP;
    }

    public boolean canReturn() {
        return state == State.TAKING_OFF
                || state == State.FORMING_UP
                || state == State.CRUISING;
    }

    // ── NBT ──

    public void writeToNBT(CompoundTag tag) {
        tag.putUUID("id", id);
        tag.putString("callsign", callsign);
        tag.putInt("index", squadronIndex);
        tag.putString("state", state.name());
        tag.putDouble("x", x);
        tag.putDouble("y", y);
        tag.putDouble("z", z);
        tag.putDouble("holdX", holdX);
        tag.putDouble("holdZ", holdZ);
        tag.putDouble("orbitAngle", orbitAngle);
        tag.putInt("stateTicks", stateTicks);
        tag.putLong("runwayX", runwayPos.getX());
        tag.putLong("runwayY", runwayPos.getY());
        tag.putLong("runwayZ", runwayPos.getZ());
        tag.putDouble("runwayWX", runwayWorldPos.x);
        tag.putDouble("runwayWY", runwayWorldPos.y);
        tag.putDouble("runwayWZ", runwayWorldPos.z);
        tag.putFloat("runwayFacing", runwayFacing);

        // 航点
        ListTag wpList = new ListTag();
        for (Waypoint wp : waypoints) {
            CompoundTag wpTag = new CompoundTag();
            wpTag.putDouble("x", wp.x);
            wpTag.putDouble("y", wp.y);
            wpTag.putDouble("z", wp.z);
            wpTag.putBoolean("attack", wp.attack);
            wpList.add(wpTag);
        }
        tag.put("waypoints", wpList);

        // 飞机
        ListTag planeList = new ListTag();
        for (SquadronPlane p : planes) {
            CompoundTag pTag = new CompoundTag();
            pTag.putUUID("id", p.id);
            pTag.putDouble("px", p.position.x);
            pTag.putDouble("py", p.position.y);
            pTag.putDouble("pz", p.position.z);
            pTag.putFloat("yaw", p.yaw);
            pTag.putFloat("pitch", p.pitch);
            pTag.putFloat("roll", p.roll);
            pTag.putBoolean("visible", p.visible);
            planeList.add(pTag);
        }
        tag.put("planes", planeList);
    }

    public static Squadron readFromNBT(CompoundTag tag, Level level) {
        try {
            UUID id = tag.getUUID("id");
            String callsign = tag.getString("callsign");
            int idx = tag.getInt("index");
            ResourceKey<Level> dim = level.dimension();
            BlockPos runwayPos = new BlockPos(
                    (int) tag.getLong("runwayX"), (int) tag.getLong("runwayY"), (int) tag.getLong("runwayZ"));
            Vec3 runwayWorldPos = new Vec3(
                    tag.getDouble("runwayWX"), tag.getDouble("runwayWY"), tag.getDouble("runwayWZ"));
            float facing = tag.getFloat("runwayFacing");

            Squadron sq = new Squadron(id, callsign, idx, dim, runwayPos, runwayWorldPos, facing);
            sq.state = State.valueOf(tag.getString("state"));
            sq.x = tag.getDouble("x");
            sq.y = tag.getDouble("y");
            sq.z = tag.getDouble("z");
            sq.holdX = tag.getDouble("holdX");
            sq.holdZ = tag.getDouble("holdZ");
            sq.orbitAngle = tag.getDouble("orbitAngle");
            sq.stateTicks = tag.getInt("stateTicks");

            // 航点
            ListTag wpList = tag.getList("waypoints", 10);
            for (int i = 0; i < wpList.size(); i++) {
                CompoundTag wpTag = wpList.getCompound(i);
                sq.waypoints.add(new Waypoint(
                        wpTag.getDouble("x"), wpTag.getDouble("y"), wpTag.getDouble("z"),
                        wpTag.getBoolean("attack")));
            }

            // 飞机位置
            ListTag planeList = tag.getList("planes", 10);
            for (int i = 0; i < Math.min(planeList.size(), PLANES_PER_SQUADRON); i++) {
                CompoundTag pTag = planeList.getCompound(i);
                SquadronPlane p = sq.planes.get(i);
                p.position = new Vec3(pTag.getDouble("px"), pTag.getDouble("py"), pTag.getDouble("pz"));
                p.yaw = pTag.getFloat("yaw");
                p.pitch = pTag.getFloat("pitch");
                p.roll = pTag.getFloat("roll");
                p.visible = pTag.getBoolean("visible");
            }

            return sq;
        } catch (Exception e) {
            System.err.println("[雷达附属] Squadron反序列化失败: " + e.getMessage());
            return null;
        }
    }
}
