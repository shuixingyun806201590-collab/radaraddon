package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.List;

/** Draft commands for the workshop. Undo restores the previous brain, not a second install. */
public final class DsWorkbenchModel {
	private final List<DsBrainSpec> undo = new ArrayList<>();
	private final List<DsBrainSpec> redo = new ArrayList<>();
	private DsBrainSpec spec;

	public DsWorkbenchModel(DsBrainSpec spec) {
		this.spec = spec;
	}

	public DsBrainSpec spec() {
		return spec;
	}

	public DsInstallPlan addGun(boolean nosePresent) {
		DsInstallPlan plan = DsModuleInstaller.planInstall(spec, "radaraddon:gun_attack", nosePresent);
		if (plan.created && plan.spec != null) {
			undo.add(spec);
			redo.clear();
			spec = plan.spec;
		}
		return plan;
	}

	public boolean undo() {
		if (undo.isEmpty()) {
			return false;
		}
		redo.add(spec);
		spec = undo.remove(undo.size() - 1);
		return true;
	}

	public boolean redo() {
		if (redo.isEmpty()) {
			return false;
		}
		undo.add(spec);
		spec = redo.remove(redo.size() - 1);
		return true;
	}
}
