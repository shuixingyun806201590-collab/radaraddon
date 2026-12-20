out vec4 tint;
out vec2 lm;
out vec3 relativePos;
out float upward, sunFace;
uniform vec3 sunPosition;
uniform mat4 dhProjection,gbufferModelViewInverse;
void main(){
 vec4 eye=gl_ModelViewMatrix*gl_Vertex;
 gl_Position=dhProjection*eye;
 relativePos=mat3(gbufferModelViewInverse)*eye.xyz;
 upward=(mat3(gbufferModelViewInverse)*(gl_NormalMatrix*gl_Normal)).y;
 sunFace=max(0.,dot(gl_NormalMatrix*gl_Normal,sunPosition/max(length(sunPosition),.001)));
 tint=gl_Color;
 lm=(gl_TextureMatrix[1]*gl_MultiTexCoord1).xy;
}
