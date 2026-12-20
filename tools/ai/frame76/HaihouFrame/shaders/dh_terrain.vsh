#version 330 compatibility
out vec4 tint;
out vec2 lm;
out vec3 relativePos;
out float upward;
uniform mat4 dhProjection,gbufferModelViewInverse;
void main(){
 vec4 eye=gl_ModelViewMatrix*gl_Vertex;
 gl_Position=dhProjection*eye;
 relativePos=mat3(gbufferModelViewInverse)*eye.xyz;
 upward=(mat3(gbufferModelViewInverse)*(gl_NormalMatrix*gl_Normal)).y;
 tint=gl_Color;
 lm=(gl_TextureMatrix[1]*gl_MultiTexCoord1).xy;
}
