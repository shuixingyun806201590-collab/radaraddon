#version 150
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 SceneZ;
uniform float Light;
out vec4 tint;
out float axial;
void main(){
    vec4 clip=ProjMat*ModelViewMat*vec4(Position,1.);
    axial=clip.w;
    // Keep the extended frustum but compare in the depth space of the ordinary scene.
    clip.z=min(SceneZ.y-SceneZ.x*clip.w, 0.999996 * clip.w);
    gl_Position=clip;
    tint=vec4(Color.rgb*Light,Color.a);
}
