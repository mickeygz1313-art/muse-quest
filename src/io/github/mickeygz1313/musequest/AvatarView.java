package io.github.mickeygz1313.musequest;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Avatar actual de Musse VIVO: frames reales de la animación idle del
 * avatar web (pestañeo, desplazamiento de mirada, giro de cabeza, pelo),
 * con alpha suave y desvanecido inferior/lateral para que no se vea
 * recortado por la ventana: elemento centrado con margen en el cristal.
 * Encima: respiración de torso, balanceo y pulso con el nivel de micro.
 * Modo 3D provisional: pseudo-3D por capas (sombra, halo, copia de pelo
 * desplazada con parallax y leve perspectiva). No es un modelo 3D real;
 * es la fase de pruebas que pidió Z con botón 2D/3D.
 */
public class AvatarView extends View {

    public static final int STATE_OFF = 0;
    public static final int STATE_IDLE = 1;
    public static final int STATE_WAKE_WAIT = 2;
    public static final int STATE_DICTATING = 3;
    public static final int STATE_SENDING = 4;

    private int state = STATE_IDLE;
    private float level = 0f;
    private long flashAt = 0;
    private boolean mode3d = true;
    private float shiftUp = 0f;      // 0..1, subtítulos: se desplaza arriba
    private float shiftTarget = 0f;
    private final Bitmap avatar;
    // Hoja de frames del idle real del avatar web (pestañeo, mirada, cabeza)
    private static final int FRAME = 384, COLS = 8, FRAMES = 60, FPS = 12;
    private final Rect srcRect = new Rect();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    public AvatarView(Context ctx) {
        super(ctx);
        avatar = BitmapFactory.decodeResource(getResources(), R.drawable.avatar_idle_sheet);
        setContentDescription("Your Muse avatar");
    }

    public void setState(int s) { if (state != s) { state = s; invalidate(); } }
    public void setLevel(float l) { level = level * 0.7f + Math.min(1f, Math.max(0f, l)) * 0.3f; }
    public void flash() { flashAt = SystemClock.uptimeMillis(); invalidate(); }
    public void setMode3d(boolean on) { mode3d = on; invalidate(); }
    public boolean isMode3d() { return mode3d; }
    public void setShiftUp(boolean up) { shiftTarget = up ? 1f : 0f; }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        long now = SystemClock.uptimeMillis();
        float t = now / 1000f;
        shiftUp += (shiftTarget - shiftUp) * 0.08f;

        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h) * 0.78f;
        float breathe = 1f + 0.012f * (float) Math.sin(t * 1.5f);
        float talkPulse = (state == STATE_DICTATING) ? 1f + level * 0.05f : 1f;
        float s = size * breathe * talkPulse;
        float cx = w * 0.50f + (float) Math.sin(t * 0.35f) * w * 0.02f;
        float cy = h * 0.50f
                + (float) Math.sin(t * 1.3f) * h * 0.012f;
        float tilt = mode3d ? (float) Math.sin(t * 0.5f) * 2.2f : (float) Math.sin(t * 0.5f) * 0.8f;

        // Halo suave detrás, sin marco ni rectángulo visible
        float energy = state == STATE_OFF ? 0.35f
                : state == STATE_DICTATING ? 0.9f + level * 0.6f
                : state == STATE_SENDING ? 1.1f
                : state == STATE_WAKE_WAIT ? 0.7f + 0.15f * (float) Math.sin(t * 2.4f)
                : 0.75f + 0.1f * (float) Math.sin(t * 1.8f);
        int haloA = (int) Math.min(38, 18 * energy); // v3.2 transparencia total: halo mínimo, sin velo
        paint.setShader(new RadialGradient(cx, cy, s * 0.55f,
                new int[]{Color.argb(haloA, 45, 212, 191),
                        Color.argb(haloA / 3, 14, 116, 144),
                        Color.argb(0, 15, 118, 110)},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, s * 0.55f, paint);
        paint.setShader(null);

        // Destello wake word
        long flashAge = now - flashAt;
        if (flashAt > 0 && flashAge < 900) {
            float p = flashAge / 900f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4f * (1f - p) + 1f);
            paint.setColor(Color.argb((int) (220 * (1f - p)), 255, 170, 190));
            c.drawCircle(cx, cy, s * (0.45f + p * 0.5f), paint);
            paint.setStyle(Paint.Style.FILL);
        }


        // v3.4: sin disco ni contorno (imagen aprobada): solo sombra suave bajo ella
        float discW = s * 0.80f, discH = s * 0.16f;
        float discCy = cy + s * 0.52f;
        paint.setShader(new RadialGradient(cx, discCy, discW/2f,
                new int[]{Color.argb(110,0,0,0), Color.argb(0,0,0,0)},
                new float[]{0f,1f}, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        c.drawOval(new RectF(cx-discW/2f, discCy-discH/2f, cx+discW/2f, discCy+discH/2f), paint);
        paint.setShader(null);

        if (avatar == null) {
            // V5 clean presence mark when no personal avatar sheet is
            // bundled. This keeps the stage intentional instead of blank
            // and gives listening/speaking state a visible pulse.
            int core = state == STATE_OFF ? Color.rgb(0x64, 0x74, 0x8B)
                    : state == STATE_SENDING ? Color.rgb(0xFB, 0xBF, 0x24)
                    : Color.rgb(0x22, 0xC5, 0x8D);
            float pulse = 1f + (state == STATE_DICTATING ? level * 0.10f
                    : 0.025f * (float) Math.sin(t * 2.2f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, s * 0.012f));
            paint.setColor(Color.argb(70, Color.red(core), Color.green(core), Color.blue(core)));
            c.drawCircle(cx, cy, s * 0.34f * pulse, paint);
            paint.setColor(Color.argb(120, Color.red(core), Color.green(core), Color.blue(core)));
            c.drawCircle(cx, cy, s * 0.25f * pulse, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(cx - s * 0.05f, cy - s * 0.06f, s * 0.22f,
                    new int[]{Color.argb(255, 0xEC, 0xFD, 0xF5), core,
                            Color.rgb(0x0F, 0x76, 0x6E)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, s * 0.17f * pulse, paint);
            paint.setShader(null);
            paint.setColor(Color.argb(235, 0x0B, 0x0E, 0x14));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            paint.setTextSize(s * 0.13f);
            c.drawText("S", cx, cy + s * 0.045f, paint);
            postInvalidateDelayed(83); // Beta5: ~12fps (sheet FPS), not every vsync
            return;
        }

        RectF dst = new RectF(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
        int idx = (int) (t * FPS) % (2 * FRAMES - 2);
        if (idx >= FRAMES) idx = 2 * FRAMES - 2 - idx;
        srcRect.set((idx % COLS) * FRAME, (idx / COLS) * FRAME,
                (idx % COLS + 1) * FRAME, (idx / COLS + 1) * FRAME);
        int alpha = state == STATE_OFF ? 170 : 255;

        if (mode3d) {
            // Capa sombra: silueta oscura desplazada (profundidad)
            paint.setAlpha(90);
            paint.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    Color.rgb(20, 8, 12), android.graphics.PorterDuff.Mode.SRC_IN));
            RectF shadow = new RectF(dst);
            shadow.offset(s * 0.035f, s * 0.05f);
            drawTilted(c, shadow, tilt);
            paint.setColorFilter(null);
            // Capa pelo/parallax: copia ligeramente mayor y desplazada,
            // alpha bajo, da volumen al pelo con transparencia retrato
            paint.setAlpha(70);
            float px = (float) Math.sin(t * 0.5f) * s * 0.02f;
            RectF hair = new RectF(dst);
            hair.inset(-s * 0.03f, -s * 0.03f);
            hair.offset(-px, s * 0.012f);
            drawTilted(c, hair, tilt * 1.4f);
        }
        paint.setAlpha(alpha);
        drawTilted(c, dst, tilt);
        paint.setAlpha(255);



        postInvalidateDelayed(83); // Beta5: ~12fps (sheet FPS), not every vsync
    }

    private void drawTilted(Canvas c, RectF dst, float tiltDeg) {
        int save = c.save();
        Matrix m = new Matrix();
        // Leve perspectiva pseudo-3D: sesgo horizontal según balanceo
        if (mode3d) m.setSkew((float) Math.sin(SystemClock.uptimeMillis() / 2000f) * 0.03f, 0f,
                dst.centerX(), dst.centerY());
        c.concat(m);
        c.rotate(tiltDeg, dst.centerX(), dst.centerY());
        c.drawBitmap(avatar, srcRect, dst, paint);
        c.restoreToCount(save);
    }
}
