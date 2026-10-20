package com.yourname.radaraddon.deadlystrike.v2;

/** Draft state. An older acknowledgement cannot clear a newer edit. */
public final class DsEditorDocument {
	public final DsWorkbenchModel model;
	public String phase = "CLEAN";
	private String inflight = "";

	public DsEditorDocument(DsBrainSpec spec) {
		this.model = new DsWorkbenchModel(spec);
	}

	public DsBrainSpec spec() {
		return model.spec();
	}

	public DsInstallPlan addGun(boolean nosePresent) {
		if ("SAVING".equals(phase)) {
			return new DsInstallPlan(model.spec(), "", false, java.util.List.of());
		}
		DsInstallPlan plan = model.addGun(nosePresent);
		if (plan.created) {
			phase = "DIRTY";
		}
		return plan;
	}

	public boolean undo() {
		if ("SAVING".equals(phase)) {
			return false;
		}
		if (!model.undo()) {
			return false;
		}
		phase = "DIRTY";
		return true;
	}

	public boolean redo() {
		if ("SAVING".equals(phase)) {
			return false;
		}
		if (!model.redo()) {
			return false;
		}
		phase = "DIRTY";
		return true;
	}

	public String beginSave(String requestId) {
		if (requestId == null || requestId.isBlank()) {
			return "";
		}
		if ("SAVING".equals(phase)) {
			return inflight;
		}
		phase = "SAVING";
		inflight = requestId;
		return requestId;
	}

	public void ack(String requestId, String code) {
		if (requestId == null || !requestId.equals(inflight)) {
			return;
		}
		inflight = "";
		if ("OK".equals(code)) {
			phase = "CLEAN";
		} else if ("CONFLICT".equals(code)) {
			phase = "CONFLICT";
		} else {
			phase = "ERROR";
		}
	}
}
