#version 330 compatibility
/* DRAWBUFFERS:5 */
in vec2 uv;
uniform sampler2D colortex0,colortex3;
void main(){
#if defined SR_ENABLE && SR_ENABLE == 1
 gl_FragData[0]=texture(colortex3,uv);
#else
 gl_FragData[0]=texture(colortex0,uv);
#endif
}
