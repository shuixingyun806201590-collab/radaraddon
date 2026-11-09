package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;

import java.util.Collection;
import java.util.UUID;

/** 轰炸合同的纯规则（不引 Minecraft 服务端类型，离线可测）：欠款、同时进行数、接单门槛、计分过滤。 */
public final class StrikeRules {

    private StrikeRules() {}

    /** 公司未结清的轰炸罚款总额。 */
    public static int debt(Collection<CompanyContract> contracts) {
        int d = 0;
        for (CompanyContract c : contracts) {
            if (c.kind == CompanyContract.Kind.BOMB && c.strike != null && !c.claimed) d += Math.max(0, c.strike.debt);
        }
        return d;
    }

    public static int activeStrikes(Collection<CompanyContract> contracts) {
        int n = 0;
        for (CompanyContract c : contracts) {
            if (c.kind == CompanyContract.Kind.BOMB && c.strike != null && c.active()) n++;
        }
        return n;
    }

    /** 接任何合同前：有轰炸欠款就拒绝；接轰炸单时再看同时进行数。null = 可以接。 */
    public static String acceptCheck(Collection<CompanyContract> contracts, CompanyOffer offer) {
        int d = debt(contracts);
        if (d > 0) return "§c你还欠轰炸罚款 " + d + " 券，先到合同页结算";
        if (offer != null && offer.kind == CompanyContract.Kind.BOMB) {
            if (offer.strike == null) return "§c轰炸合同数据缺失，请刷新";
            if (activeStrikes(contracts) >= StrikeConfig.MAX_ACTIVE) return "§e同时只能进行 " + StrikeConfig.MAX_ACTIVE + " 个轰炸合同";
        }
        return null;
    }

    /** 爆炸进入计分的世界侧过滤：主世界、炸弹类（BOMBS_ONLY 时）。投弹人在 {@link #attribute} 里认。 */
    public static boolean admit(boolean overworld, boolean bomb) {
        if (!overworld) return false;
        return !StrikeConfig.BOMBS_ONLY || bomb;
    }

    /**
     * 这次爆炸记给谁：认得出投弹人就是他；认不出时，接单人离爆点（水平）不超过 {@link StrikeConfig#FALLBACK_REACH} 就算接单人。
     * @param acceptorDist 接单人到爆点的水平距离（不在线传 +∞）
     */
    public static UUID attribute(UUID owner, UUID acceptor, double acceptorDist) {
        if (owner != null) return owner;
        return acceptor != null && acceptorDist <= StrikeConfig.FALLBACK_REACH ? acceptor : null;
    }

    /** 投弹人能否给这张合同记分：必须是本公司成员；COUNT_COMPANY_MEMBERS=false 时只认接单人。 */
    public static boolean creditable(StrikeContractData d, UUID owner, boolean ownerInCompany) {
        if (d == null || owner == null || !ownerInCompany) return false;
        return StrikeConfig.COUNT_COMPANY_MEMBERS || owner.equals(d.acceptedBy);
    }
}
