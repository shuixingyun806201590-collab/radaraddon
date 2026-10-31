package com.yourname.radaraddon.vehicle.wheel;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * WD-1 OP 测试指令（同 {@link TrackDebugCommands}）。顶层类，服务端。
 * <ul>
 *   <li>{@code /wheelbreak} / {@code /wheelbreak tire} / {@code /打坏车轮}：离执行者最近的一只非履带车轮（标准车轮 / 汽车轮胎 / 起落架机轮）爆胎；</li>
 *   <li>{@code /wheelbreak hub}：把它打飞；</li>
 *   <li>{@code /wheelbreak repair}：立即修好（地上那只轮子消失）。</li>
 * </ul>
 * 找格只读已加载区块里已有的方块实体（扫法同 {@link TrackDebugCommands}）：执行者位置本身 + 换到每条 VS 船的船坞坐标，各扫周围 ±2 区块、24 格内。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WheelDebugCommands {
	private static final double RANGE = 24.0;
	private static final String[] PARTS = {"tire", "hub", "repair"};

	private WheelDebugCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("wheelbreak")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> run(ctx.getSource(), "tire"))
				.then(Commands.argument("part", StringArgumentType.word())
						.suggests((ctx, b) -> SharedSuggestionProvider.suggest(PARTS, b))
						.executes(WheelDebugCommands::runArg)));
		event.getDispatcher().register(Commands.literal("打坏车轮")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> run(ctx.getSource(), "tire")));
	}

	private static int runArg(CommandContext<CommandSourceStack> ctx) {
		return run(ctx.getSource(), StringArgumentType.getString(ctx, "part").toLowerCase(Locale.ROOT));
	}

	private static int run(CommandSourceStack src, String part) {
		boolean tire = "tire".equals(part), hub = "hub".equals(part), repair = "repair".equals(part);
		if (!tire && !hub && !repair) {
			src.sendFailure(Component.translatable("radaraddon.wheel.cmd.usage"));
			return 0;
		}
		ServerLevel level = src.getLevel();
		WheelBlockEntityBase w = nearest(level, src.getPosition());
		if (w == null) {
			src.sendFailure(Component.translatable("radaraddon.wheel.cmd.none", (int) RANGE));
			return 0;
		}
		BlockPos at = w.getBlockPos();
		String where = at.getX() + " " + at.getY() + " " + at.getZ();
		if (repair) {
			w.repairWheelNow();
		} else if (!w.breakWheelNow(hub)) {
			src.sendFailure(Component.translatable("radaraddon.wheel.cmd.gone", where));
			return 0;
		}
		src.sendSuccess(() -> Component.translatable("radaraddon.wheel.cmd.done", Component.translatable("radaraddon.wheel.cmd.part." + part),
				w.getBlockState().getBlock().getName(), where), true);
		return 1;
	}

	/** 最近的非履带车轮（只读已加载区块里已有的方块实体；船上的按船坞坐标比）。 */
	@Nullable
	private static WheelBlockEntityBase nearest(ServerLevel level, Vec3 world) {
		List<Vec3> centres = new ArrayList<>();
		centres.add(world);
		if (VsPhysics.isLiveLevel(level)) {
			for (Object ship : VsPhysics.allShips(level)) {
				Vec3 local = VsPhysics.pointToLocal(ship, world, false);
				if (local != null) centres.add(local);
			}
		}
		WheelBlockEntityBase best = null;
		double bestD = RANGE * RANGE;
		for (Vec3 c : centres) {
			int cx = SectionPos.blockToSectionCoord(c.x), cz = SectionPos.blockToSectionCoord(c.z);
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					LevelChunk ch = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
					if (ch == null) continue;
					for (BlockEntity be : ch.getBlockEntities().values()) {
						if (!(be instanceof WheelBlockEntityBase w) || w.kind().isTrack() || be.isRemoved()) continue;
						double d = Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(c);
						if (d < bestD) {
							bestD = d;
							best = w;
						}
					}
				}
			}
		}
		return best;
	}
}
