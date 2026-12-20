#version 330 compatibility
out vec4 tint;
out vec2 uv,lm;
attribute vec4 mc_Entity;
uniform mat4 gbufferModelViewInverse;
out vec3 relativePos;
flat out int fluid;
void main(){
 relativePos=mat3(gbufferModelViewInverse)*(gl_ModelViewMatrix*gl_Vertex).xyz;
 fluid=int(mc_Entity.x==10001.);
 gl_Position=ftransform();
 tint=gl_Color;
 uv=(gl_TextureMatrix[0]*gl_MultiTexCoord0).xy;
 lm=(gl_TextureMatrix[1]*gl_MultiTexCoord1).xy;
}
