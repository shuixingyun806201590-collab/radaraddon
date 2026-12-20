package com.yourname.radaraddon.dhground.client.cloud;

public final class ViewHistoryChecks {
    static void expect(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        var view=new ViewHistory();
        expect(view.changed(1,1,0,1920,1080,0,70,0,179,0,1));
        expect(!view.changed(1,1,0,1920,1080,1,70,0,-179,0,1.002f));
        expect(view.changed(1,1,0,1920,1080,1,70,0,-89,0,1));
        expect(view.changed(1,1,0,1920,1080,1,70,0,-89,-89,1));
        expect(view.changed(1,1,0,1920,1080,1,70,0,-89,-89,3));
        expect(view.changed(1,1,0,1280,720,1,70,0,-89,-89,3));
        expect(view.changed(1,1,0,1280,720,-99,70,0,-89,-89,3));
        expect(view.changed(1,2,0,1280,720,-99,70,0,-89,-89,3));
        expect(view.changed(1,2,1,1280,720,-99,70,0,-89,-89,3));
        expect(view.changed(2,2,1,1280,720,-99,70,0,-89,-89,3));
        expect(!view.changed(2,2,1,1280,720,-99,70,0,-89,-89,3));
        System.out.println("11 camera transitions passed");
    }
}
