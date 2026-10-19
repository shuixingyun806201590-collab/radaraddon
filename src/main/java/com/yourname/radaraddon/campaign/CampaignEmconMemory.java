package com.yourname.radaraddon.campaign;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 单部节点雷达对来袭反辐射弹的短期记忆（不存档；重启后只按 restartAfter 开机）。 */
public final class CampaignEmconMemory {
    /** ARM 弹 id → 首次探测 tick。 */
    public final Map<UUID,Long> firstSeen=new HashMap<>();
    /** ARM 弹 id → 按最后一次探测估算的到达 tick。 */
    public final Map<UUID,Long> arrival=new HashMap<>();
    public void clear(){firstSeen.clear();arrival.clear();}
}
