package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeRules;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Desk indicators. No wall-clock estimates of campaign events and no gameplay effects. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public record HallInbox(boolean unread, boolean special, int remainingSeconds, boolean claimable) {
    private static final String DAILY = "com.verr1.taov.items.economy_daily.EconomyDailyScreen";
    private static final String STATS = "com.verr1.taov.foundation.data.TaovWorldStatsStorage";
    private static final String AD = "screen.taov_core.economy_daily.news.ads";
    private static final int WARNING_SECONDS = 10 * 60;

    // Client-thread state only. A remote client receives no edition identifier or news
    // before opening the actual paper. Figure/image synchronisation is not a news feed.
    private static WeakReference<ClientPacketListener> reader = new WeakReference<>(null);
    private static List<String> seen = List.of();
    private static boolean newEdition;
    private static long nextPoll;
    private static CompletableFuture<List<String>> pending;
    private static boolean warned;

    public HallInbox(boolean unread, boolean special, int remainingSeconds) {
        this(unread, special, remainingSeconds, false);
    }

    public boolean urgent() {
        return remainingSeconds > 0 && remainingSeconds <= WARNING_SECONDS;
    }

    public static HallInbox read(CompanySnapshot snapshot) {
        return fromSnapshot(snapshot, snapshot != null && snapshot.taovOk && checkPaper());
    }

    static HallInbox fromSnapshot(CompanySnapshot s, boolean unread) {
        if (s == null) return new HallInbox(false, false, -1);
        boolean offer = false;
        if (s.activeCount < s.maxActive) {
            for (var o : s.offers) {
                if (o.kind == CompanyContract.Kind.BOMB && o.strike != null
                        && StrikeRules.acceptCheck(s.contracts, o) == null) {
                    offer = true;
                    break;
                }
            }
        }
        int seconds = -1;
        boolean claimable = false;
        for (var c : s.contracts) {
            if (c.kind != CompanyContract.Kind.BOMB || c.claimed || c.failed || c.strike == null) continue;
            var d = c.strike;
            // StrikeOps.claim also settles a due strike between automatic settlement checks.
            // live() uses the frozen result after settlement. A fine never counts as a reward.
            if (!claimable && d.debt == 0 && (d.settled || d.due(s.gameTime)) && d.live().payout > 0) {
                claimable = true;
            }
            // StrikeOps settles shortly after reaching the target. No warning during that grace period.
            if (!c.active() || d.settled || d.reachedTick >= 0 || s.gameTime < d.startTick || s.gameTime >= d.deadlineTick) continue;
            long left = d.remaining(s.gameTime);
            int remaining = (int) Math.min(Integer.MAX_VALUE, 1 + (left - 1) / 20);
            if (seconds < 0 || remaining < seconds) seconds = remaining;
        }
        return new HallInbox(unread, offer, seconds, claimable);
    }

    private static boolean localSession(Minecraft mc) {
        var connection = mc.getConnection();
        if (reader.get() != connection) {
            reader = new WeakReference<>(connection);
            seen = List.of();
            pending = null;
            nextPoll = 0;
            warned = newEdition = false;
        }
        return connection != null && mc.level != null && mc.level.dimension() == Level.OVERWORLD
                && mc.getSingleplayerServer() != null;
    }

    private static boolean checkPaper() {
        Minecraft mc = Minecraft.getInstance();
        if (!localSession(mc)) return false;
        if (pending != null && pending.isDone()) {
            try {
                newEdition = hasNewLines(seen, pending.join());
            } catch (RuntimeException e) {
                unavailable(e);
            }
            pending = null;
        }
        long now = Util.getMillis();
        if (pending == null && now >= nextPoll && !warned) {
            nextPoll = now + 2000;
            var server = mc.getSingleplayerServer();
            if (server == null || !server.isRunning()) return false;
            // Never access a server-owned collection on the render thread, nor wait for the server.
            pending = server.submit(() -> {
                try {
                    Class<?> type = Class.forName(STATS);
                    Object storage = type.getMethod("get", ServerLevel.class).invoke(null, server.overworld());
                    Object world = type.getMethod("get", long.class).invoke(storage, 0L);
                    return headlines(world);
                } catch (ReflectiveOperationException | LinkageError e) {
                    throw new IllegalStateException("TAOV news access", e);
                }
            });
        }
        return newEdition;
    }

    /** Only a successfully opened current edition counts. A click, an editor or an archive does not. */
    @SubscribeEvent
    public static void opened(ScreenEvent.Init.Post event) {
        var screen = event.getScreen();
        if (!DAILY.equals(screen.getClass().getName()) || !localSession(Minecraft.getInstance())) return;
        pending = null; // Discard an older in-flight preview, if any.
        newEdition = false;
        try {
            var field = screen.getClass().getDeclaredField("worldStats");
            field.setAccessible(true);
            seen = headlines(field.get(screen));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            unavailable(e);
        }
    }

    private static void unavailable(Throwable e) {
        newEdition = false;
        if (!warned) LoggerFactory.getLogger("radaraddon").warn("[CHANNEL 07] Daily paper indicator unavailable", e);
        warned = true;
    }

    // NewsEntry and its arguments are records. Copy the message key and argument values, never
    // the server's mutable list. The TAOV item displays at most eleven entries.
    static List<String> headlines(Object world) throws ReflectiveOperationException {
        if (world == null || !(world.getClass().getField("news").get(world) instanceof List<?> news)) return List.of();
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < Math.min(11, news.size()); i++) {
            Object entry = news.get(i);
            if (entry == null) continue;
            String key = (String) entry.getClass().getMethod("key").invoke(entry);
            if (key == null || key.isBlank() || key.startsWith(AD)) continue;
            lines.add(entry.toString());
        }
        return List.copyOf(lines);
    }

    static boolean hasNewLines(List<String> read, List<String> current) {
        for (String line : current) {
            if (Collections.frequency(current, line) > Collections.frequency(read, line)) return true;
        }
        return false;
    }
}
