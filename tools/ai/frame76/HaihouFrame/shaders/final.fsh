#version 330 compatibility
in vec2 uv;
uniform sampler2D colortex5;
void main(){gl_FragData[0]=texture(colortex5,uv);}
