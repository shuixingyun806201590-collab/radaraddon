#version 150
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 AirPose;
uniform vec4 AirAz[49];
uniform vec4 AirGeom[25];
uniform vec4 AirColour[25];
uniform vec4 AirAzColour[49];
uniform int AirHaze;
out vec4 vertexColor;
void main() {
    int az=int(Position.x), row=int(Position.y);
    vec4 g=AirGeom[row];
    vec3 p=vec3(AirAz[az].x*g.x*g.z,g.y,AirAz[az].y*g.x*g.z);
    gl_Position=ProjMat*ModelViewMat*(AirPose*vec4(p,1.0));
    vertexColor=(AirHaze!=0 ? vec4(AirAzColour[az].rgb,AirColour[row].a) : AirColour[row])*Color;
}
