// Server-authored, bounded weather impulses. Coordinates are camera-relative in XZ, world height in Y.
uniform int ImpulseCount;
uniform vec4 ImpulseCenterAge[8];
uniform vec2 ImpulseRadiusStrength[8];
vec2 impulseAt(vec3 point) {
    vec2 result=vec2(1.0,0.0);
    for(int i=0;i<ImpulseCount;++i){
        vec4 event=ImpulseCenterAge[i];vec2 shape=ImpulseRadiusStrength[i];
        float age=event.w,radius=shape.x;
        if(age<0.0 || age>=90.0)continue;
        vec3 delta=point-event.xyz;float d2=dot(delta,delta);
        if(d2>(radius+500.0)*(radius+500.0))continue;
        float d=sqrt(d2),fade=1.0-smoothstep(55.0,90.0,age);
        float growth=1.0-exp(-age*.5),front=min(age*340.0,radius),width=80.0+front*.04;
        float shell=(d-front)/width;
        float ring=exp(-shell*shell)*exp(-max(0.0,age-radius/340.0)*.4);
        float clearing=(1.0-smoothstep(radius*.6,radius,d))*growth;
        result.x+=shape.y*fade*(-.7*clearing+.4*ring);
        result.y+=shape.y*4.0*exp(-age*2.5)/(1.0+d2/3000000.0)*(1.0-smoothstep(radius,radius+500.0,d));
    }
    return clamp(result,vec2(.08,0.0),vec2(1.8,2.0));
}
