#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec4 metadata;
#include "depth.glsl"
uniform sampler2D Fresh, FreshMeta, History, HistoryMeta;
uniform mat4 InverseView, PreviousViewProjection;
uniform mat4 PreviousInverseViewProjection, CurrentViewProjection;
uniform vec2 Resolution, SampleOffset;
uniform vec3 CameraDelta;
uniform float WindDelta;
uniform vec2 BendDelta;
uniform int HistoryValid, Lattice, HistoryFrames;
#include "cloud_wind.glsl"
uniform vec4 ShearDelta;
uniform float EyeAltitude;
vec3 frameWind(float y) {
    vec2 drift = vec2(6.0,1.8)*WindDelta + BendDelta + offsetAtHeight(ShearDelta, EyeAltitude+y);
    return vec3(drift.x,0.0,drift.y);
}

bool previousUV(vec3 point, out vec2 at) {
    vec4 clip = PreviousViewProjection * vec4(point, 1.0);
    if (!(clip.w > 0.0)) return false;
    at = clip.xy / clip.w * 0.5 + 0.5;
    // Leave the outermost pixel centre inside after floating-point roundoff.
    // The gathers still validate every contributing texel against the extent.
    vec2 margin = 0.499 / Resolution;
    return all(greaterThanEqual(at, margin)) && all(lessThanEqual(at, 1.0 - margin));
}
bool usableHistory(vec4 meta) {
    return meta.w >= 0.5 && meta.z >= 0.0 && meta.z < float(HistoryFrames)
            && meta.x > 0.0 && meta.y > 0.0
            && all(lessThan(abs(meta), vec4(1.0e20)));
}
vec3 historyPoint(vec2 at, float distance) {
    vec4 farPoint = PreviousInverseViewProjection * vec4(at * 2.0 - 1.0, 1.0, 1.0);
    vec3 point = normalize(farPoint.xyz / farPoint.w) * distance - CameraDelta;
    return point - frameWind(point.y);
}
bool readHistory(vec2 at, float expected, float clearRange, float surfaceRange, out vec4 value, out vec4 meta) {
    // Validate the same four texels that supply bilinear colour. A nearest
    // metadata lookup must not certify a neighbour's invalid/occluded colour.
    ivec2 extent = textureSize(History, 0);
    vec2 cell = at * vec2(extent) - 0.5, blend = fract(cell);
    ivec2 origin = ivec2(floor(cell));
    vec4 sum = vec4(0.0);
    float total = 0.0, opacity = 0.0, moment = 0.0, age = 0.0, scene = 1.0e20;
    for (int y = 0; y < 2; ++y) for (int x = 0; x < 2; ++x) {
        ivec2 pixel = origin + ivec2(x, y);
        if (any(lessThan(pixel, ivec2(0))) || any(greaterThanEqual(pixel, extent))) continue;
        float w = (x == 0 ? 1.0 - blend.x : blend.x) * (y == 0 ? 1.0 - blend.y : blend.y);
        // Sub-quantization footprint noise must not import a neighbour's age.
        if (w <= 0.00001) continue;
        vec4 sampleMeta = texelFetch(HistoryMeta, pixel, 0);
        // Reject expired/invalid evidence before reading its colour. Certified
        // transparent history still participates in age, range and confidence.
        if (!usableHistory(sampleMeta)) continue;
        // Wind transports the medium, not the wall that clipped its integral.
        // A similar mean cloud distance does not certify a matching endpoint.
        float gap = abs(sampleMeta.y - surfaceRange) / max(1.0, surfaceRange * 0.012);
        if (gap >= 4.0) continue;
        w *= 1.0 - smoothstep(2.0, 4.0, gap);
        vec4 sampleValue = sampleMeta.w == 2.0 ? vec4(0.0) : texelFetch(History, pixel, 0);
        if (!all(lessThan(abs(sampleValue), vec4(1.0e20)))
                || sampleValue.a < 0.0 || sampleValue.a > 1.0) continue;
        if (sampleValue.a > 0.00001) {
            if (sampleMeta.y < sampleMeta.x + 2.0
                    || (expected > 0.0 && abs(sampleMeta.x - expected) > max(35.0, expected * 0.08))) continue;
            float mass = w * sampleValue.a;
            opacity += mass; moment += sampleMeta.x * mass;
        } else if (sampleMeta.y < clearRange - 1.0) {
            // Clear in front of an old occluder cannot certify the longer ray
            // exposed this frame, even when the projection seed is much nearer.
            continue;
        } else {
            // Use one opacity classification for individual taps and the gather.
            // Half-float residue from a nearly-unit weight is still clear history.
            sampleValue = vec4(0.0);
        }
        // Age follows the same footprint as colour. A tiny old neighbour must
        // not expire an otherwise newly measured ray. Expired taps were rejected
        // above; only a new selected measurement resets the resulting age to zero.
        age += w * sampleMeta.z; scene = min(scene, sampleMeta.y);
        sum += sampleValue * w; total += w;
    }
    if (total <= 0.00001) return false;
    value = sum / total;
    bool hasCloud = value.a > 0.00001;
    if (!hasCloud && scene < clearRange - 1.0) return false;
    if (!hasCloud) value = vec4(0.0);
    float confidence = total > 0.99999 ? 1.0 : clamp(total, 0.0, 1.0);
    // Retain the valid footprint weight as confidence. A vanishing valid tap
    // must not be renormalized into a full-strength cloud beside rejected taps.
    // Zero is an explicit absence of a cloud depth, not a cloud on the far plane.
    meta = vec4(hasCloud ? moment / opacity : 0.0, scene, age / total, confidence);
    return true;
}

uniform float WeatherHistoryRetain = 1.0;
void main() {
    vec3 eyeRay = cloudEyeRay(uv);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    float scene = cloudSceneDistance(uv, eyeRay);
    float clearRange = min(REACH, length(ray * scene + CameraDelta + frameWind(ray.y*scene)));
    ivec2 pixel = ivec2(gl_FragCoord.xy), extent = textureSize(Fresh, 0);
    bool selected = all(equal(pixel % ivec2(Lattice), ivec2(SampleOffset)));
    vec2 exactDepth = vec2(0.0);
    vec4 selectedValue = vec4(0.0);
    if (selected) {
        exactDepth = texelFetch(FreshMeta, pixel / Lattice, 0).rg;
        selected = abs(exactDepth.y - scene) < max(1.0, scene * 0.012) * 4.0;
        if (selected) {
            selectedValue = texelFetch(Fresh, pixel / Lattice, 0);
            // This branch already returned the exact measurement after building
            // nine unused neighbours. Clear observations and history loss need
            // no clamp neighbourhood and must never resurrect an old cloud.
            if (HistoryValid == 0 || selectedValue.a < 0.002) {
                cloud = selectedValue;
                metadata = vec4(exactDepth.x, scene, 0.0,
                        all(equal(cloud, vec4(0.0))) ? 2.0 : 1.0);
                return;
            }
        }
    }
    vec2 cell = (vec2(pixel) - SampleOffset) / float(Lattice);
    // Cuts have no reusable history. Interpolate only if every contributing
    // ray saw open sky. Age 32 keeps estimates out of future reprojections.
    if(HistoryValid==0 && scene>=REACH-.5){
        ivec2 b=ivec2(floor(cell)),last=extent-1;
        float y00=texelFetch(FreshMeta,clamp(b,ivec2(0),last),0).y;
        float y10=texelFetch(FreshMeta,clamp(b+ivec2(1,0),ivec2(0),last),0).y;
        float y01=texelFetch(FreshMeta,clamp(b+ivec2(0,1),ivec2(0),last),0).y;
        float y11=texelFetch(FreshMeta,clamp(b+ivec2(1),ivec2(0),last),0).y;
        if(min(min(y00,y10),min(y01,y11))>=REACH-.5){
            cloud=textureLod(Fresh,(cell+.5)/vec2(extent),0.);
            metadata=vec4(scene,scene,32.,all(equal(cloud,vec4(0.)))?2.:1.);
            return;
        }
    }
    // Fast sky reprojection. Accept only a homogeneous footprint of
    // unoccluded sky at the reprojected position. Avoid two 2x2 gathers
    // and the 3x3 reconstruction for every clear interior pixel.
    if(scene>=REACH-.5 && HistoryValid!=0 && WeatherHistoryRetain>.99 && HistoryFrames>4){
        vec2 seed;
        if(previousUV(ray*REACH,seed)){
            vec4 anchor=textureLod(HistoryMeta,seed,0.);
            float r=anchor.w==2.?REACH:anchor.x;
            vec2 prev;
            if(usableHistory(anchor) && anchor.y>=REACH-.5 &&
                    previousUV(ray*r+CameraDelta+frameWind(ray.y*r),prev)){
                // Subpixel projection roundoff must not import the colour or
                // age of a different lattice phase along a thin silhouette.
                // Never promote a spatial estimate, a cut or an occluded texel.
                if (!selected && length((prev - uv) * Resolution) < .035) {
                    vec4 here = texelFetch(HistoryMeta, pixel, 0);
                    if (usableHistory(here) && here.y >= REACH - .5 && here.w == anchor.w
                            && (here.w == 2. || (here.w == 1. && here.x < scene - 2.
                                && abs(here.x - r) < max(25., r * .065)))) {
                        cloud = here.w == 2. ? vec4(0.) : texelFetch(History, pixel, 0);
                        metadata = vec4(here.x, scene, here.z + 1., here.w);
                        return;
                    }
                }
                ivec2 origin=ivec2(floor(prev*Resolution-.5));
                if(all(greaterThanEqual(origin,ivec2(0))) && all(lessThan(origin+1,ivec2(Resolution)))){
                    vec4 m0=texelFetch(HistoryMeta,origin,0);
                    vec4 m1=texelFetch(HistoryMeta,origin+ivec2(1,0),0);
                    vec4 m2=texelFetch(HistoryMeta,origin+ivec2(0,1),0);
                    vec4 m3=texelFetch(HistoryMeta,origin+ivec2(1,1),0);
                    vec4 low=min(min(m0,m1),min(m2,m3)),high=max(max(m0,m1),max(m2,m3));
                    if(low.y>=REACH-.5 && high.z<float(HistoryFrames) && low.z>=0. &&
                           low.w==high.w && low.w==anchor.w &&
                           (low.w==2. || max(abs(high.x-r),abs(low.x-r))<max(25.,r*.065))){
                        vec4 old=low.w==2.?vec4(0.):textureLod(History,prev,0.);
                        if(selected){
                            // A measured sample always wins at silhouette changes.
                            float match=1.-smoothstep(.04,.24,abs(old.a-selectedValue.a));
                            if(abs(exactDepth.x-r)>max(25.,r*.065))match=0.;
                            cloud=mix(selectedValue,old,.37*match);
                            metadata=vec4(exactDepth.x,scene,0.,1.);
                        }else{
                            vec4 nearest=textureLod(HistoryMeta,prev,0.);
                            cloud=old;
                            metadata=vec4(low.w==2.?REACH:nearest.x,scene,nearest.z+1.,low.w);
                        }
                        return;
                    }
                }
            }
        }
    }
    ivec2 origin = ivec2(floor(cell + 0.5));
    vec4 fresh = vec4(0.0), lo = vec4(1.0), hi = vec4(0.0);
    float total = 0.0, moment = 0.0, opacity = 0.0;
    // A small fresh footprint provides a coherent fallback after a cut/stall.
    // It is only a fallback: valid history and selected current traces retain detail.
    // Reject samples behind a different foreground surface, especially the player's aircraft.
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        ivec2 at = clamp(origin + ivec2(x, y), ivec2(0), extent - 1);
        vec2 depth = texelFetch(FreshMeta, at, 0).rg;
        vec4 value = texelFetch(Fresh, at, 0);
        float separation = abs(depth.y - scene) / max(1.0, scene * 0.012);
        if (separation >= 4.0) continue;
        vec2 delta = vec2(origin + ivec2(x, y)) - cell;
        float spatial = exp(-dot(delta, delta) * 2.0);
        float w = spatial * exp(-min(separation, 40.0));
        fresh += value * w; total += w;
        float mass = w * value.a;
        moment += depth.x * mass; opacity += mass;
        if (separation < 4.0) { lo = min(lo, value); hi = max(hi, value); }
    }
    float mean = opacity > 0.00001 ? moment / opacity : scene;
    fresh = total > 0.00001 ? fresh / total : vec4(0.0);
    lo = min(lo, fresh); hi = max(hi, fresh);
    // A selected texel is an actual measurement of this ray, including clear sky.
    // Preserve it even when history is missing or rejected; neighbouring rays are
    // only a reconstruction for all other phases.
    vec4 measured = selected ? selectedValue : fresh;
    float measuredMean = selected ? exactDepth.x : mean;
    cloud = measured;
    // No matching trace is an unresolved pixel, not a measured clear-sky ray.
    // The display compositor must retrace it instead of accepting a fog-shaped hole.
    // Spatial estimates are usable for display, but are not new temporal evidence.
    // Only a measured phase or carried, unexpired history can seed the next frame.
    metadata = vec4(measuredMean, scene, selected ? 0.0 : 32.0,
            selected || total > 0.00001 ? 1.0 : 0.0);
    if (metadata.w >= 0.5 && all(equal(cloud, vec4(0.0)))) metadata.w = 2.0;
    if (HistoryValid == 0 || metadata.w < 0.5 || (selected && measured.a < 0.002)) return;

    // An unselected ray has not been measured. Its neighbours cannot establish
    // either its cloud depth or that it is clear. Prefer actual history for the
    // depth seed, then recheck geometry and age at the resulting projected pixel.
    float surfaceRange = scene >= REACH ? REACH : min(REACH, length(ray * scene + CameraDelta));
    float historyMean = measuredMean;
    if (!selected) {
        vec2 seedUV;
        if (!previousUV(ray * measuredMean + CameraDelta + frameWind(ray.y*measuredMean), seedUV)) return;
        vec4 seedMeta, seedValue;
        if (!readHistory(seedUV, 0.0, clearRange, surfaceRange, seedValue, seedMeta)) return;
        if (seedMeta.x > 0.0) {
            historyMean = dot(historyPoint(seedUV, seedMeta.x), ray);
            if (!(historyMean > 0.0 && historyMean < scene - 2.0)) return;
        } else {
            // Empty history has no cloud position. Use the candidate distance or
            // shared visible range only as a projection plane; it contributes no
            // opacity/depth moment. Keep its real age across empty phases too.
            historyMean = min(measuredMean, min(scene, seedMeta.y));
            if (!(historyMean > 0.0)) return;
        }
    }

    // World-space wind has the opposite sign to the density coordinates' drift.
    // Convert this frame's cloud point to the previous camera's relative space.
    vec3 previousPoint = ray * historyMean + CameraDelta + frameWind(ray.y*historyMean);
    vec2 oldUV;
    if (!previousUV(previousPoint, oldUV)) return;
    float expected = length(previousPoint);
    vec4 oldMeta, old;
    if (!readHistory(oldUV, expected, clearRange, surfaceRange, old, oldMeta)) return;
    bool clearHistory = oldMeta.x <= 0.0;
    if ((!clearHistory && abs(oldMeta.x - expected) > max(35.0, historyMean * 0.08))
            || oldMeta.y < expected + (clearHistory ? -1.0 : 2.0)
            || scene < historyMean + (clearHistory ? -1.0 : 2.0)) return;

    // Verify the old ray-depth really lands at this pixel; stale motion estimates must
    // not drag a cloud across the screen during fast translation or a camera turn.
    vec3 currentPoint = historyPoint(oldUV, clearHistory ? expected : oldMeta.x);
    vec4 currentClip = CurrentViewProjection * vec4(currentPoint, 1.0);
    if (currentClip.w <= 0.0) return;
    vec2 currentUV = currentClip.xy / currentClip.w * 0.5 + 0.5;
    if (length((currentUV - uv) * Resolution) > 1.5) return;
    float currentMean = dot(currentPoint, ray);
    if (currentMean <= 0.0 || currentMean >= scene + (clearHistory ? 1.0 : -2.0)) return;
    // Neighbouring unselected rays cannot cap a measured cloud or revive clear
    // history. A selected ray provides the fresh colour/depth evidence to clamp.
    if (selected) {
        // Lightning and a forward-scattering rim may exceed 1 in the FP16
        // buffer. Clamp the neighbourhood first, only alpha is bounded to one.
        old = clamp(old, max(vec4(0.0), lo - 0.025), max(lo,hi) + 0.025);
    }
    old.a = min(old.a,1.0);
    float retain = (selected ? 0.40 * WeatherHistoryRetain : 1.0) * oldMeta.w;
    if(!selected && total>0.00001){
        // A different lattice neighbour is not motion. Only chase the spatial
        // estimate if the reprojected ray actually moved or the weather changed.
        float drift = length((oldUV - uv) * Resolution);
        float change = max(smoothstep(.08, .85, drift), 1.0 - WeatherHistoryRetain);
        float stale = smoothstep(2., float(HistoryFrames), oldMeta.z);
        retain *= 1. - change * stale * smoothstep(.08, .5, abs(old.a - fresh.a)) * .84;
    }
    cloud = mix(measured, old, retain);
    // Transparent fallback carries no cloud at its scene distance. Lower history
    // confidence fades colour, not the depth of the cloud that still contributes.
    float freshMass = (1.0 - retain) * measured.a, oldMass = retain * old.a;
    float mass = freshMass + oldMass;
    metadata.x = mass > 0.00001
            ? (measuredMean * freshMass + currentMean * oldMass) / mass : measuredMean;
    metadata.z = selected ? 0.0 : oldMeta.z + 1.0;
    // Recompute after history mixing: a spatial clear estimate can acquire a
    // real historical cloud, and clear history can remove the spatial estimate.
    metadata.w = all(equal(cloud, vec4(0.0))) ? 2.0 : 1.0;
}


