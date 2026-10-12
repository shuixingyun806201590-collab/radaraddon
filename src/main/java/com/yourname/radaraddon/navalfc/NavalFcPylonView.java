package com.yourname.radaraddon.navalfc;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 射击计算机单个炮座/火箭管快照。必须顶层类，禁止做成 Board/Screen 内部类。
 */
public final class NavalFcPylonView {

    public static final int MAX = 16;

    public BlockPos pos = BlockPos.ZERO;
    public int ammo;
    public int ammoMax;
    public int cool;
    public boolean assembled;
    public boolean ready;
    public byte wpn;
    public boolean laser;
    public String shell = "";

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos == null ? BlockPos.ZERO : pos);
        buf.writeByte(Math.max(0, Math.min(64, ammo)));
        buf.writeByte(Math.max(0, Math.min(64, ammoMax)));
        buf.writeShort(Math.max(0, Math.min(400, cool)));
        buf.writeBoolean(assembled);
        buf.writeBoolean(ready);
        buf.writeByte(wpn);
        buf.writeBoolean(laser);
        buf.writeUtf(shell == null ? "" : shell, 48);
    }

    public static NavalFcPylonView decode(FriendlyByteBuf buf) {
        NavalFcPylonView v = new NavalFcPylonView();
        v.pos = buf.readBlockPos();
        v.ammo = buf.readUnsignedByte();
        v.ammoMax = buf.readUnsignedByte();
        v.cool = Math.max(0, buf.readShort());
        v.assembled = buf.readBoolean();
        v.ready = buf.readBoolean();
        v.wpn = buf.readByte();
        v.laser = buf.readBoolean();
        v.shell = buf.readUtf(48);
        return v;
    }
}
