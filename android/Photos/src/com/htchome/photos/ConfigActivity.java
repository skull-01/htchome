package com.htchome.photos;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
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

/** Choose the album, flip speed, order and (Photos widget) animation for one widget. */
public class ConfigActivity extends Activity
        implements AdapterView.OnItemClickListener, RadioGroup.OnCheckedChangeListener {
    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private RadioGroup intervals;
    private RadioGroup styles;
    private CheckBox shuffle;
    private ListView list;
    private List<Photos.Album> albums = new ArrayList<>();

    /** True while this screen is in front: the slideshow waits (FrameWidget's timer). */
    private static volatile boolean inFront;

    static boolean isInFront() {
        return inFront;
    }

    @Override
    protected void onResume() {
        super.onResume();
        inFront = true;
    }

    @Override
    protected void onPause() {
        inFront = false;
        super.onPause();
    }

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int pos, long rowId) {
        int row = pos - list.getHeaderViewsCount();   // 0 = All photos, then the albums
        if (row < 0 || row > albums.size()) return;
        String bucket = row == 0 ? "" : albums.get(row - 1).id;
        String name = row == 0 ? "" : albums.get(row - 1).name.trim();
        save(bucket, name);
    }

    /**
     * A new animation applies at once (and is kept even if you leave with Back). Only the
     * photo already showing is redrawn: no reload or reshuffle, and nothing starts for a widget
     * that is still being set up.
     */
    @Override
    public void onCheckedChanged(RadioGroup group, int checkedId) {
        if (group != styles) return;
        View b = group.findViewById(checkedId);
        if (b == null || !(b.getTag() instanceof String)) return;
        Prefs.saveStyle(this, widgetId, (String) b.getTag());
        Widgets.redraw(this, widgetId);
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

        // Everything above the album list is the list's header, so the whole screen scrolls
        // (in landscape the settings alone are taller than the screen).
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16), dp(8), dp(16), 0);

        header.addView(label("Change photo every", 15));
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
        header.addView(intervals);

        shuffle = new CheckBox(this);
        shuffle.setText("Shuffle photos");
        shuffle.setChecked(Prefs.shuffle(this, widgetId));
        header.addView(shuffle);

        if (!Widgets.isStack(AppWidgetManager.getInstance(this), widgetId)) {
            header.addView(label("Changing photos", 15));
            styles = new RadioGroup(this);
            styles.setOrientation(RadioGroup.VERTICAL);
            int style = Styles.index(Prefs.style(this, widgetId));
            TypedValue tv = new TypedValue();
            int secondary = 0x99888888;
            if (getTheme().resolveAttribute(android.R.attr.textColorSecondary, tv, true) && tv.resourceId != 0) {
                secondary = getColorStateList(tv.resourceId).getDefaultColor();
            }
            for (int i = 0; i < Styles.KEYS.length; i++) {
                RadioButton rb = new RadioButton(this);
                rb.setId(View.generateViewId());
                rb.setTag(Styles.KEYS[i]);
                SpannableStringBuilder t = new SpannableStringBuilder(Styles.NAMES[i]);
                int start = t.length();
                t.append('\n').append(Styles.TAGLINES[i]);
                t.setSpan(new RelativeSizeSpan(0.85f), start, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                t.setSpan(new ForegroundColorSpan(secondary), start, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                rb.setText(t);
                rb.setPadding(dp(4), dp(4), 0, dp(4));
                styles.addView(rb);
                if (i == style) rb.setChecked(true);
            }
            styles.setOnCheckedChangeListener(this);
            header.addView(styles);
        }

        header.addView(label("Show photos from (tap to choose)", 15));

        final List<Photos.Album> albums = Photos.albums(this);
        final List<String> names = new ArrayList<>();
        // Folders are listed with their sub-folders indented under them; a folder includes
        // the photos in all its sub-folders. The current choice is ticked.
        String chosen = Prefs.bucket(this, widgetId);
        names.add((chosen.isEmpty() ? "✓ " : "") + "All photos  (" + Photos.total(this) + ")");
        for (Photos.Album a : albums) {
            names.add((a.id.equals(chosen) ? "✓ " : "") + a.name + "  (" + a.count + ")");
        }

        list = new ListView(this);
        list.setHeaderDividersEnabled(false);
        list.setFooterDividersEnabled(false);
        list.addHeaderView(header, null, false);
        TextView hint = label("Tip: long-press the widget and choose Settings to change these later.", 13);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hint.setPadding(dp(16), dp(12), dp(16), dp(16));
        list.addFooterView(hint, null, false);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, names));
        this.albums = albums;
        list.setOnItemClickListener(this);
        root.setPadding(dp(4), dp(8), dp(4), 0);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
