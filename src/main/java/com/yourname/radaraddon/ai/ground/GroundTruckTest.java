package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCores;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Explicit TAOV spawns and per-vehicle combat diagnostics. Core controllers keep driving and combat ownership separate. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class GroundTruckTest {
    private static final Map<UUID, GroundTankBuild> PENDING = new HashMap<>();
    private GroundTruckTest() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_ai").requires(s -> s.hasPermission(2))
                .then(Commands.literal("s50")
                        .then(Commands.literal("spawn").executes(c -> spawn(c.getSource(),"s50"))
                                .then(Commands.literal("hostile").executes(c -> spawn(c.getSource(),"s50")))
                                .then(Commands.literal("friendly").executes(c -> spawn(c.getSource(),"s50",true))))
                        .then(Commands.literal("status").executes(c -> s50(c.getSource(),null)))
                        .then(Commands.literal("combat")
                                .then(Commands.literal("on").executes(c -> s50(c.getSource(),true)))
                                .then(Commands.literal("off").executes(c -> s50(c.getSource(),false)))))
                .then(guardCommands("n54"))
                .then(guardCommands("n90m"))
                .then(guardCommands("n1000"))
                .then(guardCommands("z90m"))
                .then(Commands.literal("truck").then(Commands.literal("spawn").executes(c -> spawn(c.getSource(),"truck"))))
                .then(Commands.literal("ifv8").then(Commands.literal("spawn").executes(c -> spawn(c.getSource(),"ifv8")))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> guardCommands(String model) {
        return Commands.literal(model)
                .then(Commands.literal("spawn").executes(c -> spawn(c.getSource(), model)))
                .then(Commands.literal("status").executes(c -> guardControl(c.getSource(), model, null)))
                .then(Commands.literal("combat")
                        .then(Commands.literal("on").executes(c -> guardControl(c.getSource(), model, true)))
                        .then(Commands.literal("off").executes(c -> guardControl(c.getSource(), model, false))));
    }

    private static int guardControl(CommandSourceStack source, String model, Boolean enabled) {
        double[] nearest = GroundCores.nearest(source.getLevel(), source.getPosition());
        if (nearest == null || nearest[4] > GroundCommands.RANGE
                || !model.equals(GroundGuardCombat.model(source.getLevel(), (long) nearest[0]))) {
            source.sendFailure(Component.literal("请靠近已完成生成的 " + model.toUpperCase(java.util.Locale.ROOT) + " 再执行"));
            return 0;
        }
        long shipId = (long) nearest[0];
        if (enabled != null && !GroundGuardCombat.setAttackEnabled(source.getLevel(), shipId, enabled)) {
            source.sendFailure(Component.literal("车辆核心已卸载，请稍后重试"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(GroundGuardCombat.status(source.getLevel(), shipId)
                + (enabled == null ? "" : enabled ? "；自动攻击已开启" : "；自动攻击已关闭")), false);
        return 1;
    }

    private static int s50(CommandSourceStack source, Boolean enabled) {
        var unit=com.yourname.radaraddon.limb.StalkerCore.nearest(source.getLevel(),source.getPosition(),GroundCommands.RANGE);
        if (unit==null) {
            source.sendFailure(Component.literal("附近没有已就绪的 S50 猎杀蛛"));
            return 0;
        }
        if (enabled!=null) unit.setEnabled(enabled);
        source.sendSuccess(() -> Component.literal(unit.status()),false);
        return 1;
    }

    private static int spawn(CommandSourceStack source,String model) {
        return spawn(source,model,false);
    }

    private static int spawn(CommandSourceStack source,String model,boolean friendly) {
        if (!(source.getEntity() instanceof ServerPlayer player) || source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("请由主世界玩家执行"));
            return 0;
        }
        if (PENDING.containsKey(player.getUUID())) {
            source.sendFailure(Component.literal("上一辆测试车还在生成，请稍候"));
            return 0;
        }
        double heading = Math.round(player.getYRot() / 90.0) * 90.0;
        int gap = model.equals("s50") ? 64 : model.equals("n1000") ? 36 : 18;
        Vec3 ahead = player.position().add(Vec3.directionFromRotation(0, (float) heading).scale(gap));
        BlockPos cell = BlockPos.containing(ahead);
        if (!source.getLevel().hasChunk(cell.getX() >> 4, cell.getZ() >> 4)) {
            source.sendFailure(Component.literal("前方区块未加载，请换到开阔平地测试"));
            return 0;
        }
        int y = source.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cell.getX(), cell.getZ());
        Vec3 at=new Vec3(cell.getX() + .5, y, cell.getZ() + .5);
        GroundTankBuild build = friendly
                ? GroundTankSpawner.ally(source.getLevel(),at,com.yourname.radaraddon.compat.taov.TaovFactionBridge.teamKey(player),model,heading)
                : GroundTankSpawner.request(source.getLevel(),model,at,heading);
        if (build == null) {
            source.sendFailure(Component.literal("TAOV 测试车蓝图不可用或生成队列已满（不会回退为普通 VS 船）"));
            return 0;
        }
        PENDING.put(player.getUUID(), build);
        source.sendSuccess(() -> Component.literal("正在前方" + gap + "格生成" + switch (model) {
            case "s50" -> (friendly ? "友方" : "敌方")+" S50 猎杀蛛";
            case "truck" -> "卡车";
            case "ifv8" -> "八轮步战车";
            case "n54" -> "摩托化部队 N-54";
            case "n1000" -> "超重型坦克 N1000";
            case "n90m" -> "近卫坦克师 N90M";
            default -> "近卫坦克师 Z90M";
        } + "；完成后通知。请选择开阔平地。"), false);
        return 1;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, GroundTankBuild>> it = PENDING.entrySet().iterator(); it.hasNext();) {
            Map.Entry<UUID, GroundTankBuild> entry = it.next();
            GroundTankBuild build = entry.getValue();
            if (!GroundTankSpawner.done(build)) continue;
            if (GroundTankSpawner.ok(build) && GroundTankSpawner.blueprintOf(build).guardTank())
                com.yourname.radaraddon.campaign.FriendlyArmor.registerTestVehicle(build);
            ServerPlayer player = GroundTankSpawner.level(build).getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null && GroundTankSpawner.blueprintOf(build).stalker()) {
                player.sendSystemMessage(Component.literal(GroundTankSpawner.ok(build)
                        ? "S50 猎杀蛛已装配，船号 "+GroundTankSpawner.shipId(build)+"。/radar_ai s50 status 查看状态，combat off 停止自动控制。"
                        : "S50 生成失败，"+GroundTankSpawner.result(build)));
                it.remove();
                continue;
            }
            if (player != null) player.sendSystemMessage(Component.literal(GroundTankSpawner.ok(build)
                    ? "测试车已生成（船" + GroundTankSpawner.shipId(build) + "）。先等待落地，再走到目标位置输入 /radar_ai ground goto ~ ~ ~ 4；状态 /radar_ai ground status，刹停 /radar_ai ground stop"
                        + ("ifv8".equals(GroundTankSpawner.blueprintOf(build).name)
                            ? "。八轮车默认索敌并向生存敌人开火；创造/旁观豁免。战斗状态 /radar_ai ifv8 status，测试停火 /radar_ai ifv8 combat off" : "")
                        + (GroundGuardCombat.supports(GroundTankSpawner.blueprintOf(build).name)
                            ? "。默认攻击敌方生存玩家、载具和玩家友军步兵。/radar_ai "
                                + GroundTankSpawner.blueprintOf(build).name + " status 查看战斗状态及装备，combat off 可停止攻击。" : "")
                    : "测试车生成失败：" + GroundTankSpawner.result(build)));
            it.remove();
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { PENDING.clear(); }
}
