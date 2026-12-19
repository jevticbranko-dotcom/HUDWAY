package com.example.hud;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Ekran "Mape": preuzimanje i brisanje mapa po zemljama. */
public class MapManagerActivity extends Activity implements MapDownloader.Listener {

    private TextView header;
    private CountryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Mape");
        // ekran ostaje upaljen dok traje preuzimanje
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        header = new TextView(this);
        header.setTextSize(14);
        header.setTextColor(Color.rgb(200, 200, 200));
        header.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ListView list = new ListView(this);
        adapter = new CountryAdapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        MapDownloader.get().addListener(this);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        MapDownloader.get().removeListener(this);
    }

    @Override
    public void onDownloadsChanged() {
        refresh();
    }

    private void refresh() {
        header.setText("Preuzete mape rade bez interneta. Preuzimajte preko Wi-Fi mreže "
                + "i ne gasite aplikaciju dok traje preuzimanje."
                + "\nZauzeto: " + MapStore.formatSize(MapStore.totalInstalled(this))
                + "   Slobodno: " + MapStore.formatSize(MapStore.freeSpace(this)));
        adapter.notifyDataSetChanged();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void confirmDelete(final MapCatalog.Country k) {
        long size = MapStore.installedSize(this, k);
        new AlertDialog.Builder(this)
                .setTitle("Obriši mapu")
                .setMessage("Obrisati mapu za " + k.name + " ("
                        + MapStore.formatSize(size) + ")?")
                .setPositiveButton("Obriši", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        MapStore.delete(MapManagerActivity.this, k);
                        refresh();
                    }
                })
                .setNegativeButton("Otkaži", null)
                .show();
    }

    private static final class Holder {
        TextView name;
        Button button;
        TextView status;
        TextView error;
        ProgressBar bar;
    }

    private final class CountryAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return MapCatalog.COUNTRIES.length;
        }

        @Override
        public Object getItem(int position) {
            return MapCatalog.COUNTRIES[position];
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            View row = convertView;
            if (row == null) {
                row = buildRow();
                h = (Holder) row.getTag();
            } else {
                h = (Holder) row.getTag();
            }

            final MapCatalog.Country k = MapCatalog.COUNTRIES[position];
            MapDownloader.State st = MapDownloader.get().state(k);
            h.name.setText(k.name);

            if (st.running) {
                long done = st.done;
                long total = st.total;
                h.bar.setVisibility(View.VISIBLE);
                if (total > 0) {
                    int permille = (int) Math.min(1000L, done * 1000L / total);
                    h.bar.setIndeterminate(false);
                    h.bar.setMax(1000);
                    h.bar.setProgress(permille);
                    h.status.setText("Preuzimanje: " + MapStore.formatSize(done) + " / "
                            + MapStore.formatSize(total) + " (" + (permille / 10) + "%)");
                } else {
                    h.bar.setIndeterminate(true);
                    h.status.setText("Preuzimanje: " + MapStore.formatSize(done));
                }
                h.error.setVisibility(View.GONE);
                h.button.setText("Otkaži");
                h.button.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        MapDownloader.get().cancel(k);
                    }
                });
            } else {
                h.bar.setVisibility(View.GONE);
                if (MapStore.isInstalled(MapManagerActivity.this, k)) {
                    h.status.setText("Preuzeto \u2022 "
                            + MapStore.formatSize(MapStore.installedSize(MapManagerActivity.this, k)));
                    h.button.setText("Obriši");
                    h.button.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirmDelete(k);
                        }
                    });
                } else {
                    long partial = MapStore.partialSize(MapManagerActivity.this, k);
                    if (partial > 0) {
                        h.status.setText("Delimično preuzeto (" + MapStore.formatSize(partial) + ")");
                        h.button.setText("Nastavi");
                    } else {
                        h.status.setText("Nije preuzeto");
                        h.button.setText("Preuzmi");
                    }
                    h.button.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            MapDownloader.get().start(MapManagerActivity.this, k);
                        }
                    });
                }

                String err = st.error;
                if (err != null) {
                    h.error.setText("Greška: " + err);
                    h.error.setVisibility(View.VISIBLE);
                } else {
                    h.error.setVisibility(View.GONE);
                }
            }
            return row;
        }

        private View buildRow() {
            Holder h = new Holder();

            LinearLayout row = new LinearLayout(MapManagerActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));

            LinearLayout top = new LinearLayout(MapManagerActivity.this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            h.name = new TextView(MapManagerActivity.this);
            h.name.setTextSize(18);
            h.name.setTextColor(Color.WHITE);
            top.addView(h.name, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            h.button = new Button(MapManagerActivity.this);
            h.button.setMinWidth(dp(110));
            top.addView(h.button, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            row.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            h.status = new TextView(MapManagerActivity.this);
            h.status.setTextSize(13);
            h.status.setTextColor(Color.rgb(158, 158, 158));
            row.addView(h.status, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            h.bar = new ProgressBar(MapManagerActivity.this, null,
                    android.R.attr.progressBarStyleHorizontal);
            row.addView(h.bar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            h.error = new TextView(MapManagerActivity.this);
            h.error.setTextSize(12);
            h.error.setTextColor(Color.rgb(255, 107, 107));
            row.addView(h.error, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            row.setTag(h);
            return row;
        }
    }
}
