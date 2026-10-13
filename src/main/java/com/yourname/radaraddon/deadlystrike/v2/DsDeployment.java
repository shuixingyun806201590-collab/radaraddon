package com.yourname.radaraddon.deadlystrike.v2;

/** One spawn attempt. The marker is not a ship id and is not reused for a second hull. */
public final class DsDeployment {

	public final String operationId;
	public final String marker;
	public final long oldShipId;
	public final String assetId;
	public final int revision;
	public String phase;
	public long claimedShipId;
	public double x;
	public double y;
	public double z;
	public double yaw = Double.NaN;
	public boolean keepOld;
    public long hostPos = Long.MIN_VALUE;
    public String brain = "";

	public DsDeployment(String operationId, String marker, long oldShipId, String assetId, int revision) {
		this.operationId = operationId;
		this.marker = marker;
		this.oldShipId = oldShipId;
		this.assetId = assetId == null ? "" : assetId;
		this.revision = revision;
		this.phase = "VALIDATED";
	}

	public String encode() {
		return operationId + "\t" + marker + "\t" + oldShipId + "\t" + assetId + "\t" + revision + "\t" + phase + "\t"
				+ claimedShipId + "\t" + x + "\t" + y + "\t" + z + "\t" + yaw + "\t" + keepOld + "\t" + hostPos + "\t"
                + java.util.Base64.getEncoder().encodeToString(brain.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	public static DsDeployment parse(String line) {
		if (line == null || line.isBlank()) {
			return null;
		}
		String[] p = line.split("\t", -1);
		if (p.length < 7 || p[0].isBlank() || p[1].isBlank()) {
			return null;
		}
		DsDeployment row = new DsDeployment(p[0], p[1], Long.parseLong(p[2]), p[3], Integer.parseInt(p[4]));
		row.phase = p[5];
		row.claimedShipId = Long.parseLong(p[6]);
		if (p.length >= 11) {
			row.x = Double.parseDouble(p[7]);
			row.y = Double.parseDouble(p[8]);
			row.z = Double.parseDouble(p[9]);
			row.yaw = Double.parseDouble(p[10]);
		}
		if (p.length >= 12) {
			row.keepOld = Boolean.parseBoolean(p[11]);
		}
        if (p.length >= 14) {
            row.hostPos = Long.parseLong(p[12]);
            row.brain = new String(java.util.Base64.getDecoder().decode(p[13]), java.nio.charset.StandardCharsets.UTF_8);
        }
        if (!Double.isFinite(row.x) || !Double.isFinite(row.y) || !Double.isFinite(row.z))
            throw new IllegalArgumentException("deployment position");
        return row;
	}
}
