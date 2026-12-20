#version 330 compatibility
out vec4 tint;
out vec2 uv,lm;
uniform mat4 dhProjection;
void main(){
 gl_Position=dhProjection*gl_ModelViewMatrix*gl_Vertex;
 tint=gl_Color;
 uv=(gl_TextureMatrix[0]*gl_MultiTexCoord0).xy;
 lm=(gl_TextureMatrix[1]*gl_MultiTexCoord1).xy;
}
