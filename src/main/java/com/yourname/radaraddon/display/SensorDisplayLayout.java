package com.yourname.radaraddon.display;

import com.yourname.radaraddon.block.SensorDisplayBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 墙屏 / 平躺屏的平面坐标轴。
 * <ul>
 *   <li>{@code facing} = 屏幕朝外法线（六向）</li>
 *   <li>{@code orientation} = 平躺时画面「上」对应的水平方向；竖直墙屏忽略</li>
 *   <li>{@code right}/{@code up} = 拼墙与 UV 的 +U / +V</li>
 * </ul>
 */
public final class SensorDisplayLayout {

    public record Axes(Direction right, Direction up) {}

    private SensorDisplayLayout() {}

    public static Direction facingOf(BlockState state) {
        return state.getValue(SensorDisplayBlock.FACING);
    }

    public static Direction orientationOf(BlockState state) {
        return state.hasProperty(SensorDisplayBlock.ORIENTATION)
                ? state.getValue(SensorDisplayBlock.ORIENTATION)
                : Direction.NORTH;
    }

    public static Axes axes(BlockState state) {
        return axes(facingOf(state), orientationOf(state));
    }

    public static Axes axes(Direction facing, Direction orientation) {
        if (facing.getAxis().isHorizontal()) {
            // 与旧逻辑一致：右 = 逆时针，上 = 天空
            return new Axes(facing.getCounterClockWise(), Direction.UP);
        }
        // 平躺：拼墙/渲染用固定世界轴，不跟 orientation 变。
        // 否则玩家转身放置会导致「2×2 能拼、3×3 拼不上」或 master 角扫错。
        // orientation 仍写入方块状态，留给以后做画面旋转。
        if (facing == Direction.UP) {
            return new Axes(Direction.EAST, Direction.NORTH);
        }
        return new Axes(Direction.WEST, Direction.NORTH);
    }

    /** 方块局部坐标沿某轴向的 0..1（用于点击 UV） */
    public static float localAlong(Direction dir, double lx, double ly, double lz) {
        return switch (dir) {
            case EAST -> (float) lx;
            case WEST -> (float) (1.0 - lx);
            case SOUTH -> (float) lz;
            case NORTH -> (float) (1.0 - lz);
            case UP -> (float) ly;
            case DOWN -> (float) (1.0 - ly);
        };
    }
}
