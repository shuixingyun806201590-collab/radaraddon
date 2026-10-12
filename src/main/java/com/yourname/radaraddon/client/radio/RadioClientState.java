package com.yourname.radaraddon.client.radio;

import com.yourname.radaraddon.network.RadioLogSyncPacket;
import com.yourname.radaraddon.network.RadioPresencePacket;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.RadioPresenceMember;
import com.yourname.radaraddon.radio.RadioLogEntry;

/** 客户端电台状态（电报屏 + TAC RADIO 窗共用）。 */
public final class RadioClientState {

    private static final ArrayDeque<RadioLogEntry> LOG = new ArrayDeque<>(48);
    private static final List<RadioPresenceMember> LISTENERS = new ArrayList<>();
    public static int freq = 1;
    public static boolean linked;
    public static boolean ptt;
    public static boolean voicechatPresent;
    public static boolean wallListening;
    public static boolean crtOpen;
    @Nullable public static BlockPos displayPos;

    private RadioClientState() {}

    public static void onTuneAck(int f, boolean open) {
        freq = Math.max(1, Math.min(99, f));
        linked = open;
    }

    public static void onLogSync(RadioLogSyncPacket pkt) {
        if (pkt.fullReplace) {
            LOG.clear();
        }
        for (RadioLogEntry e : pkt.entries) {
            LOG.addLast(new RadioLogEntry(e.freq, e.callsign, e.text, e.ms, e.urgent));
        }
        while (LOG.size() > 48) LOG.removeFirst();
    }

    public static void onPresence(RadioPresencePacket pkt) {
        LISTENERS.clear();
        if (pkt.freq > 0) freq = pkt.freq;
        for (RadioPresenceMember m : pkt.members) {
            LISTENERS.add(new RadioPresenceMember(m.callsign, m.ptt));
        }
    }

    public static List<RadioPresenceMember> listeners() {
        return new ArrayList<>(LISTENERS);
    }

    public static List<RadioLogEntry> snapshot() {
        return new ArrayList<>(LOG);
    }

    public static List<RadioLogEntry> forFreq(int f) {
        List<RadioLogEntry> out = new ArrayList<>();
        for (RadioLogEntry e : LOG) {
            if (e.freq == f) out.add(e);
        }
        return out;
    }

    public static void reset() {
        LOG.clear();
        LISTENERS.clear();
        linked = false;
        ptt = false;
        wallListening = false;
        crtOpen = false;
        displayPos = null;
    }
}
