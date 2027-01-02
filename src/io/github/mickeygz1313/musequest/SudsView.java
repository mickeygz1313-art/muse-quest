package io.github.mickeygz1313.musequest;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

/**
 * 1.2 Beta6 Suds mode easter egg, restored after the Beta4 removal
 * (the freeze turned out to be the call timer, fixed in Beta5).
 * Shows Suds' profile picture -- the brown bull terrier looking
 * nose-up at the user -- in a glass disc in the panel corner.
 *
 * Animation is deliberately cheap and single-chain: ONE
 * ObjectAnimator bobbing translationY, started/stopped with
 * visibility, never re-posted. Mic level only nudges scale.
 * No handler loops, nothing that can stack.
 */
public class SudsView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG
            | Paint.FILTER_BITMAP_FLAG);
    private final Bitmap photo;
    private final ObjectAnimator bob;
    private float level = 0f;
    private boolean inCall = false;
    private boolean muted = false;

    public SudsView(Context ctx) {
        super(ctx);
        setContentDescription("Suds");
        byte[] raw = Base64.decode(SudsPhoto.BASE64, Base64.DEFAULT);
        photo = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        float amp = 5f * getResources().getDisplayMetrics().density;
        bob = ObjectAnimator.ofFloat(this, "translationY", 0f, -amp);
        bob.setDuration(1600);
        bob.setRepeatMode(ValueAnimator.REVERSE);
        bob.setRepeatCount(ValueAnimator.INFINITE);
        bob.setInterpolator(new AccelerateDecelerateInterpolator());
    }

    public void setLevel(float l) {
        float next = level * 0.65f
                + Math.min(1f, Math.max(0f, l)) * 0.35f;
        if (Math.abs(next - level) < 0.01f) return;
        level = next;
        float s = 1f + level * 0.06f;
        setScaleX(s);
        setScaleY(s);
    }

    public void setCallState(boolean call, boolean mute) {
        if (call == inCall && mute == muted) return;
        inCall = call;
        muted = mute;
        invalidate();
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE) {
            if (!bob.isStarted()) bob.start();
        } else {
            bob.cancel();
            setTranslationY(0f);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        bob.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float cx = w * 0.5f, cy = h * 0.5f;
        float s = Math.min(w, h);
        float r = s * 0.46f;

        // soft glass disc behind him
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb(90, 0x16, 0x2E, 0x57));
        c.drawCircle(cx, cy, r, p);

        if (photo != null) {
            Path clip = new Path();
            clip.addCircle(cx, cy, r * 0.94f, Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            RectF dst = new RectF(cx - r * 0.94f, cy - r * 0.94f,
                    cx + r * 0.94f, cy + r * 0.94f);
            c.drawBitmap(photo, null, dst, p);
            c.restoreToCount(save);
        }

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, s * 0.015f));
        p.setColor(Color.argb(140, 0xB9, 0xD6, 0xFF));
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);

        if (inCall && muted) {
            p.setColor(Color.rgb(0xE5, 0x48, 0x4D));
            c.drawCircle(w * 0.84f, h * 0.16f, s * 0.07f, p);
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, s * 0.02f));
            float d = s * 0.035f;
            c.drawLine(w * 0.84f - d, h * 0.16f - d,
                    w * 0.84f + d, h * 0.16f + d, p);
            c.drawLine(w * 0.84f + d, h * 0.16f - d,
                    w * 0.84f - d, h * 0.16f + d, p);
            p.setStyle(Paint.Style.FILL);
        }
    }
}
