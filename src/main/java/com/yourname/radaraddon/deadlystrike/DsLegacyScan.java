package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.DsConsoleBlockEntity;
import com.yourname.radaraddon.deadlystrike.DsGraphNode;
import com.yourname.radaraddon.deadlystrike.v2.DsLegacyNode;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;

/** Reads a saved V1 graph. It does not call looksLike. */
public final class DsLegacyScan {
	private DsLegacyScan() {
	}

	public static List<String> kinds(BlockEntity be) {
		DsGraphProgram program = null;
		boolean custom = false;
		if (be instanceof BvrAirBrainBlockEntity brain) {
			custom = brain.customProgram();
			program = brain.program();
		} else if (be instanceof DsConsoleBlockEntity console) {
			custom = console.customProgram();
			program = console.program();
		}
		if (!custom || program == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		for (DsGraphNode node : program.copyNodes()) {
			if (node != null && node.kind != null) {
				out.add(node.kind.name());
			}
		}
		return out;
	}

	public static List<DsLegacyNode> nodes(BlockEntity be) {
		DsGraphProgram program = null;
		boolean custom = false;
		if (be instanceof BvrAirBrainBlockEntity brain) {
			custom = brain.customProgram();
			program = brain.program();
		} else if (be instanceof DsConsoleBlockEntity console) {
			custom = console.customProgram();
			program = console.program();
		}
		if (!custom || program == null) {
			return List.of();
		}
		List<DsLegacyNode> out = new ArrayList<>();
		for (DsGraphNode node : program.copyNodes()) {
			if (node != null && node.kind != null) {
				out.add(new DsLegacyNode(node.id, node.kind.name(), node.next, node.alt, node.argVal, node.arg0, node.arg1));
			}
		}
		return out;
	}

	public static List<String> tokens(BlockEntity be) {
		List<String> out = new ArrayList<>();
		if (be instanceof BvrAirBrainBlockEntity brain) {
			brain.savedTokens(out);
		}
		return out;
	}
}
