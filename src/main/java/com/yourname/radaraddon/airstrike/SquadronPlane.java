package com.yourname.radaraddon.airstrike;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 单架飞机的纯数据对象——零物理开销，每tick由SquadronAI数学更新位置
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/airstrike/SquadronPlane.java
 */
public class SquadronPlane {

    public final UUID id;
    public final String callsign;
    public final int index; // 0~9 在中队中的编号

    // 运动状态（服务端纯数学更新）
    public Vec3 position = Vec3.ZERO;
    public Vec3 velocity = Vec3.ZERO;
    public float yaw;
    public float pitch;

    // 动画状态（客户端渲染用）
    public float roll;           // 横滚角（转弯时倾斜）
    public float animOffset;     // 动画相位偏移（每架飞机不同）

    // 飞行状态标记
    public boolean visible = false;     // 是否已在客户端渲染
    public boolean engineOn = false;    // 引擎是否启动

    public SquadronPlane(UUID id, String callsign, int index) {
        this.id = id;
        this.callsign = callsign;
        this.index = index;
        this.animOffset = index * 0.628f; // 每个间隔36度相位
    }

    /**
     * 更新朝向角以匹配速度方向
     */
    public void updateHeading() {
        double dx = velocity.x;
        double dz = velocity.z;
        if (Math.abs(dx) > 0.001 || Math.abs(dz) > 0.001) {
            this.yaw = (float) Math.toDegrees(Math.atan2(dz, dx));
        }
        double horizontalSpeed = Math.sqrt(dx * dx + dz * dz);
        if (horizontalSpeed > 0.001) {
            this.pitch = (float) Math.toDegrees(Math.atan2(-velocity.y, horizontalSpeed));
        } else {
            this.pitch = 0;
        }
    }

    /**
     * 计算到目标的水平距离
     */
    public double horizontalDistTo(Vec3 target) {
        double dx = target.x - position.x;
        double dz = target.z - position.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * 计算到目标的三维距离
     */
    public double distTo(Vec3 target) {
        return position.distanceTo(target);
    }

    /**
     * 朝向目标点 steering
     */
    public void steerToward(Vec3 target, double speed) {
        Vec3 dir = target.subtract(position);
        double len = dir.length();
        if (len < 0.001) return;
        dir = dir.scale(1.0 / len);
        velocity = dir.scale(speed);
    }

    /**
     * 平滑转向目标朝向
     */
    public void smoothSteer(Vec3 target, double speed, double turnFactor) {
        Vec3 desiredDir = target.subtract(position);
        double len = desiredDir.length();
        if (len < 0.001) return;
        desiredDir = desiredDir.scale(1.0 / len);
        Vec3 currentDir = velocity.length() > 0.001 ? velocity.normalize() : desiredDir;
        Vec3 newDir = new Vec3(
            currentDir.x + (desiredDir.x - currentDir.x) * turnFactor,
            currentDir.y + (desiredDir.y - currentDir.y) * turnFactor,
            currentDir.z + (desiredDir.z - currentDir.z) * turnFactor
        ).normalize();
        velocity = newDir.scale(speed);
    }
}
