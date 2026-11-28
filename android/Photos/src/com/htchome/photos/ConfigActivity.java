package com.htchome.photos;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Choose the album, flip speed and order for one widget. */
public class ConfigActivity extends Activity implements AdapterView.OnItemClickListener {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private RadioGroup intervals;
    private CheckBox shuffle;
    private List<Photos.Album> albums = new ArrayList<>();

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int pos, long rowId) {
        String bucket = pos == 0 ? "" : albums.get(pos - 1).id;
        String name = pos == 0 ? "" : albums.get(pos - 1).name.trim();
        save(bucket, name);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED, result());
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }
        if (Photos.canRead(this)) {
            build();
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        build();
    }

    private Intent result() {
        return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView label(String text, int sp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(8));

        if (!Photos.canRead(this)) {
            TextView t = label("Photo access is needed to show your pictures. Allow it in Settings > Apps > "
                    + getString(R.string.app_name) + " > Permissions, then tap the widget again.", 15);
            root.addView(t);
            setContentView(root);
            return;
        }

        root.addView(label("Change photo every", 15));
        intervals = new RadioGroup(this);
        intervals.setOrientation(RadioGroup.HORIZONTAL);
        int current = Prefs.interval(this, widgetId);
        for (int s : Prefs.INTERVALS) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(s);
            rb.setText(s < 60 ? s + " s" : (s / 60) + " min");
            rb.setPadding(0, 0, dp(14), 0);
            intervals.addView(rb);
            if (s == current) rb.setChecked(true);
        }
        root.addView(intervals);

        shuffle = new CheckBox(this);
        shuffle.setText("Shuffle photos");
        shuffle.setChecked(Prefs.shuffle(this, widgetId));
        root.addView(shuffle);

        root.addView(label("Show photos from (tap to choose)", 15));

        final List<Photos.Album> albums = Photos.albums(this);
        final List<String> names = new ArrayList<>();
        // Folders are listed with their sub-folders indented under them; a folder includes
        // the photos in all its sub-folders. The current choice is ticked.
        String chosen = Prefs.bucket(this, widgetId);
        names.add((chosen.isEmpty() ? "✓ " : "") + "All photos  (" + Photos.total(this) + ")");
        for (Photos.Album a : albums) {
            names.add((a.id.equals(chosen) ? "✓ " : "") + a.name + "  (" + a.count + ")");
        }

        ListView list = new ListView(this);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, names));
        this.albums = albums;
        list.setOnItemClickListener(this);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView hint = label("Tip: long-press the widget and choose Settings to change these later.", 13);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(hint);

        setContentView(root);
    }

    private void save(String bucket, String name) {
        int seconds = 10;
        View checked = intervals.findViewById(intervals.getCheckedRadioButtonId());
        if (checked != null && checked.getTag() instanceof Integer) seconds = (Integer) checked.getTag();
        Prefs.save(this, widgetId, bucket, name, seconds, shuffle.isChecked());
        Widgets.update(this, AppWidgetManager.getInstance(this), widgetId);
        setResult(RESULT_OK, result());
        finish();
    }
}
