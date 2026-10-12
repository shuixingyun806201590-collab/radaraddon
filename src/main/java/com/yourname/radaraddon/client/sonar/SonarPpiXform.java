package com.yourname.radaraddon.client.sonar;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;

import java.lang.reflect.Method;

/** 声纳船坐标变换。必须独立顶层类，禁止 {@code SonarPpiHulls$Xform}。 */
public final class SonarPpiXform {
	private final Object matrix;
	private final Object in;
	private final Object out;
	private final Method transform;
	private final Method set;
	private final Method gx, gy, gz;

	private SonarPpiXform(Object matrix, Object in, Object out, Method transform, Method set,
			Method gx, Method gy, Method gz) {
		this.matrix = matrix;
		this.in = in;
		this.out = out;
		this.transform = transform;
		this.set = set;
		this.gx = gx;
		this.gy = gy;
		this.gz = gz;
	}

	static SonarPpiXform bind(Object ship) {
		try {
			Object tr = VS2ReflectionHelper.resolveShipTransform(ship);
			if (tr == null) return null;
			Object matrix = tr.getClass().getMethod("getShipToWorld").invoke(tr);
			Class<?> v3 = Class.forName("org.joml.Vector3d");
			Class<?> v3c = Class.forName("org.joml.Vector3dc");
			Object in = v3.getConstructor().newInstance();
			Object out = v3.getConstructor().newInstance();
			Method set = v3.getMethod("set", double.class, double.class, double.class);
			Method transform;
			try {
				transform = matrix.getClass().getMethod("transformPosition", v3c, v3);
			} catch (NoSuchMethodException e) {
				transform = matrix.getClass().getMethod("transform", v3, v3);
			}
			return new SonarPpiXform(matrix, in, out, transform, set,
					v3.getMethod("x"), v3.getMethod("y"), v3.getMethod("z"));
		} catch (Exception e) {
			return null;
		}
	}

	boolean apply(double sx, double sy, double sz, double[] xyz) {
		try {
			set.invoke(in, sx, sy, sz);
			transform.invoke(matrix, in, out);
			xyz[0] = ((Number) gx.invoke(out)).doubleValue();
			xyz[1] = ((Number) gy.invoke(out)).doubleValue();
			xyz[2] = ((Number) gz.invoke(out)).doubleValue();
			return Double.isFinite(xyz[0]) && Double.isFinite(xyz[2]);
		} catch (Exception e) {
			return false;
		}
	}
}
