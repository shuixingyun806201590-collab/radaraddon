package com.yourname.radaraddon.display;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;

/**
 * 战略桌快照：GPS 视角 + IFF 友舰 + MOVE 示意。独立顶层类。
 */
public final class TacOsStratSnap {

    /** 必须与战术桌面 {@code App.BOARD} 的 ordinal 一致（只能追加枚举）。 */
    public static final int APP = 23;
    public static final int MAX_SHIPS = 20;
    public static final int MAX_ORDERS = 16;

    /** 默认约 4 格/像素，能看清岸线；客户端滚轮还可再放大。 */
    public static final float DEFAULT_PPB = 0.25f;

    public float camX;
    public float camZ;
    public float pxPerBlock = DEFAULT_PPB;
    public int iffCode;
    public long ownShip;
    public List<TacOsStratShip> ships = List.of();
    public List<TacOsStratOrder> orders = List.of();

    public TacOsStratSnap() {}

    public static void write(FriendlyByteBuf buf, TacOsStratSnap s) {
        if (s == null) {
            buf.writeBoolean(false);
            return;
        }
        buf.writeBoolean(true);
        buf.writeFloat(s.camX);
        buf.writeFloat(s.camZ);
        buf.writeFloat(s.pxPerBlock);
        buf.writeVarInt(Mth.clamp(s.iffCode, 0, 9999));
        buf.writeLong(s.ownShip);
        int n = s.ships == null ? 0 : Math.min(MAX_SHIPS, s.ships.size());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            TacOsStratShip.write(buf, s.ships.get(i));
        }
        int m = s.orders == null ? 0 : Math.min(MAX_ORDERS, s.orders.size());
        buf.writeByte(m);
        for (int i = 0; i < m; i++) {
            TacOsStratOrder.write(buf, s.orders.get(i));
        }
    }

    public static TacOsStratSnap read(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        TacOsStratSnap s = new TacOsStratSnap();
        s.camX = buf.readFloat();
        s.camZ = buf.readFloat();
        s.pxPerBlock = Mth.clamp(buf.readFloat(), 0.008f, 8f);
        s.iffCode = buf.readVarInt();
        s.ownShip = buf.readLong();
        int n = Math.min(MAX_SHIPS, buf.readUnsignedByte());
        List<TacOsStratShip> ships = new ArrayList<>(n);
        for (int i = 0; i < n; i++) ships.add(TacOsStratShip.read(buf));
        s.ships = ships;
        int m = Math.min(MAX_ORDERS, buf.readUnsignedByte());
        List<TacOsStratOrder> orders = new ArrayList<>(m);
        for (int i = 0; i < m; i++) orders.add(TacOsStratOrder.read(buf));
        s.orders = orders;
        return s;
    }
}
