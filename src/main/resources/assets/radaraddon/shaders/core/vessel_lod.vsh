#version 150
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 FxViewport;
uniform vec4 Conditions; // daylight, rain, seconds, max distance
uniform vec4 Motion; // 1 normal / 2 fog, speed, hull flags, haze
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
        tint=vec4(mix(base,Haze,haze),1.);
    }else{
        int bits=int(Motion.z),kind=bits&7,heading=(bits>>3)&3;
        int role=tag<160?-1:(tag-160)%16;
        bool nozzle=tag<160 && tag%8==4;
        bool fixedWing=kind==1,rotor=kind==2,boat=kind==3,armor=kind==4;
        bool pair=role==0 || role==1 || (role>=3 && role<=6);
        bool usable=role<0 ? (!nozzle || fixedWing) :
            (tag-160)/16==heading && (
                (fixedWing && (role<=2 || role==14)) ||
                (rotor && (role==3 || role==4 || role==7 || role==8)) ||
                (boat && (role==5 || role==6 || role==7 || role==13)) ||
                (armor && role>=9 && role<=12));
        if(!usable || (pair && (bits&64)!=0)){
            gl_Position=vec4(2.,2.,2.,1.);
            tint=vec4(0.);
            return;
        }
        float t=Conditions.z,night=1.-smoothstep(.35,.76,Conditions.x);
        float bad=max(night,max(smoothstep(.02,.35,Conditions.y),Motion.x-1.));
        float intensity=clamp(.26+.73*(1.-Conditions.x)+Conditions.y*.25,0.,1.);
        float strength=role<0?float((tag-32)/8)/15.:1.;
        float size=1.;
        vec3 rgb=Color.rgb;
        vec3 f=normalize(heading%2==0?-ModelViewMat[2].xyz:ModelViewMat[0].xyz);
        if(heading>=2)f=-f;
        float facing=dot(f,normalize(-eye.xyz));
        if(role==2)strength*=1.-smoothstep(.045,.11,mod(t,1.15));
        if(nozzle || role==14)strength*=smoothstep(.4,32.,Motion.y)*(.91+.09*sin(t*18.));
        if(rotor && role>=0){
            size=.72;
            if(role==7){
                rgb=vec3(1.,.06,.03);
                strength*=1.-smoothstep(.08,.39,abs(mod(t,1.9)-.45));
            }
            if(role==8)strength*=.45*smoothstep(.05,.85,facing);
        }
        if(armor && role>=0){
            float dim=(bits&32)!=0?.23:1.;
            size=role<11?.84:.53;
            strength*=role<11 ? bad*dim*smoothstep(.15,.86,facing)
                              : .42*dim*smoothstep(.0,.7,-facing);
        }
        int corner=gl_VertexID%4;
        if(role==13){
            // Camera-facing beam, opened toward the water. Fade both sides and both ends.
            float u=corner==1||corner==2?1.:0.,side=corner>=2?1.:-1.;
            vec3 right=normalize(cross(f,UpEye)+vec3(.00001));
            vec3 axis=normalize(f+right*.30*sin(t*.52)-UpEye*.18);
            vec3 width=cross(axis,eye.xyz);
            width=length(width)<.001?right:normalize(width);
            eye.xyz+=axis*(u*32.)+width*side*mix(.16,3.1,u);
            clip=ProjMat*eye;
            axial=clip.w;
            disc=vec2(u,side);
            glow=2;
            tint=vec4(rgb,.23*bad*(1.-haze));
        }else{
            disc=vec2(corner==1||corner==2?1.:-1.,corner>=2?1.:-1.);
            float px=size*clamp(.35*FxViewport.y*ProjMat[1][1]/max(axial,1.),2.1,9.);
            clip.xy+=disc*px*clip.w*2./FxViewport;
            float z=max(1.,axial-.92);
            clip.z=clip.w*(ProjMat[3][2]/z-ProjMat[2][2]);
            if(!armor || role<0)rgb/=max(.18,max(rgb.r,max(rgb.g,rgb.b)));
            tint=vec4(mix(rgb,Haze,haze*.52),strength*intensity);
        }
    }
    clip.z=min(clip.z, 0.999996 * clip.w);
    gl_Position=clip;
}
