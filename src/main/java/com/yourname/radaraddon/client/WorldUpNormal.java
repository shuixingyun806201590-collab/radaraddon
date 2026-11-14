package com.yourname.radaraddon.client;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Vertex normal for unlit world marks drawn through a shader pack's lit entity program.
 * The pack computes {@code normalMatrix(modelView) * normal} and compares it with the sun, the world up
 * axis and the shadow map. A constant (0,1,0) is the camera's up axis whenever the camera rotation is
 * baked into the positions (model-view left at identity), so brightness and tint follow the view pitch.
 * This returns the attribute which the program resolves to world up for the current matrices.
 */
final class WorldUpNormal {
    private WorldUpNormal() {}

    /**
     * @param inverseViewRotation the frame's inverse camera rotation (RenderSystem.getInverseViewRotationMatrix)
     * @param modelView           the model-view matrix the batch will be drawn with
     */
    static Vector3f forShader(Matrix3f inverseViewRotation, Matrix4f modelView, Vector3f dest) {
        // World up in view space: viewRotation * Y = transpose(inverseViewRotation) * Y.
        float x = inverseViewRotation.m01(), y = inverseViewRotation.m11(), z = inverseViewRotation.m21();
        // The program applies transpose(inverse(mat3(modelView))); its inverse is transpose(mat3(modelView)).
        float nx = modelView.m00() * x + modelView.m01() * y + modelView.m02() * z;
        float ny = modelView.m10() * x + modelView.m11() * y + modelView.m12() * z;
        float nz = modelView.m20() * x + modelView.m21() * y + modelView.m22() * z;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        // No level frame has set a view rotation yet (zero matrix), or a degenerate model-view.
        if (!(length > 1.0e-4f) || Float.isInfinite(length)) return dest.set(0f, 1f, 0f);
        return dest.set(nx / length, ny / length, nz / length);
    }
}
