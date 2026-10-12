package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.carrier.CarrierCommandMode;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierRtsSupport;
import com.yourname.radaraddon.carrier.CarrierSession;
import com.yourname.radaraddon.carrier.CarrierSessionManager;
import com.yourname.radaraddon.carrier.CarrierSquadron;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/**
 * C2S：中队指令 — 起飞/召回/盘旋/俯冲轰炸/挂载/组装。
 */
public class CarrierSquadronCommandPacket {

    public enum Action {
        LAUNCH, RECALL, ORBIT, STRIKE, ABORT,
        SET_BOMB, SET_FUZE, SET_SIZE,
        SET_ASSEMBLE, START_ASSEMBLE,
        /** 解散中队：机归未编队，机弹不动 */
        DISBAND,
        /** 并入：squadId=源队，value=目标队；机弹/投弹状态原样带走 */
        MERGE
    }

    public final BlockPos carrierPos;
    public final Action action;
    public final int squadId;
    public final double x, y, z;
    public final long shipId;
    public final int value;

    public CarrierSquadronCommandPacket(BlockPos carrierPos, Action action, int squadId) {
        this(carrierPos, action, squadId, 0, 0, 0, 0, 0);
    }

    public CarrierSquadronCommandPacket(BlockPos carrierPos, Action action, int squadId,
                                        double x, double y, double z, long shipId, int value) {
        this.carrierPos = carrierPos;
        this.action = action;
        this.squadId = squadId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.shipId = shipId;
        this.value = value;
    }

    public static void encode(CarrierSquadronCommandPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.carrierPos);
        buf.writeEnum(pkt.action);
        buf.writeVarInt(pkt.squadId);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeLong(pkt.shipId);
        buf.writeVarInt(pkt.value);
    }

    public static CarrierSquadronCommandPacket decode(FriendlyByteBuf buf) {
        return new CarrierSquadronCommandPacket(
                buf.readBlockPos(), buf.readEnum(Action.class), buf.readVarInt(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readLong(), buf.readVarInt());
    }

    public static void handle(CarrierSquadronCommandPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!player.getPersistentData().getBoolean("carrier_rts_mode")
                    && !inRange(player, pkt.carrierPos)) return;

            CarrierBlockEntity carrier = CarrierRtsSupport.resolveCarrier(player, pkt.carrierPos);
            if (carrier == null) {
                player.sendSystemMessage(Component.literal("§c指挥台未加载 · 请靠近航母或重进俯视"));
                RadarAddonNetwork.sendCarrierToast(player, "§c指挥台未加载 · 请靠近航母或重进俯视");
                return;
            }
            carrier.ensureSquadrons();

            ServerLevel sl = player.serverLevel();
            // 确保飞行甲板绑定并刷新甲板帧
            String deckErr = carrier.applyBoundDeckToSession(sl);
            if (deckErr != null && (pkt.action == Action.START_ASSEMBLE
                    || pkt.action == Action.LAUNCH
                    || pkt.action == Action.SET_ASSEMBLE)) {
                // 组装/起飞强依赖甲板；其它指令仍可尝试
                if (pkt.action != Action.SET_ASSEMBLE) {
                    player.sendSystemMessage(Component.literal(deckErr));
                    RadarAddonNetwork.sendCarrierToast(player, deckErr);
                    RadarAddonNetwork.INSTANCE.send(
                            PacketDistributor.PLAYER.with(() -> player),
                            CarrierTacticalStatusPacket.from(carrier,
                                    CarrierSessionManager.getIfPresent(sl, pkt.carrierPos)));
                    return;
                }
            }
            CarrierSession s = CarrierSessionManager.forBlock(sl, pkt.carrierPos);
            if (deckErr == null) {
                s.ensureDeckFrame(sl);
            } else {
                s.ensureDeckFrame(sl);
            }
            String msg = null;

            // 组装指令不依赖中队
            if (pkt.action == Action.SET_ASSEMBLE) {
                carrier.setAssembleTarget(pkt.value);
                msg = carrier.lastMessage != null && !carrier.lastMessage.isEmpty()
                        ? carrier.lastMessage
                        : ("§7组装目标 → " + carrier.assembleTarget + " 架");
            } else if (pkt.action == Action.START_ASSEMBLE) {
                msg = carrier.startAssembleQueue();
            } else {
                if (pkt.squadId < 1 || pkt.squadId > CarrierSquadron.MAX) return;
                CarrierSquadron sq = carrier.getSquadron(pkt.squadId);
                if (sq == null) return;

                if ((pkt.action == Action.ORBIT || pkt.action == Action.STRIKE)
                        && !CarrierRtsSupport.isFinitePos(pkt.x, pkt.y, pkt.z)) {
                    player.sendSystemMessage(Component.literal("§c目标坐标无效"));
                    RadarAddonNetwork.sendCarrierToast(player, "§c目标坐标无效");
                    return;
                }

                switch (pkt.action) {
                    case SET_BOMB -> {
                        if (s.hasCombatAirborne(sq.id)) {
                            msg = "§c中队" + sq.id + " 作战中 · 不能改挂载";
                        } else {
                            // value: 0=HE 1=AP 2=鱼雷 3=机炮；其它（含 -1）=轮换
                            if (pkt.value == 0) sq.bombKind = CarrierConfig.BOMB_HE;
                            else if (pkt.value == 1) sq.bombKind = CarrierConfig.BOMB_APHE;
                            else if (pkt.value == 2) sq.bombKind = CarrierConfig.BOMB_TORPEDO;
                            else if (pkt.value == 3) sq.bombKind = CarrierConfig.BOMB_GUN;
                            else sq.bombKind = CarrierConfig.nextBombKind(sq.bombKind);
                            s.resetDeckMunition(sq.id, carrier);
                            carrier.setChanged();
                            msg = "§7中队" + sq.id + " 挂载 → " + CarrierConfig.bombKindLabel(sq.bombKind) + " · 甲板重新挂弹";
                        }
                    }
                    case SET_FUZE -> {
                        if (s.hasCombatAirborne(sq.id)) {
                            msg = "§c中队" + sq.id + " 作战中 · 不能改引信";
                        } else {
                            sq.fuzeMode = pkt.value == 1 ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
                            s.resetDeckMunition(sq.id, carrier);
                            carrier.setChanged();
                            msg = "§7中队" + sq.id + " 引信 → " + (sq.isTimedFuze() ? "延时" : "碰炸") + " · 甲板重新挂弹";
                        }
                    }
                    case SET_SIZE -> {
                        if (s.hasCombatAirborne(sq.id)) {
                            msg = "§c中队" + sq.id + " 作战中 · 不能改编制";
                        } else {
                            sq.size = Math.max(1, Math.min(8, pkt.value));
                            carrier.waveSize = sq.size;
                            carrier.setChanged();
                            msg = "§7中队" + sq.id + " 编制 → " + sq.size + " 架";
                        }
                    }
                    case LAUNCH -> {
                        carrier.commandMode = CarrierCommandMode.LAUNCH.id;
                        msg = s.launchSquadron(sq);
                        s.syncAll(sl.getServer());
                    }
                    case RECALL -> {
                        carrier.commandMode = CarrierCommandMode.RECALL.id;
                        msg = s.recallSquadron(sq.id);
                    }
                    case ORBIT -> {
                        carrier.commandMode = CarrierCommandMode.PATROL.id;
                        msg = s.orbitSquadron(sq.id, new Vec3(pkt.x, pkt.y, pkt.z));
                        s.syncAll(sl.getServer());
                    }
                    case STRIKE -> {
                        carrier.commandMode = CarrierCommandMode.STRIKE.id;
                        float approachYaw = pkt.value;
                        CarrierSession.StrikeResult r = s.strikeSquadron(
                                sl, sq, new Vec3(pkt.x, pkt.y, pkt.z), pkt.shipId, carrier.bombStock, approachYaw);
                        carrier.setChanged();
                        msg = r.message() + "\n§7弹库 " + carrier.bombStock + " · 机弹已扣";
                    }
                    case ABORT -> {
                        int restored = s.abortSquadronRefundAmmo(sq.id);
                        carrier.setChanged();
                        msg = "§e中队" + sq.id + " 中止 · 机弹归还 " + restored;
                    }
                    case DISBAND -> {
                        msg = s.disbandSquadron(sq);
                        carrier.setChanged();
                        s.syncAll(sl.getServer());
                    }
                    case MERGE -> {
                        int targetId = pkt.value;
                        if (targetId < 1 || targetId > CarrierSquadron.MAX || targetId == sq.id) {
                            msg = "§c并入目标无效 · 请点另一中队槽";
                        } else {
                            CarrierSquadron dst = carrier.getSquadron(targetId);
                            if (dst == null) {
                                msg = "§c目标中队不存在";
                            } else {
                                msg = s.mergeSquadron(sq, dst);
                                carrier.setChanged();
                                s.syncAll(sl.getServer());
                            }
                        }
                    }
                    default -> {}
                }
            }

            if (msg != null) {
                carrier.lastMessage = msg;
                player.sendSystemMessage(Component.literal(msg));
                RadarAddonNetwork.sendCarrierToast(player, msg);
            }
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    CarrierTacticalStatusPacket.from(carrier, s));
        });
        ctx.get().setPacketHandled(true);
    }

    private static boolean inRange(ServerPlayer player, BlockPos pos) {
        CarrierBlockEntity c = CarrierRtsSupport.resolveCarrier(player, pos);
        return c != null && c.isPlayerInRange(player);
    }
}
