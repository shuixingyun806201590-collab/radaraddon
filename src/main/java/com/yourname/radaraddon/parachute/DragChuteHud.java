package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * PC-5 r5 (user 11-12 "给它开个快捷键给机载雷达hud使用"): the airborne radar HUD's drag chute handle, server side. The
 * HUD key (KeyBindings.HUD_CHUTE, default Backspace) sends DragChuteHudPacket on its own channel radaraddon:drag_chute
 * (the main channel is full; the catapult channel's protocol is pinned); this pulls every drag chute housing on the
 * radar's own aircraft the way a redstone pulse does:
 * any chute out - all jettisoned; else every packed one deployed (armed or not, as the pulse); else they are all spent.
 * The housings are found by reading the block entities of the loaded chunks inside the aircraft's shipyard box only
 * (never loading a chunk). Its result in the action bar. Top-level class.
 */
public final class DragChuteHud {
	private DragChuteHud() {}

	/** The most chunks a handle pull reads (an aircraft spans a handful). */
	static final int MAX_CHUNKS = 64;

	public static void pull(ServerPlayer player, BlockEntity radar) {
		if (player == null || radar == null || !(radar.getLevel() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)) {
			return;
		}
		Object ship = VsPhysics.shipAt(level, radar.getBlockPos());
		List<DragChuteBlockEntity> packs = ship == null ? List.of() : housings(level, ship);
		int out = (int) packs.stream().filter(DragChuteBlockEntity::deployed).count(), packed = (int) packs.stream().filter(DragChuteHud::packed).count();
		int action = DragChuteMath.hudAction(packs.size(), out, packed);
		String key = switch (action) {
			case DragChuteMath.HUD_JETTISON -> "jettison";
			case DragChuteMath.HUD_DEPLOY -> "deploy";
			case DragChuteMath.HUD_SPENT -> "spent";
			default -> "none";
		};
		if (action == DragChuteMath.HUD_JETTISON) {
			packs.stream().filter(DragChuteBlockEntity::deployed).forEach(DragChuteBlockEntity::pulse);     // the pulse: out - jettison
		} else if (action == DragChuteMath.HUD_DEPLOY) {
			packs.stream().filter(DragChuteHud::packed).forEach(DragChuteBlockEntity::pulse);               // the pulse: packed - deploy
		}
		player.displayClientMessage(Component.translatable("radaraddon.drag_chute.hud_" + key), true);
	}

	static boolean packed(DragChuteBlockEntity be) {
		return be.getBlockState().hasProperty(DragChuteBlock.PACKED) && be.getBlockState().getValue(DragChuteBlock.PACKED);
	}

	/** The drag chute housings on {@code ship}: the loaded chunks inside its shipyard box, read only. */
	static List<DragChuteBlockEntity> housings(ServerLevel level, Object ship) {
		List<DragChuteBlockEntity> out = new ArrayList<>();
		AABB box = VsPhysics.localBounds(ship);
		if (box == null) {
			return out;
		}
		long id = VsPhysics.shipId(ship);
		int x0 = ((int) Math.floor(box.minX)) >> 4, x1 = ((int) Math.floor(box.maxX)) >> 4;
		int z0 = ((int) Math.floor(box.minZ)) >> 4, z1 = ((int) Math.floor(box.maxZ)) >> 4;
		if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > MAX_CHUNKS) {
			return out;
		}
		for (int cx = x0; cx <= x1; cx++) {
			for (int cz = z0; cz <= z1; cz++) {
				if (!level.hasChunk(cx, cz)) {
					continue;
				}
				LevelChunk chunk = level.getChunk(cx, cz);
				for (BlockEntity be : new ArrayList<>(chunk.getBlockEntities().values())) {
					if (be instanceof DragChuteBlockEntity d && !d.isRemoved() && onShip(level, d.getBlockPos(), id)) {
						out.add(d);
					}
				}
			}
		}
		return out;
	}

	private static boolean onShip(ServerLevel level, BlockPos pos, long id) {
		Object s = VsPhysics.shipAt(level, pos);
		return s != null && VsPhysics.shipId(s) == id;
	}
}
