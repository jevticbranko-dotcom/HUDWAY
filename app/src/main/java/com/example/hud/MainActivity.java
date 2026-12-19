package com.example.hud;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

public class MainActivity extends Activity implements LocationListener {

    // Dok nema prave navigacije, krivine se simuliraju. Brzina i pravac su stvarni (GPS).
    // Postavite na false da iskljucite demo.
    private static final boolean DEMO_CURVES_ON = true;

    // {ugao u stepenima (+ desno, - levo), duzina krivine u metrima, rastojanje do nje u metrima}
    // Razmak izmedju krivina je veci od dometa prikaza puta, pa je prelaz neprimetan.
    private static final float[][] DEMO_CURVES = {
            {-35f, 180f, 400f},
            {60f, 90f, 320f},
            {20f, 320f, 350f},
            {-90f, 40f, 300f},
            {-15f, 400f, 400f}
    };
    private static final float DEMO_SPEED_MS = 25f;   // 90 km/h
    private static final int TICK_MS = 100;

    private static final int REQ_LOCATION = 1;

    private HudView hud;
    private LocationManager locationManager;
    private final Handler handler = new Handler();

    private int demoIndex = 0;
    private float demoDist = DEMO_CURVES[0][2];

    private final Runnable demoTick = new Runnable() {
        @Override
        public void run() {
            demoDist -= DEMO_SPEED_MS * TICK_MS / 1000f;
            float[] c = DEMO_CURVES[demoIndex];
            if (demoDist <= -c[1]) {
                demoIndex = (demoIndex + 1) % DEMO_CURVES.length;
                c = DEMO_CURVES[demoIndex];
                demoDist = c[2];
            }
            hud.setCurve(c[0], c[1], demoDist);
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 1f;
        getWindow().setAttributes(lp);

        hud = new HudView(this);
        setContentView(hud);

        // dugi dodir na ekran otvara upravljanje mapama
        hud.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startActivity(new Intent(MainActivity.this, MapManagerActivity.class));
                return true;
            }
        });
        if (savedInstanceState == null) {
            Toast.makeText(this, "Dugi dodir na ekran otvara mape", Toast.LENGTH_LONG).show();
        }

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        enterImmersive();
        startLocation();
        if (DEMO_CURVES_ON) {
            handler.post(demoTick);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(demoTick);
        try {
            locationManager.removeUpdates(this);
        } catch (SecurityException ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enterImmersive();
        }
    }

    private void enterImmersive() {
        if (Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private void startLocation() {
        // Na Androidu 6+ dozvola se trazi u toku rada; na Androidu 4 se daje pri instalaciji.
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
            return;
        }
        try {
            locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 1000, 0, this);
        } catch (SecurityException ignored) {
        } catch (IllegalArgumentException ignored) {
            // uredjaj nema GPS provajdera
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startLocation();
        }
    }

    // ---- LocationListener ----

    @Override
    public void onLocationChanged(Location loc) {
        float kmh = loc.hasSpeed() ? loc.getSpeed() * 3.6f : 0f;
        hud.setSpeed(kmh, true);
        // pravac je pouzdan tek kada se vozilo krece
        if (loc.hasBearing() && kmh > 3f) {
            hud.setBearing(loc.getBearing());
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
        hud.setSpeed(0f, false);
    }
}
