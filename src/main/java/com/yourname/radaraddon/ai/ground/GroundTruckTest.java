package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCores;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.guards.N1000BatterySensor;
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
    // SiegeInfantry's two test contacts are unique to the world. Reserve them until TAOV finishes.
    private static BionicPatrol patrol;
    private GroundTruckTest() {}

    private static LiteralArgumentBuilder<CommandSourceStack> engage(String name,N1000BatterySensor.Mode mode){
        return Commands.literal(name).executes(c->{
            String result=N1000BatterySensor.status(c.getSource().getLevel(),mode);
            c.getSource().sendSuccess(()->Component.literal(result),mode!=null);
            return 1;
        });
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_ai").requires(s -> s.hasPermission(2))
                .then(com.yourname.radaraddon.ai.AiSpawnCommands.node())
                .then(Commands.literal("bionic")
                        .then(Commands.literal("clear").executes(c -> recall(c.getSource())))
                        .then(Commands.literal("spawn").executes(c -> spawn(c.getSource(),"s50",false,true))))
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
                .then(guardCommands("n1000").then(Commands.literal("engage").requires(s->s.hasPermission(2))
                        .then(engage("fired_only",N1000BatterySensor.Mode.FIRED_ONLY))
                        .then(engage("always",N1000BatterySensor.Mode.ALWAYS))
                        .then(engage("status",null))))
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

    private static int recall(CommandSourceStack source) {
        if (source.getLevel().dimension()!=Level.OVERWORLD || patrol!=null) {
            source.sendFailure(Component.literal("请等装配完成后在主世界执行"));
            return 0;
        }
        var spider=StalkerCore.patrol(source.getLevel());
        if (spider!=null && !spider.recall(source.getLevel())) {
            source.sendFailure(Component.literal("测试 S50 有人乘坐、被手动接管或尚未加载，未清理"));
            return 0;
        }
        int count=SiegeInfantry.clearBionicDrill();
        source.sendSuccess(()->Component.literal("已撤回本次联调步兵 "+count+" 人"+(spider!=null?" 和 S50":"")),false);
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
        return spawn(source,model,friendly,false);
    }

    private static int spawn(CommandSourceStack source,String model,boolean friendly,boolean full) {
        if (!(source.getEntity() instanceof ServerPlayer player) || source.getLevel().dimension() != Level.OVERWORLD) {
            source.sendFailure(Component.literal("请由主世界玩家执行"));
            return 0;
        }
        if (PENDING.containsKey(player.getUUID())) {
            source.sendFailure(Component.literal("上一辆测试车还在生成，请稍候"));
            return 0;
        }
        double heading = Math.round(player.getYRot() / 90.0) * 90.0;
        int gap = model.equals("s50") || model.equals("n1000") ? 64 : 18;
        Vec3 ahead = player.position().add(Vec3.directionFromRotation(0, (float) heading).scale(gap));
        BlockPos cell = BlockPos.containing(ahead);
        if (!source.getLevel().hasChunk(cell.getX() >> 4, cell.getZ() >> 4)) {
            source.sendFailure(Component.literal("前方区块未加载，请换到开阔平地测试"));
            return 0;
        }
        int y = source.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cell.getX(), cell.getZ());
        Vec3 at=new Vec3(cell.getX() + .5, y, cell.getZ() + .5);
        Vec3 center=null;
        if (full) {
            if (StalkerCore.patrol(source.getLevel())!=null) {
                source.sendFailure(Component.literal("上一支测试队的 S50 仍在场，可执行 /radar_ai bionic clear 撤回"));
                return 0;
            }
            if (patrol!=null) {
                source.sendFailure(Component.literal("已有一支仿生测试队正在装配"));
                return 0;
            }
            var level=source.getLevel();
            BlockPos post=BlockPos.containing(player.position().add(Vec3.directionFromRotation(0,(float)heading).scale(32)));
            if (!level.hasChunkAt(post)) {
                source.sendFailure(Component.literal("步兵区块未加载，请在主世界开阔地执行"));
                return 0;
            }
            center=new Vec3(post.getX()+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    post.getX(),post.getZ()),post.getZ()+.5);
            if (!GroundS50Site.clear(level,at,heading+180,true)) {
                source.sendFailure(Component.literal("前方 S50 四足缺少支撑，或展开空间不够。请换一片已加载的开阔平地。"));
                return 0;
            }
            String error=SiegeInfantry.checkBionic(level,center,heading);
            if (error!=null) { source.sendFailure(Component.literal(error)); return 0; }
        }
        GroundTankBuild build = friendly
                ? GroundTankSpawner.ally(source.getLevel(),at,com.yourname.radaraddon.compat.taov.TaovFactionBridge.teamKey(player),model,heading)
                : full ? GroundTankSpawner.request(source.getLevel(),model,at.add(0,-1,0),heading+180)
                : GroundTankSpawner.request(source.getLevel(),model,at,model.equals("n1000") ? heading + 180 : heading);
        if (build == null) {
            source.sendFailure(Component.literal("TAOV 测试车蓝图不可用或生成队列已满（不会回退为普通 VS 船）"));
            return 0;
        }
        PENDING.put(player.getUUID(), build);
        if (full) {
            patrol=new BionicPatrol(build,center,heading);
            build.streetCheck(()->GroundS50Site.clear(source.getLevel(),at,heading+180,true));
        }
        source.sendSuccess(() -> Component.literal("正在前方" + gap + "格生成" + switch (model) {
            case "s50" -> full ? "敌军 S50 并在前方 32 格部署牧蜘者和灰雾行者两班" : (friendly ? "友方" : "敌方")+" S50 猎杀蛛";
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
            if (patrol!=null && patrol.hull()==build) {
                BionicPatrol order=patrol;
                patrol=null;
                it.remove();
                String error;
                if (!GroundTankSpawner.ok(build)) error=GroundTankSpawner.result(build);
                else {
                    var level=GroundTankSpawner.level(build);
                    error=player==null || player.serverLevel()!=level ? "指令玩家已离开主世界"
                            : !build.ownsStalker() ? "S50 已经离场或被接管"
                            : SiegeInfantry.spawnBionic(level,order.center(),order.heading());
                    if (error!=null) build.cancelStalker();
                    else StalkerCore.bound(GroundTankSpawner.shipId(build)).testPatrol();
                }
                if (player!=null) player.sendSystemMessage(Component.literal(error==null
                        ? "敌方牧蜘者 5 人、灰雾行者 6 人及 S50 #"+GroundTankSpawner.shipId(build)
                        +" 已部署，自动索敌。创造和旁观玩家豁免。/radar_ai s50 status 查看状态，/radar_ai bionic clear 撤回。"
                        : "仿生队部署失败，"+error));
                continue;
            }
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
                        + ("n1000".equals(GroundTankSpawner.blueprintOf(build).name) ? "。" + N1000BatterySensor.spawnHint()
                            : GroundGuardCombat.supports(GroundTankSpawner.blueprintOf(build).name)
                            ? "。默认攻击敌方生存玩家、载具和玩家友军步兵。/radar_ai "
                                + GroundTankSpawner.blueprintOf(build).name + " status 查看战斗状态及装备，combat off 可停止攻击。" : "")
                    : "测试车生成失败：" + GroundTankSpawner.result(build)));
            it.remove();
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { PENDING.clear(); patrol=null; }
}

record BionicPatrol(GroundTankBuild hull,Vec3 center,double heading) {}
