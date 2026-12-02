package com.mmdev.videoaraci;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** API ayarları: kaynak seçimi + anahtarlar (gösterilebilir/gizlenebilir). */
class SettingsDialog {
    static void show(final Activity act, final Prefs prefs, final Runnable onSaved) {
        ScrollView sv = new ScrollView(act);
        LinearLayout root = Ui.col(act);
        root.setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 14), Ui.dp(act, 8));
        sv.addView(root);

        TextView intro = Ui.text(act, "Varsayılan kaynağı seç (●). İlk kaynak sonuç vermezse sırayla diğerleri denenir. Anahtarlar yalnız bu telefonda saklanır.", 12, Ui.MUTED);
        root.addView(intro);

        final Map<String, EditText> keyEdits = new HashMap<String, EditText>();
        final Map<String, RadioButton> radios = new HashMap<String, RadioButton>();
        final String[] primary = {prefs.primary()};

        for (final String pid : Providers.ORDER) {
            final Providers.Info info = Providers.INFO.get(pid);
            LinearLayout card = Ui.col(act);
            card.setBackground(Ui.round(Ui.CARD, 10, act));
            card.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10), Ui.dp(act, 8));
            root.addView(card, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 8), 0, 0));

            RadioButton rb = new RadioButton(act);
            rb.setText(info.name + (info.video ? "  (foto + video)" : "  (foto)"));
            rb.setTextColor(Ui.FG);
            rb.setChecked(pid.equals(primary[0]));
            radios.put(pid, rb);
            rb.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    primary[0] = pid;
                    for (Map.Entry<String, RadioButton> e : radios.entrySet()) e.getValue().setChecked(e.getKey().equals(pid));
                }
            });
            card.addView(rb);
            card.addView(Ui.text(act, info.note, 11, Ui.MUTED));
            if (!info.key) card.addView(Ui.text(act, "✔ Anahtar (API) gerekmez, hazır. Aşağıdaki düğme yalnız siteyi açar.", 11, Ui.GOOD));

            if (info.key) {
                final EditText e = Ui.edit(act, "API anahtarı", 1);
                e.setSingleLine(true);
                e.setText(prefs.key(pid));
                e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                keyEdits.put(pid, e);
                LinearLayout r = Ui.row(act);
                r.addView(e, Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(act, 6), Ui.dp(act, 6), 0));
                final boolean[] shown = {true};
                final Button eye = Ui.smallButton(act, "Gizle", null);
                eye.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        shown[0] = !shown[0];
                        e.setInputType(InputType.TYPE_CLASS_TEXT | (shown[0] ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                        eye.setText(shown[0] ? "Gizle" : "Göster");
                    }
                });
                r.addView(eye, Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0));
                card.addView(r);
            }
            Button site = Ui.smallButton(act, (info.key ? "Anahtar al: " : "Siteyi aç: ") + info.site.replace("https://", ""), new View.OnClickListener() {
                public void onClick(View v) {
                    try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(info.site))); }
                    catch (Exception ex) { Toast.makeText(act, "Tarayıcı açılamadı", Toast.LENGTH_SHORT).show(); }
                }
            });
            card.addView(site, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0));
        }

        new AlertDialog.Builder(act)
                .setTitle("API ayarları")
                .setView(sv)
                .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        for (Map.Entry<String, EditText> e : keyEdits.entrySet()) prefs.setKey(e.getKey(), e.getValue().getText().toString());
                        prefs.setPrimary(primary[0]);
                        Toast.makeText(act, "Kaydedildi", Toast.LENGTH_SHORT).show();
                        if (onSaved != null) onSaved.run();
                    }
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }
}
