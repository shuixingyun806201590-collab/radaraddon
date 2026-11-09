package com.yourname.radaraddon.campaign;

/**
 * STRIKE-1：一座可作轰炸目标的已建成战役城市（只读快照，服务端线程生成）。
 * 区种子来自攻城存档或按城心兜底（广场 + A–D 四区）。
 */
public final class CampaignStrikeSite {

    public final int slot;
    public final String name;
    public final int x, z, radius, level;
    public final int[] zoneX, zoneZ;
    public final String[] zoneNames, zoneTags;

    public CampaignStrikeSite(int slot, String name, int x, int z, int radius, int level,
                              int[] zoneX, int[] zoneZ, String[] zoneNames, String[] zoneTags) {
        this.slot = slot;
        this.name = name == null ? "" : name;
        this.x = x;
        this.z = z;
        this.radius = radius;
        this.level = level;
        this.zoneX = zoneX;
        this.zoneZ = zoneZ;
        this.zoneNames = zoneNames;
        this.zoneTags = zoneTags;
    }
}
