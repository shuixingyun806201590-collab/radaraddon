// XZ texture drift relative to the broad front. The same weights drive
// CloudShear's weather-column witness and the previous frame reprojection.
uniform vec4 LayerDrift;
vec2 offsetAtHeight(vec4 offsets, float y) {
    return offsets.xy * (1.0 - smoothstep(250.0, 1600.0, y))
         + offsets.zw * smoothstep(680.0, 3190.0, y);
}
vec2 layerOffset(float worldY) { return offsetAtHeight(LayerDrift, worldY); }
