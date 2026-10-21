package com.yourname.radaraddon.thermal;

/**
 * A block entity whose look comes from its block-entity renderer (no baked block model), so the thermal surface pass
 * never sees it. It registers in {@link ThermalEmitters} on the client and the thermal pass re-draws its renderer as heat.
 */
public interface ThermalEmitter {
    /** Display temperature 0..255 (same scale as ThermalMaterials); 0 = cold, not drawn. */
    int thermalHeat();
}
