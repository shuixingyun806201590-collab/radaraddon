package com.yourname.radaraddon.client;

import com.jozufozu.flywheel.backend.gl.GlTextureUnit;
import com.jozufozu.flywheel.light.GPULightVolume;
import com.jozufozu.flywheel.util.box.ImmutableBox;
import com.mojang.blaze3d.platform.GlStateManager;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * LIMB-1 real-game run (11-16, Flywheel 0.6.11 under Create 0.5.1.j): moving parts whose light box changes size went
 * black, with {@code GL_INVALID_VALUE in glTexSubImage3D(xoffset 0 + width 16 > 8)} every frame. Flywheel's
 * {@link GPULightVolume} allocates its 3D texture once, in its constructor ({@code glTexImage3D}, RG8); a
 * {@code move} to a box it does not contain gives it a new power-of-two box and re-samples the light into a buffer of
 * that size, but the texture is only ever updated with {@code glTexSubImage3D} - once the box outgrows the texture every
 * upload fails and the part keeps the light it had. Create's own moving lighter never changes its box's size (the
 * contraption's every-orientation bounds); ours do (a part's cells in its current pose, the loaded-chunk cut on ships).
 * <p>
 * Around the lighter's own {@code lightVolume.move(...)}: {@link #bind} binds the volume's texture through its own bind
 * (pending light of the old size is uploaded first) and notes the size; {@link #fit} re-allocates the bound texture to
 * the volume's new size with Flywheel's own format when the size changed (the new light is uploaded at the next render
 * as usual); {@link #unbind} (in a finally) unbinds and restores the active texture unit. Render thread (a lighter's
 * tick). Top-level class.
 */
public final class FlwLightVolumeMove {
	private FlwLightVolumeMove() {}

	/** Before the move: {size x, y, z, the active texture unit's GL enum}; the volume's texture is bound. */
	public static int[] bind(GPULightVolume volume) {
		int[] was = {volume.sizeX(), volume.sizeY(), volume.sizeZ(), GlStateManager._getActiveTexture()};
		volume.bind();
		return was;
	}

	/** After the move: the bound texture re-allocated to the volume's size if it changed. */
	public static void fit(GPULightVolume volume, int[] was) {
		int nx = volume.sizeX(), ny = volume.sizeY(), nz = volume.sizeZ();
		if (nx != was[0] || ny != was[1] || nz != was[2]) {
			// as GPULightVolume's constructor: GL_TEXTURE_3D, level 0, RG8, the box's size, no border, RG, unsigned bytes
			GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RG8, nx, ny, nz, 0, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
		}
	}

	/** Always after {@link #bind} (finally): the texture unbound, the texture unit active before made active again. */
	public static void unbind(GPULightVolume volume, int[] was) {
		volume.unbind();
		GlTextureUnit.fromGlEnum(was[3]).makeActive();
	}

	/** The whole move, for a lighter that has nothing else to do around it. */
	public static void move(GPULightVolume volume, ImmutableBox to) {
		int[] was = bind(volume);
		try {
			volume.move(to);
			fit(volume, was);
		} finally {
			unbind(volume, was);
		}
	}
}
