package com.voiceguard.android;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.util.SparseBooleanArray;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Экран выбора приложений, в которых должна работать защита.
 */
public class AppPickerActivity extends Activity {
    private static final String PREFS = "voice_guard";
    private static final String KEY_ALLOWED_APPS = "allowed_apps";

    private SharedPreferences prefs;
    private ListView listView;
    private List<String> packages = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Приложения, в которых работает защита");
        title.setTextSize(20);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = new TextView(this);
        hint.setText("Отметьте мессенджеры, где вы записываете голосовые. Пока запись идёт в другом приложении, звук уведомлений не меняется.");
        hint.setTextSize(13);
        hint.setPadding(0, pad / 2, 0, pad);
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        listView = new ListView(this);
        listView.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        root.addView(listView, new LinearLayout.LayoutParams(-1, -1));

        setContentView(root);
        loadApps();
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN, null);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);

        Map<String, String> pkgToLabel = new LinkedHashMap<>();
        List<ResolveInfo> resolveInfos = pm.queryIntentActivities(intent, 0);
        for (ResolveInfo ri : resolveInfos) {
            if (ri.activityInfo == null) {
                continue;
            }
            String pkg = ri.activityInfo.packageName;
            if (pkgToLabel.containsKey(pkg)) {
                continue;
            }
            CharSequence label = ri.loadLabel(pm);
            pkgToLabel.put(pkg, label != null ? label.toString() : pkg);
        }

        List<Map.Entry<String, String>> entries =
                new ArrayList<>(pkgToLabel.entrySet());
        Collections.sort(entries, (a, b) ->
                a.getValue().compareToIgnoreCase(b.getValue()));

        List<String> labels = new ArrayList<>();
        packages = new ArrayList<>();
        for (Map.Entry<String, String> entry : entries) {
            packages.add(entry.getKey());
            labels.add(entry.getValue());
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_multiple_choice,
                labels
        );
        listView.setAdapter(adapter);

        Set<String> allowed = prefs.getStringSet(KEY_ALLOWED_APPS, null);
        if (allowed != null) {
            for (int i = 0; i < packages.size(); i++) {
                if (allowed.contains(packages.get(i))) {
                    listView.setItemChecked(i, true);
                }
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();

        Set<String> selected = new HashSet<>();
        if (listView != null) {
            SparseBooleanArray checked = listView.getCheckedItemPositions();
            for (int i = 0; i < checked.size(); i++) {
                if (checked.valueAt(i)) {
                    int position = checked.keyAt(i);
                    if (position >= 0 && position < packages.size()) {
                        selected.add(packages.get(position));
                    }
                }
            }
        }

        prefs.edit().putStringSet(KEY_ALLOWED_APPS, selected).apply();
    }
}
