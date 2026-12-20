// Moisture at a moving front condenses into a broken shelf, then a continuous
// precipitation source. The middle of a saturated column cannot be eroded
// below the march threshold. This is local precipitation, not a thunder cue.
float frontalCloud(vec3 p, vec4 w, float rain, bool detail) {
    float base=180.0+w.w*140.0;
    if (rain<.002 || p.y<=base-75.0 || p.y>=base+675.0) return 0.0;
    vec2 uv=(p.xz+layerOffset(p.y))/24000.0+StratusPhase;
    vec4 roll=textureLod(Shape,vec3(uv.x*2.0,p.y/3900.0,uv.y*3.0),0.0);
    float moisture=smoothstep(.055,.73,rain);
    float fringe=normalizedShape(roll);
    float ridge=smoothstep(.805,.956,fringe);
    float floorY=base+12.0+65.0*roll.g+48.0*(1.0-ridge);
    // Lower a scalloped leading shelf, then curl its lip into broken scud.
    float wall=smoothstep(.32,.96,w.z)*smoothstep(.15,.55,rain);
    float phase=6.2831853*(2.*uv.x+3.*uv.y+WeatherEvolution*18.)+roll.r*5.;
    if(wall>0.)floorY-=wall*(56.+29.*sin(phase)+19.*roll.a);
    float h=(p.y-floorY)/(118.0+moisture*133.0+ridge*(130.0+150.0*roll.b));
    if(h<=0.0 || h>=1.0)return 0.0;
    float curl=0.0;
    if(detail && (h<.26 || h>.64)) {
        vec2 fine=(p.xz+layerOffset(p.y))/900.0+DetailPhase;
        curl=.20*(1.0-smoothstep(5700.0,8200.0,length(p-Camera)))*(textureLod(Shape,vec3(fine.x,p.y/970.0,fine.y),0.0).g-.55);
    }
    // Let the outer scud fray continuously all the way to the boundary.
    float envelope=smoothstep(0.0,.21,h+curl)*(1.0-smoothstep(.54,1.0,h+curl))
                  *smoothstep(0.0,.10,h)*(1.0-smoothstep(.87,1.0,h));
    // A translucent, scalloped source for drizzle. At the visual rain
    // threshold it is only a few percent opaque along the vertical.
    float mist=.006*smoothstep(.002,.017,rain)*(1.0-smoothstep(.16,.31,rain));
    float core=.058*smoothstep(.16,.74,rain)+mist*(.78+.55*ridge);
    float edge=moisture*smoothstep(.80,.97,fringe+.036*moisture);
    float lip=wall*ridge*smoothstep(.0,.14,h)*(1.-smoothstep(.24,.57,h));
    return envelope*(core+.24*edge)+.25*lip;
}
