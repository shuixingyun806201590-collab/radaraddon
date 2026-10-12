package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.display.TacOsPlaySnap;
import com.yourname.radaraddon.display.TacOsPointerSnap;
import com.yourname.radaraddon.display.TacOsStratSnap;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;

/** 单块战术墙屏的会话状态；顶层类型避免 ThreatDesktop$Session 加载失败。 */
final class Session {
    final Win[] wins;
    int zTop = 1;
    int layoutGen;
    boolean dragging;
    boolean resizing;
    @Nullable App dragApp;
    double dragLastMx;
    double dragLastMy;
    int lastContent = 200;
    int lastSize = 200;
    long missionStartMs = System.currentTimeMillis();
    final ArrayDeque<String> log = new ArrayDeque<>(12);
    long lastLockSeen;
    boolean lastMaskSeen;
    int iconPage;
    int uiSerial;
    boolean dockCollapsed;
    final TacOsAlertState alertState = new TacOsAlertState();
    final TacOsPlaySnap play = new TacOsPlaySnap();
    final WorldMapView stratView = new WorldMapView();
    @Nullable TacOsStratSnap strat;
    long stratSelect;
    boolean stratViewLocal;
    long lastStratViewMs;
    boolean stratPanning;
    boolean stratPanMoved;
    int stratPanPx;
    int stratPanPy;
    long reactGoSeenMs;
    int followFreq;
    @Nullable BlockPos searchPos;
    @Nullable BlockPos sonarPos;
    @Nullable BlockPos trackingPos;
    @Nullable BlockPos periPos;
    @Nullable BlockPos airbornePos;
    boolean helloSent;
    boolean shareReady;
    boolean deskDirty;
    boolean bootstrapped;
    boolean chromeDirty;
    @Nullable App winDirty;
    long lastWinPushMs;
    long lastChromePushMs;
    long helloAtMs;
    long lastDeskPushMs;
    long lastPointerMs;
    final ArrayList<TacOsPointerSnap> peers = new ArrayList<>(8);

    Session() {
        App[] apps = App.values();
        wins = new Win[apps.length];
        for (int i = 0; i < apps.length; i++) {
            wins[i] = new Win(apps[i]);
        }
    }
}
