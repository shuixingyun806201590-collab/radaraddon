#version 150
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 FxViewport;
uniform vec4 Conditions; // daylight, rain, seconds, max distance
uniform vec4 Motion; // coverage, speed, nav bits, haze
uniform vec3 SunEye;
uniform vec3 UpEye;
uniform vec3 Haze;
out vec4 tint;
out float axial;
out vec2 disc;
flat out int glow;

void main(){
    vec4 eye = ModelViewMat * vec4(Position,1.0);
    vec4 clip = ProjMat * eye;
    axial=clip.w;
    float haze=Motion.w;
    int tag=int(Color.a*255.0+.5);
    glow=tag>=32?1:0;
    disc=vec2(0.);
    if(glow==0){
        int side=tag%6;
        vec3 n=normalize(ModelViewMat[side/2].xyz)*((side%2)==0?-1.:1.);
        float sky=.69+.19*dot(n,UpEye);
        float sun=.34*max(0.,dot(n,SunEye))*(1.-.7*Conditions.y);
        float ao=1.-float(tag/6)*.075;
        vec3 base=Color.rgb*(sky+sun)*ao*mix(.21,1.,Conditions.x);
        tint=vec4(mix(base,Haze,haze),Motion.x);
    }else{
        int kind=tag%8;
        float strength=float((tag-32)/8)/15.;
        if(kind>0 && kind<4 && (int(Motion.z)&(1<<(kind-1)))==0) strength=0.;
        float t=Conditions.z;
        if(kind==3) strength*=1.-smoothstep(.045,.11,mod(t,1.15));
        if(kind==4) strength*=smoothstep(.4,32.,Motion.y)*(.91+.09*sin(t*18.));
        float intensity=clamp(.26+.73*(1.-Conditions.x)+Conditions.y*.25,0.,1.);
        int corner=gl_VertexID%4;
        disc=vec2(corner==1||corner==2?1.:-1.,corner>=2?1.:-1.);
        float px=clamp(.35*FxViewport.y*ProjMat[1][1]/max(axial,1.),2.1,9.);
        clip.xy+=disc*px*clip.w*2./FxViewport;
        // A lamp is recorded at block centre. Bias only its depth to clear its own surface.
        float z=max(1.,axial-.92);
        clip.z=clip.w*(ProjMat[3][2]/z-ProjMat[2][2]);
        vec3 rgb=Color.rgb/max(.18,max(Color.r,max(Color.g,Color.b)));
        tint=vec4(mix(rgb,Haze,haze*.52),Motion.x*strength*intensity);
    }
    clip.z=min(clip.w,clip.z);
    gl_Position=clip;
}
