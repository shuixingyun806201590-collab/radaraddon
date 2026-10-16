#version 150
uniform sampler2D Sampler0;
in vec4 temperature;
in vec2 texCoord;
in float waterSide;
out vec4 fragColor;
void main() {
    if (texture(Sampler0, texCoord).a < 0.1) discard;
    // Hull below the sea surface: IR does not see through water. Marker alpha 0.375 = "water here", no heat.
    if (waterSide < 0.0) { fragColor = vec4(0.0, 0.0, 0.0, 0.375); return; }
    fragColor = temperature;
}
