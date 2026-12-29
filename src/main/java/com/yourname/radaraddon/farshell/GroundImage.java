package com.yourname.radaraddon.farshell;

import com.yourname.radaraddon.campaign.CampaignKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** One recipient's visual layer. No contact IDs, tracking data, health or inventory. */
public record GroundImage(ResourceLocation dimension, long[] roots, byte[] appearance) {
    public static final int LIMIT = 64, PERIOD = 10, RANGE = 2500;
    public static final int PAC2 = 0, PAC3 = 1, TOR = 2, GEPARD = 3, SMERCH = 4, T72 = 5;
    public static final int NONE = 0, CH53_X = 1, CH53_Z = 2, TANK = 3;

    public static int model(CampaignKind kind) {
        if (kind == CampaignKind.PAC2) return PAC2;
        if (kind == CampaignKind.PAC3) return PAC3;
        if (kind == CampaignKind.TOR) return TOR;
        if (kind == CampaignKind.GEPARD) return GEPARD;
        if (kind == CampaignKind.SMERCH) return SMERCH;
        if (kind == CampaignKind.T72) return T72;
        return -1;
    }

    public static byte skin(int model, int facing, int faction) {
        return (byte)(model | (facing & 3) << 3 | (faction & 3) << 5);
    }

    // Bit 7 is available only for wrecks of static node vehicles. No extra wire bytes.
    public static byte vehicleSkin(int type, int facing, int faction, boolean wreck) {
        return (byte)(skin(type, facing, faction) | (wreck ? 128 : 0));
    }

    static void encode(GroundImage packet, FriendlyByteBuf out) {
        int n = packet.roots.length;
        if (n > LIMIT || packet.appearance.length != n) throw new IllegalArgumentException("ground count");
        out.writeResourceLocation(packet.dimension);
        out.writeByte(n);
        for (int i = 0; i < n; ++i) {
            out.writeLong(packet.roots[i]);
            out.writeByte(packet.appearance[i]);
        }
    }

    static GroundImage decode(FriendlyByteBuf in) {
        ResourceLocation dimension = in.readResourceLocation();
        int n = in.readUnsignedByte();
        if (n > LIMIT) throw new IllegalArgumentException("ground count");
        long[] roots = new long[n];
        byte[] skins = new byte[n];
        for (int i = 0; i < n; ++i) {
            roots[i] = in.readLong();
            skins[i] = in.readByte();
            if ((skins[i] & 7) > T72 || (skins[i] < 0 && (skins[i] & 7) < TOR) || Math.abs(BlockPos.getX(roots[i])) > 30000000
                    || Math.abs(BlockPos.getZ(roots[i])) > 30000000)
                throw new IllegalArgumentException("ground image");
        }
        return new GroundImage(dimension, roots, skins);
    }
}
