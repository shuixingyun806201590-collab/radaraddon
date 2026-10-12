package com.yourname.radaraddon.client.ponder;

import com.simibubi.create.foundation.ponder.ElementLink;
import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.EntityElement;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 搜索 / 跟踪 / 机载雷达 / 声纳 / 坐标指示器思索。
 * 翻牌显示器模拟控制台 GUI；分区结构示意目标与墙屏。
 */
public final class RadarScenes {

    private RadarScenes() {}

    public static void searchIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("search_radar/intro", "Search Radar");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.82f);
        scene.setSceneOffsetY(-0.2f);
        scene.showBasePlate();
        scene.idle(8);

        BlockPos radar = util.grid.at(2, 1, 2);
        Selection console = util.select.fromTo(4, 1, 1, 4, 2, 2);
        Selection wall = util.select.fromTo(0, 1, 4, 1, 2, 4);
        Selection ship = util.select.fromTo(4, 1, 3, 6, 4, 6);
        BlockPos boardMain = util.grid.at(4, 2, 2);
        BlockPos boardTop = util.grid.at(4, 2, 1);

        scene.world.showSection(util.select.position(radar), Direction.DOWN);
        scene.idle(12);
        scene.overlay.showText(65)
                .attachKeyFrame()
                .text("Search Radar — shipboard PPI scan & track-while-scan")
                .pointAt(util.vector.topOf(radar))
                .placeNearTarget();
        scene.idle(75);

        // 右键 → 翻牌控制台（GUI 示意）
        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(radar), Pointing.DOWN).rightClick(),
                45);
        scene.idle(12);
        scene.world.showSection(console, Direction.WEST);
        scene.idle(6);
        scene.world.setKineticSpeed(console, 32);
        scene.world.setDisplayBoardText(boardTop, 0, Component.literal("SEARCH RADAR"));
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("RF  S 3.00 · SCAN"));
        scene.world.setDisplayBoardText(boardMain, 0, Component.literal("RANGE  1200m"));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("CONTACTS  —"));
        scene.idle(8);

        AABB screenPlane = new AABB(radar).move(0, 0.92, 0).inflate(0.42, 0.02, 0.42);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "gui", screenPlane, 70);
        scene.overlay.showText(80)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Console opens — power, SCAN / TWS; band comes from the feed")
                .pointAt(util.vector.blockSurface(boardMain, Direction.WEST))
                .placeNearTarget();
        scene.idle(90);

        scene.overlay.showText(75)
                .attachKeyFrame()
                .text("Right-click the feed for GHz/HPBW; dish size sets range")
                .pointAt(util.vector.blockSurface(boardTop, Direction.WEST))
                .placeNearTarget();
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("RF  S 3.00 · TWS"));
        scene.idle(85);

        // 小船目标 + 探测线
        scene.rotateCameraY(-35);
        scene.idle(12);
        scene.world.showSection(ship, Direction.DOWN);
        scene.idle(10);

        Vec3 berth = util.vector.topOf(util.grid.at(5, 0, 5)).add(0, 0.15, 0);
        ElementLink<EntityElement> boatLink = scene.world.createEntity(level -> {
            Boat boat = EntityType.BOAT.create(level);
            if (boat != null) {
                boat.setPos(berth.x, berth.y, berth.z);
                boat.setYRot(200);
                boat.setDeltaMovement(Vec3.ZERO);
            }
            return boat;
        });
        scene.idle(8);

        scene.overlay.showOutline(PonderPalette.GREEN, "contact",
                util.select.fromTo(4, 1, 3, 6, 2, 6), 80);
        scene.overlay.showLine(PonderPalette.GREEN,
                util.vector.centerOf(radar).add(0, 0.4, 0),
                util.vector.centerOf(util.grid.at(5, 1, 5)),
                80);
        scene.effects.indicateSuccess(util.grid.at(5, 1, 5));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("CONTACT  ×1"));
        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("PPI paints contacts — click to lock for guided munitions")
                .pointAt(util.vector.topOf(util.grid.at(5, 2, 5)))
                .placeNearTarget();
        scene.idle(95);

        // 墙屏投屏
        scene.world.showSection(wall, Direction.EAST);
        scene.idle(10);
        AABB wallBox = new AABB(util.grid.at(0, 1, 4)).expandTowards(1, 1, 0);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "wall", wallBox, 70);
        scene.overlay.showLine(PonderPalette.OUTPUT,
                util.vector.centerOf(radar),
                util.vector.centerOf(util.grid.at(1, 1, 4)),
                70);
        scene.effects.indicateSuccess(radar);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Bind Sensor Displays — same PPI on the bridge wall")
                .pointAt(util.vector.blockSurface(util.grid.at(0, 2, 4), Direction.SOUTH))
                .placeNearTarget();
        scene.idle(100);

        scene.world.modifyEntity(boatLink, e -> e.setDeltaMovement(Vec3.ZERO));
        scene.rotateCameraY(35);
        scene.idle(10);
        scene.markAsFinished();
    }

    public static void trackingIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("tracking_radar/intro", "Tracking Radar");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.88f);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos search = util.grid.at(2, 1, 3);
        BlockPos track = util.grid.at(4, 1, 3);

        scene.world.showSection(util.select.position(search), Direction.DOWN);
        scene.idle(8);
        scene.world.showSection(util.select.position(track), Direction.DOWN);
        scene.idle(12);

        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Tracking Radar — single-target track for fire control")
                .pointAt(util.vector.topOf(track))
                .placeNearTarget();
        scene.idle(80);

        scene.overlay.chaseBoundingBoxOutline(PonderPalette.INPUT, "search", new AABB(search), 60);
        scene.overlay.showText(75)
                .attachKeyFrame()
                .colored(PonderPalette.INPUT)
                .text("Search finds contacts — Tracking holds one hard lock")
                .pointAt(util.vector.topOf(search))
                .placeNearTarget();
        scene.idle(85);

        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(track), Pointing.DOWN).rightClick(),
                50);
        scene.idle(12);
        scene.overlay.showOutline(PonderPalette.OUTPUT, "stt", util.select.position(track), 70);
        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Open the panel and lock a ship for STT / guidance feeds")
                .pointAt(util.vector.topOf(track))
                .placeNearTarget();
        scene.idle(95);

        scene.overlay.showLine(PonderPalette.GREEN,
                util.vector.centerOf(search),
                util.vector.centerOf(track),
                60);
        scene.effects.indicateSuccess(track);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("Keep lock under jamming — range drops near the waterline")
                .pointAt(util.vector.topOf(track))
                .placeNearTarget();
        scene.idle(100);

        scene.markAsFinished();
    }

    public static void airborneIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("airborne_radar/intro", "Airborne Radar");
        scene.configureBasePlate(0, 0, 5);
        scene.scaleSceneView(0.95f);
        scene.showBasePlate();
        scene.idle(8);

        Selection frameL = util.select.fromTo(1, 1, 1, 1, 1, 3);
        Selection frameR = util.select.fromTo(3, 1, 1, 3, 1, 3);
        BlockPos radar = util.grid.at(2, 1, 2);

        scene.world.showSection(frameL, Direction.DOWN);
        scene.world.showSection(frameR, Direction.DOWN);
        scene.idle(8);
        scene.world.showSection(util.select.position(radar), Direction.DOWN);
        scene.idle(12);

        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Airborne radar cockpit — face the nose; mount in the aircraft / VS craft")
                .pointAt(util.vector.topOf(radar))
                .placeNearTarget();
        scene.idle(80);

        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(radar), Pointing.DOWN).rightClick(),
                50);
        scene.idle(12);
        scene.overlay.showText(80)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("TWS scans wide; SCR densifies a sector; STT stares a single lock")
                .pointAt(util.vector.topOf(radar))
                .placeNearTarget();
        scene.idle(90);

        scene.overlay.showOutline(PonderPalette.BLUE, "ht", util.select.position(radar), 70);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.BLUE)
                .text("Enable Head-Track in the panel — look to cue locks (keybind)")
                .pointAt(util.vector.topOf(radar))
                .placeNearTarget();
        scene.idle(100);

        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("Locks feed air-to-air / cruise guidance; cockpit HUD and wall share PPI")
                .pointAt(util.vector.topOf(radar))
                .placeNearTarget();
        scene.idle(95);

        scene.effects.indicateSuccess(radar);
        scene.idle(20);
        scene.markAsFinished();
    }

    // ——— 声纳 ———

    public static void sonarIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("sonar/intro", "Sonar");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.82f);
        scene.setSceneOffsetY(-0.15f);
        scene.showBasePlate();
        scene.idle(8);

        BlockPos sonar = util.grid.at(2, 1, 2);
        Selection console = util.select.fromTo(4, 1, 1, 4, 2, 2);
        Selection wall = util.select.fromTo(0, 1, 3, 1, 2, 3);
        Selection sub = util.select.fromTo(4, 1, 3, 6, 2, 6);
        BlockPos boardMain = util.grid.at(4, 2, 2);
        BlockPos boardTop = util.grid.at(4, 2, 1);

        scene.world.showSection(util.select.position(sonar), Direction.DOWN);
        scene.idle(12);
        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Sonar — underwater & near-surface contacts")
                .pointAt(util.vector.topOf(sonar))
                .placeNearTarget();
        scene.idle(80);

        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(sonar), Pointing.DOWN).rightClick(),
                45);
        scene.idle(12);
        scene.world.showSection(console, Direction.WEST);
        scene.idle(6);
        scene.world.setKineticSpeed(console, 32);
        scene.world.setDisplayBoardText(boardTop, 0, Component.literal("SONAR"));
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("MODE  PASSIVE"));
        scene.world.setDisplayBoardText(boardMain, 0, Component.literal("RANGE  750m"));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("HYDROPHONE"));
        scene.idle(8);

        AABB screenPlane = new AABB(sonar).move(0, 0.92, 0).inflate(0.42, 0.02, 0.42);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "gui", screenPlane, 70);
        scene.overlay.showText(80)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Right-click console: power, ACTIVE / PASSIVE")
                .pointAt(util.vector.blockSurface(boardMain, Direction.WEST))
                .placeNearTarget();
        scene.idle(90);

        // PASSIVE：隐蔽扇区
        scene.overlay.showText(80)
                .attachKeyFrame()
                .colored(PonderPalette.BLUE)
                .text("PASSIVE listens quietly — narrow hydrophone sector, low exposure")
                .pointAt(util.vector.blockSurface(boardTop, Direction.WEST))
                .placeNearTarget();
        scene.idle(90);

        // ACTIVE：脉冲 + 暴露
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("MODE  ACTIVE"));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("PING  ···"));
        scene.overlay.showOutline(PonderPalette.RED, "expose", util.select.position(sonar), 70);
        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.RED)
                .text("ACTIVE pings farther — but you light up on enemy ESM")
                .pointAt(util.vector.topOf(sonar))
                .placeNearTarget();
        scene.idle(95);

        // 水下目标小艇
        scene.rotateCameraY(-30);
        scene.idle(12);
        scene.world.showSection(sub, Direction.DOWN);
        scene.idle(10);

        scene.overlay.showOutline(PonderPalette.GREEN, "contact",
                util.select.fromTo(4, 1, 3, 6, 1, 6), 80);
        scene.overlay.showLine(PonderPalette.GREEN,
                util.vector.centerOf(sonar).add(0, 0.3, 0),
                util.vector.centerOf(util.grid.at(5, 1, 5)),
                80);
        scene.effects.indicateSuccess(util.grid.at(5, 1, 5));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("CONTACT  ×1"));
        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("Click contacts to lock — feeds guided shells & cruise missiles")
                .pointAt(util.vector.topOf(util.grid.at(5, 1, 5)))
                .placeNearTarget();
        scene.idle(95);

        // 墙屏
        scene.world.showSection(wall, Direction.EAST);
        scene.idle(10);
        AABB wallBox = new AABB(util.grid.at(0, 1, 3)).expandTowards(1, 1, 0);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "wall", wallBox, 70);
        scene.overlay.showLine(PonderPalette.OUTPUT,
                util.vector.centerOf(sonar),
                util.vector.centerOf(util.grid.at(1, 1, 3)),
                70);
        scene.effects.indicateSuccess(sonar);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Bind Sensor Displays to paint sonar PPI on the bridge")
                .pointAt(util.vector.blockSurface(util.grid.at(0, 2, 3), Direction.SOUTH))
                .placeNearTarget();
        scene.idle(100);

        scene.rotateCameraY(30);
        scene.idle(8);
        scene.markAsFinished();
    }

    // ——— 坐标指示器 ———

    public static void designatorIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("coordinate_designator/intro", "Coordinate Designator");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.82f);
        scene.setSceneOffsetY(-0.15f);
        scene.showBasePlate();
        scene.idle(8);

        BlockPos des = util.grid.at(2, 1, 2);
        Selection console = util.select.fromTo(4, 1, 1, 4, 2, 2);
        Selection wall = util.select.fromTo(0, 1, 4, 1, 2, 4);
        Selection launcher = util.select.fromTo(1, 1, 1, 1, 2, 1);
        Selection ship = util.select.fromTo(4, 1, 4, 6, 3, 6);
        BlockPos boardMain = util.grid.at(4, 2, 2);
        BlockPos boardTop = util.grid.at(4, 2, 1);

        scene.world.showSection(util.select.position(des), Direction.DOWN);
        scene.idle(12);
        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Coordinate Designator — designate ships & world coords for weapons")
                .pointAt(util.vector.topOf(des))
                .placeNearTarget();
        scene.idle(80);

        // 右键控制台
        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(des), Pointing.DOWN).rightClick(),
                45);
        scene.idle(12);
        scene.world.showSection(console, Direction.WEST);
        scene.idle(6);
        scene.world.setKineticSpeed(console, 32);
        scene.world.setDisplayBoardText(boardTop, 0, Component.literal("DESIGNATOR"));
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("SAT  MAP"));
        scene.world.setDisplayBoardText(boardMain, 0, Component.literal("RANGE  500m"));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("IDLE"));
        scene.idle(8);

        AABB screenPlane = new AABB(des).move(0, 0.92, 0).inflate(0.42, 0.02, 0.42);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "gui", screenPlane, 70);
        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Right-click: satellite map console — pick ships or set height offset")
                .pointAt(util.vector.blockSurface(boardMain, Direction.WEST))
                .placeNearTarget();
        scene.idle(95);

        // Shift+右键 RTS
        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(des), Pointing.DOWN).rightClick().whileSneaking(),
                50);
        scene.idle(12);
        scene.overlay.showOutline(PonderPalette.BLUE, "rts", util.select.position(des), 75);
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("RTS  OVERHEAD"));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("CAM  LINK"));
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.BLUE)
                .text("Shift+Right-click: RTS overhead — body stays, WASD camera, ESC exit")
                .pointAt(util.vector.topOf(des))
                .placeNearTarget();
        scene.idle(100);

        // F 锁定 + 目标船
        scene.rotateCameraY(-25);
        scene.idle(12);
        scene.world.showSection(ship, Direction.DOWN);
        scene.idle(10);

        scene.overlay.showOutline(PonderPalette.GREEN, "contact",
                util.select.fromTo(4, 1, 4, 6, 1, 6), 85);
        scene.overlay.showLine(PonderPalette.GREEN,
                util.vector.centerOf(des).add(0, 0.35, 0),
                util.vector.centerOf(util.grid.at(5, 2, 5)),
                85);
        scene.effects.indicateSuccess(util.grid.at(5, 2, 5));
        scene.world.setDisplayBoardText(boardMain, 0, Component.literal("LOCK  SHIP"));
        scene.world.setDisplayBoardText(boardMain, 1, Component.literal("X·Z  LOADED"));
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("In RTS: F locks ship under crosshair — or ground coords if none")
                .pointAt(util.vector.topOf(util.grid.at(5, 2, 5)))
                .placeNearTarget();
        scene.idle(100);

        // 同步发射架
        scene.world.showSection(launcher, Direction.DOWN);
        scene.idle(8);
        scene.overlay.showOutline(PonderPalette.RED, "launcher", launcher, 80);
        scene.overlay.showLine(PonderPalette.RED,
                util.vector.centerOf(des),
                util.vector.centerOf(util.grid.at(1, 2, 1)),
                80);
        scene.effects.indicateSuccess(util.grid.at(1, 2, 1));
        scene.world.setDisplayBoardText(boardTop, 1, Component.literal("SYNC  LAUNCH"));
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.RED)
                .text("Locked coords push to nearby launchers (~20 blocks) automatically")
                .pointAt(util.vector.topOf(util.grid.at(1, 2, 1)))
                .placeNearTarget();
        scene.idle(100);

        // 墙屏卫星馈送
        scene.world.showSection(wall, Direction.SOUTH);
        scene.idle(10);
        AABB wallBox = new AABB(util.grid.at(0, 1, 4)).expandTowards(1, 1, 0);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "wall", wallBox, 75);
        scene.overlay.showLine(PonderPalette.OUTPUT,
                util.vector.centerOf(des),
                util.vector.centerOf(util.grid.at(1, 1, 4)),
                75);
        scene.effects.indicateSuccess(des);
        scene.overlay.showText(95)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Bind Sensor Displays for DESIGNATOR_SAT bridge feed")
                .pointAt(util.vector.blockSurface(util.grid.at(0, 2, 4), Direction.SOUTH))
                .placeNearTarget();
        scene.idle(105);

        scene.rotateCameraY(25);
        scene.idle(8);
        scene.markAsFinished();
    }
}
