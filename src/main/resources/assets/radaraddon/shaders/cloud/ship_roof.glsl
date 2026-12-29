// World-space one-metre ring. Keep the camera fractional for shipyard precision.
uniform sampler2D ShipRoof;
uniform int HasShipRoof;
uniform vec2 RoofEye;
float shipRoof(vec2 relativeXZ) {
    if (HasShipRoof==0) return -1e6;
    ivec2 cell=ivec2(floor(RoofEye+relativeXZ));
    ivec2 delta=cell-ivec2(floor(RoofEye));
    if (any(lessThan(delta,ivec2(-32))) || any(greaterThanEqual(delta,ivec2(32)))) return -1e6;
    return texelFetch(ShipRoof,cell & ivec2(63),0).r;
}
