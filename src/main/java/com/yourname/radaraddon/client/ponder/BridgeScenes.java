package com.yourname.radaraddon.client.ponder;

import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/**
 * 舰桥车钟 / 舵机思索。
 * 示意：按住右键拖动手柄·舵轮、滚轮换档；同舰联动 TAOV 战舰船舵。
 */
public final class BridgeScenes {

    private BridgeScenes() {}

    public static void telegraphIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("engine_telegraph/intro", "Engine Telegraph");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.88f);
        scene.setSceneOffsetY(-0.1f);
        scene.showBasePlate();
        scene.idle(8);

        Selection deck = util.select.fromTo(1, 1, 1, 5, 1, 3);
        BlockPos tele = util.grid.at(2, 2, 2);
        BlockPos proxy = util.grid.at(4, 2, 2);
        BlockPos helm = util.grid.at(4, 3, 2);
        Selection helmCol = util.select.fromTo(4, 2, 2, 4, 3, 2);

        scene.world.showSection(deck, Direction.DOWN);
        scene.idle(8);
        scene.world.showSection(util.select.position(tele), Direction.DOWN);
        scene.idle(12);

        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Engine Telegraph — bridge speed orders for the ship")
                .pointAt(util.vector.topOf(tele))
                .placeNearTarget();
        scene.idle(80);

        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(tele), Pointing.DOWN).rightClick(),
                50);
        scene.idle(20);

        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Hold right-click on the handle and drag — or aim and scroll")
                .pointAt(util.vector.topOf(tele))
                .placeNearTarget();
        scene.idle(100);

        scene.overlay.showOutline(PonderPalette.GREEN, "ahead", util.select.position(tele), 70);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("FULL / HALF / SLOW ahead · STOP · then astern steps")
                .pointAt(util.vector.topOf(tele))
                .placeNearTarget();
        scene.idle(100);

        scene.world.showSection(helmCol, Direction.DOWN);
        scene.idle(10);
        scene.overlay.showOutline(PonderPalette.BLUE, "helm", helmCol, 85);
        scene.overlay.showLine(PonderPalette.BLUE,
                util.vector.centerOf(tele),
                util.vector.centerOf(helm),
                85);
        scene.effects.indicateSuccess(helm);
        scene.overlay.showText(95)
                .attachKeyFrame()
                .colored(PonderPalette.BLUE)
                .text("Same VS ship: auto-links TAOV player helms (thrust)")
                .pointAt(util.vector.topOf(helm))
                .placeNearTarget();
        scene.idle(105);

        scene.overlay.showOutline(PonderPalette.RED, "proxy", util.select.position(proxy), 70);
        scene.overlay.showText(85)
                .attachKeyFrame()
                .colored(PonderPalette.RED)
                .text("Comparator on the telegraph reads the order index")
                .pointAt(util.vector.topOf(tele))
                .placeNearTarget();
        scene.idle(95);

        scene.markAsFinished();
    }

    public static void steeringIntro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("steering_gear/intro", "Steering Gear");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.88f);
        scene.setSceneOffsetY(-0.1f);
        scene.showBasePlate();
        scene.idle(8);

        Selection deck = util.select.fromTo(1, 1, 1, 5, 1, 3);
        BlockPos gear = util.grid.at(2, 2, 2);
        BlockPos proxy = util.grid.at(4, 2, 2);
        BlockPos helm = util.grid.at(4, 3, 2);
        Selection helmCol = util.select.fromTo(4, 2, 2, 4, 3, 2);

        scene.world.showSection(deck, Direction.DOWN);
        scene.idle(8);
        scene.world.showSection(util.select.position(gear), Direction.DOWN);
        scene.idle(12);

        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Steering Gear — bridge wheel for rudder / helm pivot")
                .pointAt(util.vector.topOf(gear))
                .placeNearTarget();
        scene.idle(80);

        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(gear), Pointing.DOWN).rightClick(),
                50);
        scene.idle(20);

        AABB wheel = new AABB(gear).inflate(0.55, 0.35, 0.55).move(0, 0.45, 0);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "wheel", wheel, 75);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("Hold right-click and drag the wheel — or aim and scroll")
                .pointAt(util.vector.topOf(gear))
                .placeNearTarget();
        scene.idle(100);

        scene.overlay.showOutline(PonderPalette.GREEN, "stbd", util.select.position(gear), 70);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("Steps −7…0…+7 — port / amidships / starboard")
                .pointAt(util.vector.topOf(gear))
                .placeNearTarget();
        scene.idle(100);

        scene.world.showSection(helmCol, Direction.DOWN);
        scene.idle(10);
        scene.overlay.showOutline(PonderPalette.BLUE, "helm", helmCol, 85);
        scene.overlay.showLine(PonderPalette.BLUE,
                util.vector.centerOf(gear),
                util.vector.centerOf(helm),
                85);
        scene.effects.indicateSuccess(helm);
        scene.overlay.showText(95)
                .attachKeyFrame()
                .colored(PonderPalette.BLUE)
                .text("Same VS ship: writes pivot to TAOV player helms")
                .pointAt(util.vector.topOf(helm))
                .placeNearTarget();
        scene.idle(105);

        scene.overlay.showOutline(PonderPalette.RED, "proxy", util.select.position(proxy), 70);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.RED)
                .text("Comparator outputs 0–14 (7 = amidships / straight)")
                .pointAt(util.vector.topOf(gear))
                .placeNearTarget();
        scene.idle(100);

        scene.markAsFinished();
    }
}
