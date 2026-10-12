package com.yourname.radaraddon.client.sonar;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;

import java.util.List;

/**
 * 声纳 PPI 世界坐标 ↔ 屏幕。GUI 与墙屏共用，重构绘制时不要再抄一份。
 */
public final class SonarPpiMap {
	private SonarPpiMap() {}

	public record Pix(int x, int y) {}

	public static Pix worldToScope(double wx, double wz, double originX, double originZ,
	                               double range, int cx, int cy, int usableR) {
		double rdx = wx - originX;
		double rdz = wz - originZ;
		double dist = Math.hypot(rdx, rdz);
		if (dist < 1e-3) return null;
		double rad = Math.atan2(rdz, rdx);
		double nd = Math.min(1.0, dist / Math.max(1.0, range));
		int px = cx + (int) (Math.cos(rad) * nd * usableR);
		int py = cy + (int) (Math.sin(rad) * nd * usableR);
		return new Pix(px, py);
	}

	/** 船体轮廓用：原点可画在圆心，超出量程的格子丢掉（不挤到外圈）。 */
	public static Pix project(double wx, double wz, double originX, double originZ,
	                          double range, int cx, int cy, int usableR) {
		double rdx = wx - originX;
		double rdz = wz - originZ;
		double dist = Math.hypot(rdx, rdz);
		if (dist > range) return null;
		if (dist < 1e-4) return new Pix(cx, cy);
		double rad = Math.atan2(rdz, rdx);
		double nd = dist / Math.max(1.0, range);
		int px = cx + (int) (Math.cos(rad) * nd * usableR);
		int py = cy + (int) (Math.sin(rad) * nd * usableR);
		return new Pix(px, py);
	}

	public static Long hitContact(List<SonarContact> contacts, long ownShipId, long lockedShipId,
	                              double originX, double originZ, float range,
	                              int cx, int cy, int usableR, double mx, double my) {
		if (contacts == null || contacts.isEmpty()) return null;
		Long hull = SonarPpiHulls.hitGui(mx, my, contacts, ownShipId);
		if (hull != null) return hull;
		Long best = null;
		double bestD = 14;
		for (SonarContact c : contacts) {
			if (ownShipId > 0 && c.shipId() == ownShipId) continue;
			if (com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.isContact(c.shipId())) continue;
			if (c.shipId() == com.yourname.radaraddon.block.entity.SonarBlockEntity.PERISCOPE_CUE_ID) continue;
			float snr = c.shipId() == lockedShipId ? 1f : c.snr();
			if (snr < 0.06f) continue;
			Pix p = worldToScope(c.x(), c.z(), originX, originZ, range, cx, cy, usableR);
			if (p == null) continue;
			double d = Math.hypot(mx - p.x(), my - p.y());
			double hitR = 6 + (1.0 - snr) * 5;
			if (d < hitR && d < bestD) {
				bestD = d;
				best = c.shipId();
			}
		}
		return best;
	}
}
