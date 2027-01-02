package com.yourname.radaraddon.client;

import com.jozufozu.flywheel.light.GPULightVolume;
import com.jozufozu.flywheel.light.LightVolume;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import org.slf4j.Logger;

/** Ship-space shader coordinates require a uniform sample from the exterior world. */
public final class FlwLightVolumeFlat {
	private static final Logger LOG = LogUtils.getLogger();
	private static Field data;
	private static Method dirty;
	private static boolean broken;

	private FlwLightVolumeFlat() {}

	/** The volume's whole buffer set to its brightest sampled cell (block and sky each), marked for upload. */
	public static void fill(GPULightVolume volume, int blockLight, int skyLight) {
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
			byte block = (byte) (blockLight << 4), sky = (byte) (skyLight << 4);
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
