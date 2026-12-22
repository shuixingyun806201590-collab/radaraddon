package com.yourname.radaraddon.ai.ground.guards;

public final class GuardReviewCheck {
    public static void main(String[] args) {
        var review=new GroundGuardReview();
        for (int i=0;i<16;i++) assert !review.failed("A",i,true,110);
        assert review.failed("A",16,true,110);
        assert review.skip("A",17) && !review.skip("B",17);
        for (int i=20;i<36;i++) assert !review.failed("B",i,true,110);
        assert review.failed("B",36,true,110);
        assert review.skip("A",95) && review.skip("B",95);
        assert !review.skip("A",96) && review.skip("B",96);
        assert !review.failed("C",100,true,110);
        for (int i=101;i<290;i++) assert !review.failed("C",i,false,110);
        assert review.failed("C",290,false,110);
        assert GroundGuardReview.upgrade(2,0,62500,1);
        assert !GroundGuardReview.upgrade(0,2,1,62500);
        assert !GroundGuardReview.upgrade(2,2,81,100);
        assert GroundGuardReview.upgrade(2,2,36,100);
        System.out.println("GuardReviewCheck OK");
    }
}
