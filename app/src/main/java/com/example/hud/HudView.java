package com.example.hud;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * HUD prikaz u stilu HUDWAY.
 *
 * Put se racuna kontinualno: krivina je opisana uglom (stepeni, + je desno),
 * duzinom (metri) i rastojanjem do pocetka (metri; negativno = vec smo u krivini).
 * Strelica na vrhu je zarotirana za ugao krivine, a njena duzina pokazuje duzinu krivine.
 */
public class HudView extends View {

    private static final String[] COMPASS =
            {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    // geometrija puta (metri)
    private static final int N = 60;
    private static final float S_MAX = 260f;
    private static final float Z0 = 4f;
    private static final float CAM_H = 3f;
    private static final float HALF_W = 3.5f;
    private static final float ROUTE_W = 0.6f;

    // krivina duza od ovoga crta se strelicom maksimalne duzine
    private static final float ARROW_FULL_LEN_M = 400f;

    private final Paint roadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringFg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bigText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path path = new Path();
    private final RectF oval = new RectF();

    // osa puta u ravni tla (x = desno, y = napred) i pravac u svakoj tacki
    private final float[] cxm = new float[N + 1];
    private final float[] cym = new float[N + 1];
    private final float[] cosP = new float[N + 1];
    private final float[] sinP = new float[N + 1];

    // ivice puta i rute na ekranu (A = leva, B = desna)
    private final float[] roadAx = new float[N + 1];
    private final float[] roadAy = new float[N + 1];
    private final float[] roadBx = new float[N + 1];
    private final float[] roadBy = new float[N + 1];
    private final float[] routeAx = new float[N + 1];
    private final float[] routeAy = new float[N + 1];
    private final float[] routeBx = new float[N + 1];
    private final float[] routeBy = new float[N + 1];

    private boolean mirrored = false;
    private boolean hasFix = false;
    private float speedKmh = 0f;
    private float bearing = 0f;

    private boolean hasCurve = false;
    private float curveAngle = 0f;   // stepeni, + desno, - levo
    private float curveLen = 0f;     // metri
    private float curveDist = 0f;    // metri do pocetka; <0 = u krivini

    public HudView(Context context) {
        super(context);

        roadPaint.setColor(Color.rgb(42, 42, 42));
        roadPaint.setStyle(Paint.Style.FILL);

        edgePaint.setColor(Color.WHITE);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeJoin(Paint.Join.ROUND);

        routePaint.setColor(Color.rgb(0, 255, 120));
        routePaint.setStyle(Paint.Style.FILL);

        chevronPaint.setColor(Color.rgb(210, 210, 210));
        chevronPaint.setStyle(Paint.Style.FILL);

        arrowPaint.setColor(Color.WHITE);
        arrowPaint.setStyle(Paint.Style.FILL);

        ringBg.setColor(Color.rgb(70, 70, 70));
        ringBg.setStyle(Paint.Style.STROKE);
        ringBg.setStrokeCap(Paint.Cap.ROUND);

        ringFg.setColor(Color.WHITE);
        ringFg.setStyle(Paint.Style.STROKE);
        ringFg.setStrokeCap(Paint.Cap.ROUND);

        bigText.setColor(Color.WHITE);
        bigText.setTextAlign(Paint.Align.CENTER);
        bigText.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        smallText.setColor(Color.rgb(160, 160, 160));
        smallText.setTextAlign(Paint.Align.CENTER);
        smallText.setTypeface(Typeface.SANS_SERIF);

        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                mirrored = !mirrored;
                invalidate();
            }
        });
    }

    // ---- podaci koje Activity prosledjuje ----

    public void setSpeed(float kmh, boolean fix) {
        this.speedKmh = kmh;
        this.hasFix = fix;
        invalidate();
    }

    public void setBearing(float degrees) {
        this.bearing = degrees;
        invalidate();
    }

    /**
     * @param angleDeg  ugao krivine u stepenima (+ desno, - levo)
     * @param lengthM   duzina krivine u metrima
     * @param distanceM rastojanje do pocetka krivine u metrima (negativno = vec u krivini)
     */
    public void setCurve(float angleDeg, float lengthM, float distanceM) {
        this.curveAngle = angleDeg;
        this.curveLen = lengthM;
        this.curveDist = distanceM;
        this.hasCurve = true;
        invalidate();
    }

    // ---- crtanje ----

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        canvas.drawColor(Color.BLACK);

        if (mirrored) {
            canvas.scale(-1f, 1f, w / 2f, h / 2f);
        }

        float unit = Math.min(w, h);
        boolean landscape = w > h;

        // dno: brzina (prsten levo) i udaljenost (desno)
        float r = unit * 0.17f;
        float ringCx = w * 0.05f + r + unit * 0.02f;
        float ringCy = h - r - h * 0.05f;

        // vrh: kompas, a ispod njega strelica krivine
        float compassY = h * 0.06f;
        float arrowMaxLen = unit * 0.26f;
        float arrowCy = compassY + h * 0.015f + arrowMaxLen / 2f + unit * 0.01f;

        // put: od ispod strelice do iznad trake sa brzinom
        // (u lezecem polozaju put je uzak i ne dodiruje prsten, pa ide nize)
        float horizon = arrowCy + arrowMaxLen / 2f + h * 0.02f;
        float roadBottom = landscape ? h * 0.9f : (ringCy - r) - h * 0.02f;

        drawRoad(canvas, w, unit, horizon, roadBottom);
        drawChevron(canvas, w * 0.5f, roadBottom - unit * 0.1f, unit * 0.045f);
        drawCurveArrow(canvas, w * 0.5f, arrowCy, arrowMaxLen, unit);

        // pravac, sitan, pri vrhu
        smallText.setTextSize(unit * 0.045f);
        String head = hasFix ? compass(bearing) + "  " + Math.round(bearing) + "\u00B0"
                : "GPS...";
        canvas.drawText(head, w * 0.5f, compassY, smallText);

        drawSpeedRing(canvas, ringCx, ringCy, r);

        // udaljenost do krivine, dole desno
        if (hasCurve) {
            bigText.setTextAlign(Paint.Align.RIGHT);
            bigText.setTextSize(r * 0.8f);
            canvas.drawText(formatDistance(Math.max(0f, curveDist)), w * 0.95f,
                    ringCy + r * 0.28f, bigText);
            bigText.setTextAlign(Paint.Align.CENTER);
        }
    }

    /** Racuna osu puta kao kontinualnu liniju ciji se pravac postepeno menja kroz krivinu. */
    private void computeCenterline() {
        float len = Math.max(curveLen, 1f);
        float theta = hasCurve ? (float) Math.toRadians(curveAngle) : 0f;
        float d0 = curveDist;
        float p0 = clamp(-d0, 0f, len);
        float ds = S_MAX / N;
        float x = 0f;
        float y = 0f;

        for (int i = 0; i <= N; i++) {
            float s = i * ds;
            float p = clamp(s - d0, 0f, len);
            float phi = theta * (p - p0) / len;
            cxm[i] = x;
            cym[i] = y;
            cosP[i] = (float) Math.cos(phi);
            sinP[i] = (float) Math.sin(phi);

            float pm = clamp(s + ds / 2f - d0, 0f, len);
            float phim = theta * (pm - p0) / len;
            x += (float) Math.sin(phim) * ds;
            y += (float) Math.cos(phim) * ds;
        }
    }

    private void projectBand(float half, float[] ax, float[] ay, float[] bx, float[] by,
                             float w, float hy, float f, float fx) {
        for (int i = 0; i <= N; i++) {
            float xl = cxm[i] - half * cosP[i];
            float yl = cym[i] + half * sinP[i];
            float xr = cxm[i] + half * cosP[i];
            float yr = cym[i] - half * sinP[i];

            float zl = Math.max(0f, yl);
            float zr = Math.max(0f, yr);

            ax[i] = w / 2f + xl * fx / (zl + Z0);
            ay[i] = hy + f * CAM_H / (zl + Z0);
            bx[i] = w / 2f + xr * fx / (zr + Z0);
            by[i] = hy + f * CAM_H / (zr + Z0);
        }
    }

    private void fillBand(Canvas canvas, float[] ax, float[] ay, float[] bx, float[] by,
                          Paint paint) {
        path.reset();
        path.moveTo(ax[0], ay[0]);
        for (int i = 1; i <= N; i++) {
            path.lineTo(ax[i], ay[i]);
        }
        for (int i = N; i >= 0; i--) {
            path.lineTo(bx[i], by[i]);
        }
        path.close();
        canvas.drawPath(path, paint);
    }

    private void strokeLine(Canvas canvas, float[] px, float[] py, Paint paint) {
        path.reset();
        path.moveTo(px[0], py[0]);
        for (int i = 1; i <= N; i++) {
            path.lineTo(px[i], py[i]);
        }
        canvas.drawPath(path, paint);
    }

    private void drawRoad(Canvas canvas, int w, float unit, float hy, float roadBottom) {
        float f = (roadBottom - hy) * Z0 / CAM_H;
        float fx = Math.min(f * 0.35f, w * 0.25f);

        computeCenterline();
        projectBand(HALF_W, roadAx, roadAy, roadBx, roadBy, w, hy, f, fx);
        projectBand(ROUTE_W, routeAx, routeAy, routeBx, routeBy, w, hy, f, fx);

        fillBand(canvas, roadAx, roadAy, roadBx, roadBy, roadPaint);
        fillBand(canvas, routeAx, routeAy, routeBx, routeBy, routePaint);

        edgePaint.setStrokeWidth(Math.max(2f, unit * 0.008f));
        strokeLine(canvas, roadAx, roadAy, edgePaint);
        strokeLine(canvas, roadBx, roadBy, edgePaint);
    }

    private void drawChevron(Canvas canvas, float cx, float cy, float s) {
        path.reset();
        path.moveTo(cx, cy - 1.2f * s);
        path.lineTo(cx + s, cy + s);
        path.lineTo(cx, cy + 0.5f * s);
        path.lineTo(cx - s, cy + s);
        path.close();
        canvas.drawPath(path, chevronPaint);
    }

    /** Strelica: ugao = ugao krivine, duzina = duzina krivine. */
    private void drawCurveArrow(Canvas canvas, float cx, float cy, float maxLen, float unit) {
        float minLen = maxLen * 0.4f;
        float len = minLen + (maxLen - minLen) * clamp(curveLen / ARROW_FULL_LEN_M, 0f, 1f);
        float angle = hasCurve ? clamp(curveAngle, -180f, 180f) : 0f;

        float hl = Math.min(len * 0.5f, unit * 0.07f);   // duzina glave
        float hw = unit * 0.05f;                         // pola sirine glave
        float sw = unit * 0.016f;                        // pola sirine tela
        float top = -len / 2f;
        float bot = len / 2f;

        path.reset();
        path.moveTo(0, top);
        path.lineTo(hw, top + hl);
        path.lineTo(sw, top + hl);
        path.lineTo(sw, bot);
        path.lineTo(-sw, bot);
        path.lineTo(-sw, top + hl);
        path.lineTo(-hw, top + hl);
        path.close();

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(angle);
        canvas.drawPath(path, arrowPaint);
        canvas.restore();
    }

    private void drawSpeedRing(Canvas canvas, float cx, float cy, float r) {
        float stroke = r * 0.14f;
        ringBg.setStrokeWidth(stroke);
        ringFg.setStrokeWidth(stroke);

        float rr = r - stroke;
        oval.set(cx - rr, cy - rr, cx + rr, cy + rr);
        canvas.drawArc(oval, 135f, 270f, false, ringBg);

        float frac = hasFix ? Math.min(speedKmh / 180f, 1f) : 0f;
        if (frac > 0.01f) {
            canvas.drawArc(oval, 135f, 270f * frac, false, ringFg);
        }

        bigText.setTextSize(r * 0.95f);
        String speedStr = hasFix ? String.valueOf(Math.round(speedKmh)) : "--";
        canvas.drawText(speedStr, cx, cy + r * 0.25f, bigText);

        smallText.setTextSize(r * 0.3f);
        canvas.drawText("km/h", cx, cy + r * 0.62f, smallText);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String formatDistance(float meters) {
        if (meters >= 1000f) {
            return String.format(java.util.Locale.US, "%.1f km", meters / 1000f);
        }
        if (meters >= 100f) {
            return (Math.round(meters / 10f) * 10) + " m";
        }
        return Math.round(meters) + " m";
    }

    private static String compass(float deg) {
        int idx = Math.round(((deg % 360f) + 360f) % 360f / 45f) % 8;
        return COMPASS[idx];
    }
}
