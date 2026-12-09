package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 单发红外追踪。默认关，管理员打开，只留最近 {@link #CAP} 条。
 * 世界卸载和停服清空。不在每 tick 写日志。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class IrShotTrace {

    public static final int CAP = 32;

    private static final IrShotTraceLine[] LINES = new IrShotTraceLine[CAP];
    private static int count;
    private static boolean enabled;

    private IrShotTrace() {}

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
        if (!on) clear();
    }

    public static void noteEntity(net.minecraft.world.entity.Entity entity, String stage, String detail) {
        if (entity == null) return;
        note(entity.getPersistentData().getLong(IrLaunchCueService.NBT_SHOT), stage, detail);
    }

    public static void note(long shotId, String stage, String detail) {
        if (!enabled || shotId == 0L) return;
        IrShotTraceLine line = new IrShotTraceLine();
        line.shotId = shotId;
        line.stage = stage == null ? "" : stage;
        line.detail = detail == null ? "" : detail;
        synchronized (LINES) {
            LINES[count % CAP] = line;
            count++;
        }
    }

    public static String dump() {
        StringBuilder out = new StringBuilder();
        synchronized (LINES) {
            int n = Math.min(count, CAP);
            int start = count - n;
            for (int i = 0; i < n; i++) {
                IrShotTraceLine line = LINES[(start + i) % CAP];
                if (line == null) continue;
                out.append(line.shotId).append(' ').append(line.stage).append(' ').append(line.detail).append('\n');
            }
        }
        return out.toString();
    }

    public static void clear() {
        synchronized (LINES) {
            for (int i = 0; i < CAP; i++) LINES[i] = null;
            count = 0;
        }
        com.yourname.radaraddon.guidance.ir.IrRackSeeker.clear();
        com.yourname.radaraddon.guidance.ir.IrScanBudget.clear();
        com.yourname.radaraddon.guidance.ir.IrSceneShips.clear();
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        clear();
        com.yourname.radaraddon.guidance.ir.IrFlightDiagnostics.clear();
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        clear();
        com.yourname.radaraddon.guidance.ir.IrFlightDiagnostics.clear();
    }
}
