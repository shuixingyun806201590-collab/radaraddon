package com.yourname.radaraddon.client.ponder;

import com.simibubi.create.foundation.ponder.ElementLink;
import com.simibubi.create.foundation.ponder.PonderPalette;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.Selection;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.ponder.element.WorldSectionElement;
import com.simibubi.create.foundation.utility.Pointing;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SensorDisplayBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 传感器墙屏思索。
 * <p>
 * 写法参照官方 Wiki（Internal Ponder UI）与 Create {@code DisplayScenes}
 * （显示链接：分区淡入、INPUT/OUTPUT 色、chaseBoundingBox、idle 对齐文案）。
 */
public final class SensorDisplayScenes {

    private SensorDisplayScenes() {}

    private static BlockState screen(boolean multi) {
        return RadarAddonMod.SENSOR_DISPLAY_BLOCK.get().defaultBlockState()
                .setValue(SensorDisplayBlock.FACING, Direction.SOUTH)
                .setValue(SensorDisplayBlock.MULTIBLOCK, multi);
    }

    private static ItemStack screenStack() {
        return new ItemStack(RadarAddonMod.SENSOR_DISPLAY_ITEM.get());
    }

    /**
     * 情景 1：逐格亮起 → 自动拼墙 → 潜行拆开。
     * 结构：{@code assets/radaraddon/ponder/sensor_display/intro.nbt}
     */
    public static void intro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("sensor_display/intro", "Building a Sensor Wall");
        scene.configureBasePlate(0, 0, 5);
        scene.scaleSceneView(0.92f);
        scene.showBasePlate();
        scene.idle(10);

        // 官方推荐：结构里已有全部方块，用 showSection 分区亮起，少用 setBlock
        BlockPos[] cells = {
                util.grid.at(1, 1, 2),
                util.grid.at(2, 1, 2),
                util.grid.at(1, 2, 2),
                util.grid.at(2, 2, 2)
        };
        Selection wall = util.select.fromTo(1, 1, 2, 2, 2, 2);

        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Sensor Display — shipboard PPI wall panels")
                .independent(20);
        scene.idle(30);

        // 逐格淡入（同 DisplayScenes.board 的格子动画）
        for (BlockPos cell : cells) {
            scene.world.showSection(util.select.position(cell), Direction.DOWN);
            scene.idle(3);
        }
        scene.idle(12);

        scene.rotateCameraY(-25);
        scene.idle(15);

        Vec3 face = util.vector.blockSurface(util.grid.at(1, 2, 2), Direction.SOUTH);
        scene.overlay.showControls(
                new InputWindowElement(face, Pointing.RIGHT).rightClick().withItem(screenStack()),
                50);
        scene.overlay.showText(80)
                .attachKeyFrame()
                .text("Place panels adjacent — facing the bridge")
                .pointAt(face)
                .placeNearTarget();
        scene.idle(90);

        // 拼墙：切 multiblock 无缝态
        scene.world.setBlocks(wall, screen(true), false);
        scene.effects.indicateSuccess(cells[0]);
        scene.effects.indicateSuccess(cells[3]);
        scene.overlay.showOutline(PonderPalette.GREEN, "wall", wall, 70);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("They fuse into one seamless wall automatically")
                .pointAt(util.vector.blockSurface(util.grid.at(2, 2, 2), Direction.SOUTH))
                .placeNearTarget();
        scene.idle(100);

        scene.overlay.showControls(
                new InputWindowElement(
                        util.vector.blockSurface(util.grid.at(2, 1, 2), Direction.SOUTH),
                        Pointing.RIGHT)
                        .rightClick()
                        .whileSneaking(),
                55);
        scene.idle(25);
        scene.world.setBlocks(wall, screen(false), false);
        scene.overlay.showOutline(PonderPalette.RED, "split", wall, 50);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.RED)
                .text("Sneak + right-click any panel to split the wall")
                .pointAt(util.vector.blockSurface(util.grid.at(2, 1, 2), Direction.SOUTH))
                .placeNearTarget();
        scene.idle(100);

        scene.rotateCameraY(25);
        scene.idle(10);
        scene.markAsFinished();
    }

    /**
     * 情景 2：绑定流程（对标 DisplayScenes.link 的「先目标后源」）。
     * 结构：{@code assets/radaraddon/ponder/sensor_display/bind.nbt}
     */
    public static void bind(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("sensor_display/bind", "Binding Sensors");
        scene.configureBasePlate(0, 0, 5);
        scene.scaleSceneView(0.9f);
        scene.showBasePlate();
        scene.idle(10);

        Selection wall = util.select.fromTo(1, 1, 2, 2, 2, 2);
        Selection radar = util.select.position(4, 1, 2);
        BlockPos wallBR = util.grid.at(2, 1, 2);
        BlockPos radarPos = util.grid.at(4, 1, 2);

        scene.world.showSection(wall, Direction.DOWN);
        scene.idle(8);
        scene.world.showSection(radar, Direction.DOWN);
        scene.idle(15);

        scene.rotateCameraY(-20);
        scene.idle(12);

        scene.overlay.showText(70)
                .attachKeyFrame()
                .text("Wall ready — link a shipboard sensor next")
                .pointAt(util.vector.blockSurface(util.grid.at(2, 2, 2), Direction.SOUTH))
                .placeNearTarget();
        scene.idle(80);

        // OUTPUT：先点屏（显示目标）— 同 Display Link「先点显示器」
        Vec3 screenFace = util.vector.blockSurface(wallBR, Direction.SOUTH);
        AABB wallBox = new AABB(util.grid.at(1, 1, 2)).expandTowards(1, 1, 0);
        scene.overlay.showControls(
                new InputWindowElement(screenFace, Pointing.RIGHT).rightClick(),
                55);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.OUTPUT, "screen", wallBox, 60);
        scene.idle(20);
        scene.overlay.showText(75)
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .text("First, right-click the wall screen")
                .pointAt(screenFace)
                .placeNearTarget();
        scene.idle(85);

        // INPUT：再点雷达
        scene.overlay.showControls(
                new InputWindowElement(util.vector.topOf(radarPos), Pointing.DOWN).rightClick(),
                55);
        scene.overlay.chaseBoundingBoxOutline(PonderPalette.INPUT, "radar", new AABB(radarPos), 60);
        scene.idle(15);
        scene.overlay.showLine(PonderPalette.GREEN,
                util.vector.centerOf(wallBR),
                util.vector.centerOf(radarPos),
                70);
        scene.effects.indicateSuccess(radarPos);
        scene.idle(20);

        scene.overlay.showSelectionWithText(radar, 80)
                .attachKeyFrame()
                .colored(PonderPalette.INPUT)
                .text("Then right-click radar / sonar / periscope")
                .pointAt(util.vector.topOf(radarPos))
                .placeNearTarget();
        scene.idle(90);

        scene.overlay.showOutline(PonderPalette.GREEN, "linked", wall, 80);
        scene.overlay.showText(90)
                .attachKeyFrame()
                .colored(PonderPalette.GREEN)
                .text("Bound! PPI paints on the wall. Sneak+RMB unbinds or splits")
                .independent(16);
        scene.idle(100);

        // 独立分区淡入：强调「本船一键绑定」（结构里 z=4 备用单屏）
        Selection spare = util.select.position(0, 1, 4);
        ElementLink<WorldSectionElement> tip =
                scene.world.showIndependentSection(spare, Direction.EAST);
        scene.world.moveSection(tip, util.vector.of(1.5, 0, -1.5), 0);
        scene.idle(12);
        scene.overlay.showText(85)
                .attachKeyFrame()
                .text("On a ship, one click can auto-bind all ship sensors")
                .pointAt(util.vector.topOf(radarPos))
                .placeNearTarget();
        scene.idle(90);
        scene.world.hideIndependentSection(tip, Direction.EAST);
        scene.idle(15);

        scene.rotateCameraY(20);
        scene.idle(8);
        scene.markAsFinished();
    }
}
