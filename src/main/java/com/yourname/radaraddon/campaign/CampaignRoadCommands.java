package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.yourname.radaraddon.campaign.road.RoadCenterline;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadVertex;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * /campaign roads … (OP only): status | nearest | plan <zone> | build <zone> on|off | preview [zone] | undo <zone> | png <zone>.
 * nearest (RD-2) tells "planning not finished" apart from "the roads are not near you": the closest planned road sample and the
 * closest built one, with compass direction, distance, kind and whether its chunk is loaded (construction needs a loaded chunk).
 * preview draws particles along the centerlines within 160 blocks of the player; png writes a top-down map of the zone's
 * plan to the world folder (radaraddon_roads_zone<zone>.png).
 */
final class CampaignRoadCommands {
    private CampaignRoadCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("roads").requires(s -> s.hasPermission(2))
            .then(Commands.literal("status").executes(c -> { for (String line : CampaignRoads.status(c.getSource().getServer().overworld()).split("\n")) c.getSource().sendSuccess(() -> Component.literal(line), false); return 1; }))
            .then(Commands.literal("nearest").executes(c -> nearest(c.getSource())))
            // RD-5 test bench: a ~length m road near the player between two random points, a town at its far end (CampaignRoadTest)
            .then(Commands.literal("test").executes(c -> test(c.getSource(), 1000))
                .then(Commands.argument("length", IntegerArgumentType.integer(200, 4000)).executes(c -> test(c.getSource(), IntegerArgumentType.getInteger(c, "length"))))
                .then(Commands.literal("status").executes(c -> { c.getSource().sendSuccess(() -> Component.literal(CampaignRoadTest.status(c.getSource().getServer().overworld())), false); return 1; }))
                .then(Commands.literal("undo").executes(c -> { String r = CampaignRoadTest.undo(c.getSource().getServer().overworld()); c.getSource().sendSuccess(() -> Component.literal(r), true); return 1; })))
            .then(Commands.literal("plan").then(Commands.argument("zone", IntegerArgumentType.integer(0, 3)).executes(c -> plan(c.getSource(), IntegerArgumentType.getInteger(c, "zone")))))
            .then(Commands.literal("build").then(Commands.argument("zone", IntegerArgumentType.integer(0, 3))
                .then(Commands.literal("on").executes(c -> build(c.getSource(), IntegerArgumentType.getInteger(c, "zone"), true)))
                .then(Commands.literal("off").executes(c -> build(c.getSource(), IntegerArgumentType.getInteger(c, "zone"), false)))))
            .then(Commands.literal("preview").executes(c -> preview(c.getSource(), -1)).then(Commands.argument("zone", IntegerArgumentType.integer(0, 3)).executes(c -> preview(c.getSource(), IntegerArgumentType.getInteger(c, "zone")))))
            .then(Commands.literal("rebuild").then(Commands.argument("zone", IntegerArgumentType.integer(0, 3)).executes(c -> rebuild(c.getSource(), IntegerArgumentType.getInteger(c, "zone")))))
            .then(Commands.literal("undo").then(Commands.argument("zone", IntegerArgumentType.integer(0, 3)).executes(c -> undo(c.getSource(), IntegerArgumentType.getInteger(c, "zone")))))
            .then(Commands.literal("png").then(Commands.argument("zone", IntegerArgumentType.integer(0, 3)).executes(c -> png(c.getSource(), IntegerArgumentType.getInteger(c, "zone")))));
    }

    private static int test(CommandSourceStack s, int length) {
        ServerPlayer p = s.getPlayer();
        if (p == null) { s.sendFailure(Component.literal("只能由玩家执行")); return 0; }
        ServerLevel l = s.getServer().overworld();
        if (p.level() != l) { s.sendFailure(Component.literal("只在主世界")); return 0; }
        String text = CampaignRoadTest.start(l, p, length);
        s.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static int plan(CommandSourceStack s, int zone) {
        ServerLevel l = s.getServer().overworld();
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!CampaignRoads.enabled(l, d)) { s.sendFailure(Component.literal("战役未启用或 roads=0（/campaign config roads 1）")); return 0; }
        if (CampaignRoads.undoing(zone)) { s.sendFailure(Component.literal("该区正在拆除，等拆完再规划")); return 0; }
        List<RoadVertex> vs = CampaignRoads.vertices(l, d, zone);
        if (vs.size() < 2) { s.sendFailure(Component.literal("区 " + zone + " 节点不足 2 个")); return 0; }
        String text = CampaignRoads.start(l, d, CampaignRoadData.get(l), zone, vs, "command");
        s.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    /** RD-3: re-plan a zone from scratch with the current planner and rebuild its roads; old blocks the new road does not reuse are restored. */
    private static int rebuild(CommandSourceStack s, int zone) {
        ServerLevel l = s.getServer().overworld();
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!CampaignRoads.enabled(l, d)) { s.sendFailure(Component.literal("战役未启用或 roads=0（/campaign config roads 1）")); return 0; }
        if (CampaignRoads.undoing(zone)) { s.sendFailure(Component.literal("该区正在拆除，等拆完再翻新")); return 0; }
        List<RoadVertex> vs = CampaignRoads.vertices(l, d, zone);
        if (vs.size() < 2) { s.sendFailure(Component.literal("区 " + zone + " 节点不足 2 个")); return 0; }
        String text = CampaignRoads.rebuild(l, d, CampaignRoadData.get(l), zone, vs, "command");
        s.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static final String[] COMPASS = {"北", "东北", "东", "东南", "南", "西南", "西", "西北"};

    /** Minecraft compass: north = -Z, east = +X. Bearing in degrees clockwise from north. */
    static String direction(double dx, double dz) {
        double bearing = (Math.toDegrees(Math.atan2(dx, -dz)) + 360) % 360;
        return COMPASS[(int) Math.round(bearing / 45) % 8] + "（" + Math.round(bearing) + "°）";
    }

    private static int nearest(CommandSourceStack s) {
        ServerPlayer p = s.getPlayer();
        if (p == null) { s.sendFailure(Component.literal("只能由玩家执行")); return 0; }
        ServerLevel l = s.getServer().overworld();
        if (p.level() != l) { s.sendFailure(Component.literal("路网只在主世界")); return 0; }
        CampaignRoadData rd = CampaignRoadData.get(l);
        double px = p.getX(), pz = p.getZ();
        // {dist², zone, edge index, sample} for the closest planned sample and the closest built one
        double bestAny = Double.MAX_VALUE, bestBuilt = Double.MAX_VALUE;
        int[] any = null, built = null;
        RoadLine anyLine = null, builtLine = null;
        RoadEdge anyEdge = null, builtEdge = null;
        int planned = 0;
        for (int z = 0; z < CampaignRoads.ZONES; z++) {
            RoadGraph g = rd.graphs[z];
            if (g == null) continue;
            for (RoadEdge e : g.edges) {
                if (!e.usable() || e.px.length == 0) continue;
                planned++;
                RoadLine line = CampaignRoads.builder(z).line(e);
                for (int i = 0; i < line.n; i++) {
                    if (!RoadKind.built(line.kind[i])) continue; // apron and ferry gap: never built
                    double dx = line.x[i] - px, dz = line.z[i] - pz, d2 = dx * dx + dz * dz;
                    if (d2 < bestAny) { bestAny = d2; any = new int[]{z, i}; anyLine = line; anyEdge = e; }
                    if (d2 < bestBuilt && CampaignRoadBuilder.isDone(e, i / com.yourname.radaraddon.campaign.road.RoadSection.SECTION)) { bestBuilt = d2; built = new int[]{z, i}; builtLine = line; builtEdge = e; }
                }
            }
        }
        if (any == null) {
            String first = CampaignRoads.status(l).split("\n")[0];
            s.sendSuccess(() -> Component.literal("还没有任何已规划路段（不是路不在附近，是规划没出结果）。" + first), false);
            return 0;
        }
        final int edges = planned;
        s.sendSuccess(() -> Component.literal("已规划 " + edges + " 条路（全部控制区）；你在 (" + Math.round(px) + ", " + Math.round(pz) + ")"), false);
        report(s, l, "最近已规划路段", any, anyLine, anyEdge, px, pz, Math.sqrt(bestAny));
        if (built == null) s.sendSuccess(() -> Component.literal("还没有已建路段：施工只在已加载区块进行（每 tick ≤ road_blocks_tick 格）；走到上面那处附近让区块加载即可开工"), false);
        else report(s, l, "最近已建路段", built, builtLine, builtEdge, px, pz, Math.sqrt(bestBuilt));
        return 1;
    }

    private static void report(CommandSourceStack s, ServerLevel l, String title, int[] at, RoadLine line, RoadEdge e, double px, double pz, double dist) {
        int i = at[1], x = line.x[i], y = line.y[i], z = line.z[i];
        boolean done = CampaignRoadBuilder.isDone(e, i / com.yourname.radaraddon.campaign.road.RoadSection.SECTION);
        boolean loaded = l.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
        String text = title + "：区 " + at[0] + " e" + e.id + "（" + e.a + "→" + e.b + " " + RoadEdge.STATES[Math.max(0, Math.min(RoadEdge.STATES.length - 1, e.state))] + "）在你"
                + direction(x - px, z - pz) + " " + Math.round(dist) + " 格，(" + x + ", " + y + ", " + z + ")，" + RoadKind.name(line.kind[i]) + "，"
                + (done ? "已建" : "待建") + "，区块" + (loaded ? "已加载" : "未加载");
        s.sendSuccess(() -> Component.literal(text), false);
        // RD-3 diagnostics: why this road may look broken
        int gap = 0;
        for (int k = 0; k < line.n; k++) if (line.kind[k] == RoadKind.GAP) gap++;
        CampaignRoadBuilder b = CampaignRoads.builder(at[0]);
        int sections = line.sections(com.yourname.radaraddon.campaign.road.RoadSection.SECTION), pend = b.pendingFor(e.id);
        String why = b.stopWhy.get(e.id);
        final int g = gap;
        String diag = "  该路：" + sections + " 段，待建 " + pend + "（区块未加载或尚未轮到），被挡 " + e.blockedSections
                + (g > 0 ? "，渡口缺口 " + g + " 格（水面太长或本区桁架桥名额已满，不建）" : "")
                + (why != null ? "，最近被挡：" + why : "");
        s.sendSuccess(() -> Component.literal(diag), false);
    }

    private static int build(CommandSourceStack s, int zone, boolean on) {
        CampaignRoadData rd = CampaignRoadData.get(s.getServer().overworld());
        rd.build[zone] = on;
        rd.setDirty();
        s.sendSuccess(() -> Component.literal("区 " + zone + " 施工 " + (on ? "开" : "关")), true);
        return 1;
    }

    private static int undo(CommandSourceStack s, int zone) {
        ServerLevel l = s.getServer().overworld();
        String text = CampaignRoads.undo(l, CampaignRoadData.get(l), zone);
        s.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static int preview(CommandSourceStack s, int zone) {
        ServerPlayer p = s.getPlayer();
        if (p == null) { s.sendFailure(Component.literal("只能由玩家执行")); return 0; }
        ServerLevel l = s.getServer().overworld();
        CampaignRoadData rd = CampaignRoadData.get(l);
        int shown = 0;
        for (int z = 0; z < CampaignRoads.ZONES; z++) {
            if (zone >= 0 && z != zone) continue;
            RoadGraph g = rd.graphs[z];
            if (g == null) continue;
            for (RoadEdge e : g.edges) {
                if (!e.usable()) continue;
                boolean near = false;
                for (int i = 0; i < e.px.length && !near; i += 4) near = Math.abs(e.px[i] - p.getX()) < 200 && Math.abs(e.pz[i] - p.getZ()) < 200;
                if (!near) continue;
                RoadLine line = RoadCenterline.build(e, CampaignRoads.PARAMS);
                for (int i = 0; i < line.n; i += 2) {
                    if (Math.abs(line.x[i] - p.getX()) > 160 || Math.abs(line.z[i] - p.getZ()) > 160) continue;
                    var kind = line.kind[i];
                    var particle = RoadKind.elevated(kind) ? ParticleTypes.END_ROD : kind == RoadKind.APRON || kind == RoadKind.GAP ? ParticleTypes.SMOKE : CampaignRoadBuilder.isDone(e, i / com.yourname.radaraddon.campaign.road.RoadSection.SECTION) ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.FLAME;
                    l.sendParticles(p, particle, true, line.x[i] + .5, line.y[i] + .5, line.z[i] + .5, 1, 0, 0, 0, 0);
                    shown++;
                }
            }
        }
        final int n = shown;
        s.sendSuccess(() -> Component.literal("预览粒子 " + n + " 个（火=待建 绿=已建 白=桥 烟=引道/渡口）；160 格内无路网则为 0"), false);
        return 1;
    }

    private static int png(CommandSourceStack s, int zone) {
        ServerLevel l = s.getServer().overworld();
        RoadGraph g = CampaignRoadData.get(l).graphs[zone];
        if (g == null) { s.sendFailure(Component.literal("区 " + zone + " 未规划")); return 0; }
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (RoadVertex v : g.vertices) { minX = Math.min(minX, v.x); maxX = Math.max(maxX, v.x); minZ = Math.min(minZ, v.z); maxZ = Math.max(maxZ, v.z); }
        for (RoadEdge e : g.edges) for (int i = 0; i < e.px.length; i++) { minX = Math.min(minX, e.px[i]); maxX = Math.max(maxX, e.px[i]); minZ = Math.min(minZ, e.pz[i]); maxZ = Math.max(maxZ, e.pz[i]); }
        int scale = Math.max(1, (Math.max(maxX - minX, maxZ - minZ) + 200) / 2048), w = (maxX - minX + 200) / scale, h = (maxZ - minZ + 200) / scale;
        BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < w; x++) for (int z = 0; z < h; z++) img.setRGB(x, z, 0x1e2a1e);
        for (RoadEdge e : g.edges) {
            int c = e.state == RoadEdge.RETIRED ? 0x555555 : e.state == RoadEdge.UNROUTABLE ? 0xff0000 : 0xcdaa6e;
            RoadLine line = RoadCenterline.build(e, CampaignRoads.PARAMS);
            for (int i = 0; i < line.n; i++) {
                int px = (line.x[i] - minX + 100) / scale, pz = (line.z[i] - minZ + 100) / scale;
                int col = RoadKind.elevated(line.kind[i]) ? 0xffffff : line.kind[i] == RoadKind.GAP ? 0xff00ff : line.kind[i] == RoadKind.APRON ? 0xffc800 : c;
                if (px >= 0 && pz >= 0 && px < w && pz < h) img.setRGB(px, pz, CampaignRoadBuilder.isDone(e, i / com.yourname.radaraddon.campaign.road.RoadSection.SECTION) ? col : (col >> 1) & 0x7f7f7f);
            }
        }
        for (RoadVertex v : g.vertices) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            int px = (v.x - minX + 100) / scale + dx, pz = (v.z - minZ + 100) / scale + dz;
            if (px >= 0 && pz >= 0 && px < w && pz < h) img.setRGB(px, pz, v.kind == RoadVertex.GATE ? 0x00ffff : v.kind == RoadVertex.DEPOT ? 0x00c800 : 0xff2828);
        }
        File out = l.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("radaraddon_roads_zone" + zone + ".png").toFile();
        try { ImageIO.write(img, "png", out); }
        catch (IOException ex) { s.sendFailure(Component.literal("写 PNG 失败：" + ex)); return 0; }
        final int ox = minX - 100, oz = minZ - 100;   // minX/minZ 在循环里改过，lambda 要 effectively final（GV-INT 编译对比发现）
        s.sendSuccess(() -> Component.literal("已写 " + out.getAbsolutePath() + "（1 px = " + scale + " 格；左上角 = (" + ox + ", " + oz + ")）"), false);
        return 1;
    }
}
