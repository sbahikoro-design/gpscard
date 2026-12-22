package com.bsinaly.bsiptv;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** Vignette toujours au format 16:9. */
public class RatioFrame extends FrameLayout {
    public RatioFrame(Context c, AttributeSet a) { super(c, a); }

    @Override
    protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(width * 9f / 16f), MeasureSpec.EXACTLY));
    }
}
