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
 * TR-5 R1 OP 测试指令（用户 10-29：给个指令让附近一条履带被打断，方便测试）。顶层类，服务端。
 * <ul>
 *   <li>{@code /trackbreak} / {@code /断履带}：离执行者最近的一排履带像被穿甲弹打中上段一样断带（断带链条照常展开、铺地、甩掉）；</li>
 *   <li>{@code /trackbreak sprocket|idler|road}：打坏主动轮 / 诱导轮 / 最近那格的负重轮；</li>
 *   <li>{@code /trackbreak repair}：最近那一排立即修好（甩掉的接回去，地上那条消失）。</li>
 *   <li>GT-1 R1：最近的是巨型履带（主动轮主块；主块在 3 区块 / 48 格内都找）→ 同样 5 个动作打它（{@link GiantSprocketBlockEntity#debug}；road = 离执行者最近那只）。</li>
 * </ul>
 * 找格只读已加载区块里已有的方块实体：执行者位置本身 + 换到每条 VS 船的船坞坐标，各扫周围 ±2 区块。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TrackDebugCommands {
	private static final double RANGE = 24.0;
	private static final String[] PARTS = {"belt", "sprocket", "idler", "road", "susp", "repair"};

	private TrackDebugCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("trackbreak")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> run(ctx.getSource(), "belt"))
				.then(Commands.argument("part", StringArgumentType.word())
						.suggests((ctx, b) -> SharedSuggestionProvider.suggest(PARTS, b))
						.executes(TrackDebugCommands::runArg)));
		event.getDispatcher().register(Commands.literal("断履带")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> run(ctx.getSource(), "belt")));
	}

	private static int runArg(CommandContext<CommandSourceStack> ctx) {
		return run(ctx.getSource(), StringArgumentType.getString(ctx, "part").toLowerCase(Locale.ROOT));
	}

	private static int run(CommandSourceStack src, String part) {
		ServerLevel level = src.getLevel();
		TrackBlockEntity t = nearest(level, src.getPosition());
		// GT-1 R1 巨型履带：比最近那排普通履带还近（主块）→ 打它
		GiantSprocketBlockEntity g = nearestGiant(level, src.getPosition());
		if (g != null && ("susp".equals(part) || t == null || dist(level, g, src.getPosition()) < dist(level, t, src.getPosition()))) return runGiant(src, g, part);
		if (t == null) {
			src.sendFailure(Component.literal("附近 " + (int) RANGE + " 格内没有已加载的履带"));
			return 0;
		}
		int n = t.rowCells();
		TrackBlockEntity lead = t.rowCell(n - 1), front = t.rowCell(0);
		if (lead == null) lead = t;
		if (front == null) front = t;
		BlockPos at = lead.getBlockPos();
		String where = at.getX() + " " + at.getY() + " " + at.getZ();
		switch (part) {
			case "belt" -> {
				if (t.rowState() != TrackDamage.OK) {
					src.sendFailure(Component.literal("这一排履带已经断了（排尾格 " + where + "），先 /trackbreak repair"));
					return 0;
				}
				// 打在上段：断口在上面，断带链条从上段滑下来
				t.applyHit(TrackDamage.BELT, TrackDamage.FULL, Vec3.atCenterOf(t.getBlockPos()).add(0.0, 0.4, 0.0), false);
			}
			case "sprocket" -> lead.applyHit(TrackDamage.END, TrackDamage.FULL, Vec3.atCenterOf(lead.getBlockPos()), false);
			case "idler" -> {
				if (n < 2) {
					src.sendFailure(Component.literal("这一排只有一格，没有单独的诱导轮"));
					return 0;
				}
				front.applyHit(TrackDamage.END, TrackDamage.FULL, Vec3.atCenterOf(front.getBlockPos()), false);
			}
			case "road" -> t.applyHit(TrackDamage.ROAD, TrackDamage.FULL, Vec3.atCenterOf(t.getBlockPos()), false);
			case "repair" -> t.repairRowNow();
			case "susp" -> { src.sendFailure(Component.literal("附近没有巨型履带悬挂")); return 0; }
			default -> {
				src.sendFailure(Component.literal("用法：/trackbreak [belt|sprocket|idler|road|repair]"));
				return 0;
			}
		}
		src.sendSuccess(() -> Component.literal("履带 " + part + "：排尾格 " + where + "（" + n + " 格）"), true);
		return 1;
	}

	private static int runGiant(CommandSourceStack src, GiantSprocketBlockEntity g, String part) {
		Vec3 world = src.getPosition();
		Object ship = VsPhysics.shipAt(src.getLevel(), g.getBlockPos());
		Vec3 local = ship == null ? null : VsPhysics.pointToLocal(ship, world, false);
		String err = g.debug(part, local == null ? world : local);
		BlockPos at = g.getBlockPos();
		if (err != null) {
			src.sendFailure(Component.literal(err));
			return 0;
		}
		src.sendSuccess(() -> Component.literal("巨型履带 " + part + "：主动轮 " + at.getX() + " " + at.getY() + " " + at.getZ()), true);
		return 1;
	}

	/** 方块实体到执行者的距离² m（船上的换到船坞坐标比）。 */
	private static double dist(ServerLevel level, BlockEntity be, Vec3 world) {
		Object ship = VsPhysics.shipAt(level, be.getBlockPos());
		Vec3 local = ship == null ? null : VsPhysics.pointToLocal(ship, world, false);
		return Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(local == null ? world : local);
	}

	/** GT-1 R1 最近的、已成形的巨型履带主动轮主块（同 {@link #nearest} 的找法）。 */
	@Nullable
	private static GiantSprocketBlockEntity nearestGiant(ServerLevel level, Vec3 world) {
		GiantSprocketBlockEntity best = null;
		double bestD = RANGE * RANGE * 4.0;
		for (Vec3 c : centres(level, world)) {
			int cx = SectionPos.blockToSectionCoord(c.x), cz = SectionPos.blockToSectionCoord(c.z);
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					LevelChunk ch = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
					if (ch == null) continue;
					for (BlockEntity be : ch.getBlockEntities().values()) {
						if (!(be instanceof GiantSprocketBlockEntity g) || be.isRemoved() || !g.isMaster() || g.layout() == null) continue;
						double d = Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(c);
						if (d < bestD) {
							bestD = d;
							best = g;
						}
					}
				}
			}
		}
		return best;
	}

	private static List<Vec3> centres(ServerLevel level, Vec3 world) {
		List<Vec3> centres = new ArrayList<>();
		centres.add(world);
		if (VsPhysics.isLiveLevel(level)) {
			for (Object ship : VsPhysics.allShips(level)) {
				Vec3 local = VsPhysics.pointToLocal(ship, world, false);
				if (local != null) centres.add(local);
			}
		}
		return centres;
	}

	@Nullable
	private static TrackBlockEntity nearest(ServerLevel level, Vec3 world) {
		List<Vec3> centres = new ArrayList<>();
		centres.add(world);
		if (VsPhysics.isLiveLevel(level)) {
			for (Object ship : VsPhysics.allShips(level)) {
				Vec3 local = VsPhysics.pointToLocal(ship, world, false);
				if (local != null) centres.add(local);
			}
		}
		TrackBlockEntity best = null;
		double bestD = RANGE * RANGE;
		for (Vec3 c : centres) {
			int cx = SectionPos.blockToSectionCoord(c.x), cz = SectionPos.blockToSectionCoord(c.z);
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					LevelChunk ch = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
					if (ch == null) continue;
					for (BlockEntity be : ch.getBlockEntities().values()) {
						if (!(be instanceof TrackBlockEntity t) || be.isRemoved()) continue;
						double d = Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(c);
						if (d < bestD) {
							bestD = d;
							best = t;
						}
					}
				}
			}
		}
		return best;
	}
}
