package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class SonarDataPacket {
    public final BlockPos pos;
    public final boolean powered;
    public final SonarBlockEntity.Mode mode;
    public final float hydroYaw;
    public final float range;
    public final List<SonarContact> contacts;
    public final long lockedShipId;
    public final long ownShipId;
    public final double originX;
    public final double originY;
    public final double originZ;
    public final int seaLevel;
    /**
     * 地形命中相对当前声纳原点的 XZ（米）。
     * dx=dz=0 表示该槽无回波。船移动后由服务端按世界坐标重投影，岸线不断裂。
     */
    public final float[] terrainDx;
    public final float[] terrainDz;
    /** 当前外扩脉冲半径（米），用于 PPI 同心圆动画 */
    public final float terrainPingR;
    /** 地形切片世界 Y（≤ 海平面） */
    public final float terrainSliceY;

    public SonarDataPacket(BlockPos pos, boolean powered, SonarBlockEntity.Mode mode,
                           float hydroYaw, float range,
                           List<SonarContact> contacts, long lockedShipId,
                           long ownShipId, double originX, double originY, double originZ,
                           int seaLevel, float[] terrainDx, float[] terrainDz,
                           float terrainPingR, float terrainSliceY) {
        this.pos = pos;
        this.powered = powered;
        this.mode = mode;
        this.hydroYaw = hydroYaw;
        this.range = range;
        this.contacts = contacts;
        this.lockedShipId = lockedShipId;
        this.ownShipId = ownShipId;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.seaLevel = seaLevel;
        this.terrainDx = terrainDx != null ? terrainDx : new float[SonarBlockEntity.TERRAIN_RAYS];
        this.terrainDz = terrainDz != null ? terrainDz : new float[SonarBlockEntity.TERRAIN_RAYS];
        this.terrainPingR = terrainPingR;
        this.terrainSliceY = terrainSliceY;
    }

    public static void encode(SonarDataPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos);
        b.writeBoolean(p.powered);
        b.writeEnum(p.mode);
        b.writeFloat(p.hydroYaw);
        b.writeFloat(p.range);
        b.writeVarInt(p.seaLevel);
        b.writeLong(p.lockedShipId);
        b.writeLong(p.ownShipId);
        b.writeDouble(p.originX);
        b.writeDouble(p.originY);
        b.writeDouble(p.originZ);
        b.writeFloat(p.terrainPingR);
        b.writeFloat(p.terrainSliceY);
        int nT = Math.min(SonarBlockEntity.TERRAIN_RAYS, Math.min(p.terrainDx.length, p.terrainDz.length));
        b.writeVarInt(nT);
        for (int i = 0; i < nT; i++) {
            b.writeFloat(p.terrainDx[i]);
            b.writeFloat(p.terrainDz[i]);
        }
        b.writeVarInt(p.contacts.size());
        for (SonarContact c : p.contacts) {
            b.writeLong(c.shipId());
            b.writeDouble(c.x());
            b.writeDouble(c.y());
            b.writeDouble(c.z());
            b.writeDouble(c.dist());
            b.writeFloat(c.bearingDeg());
            b.writeFloat(c.exposure());
            b.writeFloat(c.snr());
            b.writeBoolean(c.inHydroBeam());
        }
    }

    public static SonarDataPacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        boolean powered = b.readBoolean();
        SonarBlockEntity.Mode mode = b.readEnum(SonarBlockEntity.Mode.class);
        float hydro = b.readFloat();
        float range = b.readFloat();
        int sea = b.readVarInt();
        long locked = b.readLong();
        long own = b.readLong();
        double ox = b.readDouble();
        double oy = b.readDouble();
        double oz = b.readDouble();
        float pingR = b.readFloat();
        float sliceY = b.readFloat();
        int nT = b.readVarInt();
        float[] dx = new float[SonarBlockEntity.TERRAIN_RAYS];
        float[] dz = new float[SonarBlockEntity.TERRAIN_RAYS];
        for (int i = 0; i < nT && i < dx.length; i++) {
            dx[i] = b.readFloat();
            dz[i] = b.readFloat();
        }
        int n = b.readVarInt();
        List<SonarContact> contacts = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            contacts.add(new SonarContact(
                    b.readLong(), b.readDouble(), b.readDouble(), b.readDouble(),
                    b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(), b.readBoolean()));
        }
        return new SonarDataPacket(pos, powered, mode, hydro, range, contacts, locked, own,
                ox, oy, oz, sea, dx, dz, pingR, sliceY);
    }

    public static void handle(SonarDataPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("sonarData", SonarDataPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
