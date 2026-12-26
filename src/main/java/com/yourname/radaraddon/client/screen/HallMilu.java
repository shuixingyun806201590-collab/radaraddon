package com.yourname.radaraddon.client.screen;

/** Only a line still being typed drives the speaking animation. */
final class HallMilu {
    private String message="";
    private long start,end;
    private static final int PERIOD=44;

    String type(String line,long now) {
        if(!message.equals(line)) {
            message=line;
            start=now;
            end=now+(long)PERIOD*message.codePointCount(0,message.length());
        }
        if(now>=end) return message;
        int n=(int)(Math.max(0,now-start)/PERIOD)+1;
        return message.substring(0,message.offsetByCodePoints(0,n));
    }
    boolean speaking(long now) { return now<end; }
}
