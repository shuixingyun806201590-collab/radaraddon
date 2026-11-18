package com.yourname.radaraddon.client;

import com.jozufozu.flywheel.light.GPULightVolume;
import com.jozufozu.flywheel.light.LightVolume;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.slf4j.Logger;

/**
 * SH-1 (user 11-18 「你没看出来有阴影bug吗」: the walker's legs went dark in patches while it turned on the spot). A part on
 * a VS ship is drawn by Create's contraption shader with VS's matrix (ship render transform x part: the real world), and
 * its light volume - a 3D texture over the part's shipyard cells, GL_LINEAR, GL_MIRRORED_REPEAT - is read at
 * (world position - box.min) / box.size, where box is the world AABB VS makes of the shipyard box (VS 2.3.0-beta.10
 * {@code MixinFlwContraption}: {@code setupModelViewPartial} replaced, {@code lightBox} redirected through
 * {@code transformAabbToWorld}). That is the right cell only while the ship is not turned; turned, a point reads another
 * cell of the box - often one inside the hull, light 0 - and the part is dark in a patch that moves as the ship turns. No
 * axis-aligned box can follow a rotation, so on a ship the volume is made one light all through: the brightest of its
 * cells, block and sky each (what a part standing there is lit by; shipyard light is the ship's own light anyway). Any
 * point the shader reads then gives that light.
 * <p>
 * Flywheel 0.6.11 keeps a volume's data in a protected ByteBuffer (2 bytes a cell: block << 4, sky << 4) and uploads it at
 * the next bind once marked dirty; both are reached by reflection. A failure is logged once and volumes are then left as
 * Flywheel filled them. Render thread (a lighter's constructor, tick and light updates). Top-level class.
 */
public final class FlwLightVolumeFlat {
	private static final Logger LOG = LogUtils.getLogger();
	private static Field data;
	private static Method dirty;
	private static boolean broken;

	private FlwLightVolumeFlat() {}

	/** The volume's whole buffer set to its brightest sampled cell (block and sky each), marked for upload. */
	public static void flatten(GPULightVolume volume) {
		if (broken || volume == null) {
			return;
		}
		try {
			if (dirty == null) {
				Field f = LightVolume.class.getDeclaredField("lightData");
				f.setAccessible(true);
				Method m = LightVolume.class.getDeclaredMethod("markDirty");
				m.setAccessible(true);
				data = f;
				dirty = m;
			}
			ByteBuffer buf = (ByteBuffer) data.get(volume);
			if (buf == null) {
				return;   // deleted
			}
			boolean little = buf.order() == ByteOrder.LITTLE_ENDIAN;
			int[] most = new int[2];
			volume.getVolume().forEachContained((x, y, z) -> {
				short p = volume.getPackedLight(x, y, z);   // the cell's two bytes read as a short in the buffer's order
				int first = little ? p & 0xFF : (p >> 8) & 0xFF, second = little ? (p >> 8) & 0xFF : p & 0xFF;
				most[0] = Math.max(most[0], (first >> 4) & 0xF);
				most[1] = Math.max(most[1], (second >> 4) & 0xF);
			});
			byte block = (byte) (most[0] << 4), sky = (byte) (most[1] << 4);
			for (int i = 0; i + 1 < buf.capacity(); i += 2) {
				buf.put(i, block);
				buf.put(i + 1, sky);
			}
			dirty.invoke(volume);
		} catch (ReflectiveOperationException | RuntimeException x) {
			broken = true;
			LOG.warn("[RadarAddon] parts on ships: cannot even out Flywheel's light volume ({}); a turned ship's parts may show dark patches", x.toString());
		}
	}
}
