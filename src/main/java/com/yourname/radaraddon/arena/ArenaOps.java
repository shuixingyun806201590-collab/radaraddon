package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.network.ArenaMatchHudPacket;
import com.yourname.radaraddon.network.ArenaMatchOpenPacket;
import com.yourname.radaraddon.network.ArenaOpenPacket;
import com.yourname.radaraddon.network.ArenaResultPacket;
import com.yourname.radaraddon.network.ArenaSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.shipyard.PlayerYardProfile;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.shipyard.StoredShipRecord;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ArenaOps {

    private ArenaOps() {}

    public static boolean isBusy(ServerPlayer player) {
        return ArenaRoom.get().isInMatch(player.getUUID());
    }

    public static boolean blocksShipYard(ServerPlayer player) {
        return isBusy(player);
    }

    public static void openGui(ServerPlayer player) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new ArenaOpenPacket(buildSnapshot(player)));
    }

    public static void syncAll(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        if (room.isBusyState()) {
            // 交战中：只同步房间内玩家，避免打扰主世界无关玩家
            for (ArenaParticipant ap : room.all()) {
                if (ap.isDevBot) continue;
                ServerPlayer sp = server.getPlayerList().getPlayer(ap.playerId);
                if (sp != null) sync(sp);
            }
            return;
        }
        int synced = 0;
        for (ArenaParticipant ap : room.all()) {
            if (ap.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(ap.playerId);
            if (sp != null) {
                sync(sp);
                synced++;
            }
        }
        // 硬重置后席位为空：仍推一次给在线玩家，方便已打开大厅 GUI 的人刷新
        if (synced == 0) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                sync(p);
            }
        }
    }

    public static void sync(ServerPlayer player) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new ArenaSyncPacket(buildSnapshot(player)));
    }

    public static ArenaSnapshot buildSnapshot(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        ArenaSnapshot s = new ArenaSnapshot();
        s.state = room.state;
        s.statusLine = room.statusLine;
        s.countdownLeft = room.countdownTicks / 20;
        s.matchLeft = room.matchTicksLeft / 20;
        s.selfId = player.getUUID();
        s.inMatch = room.isInMatch(player.getUUID());
        ArenaParticipant self = room.get(player.getUUID());
        if (self != null) {
            s.selfSide = self.side;
            s.selfReady = self.ready;
            s.selectedShipId = self.shipStorageId == null ? new UUID(0, 0) : self.shipStorageId;
        }
        if (room.hostId != null) {
            ArenaParticipant h = room.get(room.hostId);
            s.hostName = h != null ? h.name : "";
        }
        s.canStart = room.canStartNormal() && room.hostId != null
                && room.hostId.equals(player.getUUID()) && room.state == ArenaState.OPEN;
        s.loseHpPercent = room.loseHpPercent;
        s.devToolsEnabled = room.devToolsEnabled;
        s.canUseDev = canUseDevTools(player);
        s.pveMode = room.pveMode;
        boolean isHost = room.hostId != null && room.hostId.equals(player.getUUID());
        s.canAddAiBot = room.state == ArenaState.OPEN
                && (isHost || s.canUseDev || self != null);
        s.canTogglePve = room.state == ArenaState.OPEN && (isHost || self != null || s.canUseDev);

        fillSlots(s.blue, room.blueSlots());
        fillSlots(s.red, room.redSlots());
        fillSlots(s.spec, room.specSlots());

        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        for (StoredShipRecord r : prof.vault) {
            if (r.listed) continue;
            int blocks = r.blueprint == null ? 0 : r.blueprint.blockCount;
            s.myShips.add(new ArenaSnapshot.ShipOption(r.storageId,
                    r.displayName == null ? "?" : r.displayName, blocks));
        }
        java.util.List<String> loaded = TaovAiBridge.isPresent()
                ? TaovAiBridge.listLoadedKeys() : java.util.Collections.emptyList();
        s.aiSchematics.addAll(ArenaAiCatalog.mergeLoaded(loaded));
        return s;
    }

    private static void fillSlots(List<ArenaSnapshot.SlotView> out, ArenaParticipant[] arr) {
        for (ArenaParticipant p : arr) {
            if (p == null) {
                out.add(new ArenaSnapshot.SlotView(null, "", false, "", true, false, false));
            } else {
                boolean bot = p.isDevBot || (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank());
                out.add(new ArenaSnapshot.SlotView(p.playerId, p.name, p.ready, p.shipName, false, p.dead, bot));
            }
        }
    }

    public static String join(ServerPlayer player, ArenaSide side) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战进行中";
        if (room.pveMode && side == ArenaSide.RED) {
            return "§cPVE 模式：玩家只能加入 BLUE 或观战；请用「AI→RED」添加敌人";
        }
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null) p = new ArenaParticipant(player.getUUID());
        p.name = player.getGameProfile().getName();
        String err = room.join(p, side);
        if (err != null) return err;
        syncAll(player.server);
        return "§a已加入 " + ArenaRoom.sideLabel(side)
                + (side == ArenaSide.SPEC ? "（开战自动观察模式）" : "")
                + (room.pveMode && side == ArenaSide.BLUE ? " · PVE" : "");
    }

    /** 开关 PVE：玩家仅 BLUE/SPEC，红方自定义 AI 数量与型号 */
    public static String setPveMode(ServerPlayer player, boolean enabled) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战中无法切换 PVE";
        ArenaParticipant self = room.get(player.getUUID());
        boolean isHost = room.hostId != null && room.hostId.equals(player.getUUID());
        if (!isHost && self == null && !canUseDevTools(player)) {
            return "§c请先入座（或房主）再切换 PVE";
        }
        room.pveMode = enabled;
        int moved = 0;
        if (enabled) {
            moved = room.relocateHumanRedToSpec();
            room.statusLine = "PVE 模式 · 玩家 BLUE/观战 · RED 仅 AI";
        } else {
            room.statusLine = "PVP 模式 · 等待玩家加入";
        }
        syncAll(player.server);
        String extra = moved > 0 ? " · 已将 " + moved + " 名红方玩家移至观战" : "";
        return enabled
                ? "§a已开启 PVE" + extra + " · 用 AI→RED 配置敌人"
                : "§e已关闭 PVE，恢复双队对战";
    }

    public static String leave(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null) return "§c不在大厅";

        // 观战席：对战中也可退出并送回
        if (room.isBusyState()) {
            if (p.side != ArenaSide.SPEC) {
                return "§c战斗员对战中不能离开，请投降或等待结束";
            }
            return leaveSpectatorDuringMatch(player, p);
        }

        room.leaveInternal(player.getUUID(), true);
        syncAll(player.server);
        return "§e已离开大厅";
    }

    /** 对战中退出观战：还原背包/模式并送回原位 */
    private static String leaveSpectatorDuringMatch(ServerPlayer player, ArenaParticipant p) {
        ArenaRoom room = ArenaRoom.get();
        if (p.inventorySnapshot != null) {
            ArenaInventoryGuard.clearAll(player);
            ArenaInventoryGuard.restore(player, p.inventorySnapshot);
            p.inventorySnapshot = null;
        }
        ArenaRestoreBackup.clear(player);

        ServerLevel home = resolveLevel(player.server, p.returnDim);
        if (home == null) home = player.server.overworld();
        Vec3 pos = p.returnPos != null ? p.returnPos : home.getSharedSpawnPos().getCenter();
        player.teleportTo(home, pos.x, pos.y, pos.z, p.returnYRot, p.returnXRot);
        GameType mode = p.previousGameMode != null ? p.previousGameMode : GameType.SURVIVAL;
        player.setGameMode(mode);

        room.leaveInternal(player.getUUID(), true);

        ArenaMatchHud empty = new ArenaMatchHud();
        empty.state = ArenaState.OPEN;
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new ArenaMatchHudPacket(empty));

        syncAll(player.server);
        broadcast(player.server, "§7[对战] " + p.name + " 退出观战");
        return "§e已退出观战";
    }

    public static String setDevToolsEnabled(ServerPlayer player, boolean enabled) {
        if (!player.hasPermissions(3)) {
            return "§c需要权限等级 3（OP）才能开关开发者模式";
        }
        ArenaRoom.get().devToolsEnabled = enabled;
        syncAll(player.server);
        return enabled
                ? "§a[DEV] 开发者模式已开启 · 可用大厅里的 DEV单人测"
                : "§e[DEV] 开发者模式已关闭 · 普通玩家无法单人测试";
    }

    public static boolean canUseDevTools(ServerPlayer player) {
        return ArenaRoom.get().devToolsEnabled && player.hasPermissions(3);
    }

    public static String selectShip(ServerPlayer player, UUID storageId) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战中无法选船";
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null || !p.isFighter()) return "§c请先加入蓝/红方";
        StoredShipRecord rec = findShip(player, storageId);
        if (rec == null || rec.blueprint == null) return "§c找不到该保管船";
        if (rec.listed) return "§c上架中的船不能出战";
        p.shipStorageId = storageId;
        p.shipName = rec.displayName;
        p.ready = false;
        syncAll(player.server);
        return "§a已选择: " + p.shipName;
    }

    public static String ready(ServerPlayer player, boolean ready) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战中";
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null || !p.isFighter()) return "§c请先加入战斗席";
        if (ready) {
            if (p.shipStorageId == null) return "§c请先选船";
            String invErr = ArenaInventoryGuard.validateEmptyable(player);
            if (invErr != null) return invErr;
        }
        p.ready = ready;
        syncAll(player.server);
        return ready ? "§a已准备" : "§e取消准备";
    }

    public static String start(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c已经开始";
        if (room.hostId == null || !room.hostId.equals(player.getUUID())) {
            return "§c只有房主可以开始";
        }
        if (!room.canStartNormal()) {
            if (room.pveMode) {
                return "§cPVE 需要：蓝方有人准备选船，且红方至少 1 个 AI";
            }
            return "§c需要蓝红双方都至少有一人，且各有一人准备";
        }
        return beginMatch(player.server, false);
    }

    /** 单人开发测试：需开发者模式 + 权限3；保留当前席位意图与选中的船 */
    public static String devSolo(ServerPlayer player) {
        if (!canUseDevTools(player)) {
            return "§c单人测试不可用：需 OP3 执行 /vsphys arena devmode on，且自身权限≥3";
        }
        if (EventPlatform.active(player.server)) return "§c请先结束战术活动，再开启竞技场";
        ArenaRoom room = ArenaRoom.get();
        ArenaParticipant prev = room.get(player.getUUID());
        ArenaSide prefer = prev != null ? prev.side : ArenaSide.NONE;
        if (prefer != ArenaSide.SPEC && prefer != ArenaSide.RED) {
            prefer = ArenaSide.BLUE;
        }
        UUID preferShip = prev != null ? prev.shipStorageId : null;

        if (room.isBusyState()) {
            forceAbort(player.server, "§e开发重置：中止上一场", true);
        }
        int keepLose = room.loseHpPercent;
        room.hardReset();
        room.setLoseHpPercent(keepLose);

        StoredShipRecord rec = preferShip != null ? findShip(player, preferShip) : null;
        if (rec == null || rec.blueprint == null || rec.listed) {
            rec = firstVaultShip(player);
        }
        if (rec == null) {
            return "§c保管库没有可出战的船，请先 /myship 入库一艘";
        }

        if (prefer == ArenaSide.SPEC) {
            UUID botId = UUID.nameUUIDFromBytes(("arena-dev-target:" + player.getUUID()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ArenaParticipant target = new ArenaParticipant(botId);
            target.name = "DEV-TARGET";
            target.isDevBot = true;
            room.join(target, ArenaSide.BLUE);
            target.shipStorageId = rec.storageId;
            target.shipName = rec.displayName;
            target.ready = true;

            ArenaParticipant self = new ArenaParticipant(player.getUUID());
            self.name = player.getGameProfile().getName();
            room.join(self, ArenaSide.SPEC);
            room.hostId = player.getUUID();
            room.devMatch = true;
            room.statusLine = "DEV 观战测：你在 SPEC · 船在 BLUE";
            syncAll(player.server);
            String msg = beginMatch(player.server, true);
            return "§a[DEV·SPEC] " + msg;
        }

        ArenaSide side = prefer == ArenaSide.RED ? ArenaSide.RED : ArenaSide.BLUE;
        ArenaParticipant self = new ArenaParticipant(player.getUUID());
        self.name = player.getGameProfile().getName();
        room.join(self, side);
        room.hostId = player.getUUID();
        self.shipStorageId = rec.storageId;
        self.shipName = rec.displayName;
        self.ready = true;
        room.devMatch = true;
        room.statusLine = "DEV 单人：" + ArenaRoom.sideLabel(side) + " · " + rec.displayName;
        syncAll(player.server);

        String msg = beginMatch(player.server, true);
        return "§a[DEV] " + msg;
    }

    public static String adjustLoseHp(ServerPlayer player, int delta) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战中不能改判负线";
        ArenaParticipant self = room.get(player.getUUID());
        if (self == null) return "§c请先入座";
        // 房主或任意已入座者可调（单房间防呆）
        room.setLoseHpPercent(room.loseHpPercent + delta);
        syncAll(player.server);
        return "§a判负线: 低于 " + room.loseHpPercent + "% 完整度判负";
    }

    /** 大厅添加 TAOV AI 机器人到 BLUE/RED */
    public static String addAiBot(ServerPlayer player, ArenaSide side, String schematicKey) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战中无法添加";
        if (side != ArenaSide.BLUE && side != ArenaSide.RED) return "§c只能加入 BLUE/RED";
        if (room.pveMode && side != ArenaSide.RED) {
            return "§cPVE 模式：AI 只能加入 RED";
        }
        boolean isHost = room.hostId != null && room.hostId.equals(player.getUUID());
        ArenaParticipant self = room.get(player.getUUID());
        if (!isHost && !canUseDevTools(player) && self == null) {
            return "§c请先入座（或房主/DEV）再添加 AI";
        }
        String key = schematicKey == null ? "" : schematicKey.trim();
        if (key.isEmpty() || !ArenaAiCatalog.isKnown(key)) {
            return "§c请先选择有效的 AI 示意图";
        }
        if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(key)) {
            if (!com.yourname.radaraddon.arena.ai.PvpAiBridge.isSchematicLoaded(key)) {
                return "§c未知原生 AI 示意图";
            }
        } else if (!TaovAiBridge.isPresent()) {
            return "§c未安装 taov_core：请改选 radaraddon-surface_chaser / air_skirmisher";
        } else if (!TaovAiBridge.isSchematicLoaded(key)) {
            return "§c示意图未加载（确认 ai_schematics 目录有 " + key + ".nbt）";
        }
        UUID botId = UUID.randomUUID();
        ArenaParticipant bot = new ArenaParticipant(botId);
        bot.isDevBot = true;
        bot.aiSchematicKey = key;
        bot.shipName = ArenaAiCatalog.displayName(key);
        bot.name = "AI-" + bot.shipName;
        if (bot.name.length() > 28) bot.name = bot.name.substring(0, 28);
        String err = room.join(bot, side);
        if (err != null) return err;
        bot.ready = true;
        bot.aiSchematicKey = key;
        bot.shipName = ArenaAiCatalog.displayName(key);
        room.statusLine = ArenaRoom.sideLabel(side) + " +AI " + bot.shipName
                + (room.pveMode ? " · PVE" : "");
        syncAll(player.server);
        return "§a已添加 AI → " + side.name() + " · " + bot.shipName;
    }

    /** 移除大厅中的机器人席位 */
    public static String removeBot(ServerPlayer player, UUID botId) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.OPEN) return "§c对战中无法移除";
        boolean isHost = room.hostId != null && room.hostId.equals(player.getUUID());
        ArenaParticipant self = room.get(player.getUUID());
        if (!isHost && !canUseDevTools(player) && self == null) {
            return "§c请先入座（或房主/DEV）再移除 AI";
        }
        ArenaParticipant p = room.get(botId);
        if (p == null || !p.isDevBot) return "§c目标不是机器人";
        room.leaveInternal(botId, false);
        syncAll(player.server);
        return "§e已移除 AI · " + p.name;
    }

    public static String surrender(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.LIVE && room.state != ArenaState.COUNTDOWN) {
            return "§c当前不能投降";
        }
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null || !p.isFighter()) return "§c你不是参赛者";
        ArenaSide loser = p.side;
        ArenaSide winner = loser == ArenaSide.BLUE ? ArenaSide.RED : ArenaSide.BLUE;
        endMatch(player.server, winner, "§6" + p.name + " 投降 · " + winner.name() + " 获胜");
        return "§e已投降";
    }

    private static String beginMatch(MinecraftServer server, boolean dev) {
        ArenaRoom room = ArenaRoom.get();
        String pre = preflight(server, room, dev);
        if (pre != null) return pre;

        ServerLevel arena = resolveArenaLevel(server);
        if (arena == null) {
            return "§c找不到对战维度 radaraddon:arena_sea（请确认 mod 资源已加载；新维度需进一次世界/重启服务端）";
        }

        // 未选船的战斗席 → 观战
        for (ArenaSide side : new ArenaSide[]{ArenaSide.BLUE, ArenaSide.RED}) {
            for (ArenaParticipant p : new ArrayList<>(room.fighters(side))) {
                if (p.isDevBot) continue;
                if (p.shipStorageId == null) {
                    ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
                    if (sp != null) {
                        room.leaveInternal(p.playerId, false);
                        ArenaParticipant np = new ArenaParticipant(p.playerId);
                        np.name = p.name;
                        room.join(np, ArenaSide.SPEC);
                    }
                }
            }
        }

        // 预检后再确认仍有可部署战斗员
        if (!dev && room.fighters(ArenaSide.BLUE).isEmpty()) {
            return "§c蓝方无人可出战";
        }
        if (!dev && room.fighters(ArenaSide.RED).isEmpty()) {
            return "§c红方无人可出战";
        }

        room.state = ArenaState.LOCKING;
        room.devMatch = dev;
        room.statusLine = dev ? "DEV 开战中（无红方要求）…"
                : (room.pveMode ? "PVE 锁定中…" : "锁定中…");
        room.matchTicksLeft = ArenaConfig.MATCH_TICKS;
        room.countdownTicks = ArenaConfig.COUNTDOWN_TICKS;
        room.elapsedTicks = 0;
        room.intelTicksLeft = 0; // 开战立刻给一次情报
        room.intelReady = false;
        ArenaTeamRegistry.beginMatch();

        // 快照 + 清空背包
        for (ArenaParticipant p : room.all()) {
            if (p.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp == null) continue;
            p.previousGameMode = sp.gameMode.getGameModeForPlayer();
            p.returnPos = sp.position();
            p.returnDim = sp.level().dimension().location().toString();
            p.returnYRot = sp.getYRot();
            p.returnXRot = sp.getXRot();
            p.inventorySnapshot = ArenaInventoryGuard.snapshot(sp);
            // 磁盘备份：断线/关服/崩溃后内存快照会丢，下次登录由 ArenaRestoreBackup 还原
            ArenaRestoreBackup.write(sp, p);
            ArenaInventoryGuard.clearAll(sp);
            if (p.isFighter()) {
                ArenaTeamRegistry.bindPlayer(p.playerId, p.side);
            }
        }

        // 部署投影船（空货舱）
        int bi = 0, ri = 0;
        for (ArenaParticipant p : room.fighters(ArenaSide.BLUE)) {
            BlockPos origin = teamOrigin(true, bi++);
            String err = deployFor(server, arena, p, origin);
            if (err != null) {
                forceAbort(server, "§c蓝方部署失败: " + p.name + " · " + err);
                return "§c部署失败: " + err;
            }
        }
        for (ArenaParticipant p : room.fighters(ArenaSide.RED)) {
            BlockPos origin = teamOrigin(false, ri++);
            String err = deployFor(server, arena, p, origin);
            if (err != null) {
                forceAbort(server, "§c红方部署失败: " + p.name + " · " + err);
                return "§c部署失败: " + err;
            }
        }

        // 传送玩家
        for (ArenaParticipant p : room.all()) {
            if (p.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp == null) continue;
            if (p.side == ArenaSide.SPEC) {
                sp.teleportTo(arena, ArenaConfig.ARENA_ORIGIN_X, ArenaConfig.DEPLOY_Y + 20,
                        ArenaConfig.ARENA_ORIGIN_Z, sp.getYRot(), sp.getXRot());
                sp.setGameMode(GameType.SPECTATOR);
            } else if (p.isFighter()) {
                BlockPos near = p.side == ArenaSide.BLUE
                        ? teamOrigin(true, Math.max(0, p.slotIndex))
                        : teamOrigin(false, Math.max(0, p.slotIndex));
                sp.teleportTo(arena, near.getX() + 0.5, near.getY() + 4, near.getZ() + 0.5,
                        p.side == ArenaSide.BLUE ? -90f : 90f, 0f);
                sp.setGameMode(GameType.SURVIVAL);
                sp.setHealth(sp.getMaxHealth());
                sp.getFoodData().setFoodLevel(20);
            }
        }

        room.state = ArenaState.COUNTDOWN;
        room.statusLine = "倒计时";
        broadcast(server, "§b[对战] 倒计时开始 · 按 H 打开赛中面板");
        syncAll(server);
        refreshIntel(server);
        syncMatchHudAll(server);
        openMatchHudForAll(server);
        return "§a对战已开始";
    }

    /** @return null=成功，否则失败原因 */
    private static String deployFor(MinecraftServer server, ServerLevel arena,
                                    ArenaParticipant p, BlockPos origin) {
        if (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank()) {
            return deployAi(arena, p, origin);
        }
        AircraftBlueprint bp = resolveBlueprint(server, p);
        if (bp == null) return "找不到蓝图";
        // 原点再抬高一点，大船不要戳到海底
        int lift = Math.max(0, bp.sizeY / 2);
        BlockPos at = origin.above(lift);
        Object[] out = new Object[1];
        String err = BlueprintIO.deployForArena(arena, bp, at, Rotation.NONE, out);
        if (err != null) return err;
        Object ship = out[0];
        p.shipEntityId = VS2ReflectionHelper.getShipId(ship);
        // 采样船坞实心方块坐标，之后 O(n) 统计血量，避免整 AABB 体扫
        p.trackedBlockKeys = sampleSolidKeys(arena, ship);
        int counted = countTrackedBlocks(arena, ship, p.trackedBlockKeys);
        int fromBp = Math.max(bp.blocks == null ? 0 : bp.blocks.size(), Math.max(0, bp.blockCount));
        p.initialBlocks = Math.max(1, counted > 0 ? counted : fromBp);
        p.currentBlocks = p.initialBlocks;
        if (bp.blockCount != p.initialBlocks) bp.blockCount = p.initialBlocks;
        bp.ensurePreview();
        if (bp.previewTop != null && bp.previewTop.length == AircraftBlueprint.PREVIEW_BYTES) {
            p.previewTop = bp.previewTop.clone();
        }
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        if (pos != null) {
            p.shipX = pos.x;
            p.shipZ = pos.z;
        }
        if (p.shipEntityId <= 0) return "船 ID 无效";
        ArenaTeamRegistry.bindShip(p.shipEntityId, p.side);
        return null;
    }

    private static String deployAi(ServerLevel arena, ArenaParticipant p, BlockPos origin) {
        String key = p.aiSchematicKey;
        if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(key)) {
            return deployNativeAi(arena, p, origin);
        }
        return deployTaovAi(arena, p, origin);
    }

    private static String deployNativeAi(ServerLevel arena, ArenaParticipant p, BlockPos origin) {
        String key = p.aiSchematicKey;
        boolean airHint = com.yourname.radaraddon.arena.ai.PvpAiCatalog.isAir(key);
        double y = origin.getY() + (airHint ? ArenaConfig.AI_AIR_EXTRA_Y : ArenaConfig.AI_SEA_EXTRA_Y);
        Vec3 at = new Vec3(origin.getX() + 0.5, y, origin.getZ() + 0.5);
        String[] err = new String[1];
        long id = com.yourname.radaraddon.arena.ai.PvpAiBridge.spawn(
                arena, key, at, p.side, p.playerId, err);
        if (id <= 0) return err[0] != null ? err[0] : "原生 AI 生成失败";
        p.shipEntityId = id;
        ArenaTeamRegistry.bindShip(id, p.side);
        Object ship = VS2ReflectionHelper.getShipById(arena, id);
        p.trackedBlockKeys = sampleSolidKeys(arena, ship);
        int counted = countTrackedBlocks(arena, ship, p.trackedBlockKeys);
        p.initialBlocks = Math.max(1, counted > 0 ? counted : 80);
        p.currentBlocks = p.initialBlocks;
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        if (pos != null) {
            p.shipX = pos.x;
            p.shipZ = pos.z;
        } else {
            p.shipX = at.x;
            p.shipZ = at.z;
        }
        return null;
    }

    private static String deployTaovAi(ServerLevel arena, ArenaParticipant p, BlockPos origin) {
        String key = p.aiSchematicKey;
        boolean airHint = key != null && looksLikeAirSchematic(key);
        double y = origin.getY() + (airHint ? ArenaConfig.AI_AIR_EXTRA_Y : ArenaConfig.AI_SEA_EXTRA_Y);
        Vec3 at = new Vec3(origin.getX() + 0.5, y, origin.getZ() + 0.5);
        String[] err = new String[1];
        long spawnId = TaovAiBridge.spawn(arena, key, at, err);
        if (spawnId <= 0) return err[0] != null ? err[0] : "AI 生成失败";
        Object ship = VS2ReflectionHelper.getShipById(arena, spawnId);
        long vsId = ship != null ? VS2ReflectionHelper.getShipId(ship) : -1L;
        long id = vsId > 0 ? vsId : spawnId;
        p.shipEntityId = id;
        TaovAiBridge.tagArenaSide(id, p.side);
        ArenaTeamRegistry.bindShip(id, p.side);
        if (spawnId > 0 && spawnId != id) {
            ArenaTeamRegistry.bindShip(spawnId, p.side);
            TaovAiBridge.tagArenaSide(spawnId, p.side);
        }

        // 部署后再看是否空战脑；是则抬高重传
        if (!airHint && TaovAiBridge.looksLikeAircraft(id)) {
            Vec3 airAt = new Vec3(at.x, origin.getY() + ArenaConfig.AI_AIR_EXTRA_Y, at.z);
            TaovAiBridge.forceTeleportTo(arena, id, airAt, new org.joml.Quaterniond());
            at = airAt;
        }

        // 倒计时内静止，减少同队互撞
        TaovAiBridge.setShipStatic(id, true);

        ship = VS2ReflectionHelper.getShipById(arena, id);
        p.trackedBlockKeys = sampleSolidKeys(arena, ship);
        int counted = countTrackedBlocks(arena, ship, p.trackedBlockKeys);
        // AI 舰血量仍走现有采样；距离过远会由 TAOV 原机制卸载判负，不在此特判
        p.initialBlocks = Math.max(1, counted > 0 ? counted : 500);
        p.currentBlocks = p.initialBlocks;
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        if (pos != null) {
            p.shipX = pos.x;
            p.shipZ = pos.z;
        } else {
            p.shipX = at.x;
            p.shipZ = at.z;
        }
        // 位置写入后再绑一次，供近距阵营回退
        ArenaTeamRegistry.bindShip(id, p.side);
        return null;
    }

    private static boolean looksLikeAirSchematic(String key) {
        String k = key.toLowerCase();
        return k.contains("swallow") || k.contains("sparrow") || k.contains("dragonfly")
                || k.contains("seagull") || k.contains("ghast") || k.contains("woodpecker")
                || k.contains("flamingo") || k.contains("thunder") || k.contains("aircraft")
                || k.contains("bomber") || k.contains("fighter")
                || k.contains("air_skirmisher") || k.contains("radaraddon-air");
    }

    /** 开战前预检：维度、蓝图、方块数，避免锁房后才失败 */
    private static String preflight(MinecraftServer server, ArenaRoom room, boolean dev) {
        if (EventPlatform.active(server)) return "§c请先结束战术活动，再开启竞技场";
        if (resolveArenaLevel(server) == null) {
            return "§c预检失败：找不到对战维度 radaraddon:arena_sea";
        }
        List<ArenaParticipant> fighters = new ArrayList<>();
        fighters.addAll(room.fighters(ArenaSide.BLUE));
        fighters.addAll(room.fighters(ArenaSide.RED));
        if (fighters.isEmpty()) {
            return "§c预检失败：没有战斗员";
        }
        for (ArenaParticipant p : fighters) {
            if (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank()) {
                if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(p.aiSchematicKey)) {
                    if (!com.yourname.radaraddon.arena.ai.PvpAiBridge.isSchematicLoaded(p.aiSchematicKey)) {
                        return "§c预检失败：未知原生 AI " + p.aiSchematicKey;
                    }
                    continue;
                }
                if (!TaovAiBridge.isPresent()) return "§c预检失败：未安装 taov_core（或改选原生 radaraddon-* AI）";
                if (!TaovAiBridge.isSchematicLoaded(p.aiSchematicKey)) {
                    return "§c预检失败：AI 示意图未加载 " + p.aiSchematicKey;
                }
                continue;
            }
            if (p.isDevBot) {
                AircraftBlueprint bp = resolveBlueprint(server, p);
                if (bp == null) return "§c预检失败：DEV 目标船蓝图无效";
                continue;
            }
            if (p.shipStorageId == null) continue; // 稍后会转观战
            AircraftBlueprint bp = resolveBlueprint(server, p);
            if (bp == null) return "§c预检失败：" + p.name + " 的船蓝图无法加载";
            int n = Math.max(bp.blocks == null ? 0 : bp.blocks.size(), bp.blockCount);
            if (n <= 0) return "§c预检失败：" + p.name + " 的船为空";
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp == null) return "§c预检失败：" + p.name + " 不在线";
        }
        if (!dev) {
            boolean blueOk = false, redOk = false;
            for (ArenaParticipant p : room.fighters(ArenaSide.BLUE)) {
                if (p.shipStorageId != null || p.isDevBot || (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank())) {
                    blueOk = true;
                }
            }
            for (ArenaParticipant p : room.fighters(ArenaSide.RED)) {
                if (p.shipStorageId != null || p.isDevBot || (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank())) {
                    redOk = true;
                }
            }
            if (!blueOk) return "§c预检失败：蓝方无人选船";
            if (!redOk) return "§c预检失败：红方无人选船";
        }
        return null;
    }

    private static AircraftBlueprint resolveBlueprint(MinecraftServer server, ArenaParticipant p) {
        if (p.shipStorageId == null) return null;
        // bot：从任意在线真人库找同 id；找不到则从蓝方第一人库取
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            StoredShipRecord rec = findShip(sp, p.shipStorageId);
            if (rec != null && rec.blueprint != null) return rec.blueprint;
        }
        ArenaRoom room = ArenaRoom.get();
        for (ArenaParticipant o : room.fighters(ArenaSide.BLUE)) {
            if (o.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(o.playerId);
            if (sp == null) continue;
            StoredShipRecord rec = findShip(sp, o.shipStorageId);
            if (rec != null && rec.blueprint != null) return rec.blueprint;
        }
        return null;
    }

    private static BlockPos teamOrigin(boolean blue, int index) {
        double ox = ArenaConfig.ARENA_ORIGIN_X + (blue ? -ArenaConfig.SEPARATION / 2.0 : ArenaConfig.SEPARATION / 2.0);
        double oz = ArenaConfig.ARENA_ORIGIN_Z + index * ArenaConfig.TEAM_SPACING_Z;
        return BlockPos.containing(ox, ArenaConfig.DEPLOY_Y, oz);
    }

    /** 倒计时 + 开战后短时锁定 AI，随后解除；并重同步阵营登记防漏绑 */
    private static void tickAiSpawnProtect(ArenaRoom room) {
        ArenaTeamRegistry.resyncFromRoom();
        boolean freeze = room.state == ArenaState.COUNTDOWN
                || (room.state == ArenaState.LIVE
                && room.elapsedTicks < ArenaConfig.COUNTDOWN_TICKS + ArenaConfig.AI_SPAWN_PROTECT_TICKS);
        for (ArenaSide side : new ArenaSide[]{ArenaSide.BLUE, ArenaSide.RED}) {
            for (ArenaParticipant p : room.fighters(side)) {
                if (p.shipEntityId <= 0) continue;
                if (p.aiSchematicKey == null || p.aiSchematicKey.isBlank()) continue;
                aiSetStatic(p, freeze);
            }
        }
    }

    private static void aiSetStatic(ArenaParticipant p, boolean freeze) {
        if (p.shipEntityId <= 0) return;
        if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(p.aiSchematicKey)) {
            com.yourname.radaraddon.arena.ai.PvpAiBridge.setShipStatic(p.shipEntityId, freeze);
        } else {
            TaovAiBridge.setShipStatic(p.shipEntityId, freeze);
        }
    }

    private static void aiRelease(ArenaParticipant p) {
        if (p.shipEntityId <= 0) return;
        long id = p.shipEntityId;
        ArenaTeamRegistry.unbindShip(id);
        if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(p.aiSchematicKey)) {
            com.yourname.radaraddon.arena.ai.PvpAiBridge.release(id);
        } else {
            TaovAiBridge.release(id);
        }
        p.shipEntityId = 0;
    }

    public static void serverTick(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        // 原生 AI 控制器（对战维）
        ServerLevel arena = resolveArenaLevel(server);
        if (arena != null && room.state != ArenaState.OPEN) {
            com.yourname.radaraddon.arena.ai.PvpAiBridge.tickAll(arena);
        }
        if (room.state == ArenaState.OPEN) return;

        if (room.state == ArenaState.COUNTDOWN) {
            room.countdownTicks--;
            room.elapsedTicks++;
            tickAiSpawnProtect(room);
            enforceSpectatorModes(server);
            checkDisconnects(server);
            ArenaSide early = evaluateWin(server);
            if (early != null) {
                endMatch(server, early, "§6倒计时断线/全灭 · " + early.name() + " 获胜");
                return;
            }
            if (room.countdownTicks % 20 == 0) {
                syncAll(server);
                syncMatchHudAll(server);
            }
            if (room.countdownTicks <= 0) {
                room.state = ArenaState.LIVE;
                room.statusLine = "交战中";
                broadcast(server, "§c[对战] 开始！限时 30 分钟");
                refreshIntel(server);
                syncAll(server);
                syncMatchHudAll(server);
            }
            return;
        }

        if (room.state == ArenaState.LIVE) {
            room.matchTicksLeft--;
            room.elapsedTicks++;
            tickAiSpawnProtect(room);
            enforceSpectatorModes(server);
            if (room.intelTicksLeft > 0) room.intelTicksLeft--;
            if (room.intelTicksLeft <= 0) {
                refreshIntel(server);
                broadcast(server, "§e[对战] 敌方坐标情报已更新");
            }
            if (room.matchTicksLeft % ArenaConfig.HUD_SYNC_TICKS == 0) {
                checkDisconnects(server);
                updateShipStatuses(server);
                ArenaSide win = evaluateWin(server);
                if (win != null) {
                    endMatch(server, win, "§6胜负已分 · " + win.name() + " 获胜");
                    return;
                }
                syncAll(server);
                syncMatchHudAll(server);
            }
            if (room.matchTicksLeft <= 0) {
                if (room.devMatch) {
                    endMatch(server, null, "§e[DEV] 超时结束");
                } else if (teamAlive(server, ArenaSide.BLUE) && teamAlive(server, ArenaSide.RED)
                        && teamShipOk(server, ArenaSide.BLUE) && teamShipOk(server, ArenaSide.RED)) {
                    endMatch(server, null, "§e超时平局");
                } else {
                    ArenaSide win = evaluateWin(server);
                    endMatch(server, win, win == null ? "§e超时结束" : "§6超时结算 · " + win.name() + " 获胜");
                }
            }
        }
    }

    private static void checkDisconnects(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        for (ArenaParticipant p : room.fighters(ArenaSide.BLUE)) {
            tickDisconnect(server, p);
        }
        for (ArenaParticipant p : room.fighters(ArenaSide.RED)) {
            tickDisconnect(server, p);
        }
    }

    private static void tickDisconnect(MinecraftServer server, ArenaParticipant p) {
        if (p.isDevBot || p.dead) return;
        ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
        if (sp == null) {
            p.disconnected = true;
            p.disconnectTicks++;
        } else {
            p.disconnected = false;
            p.disconnectTicks = 0;
        }
    }

    private static int disconnectLimit() {
        ArenaState st = ArenaRoom.get().state;
        if (st == ArenaState.COUNTDOWN) return ArenaConfig.DISCONNECT_COUNTDOWN_TICKS;
        return ArenaConfig.DISCONNECT_TICKS;
    }

    /** @return 获胜侧；null 表示尚未分出或平局候选 */
    private static ArenaSide evaluateWin(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        boolean blueAlive = teamAlive(server, ArenaSide.BLUE);
        boolean redAlive = teamAlive(server, ArenaSide.RED);
        boolean blueShip = teamShipOk(server, ArenaSide.BLUE);
        boolean redShip = teamShipOk(server, ArenaSide.RED);

        // 单人 DEV：没有红方时不因「敌队为空」秒判胜；只在自己全灭/船毁时结束（判负侧给 RED 占位）
        if (room.devMatch && room.fighters(ArenaSide.RED).isEmpty()) {
            if (!blueAlive || !blueShip) return ArenaSide.RED;
            if (sideDisconnectLoss(ArenaSide.BLUE)) return ArenaSide.RED;
            return null;
        }

        if (!blueAlive && redAlive) return ArenaSide.RED;
        if (!redAlive && blueAlive) return ArenaSide.BLUE;
        if (!blueShip && redShip) return ArenaSide.RED;
        if (!redShip && blueShip) return ArenaSide.BLUE;

        if (sideDisconnectLoss(ArenaSide.BLUE) && redAlive) return ArenaSide.RED;
        if (sideDisconnectLoss(ArenaSide.RED) && blueAlive) return ArenaSide.BLUE;
        return null;
    }

    private static boolean sideDisconnectLoss(ArenaSide side) {
        List<ArenaParticipant> list = ArenaRoom.get().fighters(side);
        if (list.isEmpty()) return true;
        int limit = disconnectLimit();
        for (ArenaParticipant p : list) {
            if (p.isDevBot) continue;
            if (!p.dead && p.disconnectTicks < limit) return false;
        }
        // 只有 bot 的一侧：bot 永不掉线
        for (ArenaParticipant p : list) {
            if (p.isDevBot && !p.dead) return false;
        }
        return true;
    }

    private static boolean teamAlive(MinecraftServer server, ArenaSide side) {
        int limit = disconnectLimit();
        for (ArenaParticipant p : ArenaRoom.get().fighters(side)) {
            if (p.isDevBot) {
                // bot 视为存活直到船毁
                if (teamShipOk(server, side)) return true;
                continue;
            }
            if (p.dead) continue;
            if (p.disconnectTicks >= limit) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp != null && sp.isAlive()) return true;
            if (sp == null && p.disconnectTicks < limit) return true;
        }
        return false;
    }

    /** 该侧仍有船且块数 ≥ 判负线 */
    private static boolean teamShipOk(MinecraftServer server, ArenaSide side) {
        ServerLevel arena = resolveArenaLevel(server);
        if (arena == null) return false;
        double ratio = ArenaRoom.get().loseHpRatio();
        boolean any = false;
        for (ArenaParticipant p : ArenaRoom.get().fighters(side)) {
            if (p.shipEntityId <= 0) continue;
            any = true;
            Object ship = VS2ReflectionHelper.getShipById(arena, p.shipEntityId);
            if (ship == null) return false;
            int cur = countShipBlocks(arena, ship, p);
            if (cur < p.initialBlocks * ratio) return false;
        }
        return any;
    }

    /** 优先用部署时采样坐标 O(n)；无采样时回退 AABB（仅兜底） */
    public static int countShipBlocks(ServerLevel level, Object ship) {
        return countShipBlocks(level, ship, null);
    }

    public static int countShipBlocks(ServerLevel level, Object ship, ArenaParticipant p) {
        if (p != null && p.trackedBlockKeys != null && p.trackedBlockKeys.length > 0) {
            return countTrackedBlocks(level, ship, p.trackedBlockKeys);
        }
        long[] keys = sampleSolidKeys(level, ship);
        if (p != null) p.trackedBlockKeys = keys;
        return countTrackedBlocks(level, ship, keys);
    }

    private static long[] sampleSolidKeys(ServerLevel level, Object ship) {
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return new long[0];
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yardLevel == null) yardLevel = level;
        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);
        java.util.ArrayList<Long> list = new java.util.ArrayList<>();
        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockState st = yardLevel.getBlockState(new BlockPos(x, y, z));
                    if (!st.isAir() && st.getBlock() != Blocks.WATER && st.getBlock() != Blocks.BUBBLE_COLUMN) {
                        list.add(BlockPos.asLong(x, y, z));
                    }
                }
            }
        }
        long[] keys = new long[list.size()];
        for (int i = 0; i < list.size(); i++) keys[i] = list.get(i);
        return keys;
    }

    private static int countTrackedBlocks(ServerLevel level, Object ship, long[] keys) {
        if (keys == null || keys.length == 0) return 0;
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yardLevel == null) yardLevel = level;
        int n = 0;
        for (long key : keys) {
            BlockPos pos = BlockPos.of(key);
            BlockState st = yardLevel.getBlockState(pos);
            if (!st.isAir() && st.getBlock() != Blocks.WATER && st.getBlock() != Blocks.BUBBLE_COLUMN) {
                n++;
            }
        }
        return n;
    }

    public static void onPlayerDeath(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state != ArenaState.LIVE && room.state != ArenaState.COUNTDOWN) return;
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null || !p.isFighter()) return;
        p.dead = true;
        player.setGameMode(GameType.SPECTATOR);
        broadcast(player.server, "§c[对战] " + p.name + " 阵亡（不可重生）");
        ArenaSide win = evaluateWin(player.server);
        if (win != null) {
            endMatch(player.server, win, "§6全灭 · " + win.name() + " 获胜");
        } else {
            syncAll(player.server);
            syncMatchHud(player);
            openMatchHud(player); // 死后自动打开观战面板
        }
    }

    public static void onRespawn(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        ArenaParticipant p = room.get(player.getUUID());
        if (p == null) return;
        if (room.state == ArenaState.LIVE || room.state == ArenaState.COUNTDOWN
                || room.state == ArenaState.ENDING) {
            if (p.dead || p.side == ArenaSide.SPEC) {
                player.setGameMode(GameType.SPECTATOR);
                ServerLevel arena = resolveArenaLevel(player.server);
                if (arena != null) {
                    player.teleportTo(arena, ArenaConfig.ARENA_ORIGIN_X, ArenaConfig.DEPLOY_Y + 20,
                            ArenaConfig.ARENA_ORIGIN_Z, player.getYRot(), player.getXRot());
                }
            }
        }
    }

    /** 观战席 / 阵亡必须保持观察者模式 */
    private static void enforceSpectatorModes(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        for (ArenaParticipant p : room.all()) {
            if (p.isDevBot) continue;
            if (p.side != ArenaSide.SPEC && !p.dead) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp == null) continue;
            if (sp.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                sp.setGameMode(GameType.SPECTATOR);
            }
        }
    }

    private static void endMatch(MinecraftServer server, ArenaSide winner, String reason) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state == ArenaState.ENDING || room.state == ArenaState.RESTORE || room.state == ArenaState.OPEN) {
            return;
        }
        room.state = ArenaState.ENDING;
        room.lastResult = reason;
        room.statusLine = reason;
        broadcast(server, reason);
        ArenaMatchResult result = buildResult(winner, reason, false);
        cleanupAndRestore(server, result);
    }

    private static void forceAbort(MinecraftServer server, String reason) {
        forceAbort(server, reason, false);
    }

    private static void forceAbort(MinecraftServer server, String reason, boolean silentResult) {
        ArenaRoom room = ArenaRoom.get();
        if (room.state == ArenaState.OPEN && room.all().isEmpty()) {
            broadcast(server, reason);
            return;
        }
        broadcast(server, reason);
        if (!room.isBusyState() && !silentResult) {
            room.statusLine = reason;
            return;
        }
        room.lastResult = reason;
        ArenaMatchResult result = buildResult(ArenaSide.NONE, reason, true);
        cleanupAndRestore(server, result);
    }

    public static String adminAbort(ServerPlayer op) {
        if (!op.hasPermissions(3)) return "§c需要权限等级 3";
        ArenaRoom room = ArenaRoom.get();
        if (!room.isBusyState()) return "§c当前没有进行中的对战";
        forceAbort(op.server, "§e[管理] " + op.getGameProfile().getName() + " 中止了对战", false);
        return "§a已中止对战并还原参赛者";
    }

    /**
     * OP 强制重置房间：中止对战、送回玩家、删除对战维度全部船与掉落物、清空大厅席位。
     */
    public static String adminForceReset(ServerPlayer op) {
        if (!op.hasPermissions(3)) return "§c需要权限等级 3（OP）";
        MinecraftServer server = op.server;
        ArenaRoom room = ArenaRoom.get();
        boolean keepPve = room.pveMode;
        int keepLose = room.loseHpPercent;

        if (room.isBusyState()) {
            forceAbort(server, "§e[管理] " + op.getGameProfile().getName() + " 强制重置房间", true);
        } else {
            // 大厅态：仍把仍留在对战维度的人送回
            evacuateArenaPlayers(server);
        }

        purgeArenaDimension(server);
        // 硬重置前先通知仍在房间的人（hardReset 后名单为空）
        broadcast(server, "§e[对战] 管理员强制重置了房间");
        room.hardReset();
        room.pveMode = keepPve;
        room.setLoseHpPercent(keepLose);
        room.statusLine = "§e[管理] 房间已强制重置"
                + (keepPve ? " · PVE" : "");
        syncAll(server);
        return "§a房间已重置：玩家已移出 · 船只/掉落物已清理"
                + (keepPve ? " · 仍为 PVE" : "");
    }

    /** 清理对战维度：仅删除该维度内的船 + 掉落物（绝不碰主世界） */
    public static void purgeArenaDimension(MinecraftServer server) {
        ServerLevel arena = resolveArenaLevel(server);
        if (arena == null) return;
        // 保险：绝不能清到主世界 / 非对战维
        if (arena == server.overworld()) return;
        if (!isArenaDimension(arena)) return;

        // 1) 只处理房间登记过的船
        for (ArenaParticipant p : new ArrayList<>(ArenaRoom.get().all())) {
            if (p.shipEntityId <= 0) continue;
            try {
                Object ship = VS2ReflectionHelper.getShipById(arena, p.shipEntityId);
                if (ship != null && !isShipInLevel(ship, arena)) {
                    // 船不在对战维：只清登记，不删实体
                    ArenaTeamRegistry.unbindShip(p.shipEntityId);
                    p.shipEntityId = 0;
                    continue;
                }
                if (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank()) {
                    aiRelease(p);
                } else {
                    VS2ShipOps.deleteShipById(arena, p.shipEntityId);
                    ArenaTeamRegistry.unbindShip(p.shipEntityId);
                    p.shipEntityId = 0;
                }
            } catch (Throwable ignored) {}
            p.shipEntityId = 0;
        }
        ArenaTeamRegistry.clear();

        // 2) 扫对战维孤儿船：必须维度匹配，禁止 getAllShips 全服误删
        try {
            for (Object ship : new ArrayList<>(VS2ReflectionHelper.getAllShips(arena))) {
                if (!isShipInLevel(ship, arena)) continue;
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id <= 0) continue;
                try {
                    // 仅对确认在对战维的船尝试释放 AI；失败再硬删
                    com.yourname.radaraddon.arena.ai.PvpAiBridge.release(id);
                    TaovAiBridge.release(id);
                } catch (Throwable ignored) {}
                VS2ShipOps.deleteShip(arena, ship);
            }
        } catch (Throwable ignored) {}

        // 3) 仅对战维掉落物（限制在部署区附近，避免超大 AABB）
        try {
            double r = ArenaConfig.SEPARATION + 800;
            AABB box = new AABB(
                    ArenaConfig.ARENA_ORIGIN_X - r, 0,
                    ArenaConfig.ARENA_ORIGIN_Z - r,
                    ArenaConfig.ARENA_ORIGIN_X + r, 320,
                    ArenaConfig.ARENA_ORIGIN_Z + r);
            for (net.minecraft.world.entity.item.ItemEntity it :
                    new ArrayList<>(arena.getEntitiesOfClass(
                            net.minecraft.world.entity.item.ItemEntity.class, box))) {
                it.discard();
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isArenaDimension(ServerLevel level) {
        if (level == null) return false;
        var key = level.dimension().location();
        return ArenaConfig.DIM_PRIMARY.equals(key)
                || ArenaConfig.DIM_FALLBACK.equals(key)
                || ArenaConfig.DIM_FALLBACK2.equals(key);
    }

    /** VS2 ShipWorld 跨维共享：用 ChunkClaim 维度过滤，防止误删主世界船 */
    private static boolean isShipInLevel(Object ship, ServerLevel level) {
        if (ship == null || level == null) return false;
        try {
            ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
            if (yard != null && yard.dimension().equals(level.dimension())) {
                return true;
            }
        } catch (Throwable ignored) {}
        try {
            java.lang.reflect.Method m = ship.getClass().getMethod("getChunkClaimDimension");
            Object dim = m.invoke(ship);
            if (dim instanceof ResourceKey<?> rk) {
                return rk.equals(level.dimension());
            }
            if (dim instanceof ResourceLocation rl) {
                return rl.equals(level.dimension().location());
            }
            if (dim != null) {
                String s = String.valueOf(dim);
                String want = level.dimension().location().toString();
                return s.equals(want) || s.endsWith(want) || want.equals(s.replace("minecraft:", ""));
            }
        } catch (Throwable ignored) {}
        // 无法确认维度时：宁可跳过，也不删主世界船
        return false;
    }

    /** 把仍在对战维度的玩家送回主世界出生点 */
    private static void evacuateArenaPlayers(MinecraftServer server) {
        ServerLevel arena = resolveArenaLevel(server);
        if (arena == null) return;
        ServerLevel home = server.overworld();
        Vec3 spawn = home.getSharedSpawnPos().getCenter();
        for (ServerPlayer sp : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (sp.level() != arena) continue;
            ArenaParticipant p = ArenaRoom.get().get(sp.getUUID());
            if (p != null) {
                ArenaInventoryGuard.clearAll(sp);
                if (p.inventorySnapshot != null) {
                    ArenaInventoryGuard.restore(sp, p.inventorySnapshot);
                    p.inventorySnapshot = null;
                    ArenaRestoreBackup.clear(sp);
                }
                ServerLevel dest = resolveLevel(server, p.returnDim);
                if (dest == null) dest = home;
                Vec3 pos = p.returnPos != null ? p.returnPos : spawn;
                GameType mode = p.previousGameMode != null ? p.previousGameMode : GameType.SURVIVAL;
                sp.teleportTo(dest, pos.x, pos.y, pos.z, p.returnYRot, p.returnXRot);
                sp.setGameMode(mode);
            } else {
                sp.teleportTo(home, spawn.x, spawn.y, spawn.z, sp.getYRot(), sp.getXRot());
                if (sp.gameMode.getGameModeForPlayer() == GameType.SPECTATOR) {
                    sp.setGameMode(GameType.SURVIVAL);
                }
            }
        }
        clearMatchHudClients(server);
    }

    public static String adminKick(ServerPlayer op, String name) {
        if (!op.hasPermissions(3)) return "§c需要权限等级 3";
        ServerPlayer target = op.server.getPlayerList().getPlayerByName(name);
        if (target == null) return "§c找不到在线玩家: " + name;
        ArenaParticipant p = ArenaRoom.get().get(target.getUUID());
        if (p == null) return "§c该玩家不在对战大厅";
        if (ArenaRoom.get().isBusyState() && p.isFighter() && !p.dead) {
            // 对战中踢战斗员：标记阵亡并评估
            p.dead = true;
            target.setGameMode(GameType.SPECTATOR);
            broadcast(op.server, "§e[管理] " + p.name + " 被移出战斗");
            ArenaSide win = evaluateWin(op.server);
            if (win != null) {
                endMatch(op.server, win, "§6[管理踢人] · " + win.name() + " 获胜");
            } else {
                syncAll(op.server);
            }
            return "§a已将战斗员 " + name + " 移出战斗";
        }
        String msg = leave(target);
        broadcast(op.server, "§e[管理] " + name + " 被移出大厅");
        return "§a踢出: " + msg;
    }

    public static String adminStatus() {
        ArenaRoom room = ArenaRoom.get();
        return String.format(
                "§b[arena] %s · %s · host=%s · blue=%d red=%d spec=%d · lose<%d%% · elapsed=%ds · DEV工具=%s · DEV局=%s",
                room.state.name(),
                room.pveMode ? "PVE" : "PVP",
                room.hostId == null ? "-" : String.valueOf(room.hostId).substring(0, 8),
                room.fighters(ArenaSide.BLUE).size(),
                room.fighters(ArenaSide.RED).size(),
                countSpec(room),
                room.loseHpPercent,
                room.elapsedTicks / 20,
                room.devToolsEnabled ? "开" : "关",
                room.devMatch ? "是" : "否");
    }

    private static int countSpec(ArenaRoom room) {
        int n = 0;
        for (ArenaParticipant p : room.all()) {
            if (p.side == ArenaSide.SPEC) n++;
        }
        return n;
    }

    private static ArenaMatchResult buildResult(ArenaSide winner, String reason, boolean abort) {
        ArenaRoom room = ArenaRoom.get();
        ArenaMatchResult r = new ArenaMatchResult();
        r.winner = winner == null ? ArenaSide.NONE : winner;
        r.reason = reason == null ? "" : reason;
        r.durationSec = Math.max(0, room.elapsedTicks / 20);
        r.loseHpPercent = room.loseHpPercent;
        r.draw = !abort && (winner == null || winner == ArenaSide.NONE);
        r.abort = abort;
        fillResultLines(r.blue, room.fighters(ArenaSide.BLUE));
        fillResultLines(r.red, room.fighters(ArenaSide.RED));
        return r;
    }

    private static void fillResultLines(List<ArenaMatchResult.Line> out, List<ArenaParticipant> list) {
        for (ArenaParticipant p : list) {
            if (p.isDevBot) continue;
            int init = Math.max(1, p.initialBlocks);
            int cur = p.currentBlocks > 0 ? p.currentBlocks : (p.dead ? 0 : init);
            int pct = (int) Math.min(100, Math.max(0, (cur * 100L) / init));
            out.add(new ArenaMatchResult.Line(p.name, p.shipName, pct, p.dead));
        }
    }

    private static void cleanupAndRestore(MinecraftServer server, ArenaMatchResult result) {
        ArenaRoom room = ArenaRoom.get();
        // 结算前刷新一次船况
        if (room.state != ArenaState.OPEN) {
            updateShipStatuses(server);
            if (result != null) {
                result.blue.clear();
                result.red.clear();
                fillResultLines(result.blue, room.fighters(ArenaSide.BLUE));
                fillResultLines(result.red, room.fighters(ArenaSide.RED));
            }
        }
        room.state = ArenaState.RESTORE;
        ServerLevel arena = resolveArenaLevel(server);

        // 先发结算页（参赛者仍在名单中）
        if (result != null) {
            for (ArenaParticipant p : room.all()) {
                if (p.isDevBot) continue;
                ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
                if (sp == null) continue;
                RadarAddonNetwork.INSTANCE.send(
                        PacketDistributor.PLAYER.with(() -> sp),
                        new ArenaResultPacket(result));
            }
        }

        // AI 舰：先 unbind 再 discard（对战中 discard 会被 Mixin 拦住）
        if (arena != null) {
            for (ArenaParticipant p : room.all()) {
                if (p.shipEntityId > 0) {
                    if (p.aiSchematicKey != null && !p.aiSchematicKey.isBlank()) {
                        aiSetStatic(p, false);
                        aiRelease(p);
                    } else {
                        VS2ShipOps.deleteShipById(arena, p.shipEntityId);
                        ArenaTeamRegistry.unbindShip(p.shipEntityId);
                        p.shipEntityId = 0;
                    }
                }
            }
        }
        ArenaTeamRegistry.clear();

        for (ArenaParticipant p : room.all()) {
            if (p.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp == null) continue; // 离线者：快照已在玩家 NBT（ArenaRestoreBackup），下次登录还原
            // 开赛时离线的人没有快照：不能清空他的真背包
            if (p.inventorySnapshot != null) {
                ArenaInventoryGuard.clearAll(sp);
                ArenaInventoryGuard.restore(sp, p.inventorySnapshot);
                p.inventorySnapshot = null;
            }
            ArenaRestoreBackup.clear(sp);

            ServerLevel home = resolveLevel(server, p.returnDim);
            if (home == null) home = server.overworld();
            Vec3 pos = p.returnPos != null ? p.returnPos : home.getSharedSpawnPos().getCenter();
            sp.teleportTo(home, pos.x, pos.y, pos.z, p.returnYRot, p.returnXRot);
            GameType mode = p.previousGameMode != null ? p.previousGameMode : GameType.SURVIVAL;
            sp.setGameMode(mode);
            sp.setHealth(sp.getMaxHealth());
        }

        clearMatchHudClients(server);
        room.resetToOpen();
        if (room.lastResult != null && !room.lastResult.isEmpty()) {
            room.statusLine = room.lastResult + " · 可再开";
        }
        syncAll(server);
    }

    /** 对战结束：通知客户端关掉赛中 HUD / 观战台 */
    private static void clearMatchHudClients(MinecraftServer server) {
        ArenaMatchHud empty = new ArenaMatchHud();
        empty.state = ArenaState.OPEN;
        empty.statusLine = ArenaRoom.get().lastResult != null ? ArenaRoom.get().lastResult : "";
        for (ArenaParticipant p : ArenaRoom.get().all()) {
            if (p.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp == null) continue;
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> sp),
                    new ArenaMatchHudPacket(empty));
        }
    }

    /**
     * 关服：房间是静态单例，集成服换存档时会带到下一个世界。
     * 在线参赛者的快照已写入玩家 NBT（开赛时），关服后随玩家存档落盘、下次登录还原；
     * 这里不在停服途中跨维传送，只清内存态。不删船（VS id 可能在另一个存档复用）。
     */
    public static void onServerStopping(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        if (room.isBusyState() && server != null) {
            for (ArenaParticipant p : room.all()) {
                if (p.isDevBot || p.inventorySnapshot == null) continue;
                ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
                if (sp != null) ArenaRestoreBackup.write(sp, p);
            }
        }
        ArenaTeamRegistry.clear();
        com.yourname.radaraddon.arena.ai.PvpAiBridge.clearControllers();
        room.hardReset();
        room.pveMode = false;
        room.devToolsEnabled = false;
        room.setLoseHpPercent(ArenaConfig.LOSE_HP_DEFAULT);
    }

    public static ServerLevel resolveArenaLevel(MinecraftServer server) {
        ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, ArenaConfig.DIM_PRIMARY));
        if (lvl != null) return lvl;
        lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, ArenaConfig.DIM_FALLBACK));
        if (lvl != null) return lvl;
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, ArenaConfig.DIM_FALLBACK2));
    }

    static ServerLevel resolveLevel(MinecraftServer server, String id) {
        if (id == null || id.isEmpty()) return server.overworld();
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return server.overworld();
        ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, rl));
        return lvl != null ? lvl : server.overworld();
    }

    private static StoredShipRecord findShip(ServerPlayer player, UUID storageId) {
        if (storageId == null) return null;
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        return data.profile(player.getUUID()).findVault(storageId);
    }

    private static StoredShipRecord firstVaultShip(ServerPlayer player) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        for (StoredShipRecord r : data.profile(player.getUUID()).vault) {
            if (!r.listed && r.blueprint != null) return r;
        }
        return null;
    }

    /** 仅通知房间内真人玩家；未入座的主世界玩家不会收到战局消息 */
    private static void broadcast(MinecraftServer server, String msg) {
        if (msg == null || msg.isEmpty()) return;
        Component c = Component.literal(msg);
        for (ArenaParticipant p : ArenaRoom.get().all()) {
            if (p.isDevBot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(p.playerId);
            if (sp != null) {
                sp.sendSystemMessage(c);
            }
        }
    }

    public static void openMatchHud(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        // 仅 COUNTDOWN/LIVE/LOCKING 可开；投降回主世界后禁止再用 H
        if (!room.isBusyState() || !room.isInMatch(player.getUUID())) {
            player.displayClientMessage(Component.literal("§c当前不在对战中"), true);
            return;
        }
        updateShipStatuses(player.server);
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new ArenaMatchOpenPacket(buildMatchHud(player)));
    }

    public static void toggleOrOpenMatchHud(ServerPlayer player) {
        openMatchHud(player);
    }

    public static void syncMatchHud(ServerPlayer player) {
        if (!ArenaRoom.get().isParticipant(player.getUUID())) return;
        if (!ArenaRoom.get().isBusyState()) return;
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new ArenaMatchHudPacket(buildMatchHud(player)));
    }

    public static void syncMatchHudAll(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (ArenaRoom.get().isParticipant(p.getUUID())) {
                syncMatchHud(p);
            }
        }
    }

    public static void openMatchHudForAll(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (ArenaRoom.get().isParticipant(p.getUUID())) {
                openMatchHud(p);
            }
        }
    }

    public static String spectateTp(ServerPlayer viewer, UUID targetId) {
        ArenaRoom room = ArenaRoom.get();
        ArenaParticipant self = room.get(viewer.getUUID());
        if (self == null) return "§c不在对战中";
        boolean can = self.side == ArenaSide.SPEC || self.dead
                || viewer.gameMode.getGameModeForPlayer() == GameType.SPECTATOR;
        if (!can) return "§c仅观战/阵亡后可快速传送";
        ServerLevel arena = resolveArenaLevel(viewer.server);
        if (arena == null) return "§c对战维度不可用";

        if (targetId != null && !targetId.equals(new UUID(0, 0))) {
            ArenaParticipant t = room.get(targetId);
            if (t != null && t.shipEntityId > 0) {
                Object ship = VS2ReflectionHelper.getShipById(arena, t.shipEntityId);
                Vec3 pos = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
                if (pos != null) {
                    viewer.setGameMode(GameType.SPECTATOR);
                    viewer.teleportTo(arena, pos.x, pos.y + 12, pos.z, viewer.getYRot(), 30f);
                    return "§a已传送至 " + t.name + " 的船附近";
                }
            }
            ServerPlayer tp = viewer.server.getPlayerList().getPlayer(targetId);
            if (tp != null && tp.level() == arena) {
                viewer.setGameMode(GameType.SPECTATOR);
                viewer.teleportTo(arena, tp.getX(), tp.getY() + 4, tp.getZ(), viewer.getYRot(), 20f);
                return "§a已传送至 " + tp.getGameProfile().getName();
            }
        }
        viewer.setGameMode(GameType.SPECTATOR);
        viewer.teleportTo(arena, ArenaConfig.ARENA_ORIGIN_X, ArenaConfig.DEPLOY_Y + 40,
                ArenaConfig.ARENA_ORIGIN_Z, viewer.getYRot(), 40f);
        return "§a已传送至战场中心";
    }

    public static String spectateTpSide(ServerPlayer viewer, ArenaSide side) {
        ArenaRoom room = ArenaRoom.get();
        for (ArenaParticipant t : room.fighters(side)) {
            if (!t.dead && t.shipEntityId > 0) {
                return spectateTp(viewer, t.playerId);
            }
        }
        BlockPos o = teamOrigin(side == ArenaSide.BLUE, 0);
        ServerLevel arena = resolveArenaLevel(viewer.server);
        if (arena == null) return "§c对战维度不可用";
        viewer.setGameMode(GameType.SPECTATOR);
        viewer.teleportTo(arena, o.getX() + 0.5, o.getY() + 20, o.getZ() + 0.5, viewer.getYRot(), 40f);
        return "§a已传送至 " + side.name() + " 锚点";
    }

    private static void updateShipStatuses(MinecraftServer server) {
        ServerLevel arena = resolveArenaLevel(server);
        if (arena == null) return;
        for (ArenaParticipant p : ArenaRoom.get().all()) {
            if (!p.isFighter() || p.shipEntityId <= 0) continue;
            Object ship = VS2ReflectionHelper.getShipById(arena, p.shipEntityId);
            if (ship == null) {
                p.currentBlocks = 0;
                continue;
            }
            p.currentBlocks = countShipBlocks(arena, ship, p);
            // 若部署时蓝图 count 偏小，首次实扫更大则抬升血量基准（只增不减）
            if (p.currentBlocks > p.initialBlocks) {
                p.initialBlocks = p.currentBlocks;
            }
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos != null) {
                p.shipX = pos.x;
                p.shipZ = pos.z;
            }
        }
    }

    private static void refreshIntel(MinecraftServer server) {
        ArenaRoom room = ArenaRoom.get();
        updateShipStatuses(server);
        double[] blue = firstLivingShipXZ(ArenaSide.BLUE);
        double[] red = firstLivingShipXZ(ArenaSide.RED);
        if (blue != null) {
            room.intelBlueX = blurCoord(blue[0]);
            room.intelBlueZ = blurCoord(blue[1]);
        }
        if (red != null) {
            room.intelRedX = blurCoord(red[0]);
            room.intelRedZ = blurCoord(red[1]);
        }
        room.intelReady = blue != null || red != null;
        room.intelTicksLeft = ArenaConfig.INTEL_REFRESH_TICKS;
    }

    private static double[] firstLivingShipXZ(ArenaSide side) {
        for (ArenaParticipant p : ArenaRoom.get().fighters(side)) {
            if (p.dead || p.shipEntityId <= 0 || p.currentBlocks <= 0) continue;
            return new double[]{p.shipX, p.shipZ};
        }
        return null;
    }

    private static int blurCoord(double v) {
        int b = ArenaConfig.INTEL_BLUR;
        return (int) (Math.floor(v / b) * b + b / 2.0);
    }

    public static ArenaMatchHud buildMatchHud(ServerPlayer player) {
        ArenaRoom room = ArenaRoom.get();
        ArenaParticipant self = room.get(player.getUUID());
        ArenaMatchHud h = new ArenaMatchHud();
        h.state = room.state;
        h.devMatch = room.devMatch;
        h.statusLine = room.statusLine;
        h.matchLeftSec = Math.max(0, room.matchTicksLeft / 20);
        h.countdownSec = Math.max(0, room.countdownTicks / 20);
        h.intelRefreshInSec = Math.max(0, room.intelTicksLeft / 20);
        h.intelReady = room.intelReady;
        h.selfSide = self == null ? ArenaSide.NONE : self.side;
        h.spectatorView = self != null && (self.side == ArenaSide.SPEC || self.dead
                || player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR);
        h.loseHpPercent = room.loseHpPercent;

        if (self != null && self.isFighter() && !self.dead) {
            h.selfShipName = self.shipName;
            h.selfBlocks = Math.max(0, self.currentBlocks > 0 ? self.currentBlocks : self.initialBlocks);
            h.selfInitial = Math.max(1, self.initialBlocks);
            h.selfPreview = self.previewTop != null ? self.previewTop : new byte[AircraftBlueprint.PREVIEW_BYTES];
            h.selfDisconnectSec = self.disconnectTicks / 20;
            ArenaSide enemy = self.side == ArenaSide.BLUE ? ArenaSide.RED : ArenaSide.BLUE;
            fillCards(h.blue, room.fighters(ArenaSide.BLUE), false);
            fillCards(h.red, room.fighters(ArenaSide.RED), false);
            if (room.devMatch && room.fighters(ArenaSide.RED).isEmpty()) {
                h.hasEnemyIntel = false;
                h.enemySummary = "练习模式 · 无敌方";
            } else if (room.intelReady) {
                h.hasEnemyIntel = true;
                if (enemy == ArenaSide.RED) {
                    h.enemyIntelX = (int) room.intelRedX;
                    h.enemyIntelZ = (int) room.intelRedZ;
                } else {
                    h.enemyIntelX = (int) room.intelBlueX;
                    h.enemyIntelZ = (int) room.intelBlueZ;
                }
                int alive = 0;
                for (ArenaParticipant e : room.fighters(enemy)) {
                    if (!e.dead) alive++;
                }
                double dx = h.enemyIntelX - self.shipX;
                double dz = h.enemyIntelZ - self.shipZ;
                h.enemyDistApprox = (int) Math.sqrt(dx * dx + dz * dz);
                // 罗盘：0=北(-Z)，顺时针
                h.enemyBearingDeg = (int) ((Math.toDegrees(Math.atan2(dx, -dz)) + 360.0) % 360.0);
                h.enemySummary = "敌存活 " + alive + " · " + compass8(h.enemyBearingDeg)
                        + " " + h.enemyDistApprox + "格 · 模糊" + ArenaConfig.INTEL_BLUR;
            } else {
                h.enemySummary = "等待情报刷新";
            }
        } else {
            // 观战：精确坐标
            fillCards(h.blue, room.fighters(ArenaSide.BLUE), true);
            fillCards(h.red, room.fighters(ArenaSide.RED), true);
            h.hasEnemyIntel = false;
            h.enemySummary = "观战模式 · 坐标实时";
            if (self != null && self.isFighter()) {
                h.selfShipName = self.shipName;
                h.selfBlocks = self.currentBlocks;
                h.selfInitial = Math.max(1, self.initialBlocks);
                h.selfPreview = self.previewTop != null ? self.previewTop : new byte[AircraftBlueprint.PREVIEW_BYTES];
            }
        }
        return h;
    }

    private static String compass8(int bearingDeg) {
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int i = (int) Math.floor(((bearingDeg % 360) + 22.5) / 45.0) % 8;
        if (i < 0) i += 8;
        return names[i] + bearingDeg + "°";
    }

    private static void fillCards(List<ArenaMatchHud.FighterCard> out, List<ArenaParticipant> list, boolean exact) {
        for (ArenaParticipant p : list) {
            byte[] prev = p.previewTop != null ? p.previewTop : new byte[AircraftBlueprint.PREVIEW_BYTES];
            int x = exact ? (int) Math.floor(p.shipX) : blurCoord(p.shipX);
            int z = exact ? (int) Math.floor(p.shipZ) : blurCoord(p.shipZ);
            out.add(new ArenaMatchHud.FighterCard(p.playerId, p.name, p.shipName, p.dead,
                    p.currentBlocks > 0 ? p.currentBlocks : p.initialBlocks,
                    Math.max(1, p.initialBlocks), x, z, exact, prev));
        }
    }
}
