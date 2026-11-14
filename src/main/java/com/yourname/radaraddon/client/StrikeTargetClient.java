package com.yourname.radaraddon.client;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * 用户 11-10“接单后在 xaero's map 上画具体哪个城市是目标”：客户端记住本人进行中的轰炸合同目标
 * （每次收到电台快照都更新：打开电台、电台操作、登录、接单、结算时服务端推送）。顶层类，只存数据。
 */
public final class StrikeTargetClient {

    private static volatile List<StrikeTarget> targets = List.of();
    private static volatile List<String> labels = List.of();

    private StrikeTargetClient() {}

    public static void accept(CompanySnapshot s) {
        if (s == null) return;
        List<StrikeTarget> t = new ArrayList<>();
        List<String> l = new ArrayList<>();
        for (CompanyContract c : s.contracts) {
            if (c.kind != CompanyContract.Kind.BOMB || c.strike == null || c.claimed || c.strike.settled) continue;
            t.add(c.strike.target);
            l.add(c.strike.target.code + " " + c.strike.target.label());
        }
        targets = List.copyOf(t);
        labels = List.copyOf(l);
    }

    public static List<StrikeTarget> targets() {
        return targets;
    }

    public static List<String> labels() {
        return labels;
    }

    public static boolean any() {
        return !targets.isEmpty();
    }

    public static void clear() {
        targets = List.of();
        labels = List.of();
    }
}
