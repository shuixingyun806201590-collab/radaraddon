package com.yourname.radaraddon.client;

import com.yourname.radaraddon.radionet.RadioCallSnap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** 战术电台客户端缓存。 */
public final class RadioNetClient {

    public static BlockPos radio = BlockPos.ZERO;
    public static RadioStationSnap self;
    public static final List<RadioStationSnap> stations = new ArrayList<>();
    public static final List<RadioMarkSnap> marks = new ArrayList<>();
    public static final List<RadioCallSnap> calls = new ArrayList<>();

    private RadioNetClient() {}

    public static void apply(BlockPos radioPos, RadioStationSnap selfSnap,
                             List<RadioStationSnap> st, List<RadioMarkSnap> mk, List<RadioCallSnap> cl) {
        radio = radioPos == null ? BlockPos.ZERO : radioPos.immutable();
        self = selfSnap;
        stations.clear();
        if (st != null) stations.addAll(st);
        marks.clear();
        if (mk != null) marks.addAll(mk);
        calls.clear();
        if (cl != null) calls.addAll(cl);
    }

    public static int iff() {
        return self == null ? 0 : self.iff;
    }

    public static int ownMarkCount() {
        if (self == null) return 0;
        int n = 0;
        java.util.UUID me = net.minecraft.client.Minecraft.getInstance().player == null
                ? null : net.minecraft.client.Minecraft.getInstance().player.getUUID();
        if (me == null) return marks.size();
        for (RadioMarkSnap m : marks) {
            if (me.equals(m.owner)) n++;
        }
        return n;
    }

    public static RadioMarkSnap markByCode(int code) {
        for (RadioMarkSnap m : marks) {
            if (m.code == code) return m;
        }
        return null;
    }

    public static RadioMarkSnap firstMarkOfCodes(String csv) {
        if (csv == null || csv.isBlank()) return null;
        for (String part : csv.split(",")) {
            try {
                RadioMarkSnap m = markByCode(Integer.parseInt(part.trim()));
                if (m != null) return m;
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }
}
