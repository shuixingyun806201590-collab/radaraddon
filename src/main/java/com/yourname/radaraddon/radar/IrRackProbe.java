package com.yourname.radaraddon.radar;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.guidance.ir.IrProbeSample;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;

/** Server-thread diagnostic for the actual player's HUD request. Never issues an extra scan. */
public final class IrRackProbe {
    private static ServerPlayer owner;
    private static ServerLevel level;
    private static long wanted, nextReport, expires;
    private static IrProbeSample sample;
    private static boolean sampled;
    private static int requests;

    private IrRackProbe() {}

    public static int start(CommandSourceStack source, long target) throws CommandSyntaxException {
        if (!source.hasPermission(2)) return 0;
        ServerPlayer player = source.getPlayerOrException();
        if (owner != null && owner != player) owner.sendSystemMessage(Component.literal("[IR] 另一位操作者已开始诊断，原探针结束。"));
        clear();
        owner = player;
        level = player.serverLevel();
        wanted = target;
        nextReport = level.getGameTime() + 20;
        expires = level.getGameTime() + 400;
        source.sendSuccess(() -> Component.literal("[IR] 已开始 20 秒诊断，保持挂架预热。每秒一条，"
                + (target == 0 ? "自动显示当前扫描轴附近船号" : "跟踪 VS 船 #" + target)
                + "。详细信息在服务端 latest.log 的 [ir-probe] 行；/radar_airborne ir off 提前结束。"), false);
        return 1;
    }

    public static IrProbeSample begin(ServerPlayer player, BlockPos rack, int rail, int seq, int epoch) {
        if (owner != player || player.serverLevel() != level || !player.hasPermissions(2)) return null;
        requests++;
        if (sampled) return null;
        IrProbeSample current = new IrProbeSample(wanted, rack.toShortString(), rail, seq, epoch);
        IrProbeSample.open(current);
        return current;
    }

    public static void finish(IrProbeSample current) {
        if (current == null) return;
        IrProbeSample.close();
        sample = current;
        // A cached observation can land exactly on the reporting phase every second. Let the
        // next real scan replace it; keep the cached reason if the budget stays exhausted.
        sampled = current.scanned || current.reuse == null;
    }

    public static void tick() {
        if (owner == null) return;
        if (owner.serverLevel() != level || !owner.hasPermissions(2)) { clear(); return; }
        long now = level.getGameTime();
        if (now < nextReport) return;
        String line = sample == null ? "[IR] 本秒没有收到此玩家的红外挂架观测请求，检查挂架选择和预热状态。" : sample.summary();
        line += " 请求=" + requests;
        owner.sendSystemMessage(Component.literal(sample == null ? "[IR] 未收到预热请求。" : sample.chat()));
        RadarAddonMod.LOGGER.info("[ir-probe] {}", line);
        sample = null;
        sampled = false;
        requests = 0;
        nextReport = now + 20;
        if (now >= expires) {
            owner.sendSystemMessage(Component.literal("[IR] 20 秒诊断已结束。"));
            clear();
        }
    }

    public static int stop(CommandSourceStack source) throws CommandSyntaxException {
        if (!source.hasPermission(2) || source.getPlayerOrException() != owner) return 0;
        clear();
        source.sendSuccess(() -> Component.literal("[IR] 诊断已关闭。"), false);
        return 1;
    }

    public static void logout(UUID player) {
        if (owner != null && owner.getUUID().equals(player)) clear();
    }

    public static void clear() {
        sample = null;
        sampled = false;
        requests = 0;
        owner = null;
        level = null;
    }
}
