package io.github.mickeygz1313.musequest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * 1.2 Beta1 Suds mode easter egg: a little bull terrier drawn with
 * plain shapes (no photo/AI art) sitting in the panel corner.
 * Bobs gently, ears perk and head tilts with mic level while the
 * user talks; a red dot shows when muted in a call.
 */
public class SudsView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float level = 0f;
    private boolean inCall = false;
    private boolean muted = false;

    public SudsView(Context ctx) {
        super(ctx);
        setContentDescription("Suds");
    }

    public void setLevel(float l) {
        level = level * 0.65f + Math.min(1f, Math.max(0f, l)) * 0.35f;
        invalidate();
    }

    public void setCallState(boolean call, boolean mute) {
        inCall = call;
        muted = mute;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float t = SystemClock.uptimeMillis() / 1000f;
        float bob = (float) Math.sin(t * 2.2f) * h * 0.015f
                - level * h * 0.05f;
        float tilt = (float) Math.sin(t * 0.9f) * 3f + level * 6f;
        float cx = w * 0.5f, cy = h * 0.56f + bob;
        float s = Math.min(w, h);

        // soft glass disc behind him
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb(90, 0x16, 0x2E, 0x57));
        c.drawCircle(cx, h * 0.52f, s * 0.46f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, s * 0.015f));
        p.setColor(Color.argb(120, 0xB9, 0xD6, 0xFF));
        c.drawCircle(cx, h * 0.52f, s * 0.46f, p);
        p.setStyle(Paint.Style.FILL);

        int save = c.save();
        c.rotate(tilt, cx, cy);

        int brown = Color.rgb(0x8A, 0x5A, 0x33);
        int darkBrown = Color.rgb(0x5E, 0x3B, 0x1F);
        int cream = Color.rgb(0xF3, 0xE6, 0xD3);

        // ears (pointy, perk with level)
        float perk = level * s * 0.05f;
        p.setColor(darkBrown);
        Path earL = new Path();
        earL.moveTo(cx - s * 0.26f, cy - s * 0.18f);
        earL.lineTo(cx - s * 0.30f, cy - s * 0.46f - perk);
        earL.lineTo(cx - s * 0.08f, cy - s * 0.30f);
        earL.close();
        c.drawPath(earL, p);
        Path earR = new Path();
        earR.moveTo(cx + s * 0.26f, cy - s * 0.18f);
        earR.lineTo(cx + s * 0.30f, cy - s * 0.46f - perk);
        earR.lineTo(cx + s * 0.08f, cy - s * 0.30f);
        earR.close();
        c.drawPath(earR, p);
        // inner ears
        p.setColor(Color.rgb(0xD9, 0x9A, 0x8A));
        c.drawCircle(cx - s * 0.20f, cy - s * 0.30f - perk * 0.5f, s * 0.045f, p);
        c.drawCircle(cx + s * 0.20f, cy - s * 0.30f - perk * 0.5f, s * 0.045f, p);

        // egg-shaped bull terrier head
        p.setColor(brown);
        RectF head = new RectF(cx - s * 0.30f, cy - s * 0.34f,
                cx + s * 0.30f, cy + s * 0.34f);
        c.drawOval(head, p);
        // cream muzzle blaze
        p.setColor(cream);
        RectF muzzle = new RectF(cx - s * 0.17f, cy - s * 0.02f,
                cx + s * 0.17f, cy + s * 0.34f);
        c.drawOval(muzzle, p);
        RectF blaze = new RectF(cx - s * 0.07f, cy - s * 0.34f,
                cx + s * 0.07f, cy + s * 0.10f);
        c.drawOval(blaze, p);

        // eyes (blink every ~3.4s)
        boolean blink = (t % 3.4f) > 3.25f;
        p.setColor(Color.rgb(0x1A, 0x12, 0x0A));
        float eyeY = cy - s * 0.10f;
        if (blink) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, s * 0.02f));
            c.drawLine(cx - s * 0.19f, eyeY, cx - s * 0.11f, eyeY, p);
            c.drawLine(cx + s * 0.11f, eyeY, cx + s * 0.19f, eyeY, p);
            p.setStyle(Paint.Style.FILL);
        } else {
            c.drawCircle(cx - s * 0.15f, eyeY, s * 0.035f, p);
            c.drawCircle(cx + s * 0.15f, eyeY, s * 0.035f, p);
            p.setColor(Color.WHITE);
            c.drawCircle(cx - s * 0.14f, eyeY - s * 0.012f, s * 0.012f, p);
            c.drawCircle(cx + s * 0.16f, eyeY - s * 0.012f, s * 0.012f, p);
        }

        // nose + mouth (opens a little with level)
        p.setColor(Color.rgb(0x24, 0x18, 0x12));
        RectF nose = new RectF(cx - s * 0.075f, cy + s * 0.13f,
                cx + s * 0.075f, cy + s * 0.23f);
        c.drawOval(nose, p);
        float open = level * s * 0.06f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, s * 0.018f));
        p.setColor(darkBrown);
        RectF mouth = new RectF(cx - s * 0.10f, cy + s * 0.20f,
                cx + s * 0.10f, cy + s * 0.30f + open);
        c.drawArc(mouth, 20, 140, false, p);
        p.setStyle(Paint.Style.FILL);

        // collar tag
        p.setColor(Color.rgb(0x1E, 0x3A, 0x8A));
        RectF collar = new RectF(cx - s * 0.20f, cy + s * 0.30f,
                cx + s * 0.20f, cy + s * 0.40f);
        c.drawArc(collar, 0, 180, false, p);

        c.restoreToCount(save);

        if (inCall && muted) {
            p.setColor(Color.rgb(0xE5, 0x48, 0x4D));
            c.drawCircle(w * 0.84f, h * 0.16f, s * 0.07f, p);
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, s * 0.02f));
            float r = s * 0.035f;
            c.drawLine(w * 0.84f - r, h * 0.16f - r, w * 0.84f + r, h * 0.16f + r, p);
            c.drawLine(w * 0.84f + r, h * 0.16f - r, w * 0.84f - r, h * 0.16f + r, p);
            p.setStyle(Paint.Style.FILL);
        }
        postInvalidateOnAnimation();
    }
}
