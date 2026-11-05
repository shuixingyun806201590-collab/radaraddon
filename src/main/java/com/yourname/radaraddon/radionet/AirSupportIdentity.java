package com.yourname.radaraddon.radionet;

import java.util.ArrayList;
import java.util.List;

/**
 * 队友机在 TAOV 黑板上的身份（PL-014 R6；用户 11-05 截图"召唤出来是红色名字"）。纯规则，离线可测。顶层类。
 * <p>TAOV 0.7.21 源码事实（docs/ai/reference/decompiled/taov-0.7.21，研究分支 research/taov-controlcraft-ai-20261025）：
 * <ul>
 * <li>头顶名牌颜色只看 {@code allies} 是否含观看玩家的键 {@code TaovTeamUtils.getPlayerDataKey}（有队用记分板队名，否则 UUID）：
 *     含则绿名绿血条，否则红名（{@code IslandWorker.tickBlackboardSync} → {@code ShipBlackboardGuiObject}）；{@code isFriendly}/{@code team} 不影响颜色。</li>
 * <li>TAOV 自己给玩家的 AI（{@code TaovAISpawningUtils.createAllyVehicle}）写 {@code team = allies[0] = 玩家键}、{@code hired = true}。</li>
 * </ul>
 * 同记分板队的玩家键相同，所以同队玩家也看到绿名；不同队（哪怕同电台网）看到红名，与 TAOV 一致。
 */
public final class AirSupportIdentity {
    private AirSupportIdentity() {}

    /** 黑板身份是否已是"召唤者的队友机"：队伍=召唤者键、allies 含它、hired、友好。 */
    public static boolean ok(String want, String team, List<String> allies, boolean hired, boolean friendly) {
        return want != null && !want.isEmpty() && want.equals(team) && allies != null && allies.contains(want) && hired && friendly;
    }

    /** 补上召唤者键后的 allies（总是新列表：反序列化出来的列表不一定可改）。 */
    public static List<String> withAlly(List<String> allies, String want) {
        List<String> out = allies == null ? new ArrayList<>() : new ArrayList<>(allies);
        if (want != null && !want.isEmpty() && !out.contains(want)) out.add(want);
        return out;
    }
}
