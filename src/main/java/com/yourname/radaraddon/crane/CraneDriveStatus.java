package com.yourname.radaraddon.crane;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestControl;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/**
 * Goggle lines of a turret drive block (user 11-03: the drive "只能让转台旋转、不能控制大臂也不能控制滑轮" - nothing told
 * what it reaches): every level its channel works with current value, target and limits, or that there is none, from
 * the synced client state. No client classes. Top-level class.
 */
public final class CraneDriveStatus {

	/** Levels listed one by one; more are counted. */
	static final int MAX_LINES = 4;

	private CraneDriveStatus() {}

	public static List<Component> lines(OrdinanceTelBlockEntity tel, CraneDriveChannel ch) {
		List<Component> out = new ArrayList<>();
		AbstractContraptionEntity root = tel.getMovedContraption();
		if (!tel.isRunning() || root == null) {
			out.add(tr("radaraddon.crane_drive.not_assembled").withStyle(ChatFormatting.RED));
			return out;
		}
		if (ch == CraneDriveChannel.TURRET) {
			out.add(tr("radaraddon.crane_drive.turret_root", f(tel.getInterpolatedAngle(1.0F)), f(tel.targetAngle()))
					.withStyle(ChatFormatting.GRAY));
			if (tel.kineticDrive()) {
				out.add(tr("radaraddon.crane_drive.turret_shaft").withStyle(ChatFormatting.GOLD));
			}
		}
		int n = 0;
		for (AbstractContraptionEntity p : OrdinanceTelNestOps.tree(root)) {
			OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(p);
			if (ctrl == null || !OrdinanceTelNestOps.driveMatches(ch, ctrl)) {
				continue;
			}
			n++;
			if (n > MAX_LINES) {
				continue;
			}
			out.add(tr(ctrl.linear() ? "radaraddon.crane_drive.level_len" : "radaraddon.crane_drive.level_deg", n,
					f(ctrl.angle()), f(ctrl.target()), f(ctrl.min()), f(ctrl.max())).withStyle(ChatFormatting.GRAY));
		}
		if (n > MAX_LINES) {
			out.add(tr("radaraddon.crane_drive.more", n - MAX_LINES).withStyle(ChatFormatting.DARK_GRAY));
		}
		if (n == 0 && ch != CraneDriveChannel.TURRET) {
			out.add(tr("radaraddon.crane_drive.none",
					Component.translatable("radaraddon.crane_drive.channel." + ch.getSerializedName()))
					.withStyle(ChatFormatting.RED));
		}
		if (ch == CraneDriveChannel.HOIST && n > 0) {
			out.add(tr("radaraddon.crane_drive.hoist_hint").withStyle(ChatFormatting.DARK_GRAY));
		}
		return out;
	}

	private static MutableComponent tr(String key, Object... args) {
		return Component.translatable(key, args);
	}

	private static String f(float v) {
		return String.format("%.1f", v);
	}
}
