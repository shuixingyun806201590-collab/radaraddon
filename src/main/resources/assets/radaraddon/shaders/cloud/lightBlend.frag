#version 330 core
in vec2 uv;
out vec4 colour;
uniform sampler2D Layer;
void main(){colour=texture(Layer,uv);}
