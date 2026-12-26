package com.yourname.radaraddon.fleet.client;

import java.util.ArrayList;
import java.util.List;

/** Mask fit for the infantry wardrobe. The exported hat bone contains unlabelled cuboids
 * (six faces each). Classify complete pieces in neck-local pixels before LOD drops faces.
 * Keep the original lists intact so masked and unmasked soldiers can share a model. */
final class SamMaskedHelmet {
    private SamMaskedHelmet() {}

    static List<float[]> fit(List<float[]> faces) {
        if (faces.size() % 6 != 0) return faces;
        var fitted = new ArrayList<float[]>(faces.size());
        for (int i = 0; i < faces.size(); i += 6) {
            float left = Float.MAX_VALUE, bottom = Float.MAX_VALUE, front = Float.MAX_VALUE;
            float right = -Float.MAX_VALUE, top = -Float.MAX_VALUE;
            for (int j = i; j < i + 6; j++) {
                float[] face = faces.get(j);
                for (int k = 0; k < 32; k += 8) {
                    float x = face[k] * 16, y = face[k + 1] * 16 - 24;
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    bottom = Math.min(bottom, y);
                    top = Math.max(top, y);
                    front = Math.min(front, face[k + 2] * 16);
                }
            }
            float width = right - left;
            boolean side = left > 3.7f || right < -3.7f;
            // Stowed visor, outer lens and optional centre clip. Retain the raised twin NVG tubes.
            if (front < -5.8f && bottom > 6 && (width > 6 || (width < 1 && left < 0 && right > 0))) continue;
            // Stow the three-piece microphone and remove the hanging chin straps under the seal.
            if ((top < 3.1f && front < -4.5f) || (side && bottom < 1 && width < 1)) continue;

            // The hood ends at 4.10 px. Trim only the inside edge of the ear pad and cup.
            boolean pad = side && bottom < 4 && Math.min(Math.abs(left), Math.abs(right)) < 4.1f;
            // Raise only low camouflage tabs to the brim, leaving the brow seal unobstructed.
            boolean lift = front < -5.6f && bottom > 5 && bottom < 5.9f;
            boolean jumper = bottom < 0 && top > 10 && width > 9;
            for (int j = i; j < i + 6; j++) {
                float[] q = faces.get(j);
                if (jumper) q = crop(q, 1, (24 + 6.42f) / 16); // Old para straps are painted on the helmet cube.
                else if (pad) q = crop(q, 0, 4.105f / 16);
                else if (lift) {
                    q = q.clone();
                    for (int k = 1; k < 32; k += 8) q[k] += .27f / 16;
                }
                fitted.add(q);
            }
        }
        return fitted;
    }

    // Keep the original texel density. Both exporters order each quad TL, TR, BR, BL.
    private static float[] crop(float[] face, int axis, float limit) {
        float[] q = face.clone();
        for (int k = 0; k < 32; k += 8) {
            float old = Math.abs(face[k + axis]);
            if (old >= limit) continue;
            int other = axis == 0 ? k ^ 8 : 24 - k;
            float span = Math.abs(face[other + axis]) - old;
            if (span > 0) {
                int uv = 3 + axis;
                q[k + uv] += (face[other + uv] - face[k + uv]) * (limit - old) / span;
            }
            q[k + axis] = Math.copySign(limit, face[k + axis]);
        }
        return q;
    }
}
