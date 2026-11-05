package com.yourname.radaraddon.radionet;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignBodies;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 队友机的 TAOV 生成与身份（PL-014 R6）。走 TAOV 自己的 API（与 /cai spawn、GroundTaovSpawn 同路径），黑板写召唤者的队伍且友好；
 * 缺蓝图不生成（防空壳）；生成失败而 TAOV 仍给了船号时删掉孤儿船。只读已加载区块。顶层类，只在召唤时加载。
 */
public final class AirSupportSpawn {

    /** 生成点四周这么多区块必须已加载（不主动加载）。 */
    static final int CHUNKS_READY = 2;
    /** 生成体积半宽（格）：机体加余量，必须全是空气。 */
    static final int CLEAR_XZ = 10, CLEAR_Y = 6;

    private AirSupportSpawn() {}

    /** 召唤点周围区块都已加载。 */
    static boolean chunksReady(ServerLevel l, Vec3 at) {
        int cx = net.minecraft.util.Mth.floor(at.x) >> 4, cz = net.minecraft.util.Mth.floor(at.z) >> 4;
        for (int x = -CHUNKS_READY; x <= CHUNKS_READY; x++)
            for (int z = -CHUNKS_READY; z <= CHUNKS_READY; z++)
                if (l.getChunkSource().getChunkNow(cx + x, cz + z) == null) return false;
        return true;
    }

    /** 生成体积全是空气（只看已加载区块；未加载算不空）。 */
    static boolean clear(ServerLevel l, Vec3 at) {
        BlockPos c = BlockPos.containing(at);
        for (BlockPos b : BlockPos.betweenClosed(c.offset(-CLEAR_XZ, -CLEAR_Y, -CLEAR_XZ), c.offset(CLEAR_XZ, CLEAR_Y, CLEAR_XZ))) {
            var chunk = l.getChunkSource().getChunkNow(b.getX() >> 4, b.getZ() >> 4);
            if (chunk == null || !chunk.getBlockState(b).isAir()) return false;
        }
        return true;
    }

    /** jar 里有这份蓝图且 TAOV 已载入它的结构文件。 */
    static boolean available(String key) {
        AIVehicleUnit t = CampaignBodies.find(key);
        return t != null && !TaovAiBridge.schematicMissing(t.namespace + "-" + t.name);
    }

    /** 在 {@code pos} 生成蓝图 {@code key}，队伍 {@code team}、友好；{@code out[0]} 得船号。成功返回 null，否则原因。 */
    static String spawn(ServerLevel l, String key, Vec3 pos, String team, long[] out) {
        return spawn(l, key, pos, team, true, out);
    }

    /** {@code friendly=false} 只给自检刷敌方靶机用。 */
    static String spawn(ServerLevel l, String key, Vec3 pos, String team, boolean friendly, long[] out) {
        AIVehicleUnit template = CampaignBodies.find(key);
        if (template == null || TaovAiBridge.schematicMissing(template.namespace + "-" + template.name)) return "TAOV 没有蓝图 " + key;
        if (!TaovAiBridge.ensurePoolSlot(l)) return "TAOV AI 池没有空位";
        AIVehicleBlackboard bb = info(template, team);
        bb.isFriendly = friendly;
        AISpawnResult r = TaovAISpawningUtils.spawnVehicleFromUnit(template, pos, l, bb);
        if (r == null || r.status != AISpawnResult.Status.SUCCESS || r.id <= 0) {
            if (r != null && r.id > 0) {
                com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l, r.id);
                com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l, r.id);
            }
            return "TAOV 拒绝生成（" + (r == null ? "null" : r.status) + "）";
        }
        out[0] = r.id;
        return null;
    }

    private static AIVehicleBlackboard info(AIVehicleUnit template, String team) {
        AIVehicleBlackboard bb = AIVehicleBlackboard.getDefault();
        bb.namespace = template.namespace;
        bb.name = template.name;
        bb.type = template.vehicleType;
        bb.profession = template.profession;
        bb.strength = template.strengthReference;
        bb.team = team == null ? "" : team;
        bb.dropLoots = false;
        bb.maxTime = -1;
        bb.isInBattle = false;
        bb.isFriendly = true;
        bb.targetingType = AITargetingTypes.NORMAL;
        bb.generateDistance = 4000;
        return bb;
    }

    /** TAOV 可能改写黑板：队伍不对就按召唤者队伍、友好重写（战役 keepInfo 同法）。 */
    static void keepInfo(Object ship, String key, String team) {
        if (!(ship instanceof org.valkyrienskies.core.api.ships.ServerShip vs)) return;
        var network = com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.getOrCreate(vs);
        var info = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        if (info != null && team.equals(info.team) && info.isFriendly) return;
        AIVehicleUnit template = CampaignBodies.find(key);
        if (template == null) return;
        network.getAttachedData().set(TaovAISpawningUtils.AI_INFO, info(template, team));
    }
}
