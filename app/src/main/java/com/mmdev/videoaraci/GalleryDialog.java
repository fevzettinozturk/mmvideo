package com.mmdev.videoaraci;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.AdapterView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Görsel/video arama ve seçme penceresi. */
class GalleryDialog {
    interface Result { void picked(File f, String kind, Providers.Item item); }

    private final Activity act;
    private final Prefs prefs;
    private final Result cb;
    private final boolean vertical;
    private Dialog dlg;
    private EditText q;
    private Spinner prov;
    private RadioGroup kindGroup;
    private TextView status;
    private GridView grid;
    private final List<Providers.Item> items = new ArrayList<Providers.Item>();
    private int searchId = 0;
    private BaseAdapter adapter;

    GalleryDialog(Activity a, Prefs p, boolean vertical, Result cb) {
        act = a; prefs = p; this.cb = cb; this.vertical = vertical;
    }

    void show(String query) {
        dlg = new Dialog(act, Ui.dialogTheme());
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.col(act);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 10));

        TextView title = Ui.text(act, "Görsel / video ara", 18, Ui.FG);
        root.addView(title);

        LinearLayout r1 = Ui.row(act);
        q = Ui.edit(act, "Arama kelimesi", 1);
        q.setText(query);
        q.setSingleLine(true);
        r1.addView(q, Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(act, 6), Ui.dp(act, 6), 0));
        r1.addView(Ui.button(act, "Ara", new View.OnClickListener() {
            public void onClick(View v) { search(); }
        }));
        root.addView(r1);

        LinearLayout r2 = Ui.row(act);
        List<String> names = Providers.names();
        prov = Ui.spinner(act, names);
        prov.setSelection(Math.max(0, Providers.ORDER.indexOf(prefs.primary())));
        r2.addView(prov, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        kindGroup = new RadioGroup(act);
        kindGroup.setOrientation(RadioGroup.HORIZONTAL);
        String[] kl = {"Hepsi", "Foto", "Video"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(act);
            rb.setText(kl[i]);
            rb.setTextColor(Ui.FG);
            rb.setId(100 + i);
            kindGroup.addView(rb);
        }
        kindGroup.check(100);
        r2.addView(kindGroup);
        root.addView(r2);

        status = Ui.text(act, "", 12, Ui.MUTED);
        root.addView(status);

        grid = new GridView(act);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(Ui.dp(act, 6));
        grid.setVerticalSpacing(Ui.dp(act, 6));
        adapter = new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup parent) {
                FrameCell cell = cv instanceof FrameCell ? (FrameCell) cv : new FrameCell(act);
                cell.bind(items.get(i));
                return cell;
            }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { choose(items.get(pos)); }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                Providers.Item it = items.get(pos);
                String sq = Providers.similarQuery(it, q.getText().toString().trim());
                if (sq.equals(q.getText().toString().trim()) && (it.tags == null || it.tags.length() == 0)) {
                    status.setText("Bu içeriğin etiketi yok; benzer bulunamadı.");
                    return true;
                }
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                q.setText(sq);
                search();
                return true;
            }
        });
        root.addView(grid, Ui.lp(Ui.MATCH, 0, 1f, 0, Ui.dp(act, 6), 0, 0));

        Button close = Ui.smallButton(act, "Kapat", new View.OnClickListener() {
            public void onClick(View v) { dlg.dismiss(); }
        });
        root.addView(close, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0));

        dlg.setContentView(root);
        dlg.show();
        if (query.length() > 0) search();
    }

    private String currentPid() { return Providers.ORDER.get(prov.getSelectedItemPosition()); }

    private void search() {
        final String query = q.getText().toString().trim();
        if (query.length() == 0) return;
        final String pid = currentPid();
        final Providers.Info info = Providers.INFO.get(pid);
        final String key = prefs.key(pid);
        if (info.key && key.length() == 0) {
            status.setText(info.name + " için API anahtarı yok. Ana ekranda 'API ayarları'ndan ekle ya da başka kaynak seç.");
            return;
        }
        int sel = kindGroup.getCheckedRadioButtonId() - 100;
        String k = sel == 1 ? "photo" : sel == 2 ? "video" : "all";
        if (!info.video && !k.equals("photo")) k = "photo";
        final String kind = k;
        final int id = ++searchId;
        status.setText("Aranıyor...");
        items.clear();
        adapter.notifyDataSetChanged();
        final String lang = prefs.lang();
        Util.IO.execute(new Runnable() {
            public void run() {
                try {
                    final List<Providers.Item> res = Providers.search(pid, key, query, lang, kind, vertical);
                    Util.UI.post(new Runnable() {
                        public void run() {
                            if (id != searchId) return;
                            items.addAll(res);
                            adapter.notifyDataSetChanged();
                            status.setText(res.size() == 0 ? "Sonuç yok. Farklı kelime dene (İngilizce kaynaklarda İngilizce yaz)." : res.size() + " sonuç. Seçmek için dokun, benzerlerini görmek için UZUN BAS.");
                        }
                    });
                } catch (final Exception e) {
                    Util.UI.post(new Runnable() {
                        public void run() { if (id == searchId) status.setText("Hata: " + e.getMessage()); }
                    });
                }
            }
        });
    }

    private void choose(final Providers.Item it) {
        status.setText("İndiriliyor...");
        Util.IO.execute(new Runnable() {
            public void run() {
                try {
                    final File f = Net.download(act, it.url, it.type.equals("video") ? "v" : "i", it.type.equals("video") ? ".mp4" : ".jpg");
                    if (it.dl != null && it.dl.length() > 0) Providers.unsplashPing(prefs.key("unsplash"), it.dl);
                    Util.UI.post(new Runnable() {
                        public void run() { dlg.dismiss(); cb.picked(f, it.type, it); }
                    });
                } catch (final Exception e) {
                    Util.UI.post(new Runnable() {
                        public void run() { status.setText("İndirilemedi: " + e.getMessage()); }
                    });
                }
            }
        });
    }

    /** Küçük resim hücresi. */
    private class FrameCell extends android.widget.FrameLayout {
        final ImageView img;
        final TextView tag;
        String bound;

        FrameCell(Activity a) {
            super(a);
            img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(Ui.CARD);
            addView(img, new LayoutParams(Ui.MATCH, Ui.MATCH));
            tag = Ui.text(a, "", 11, Color.WHITE);
            tag.setBackgroundColor(0xAA000000);
            tag.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 4), 0);
            LayoutParams lp = new LayoutParams(Ui.WRAP, Ui.WRAP);
            lp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
            addView(tag, lp);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int ww = MeasureSpec.getSize(w);
            super.onMeasure(MeasureSpec.makeMeasureSpec(ww, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ww * 3 / 4, MeasureSpec.EXACTLY));
        }

        void bind(final Providers.Item it) {
            bound = it.thumb;
            tag.setText(it.type.equals("video") ? "▶ video" : "foto");
            img.setImageBitmap(null);
            if (it.thumb == null || it.thumb.length() == 0) return;
            final String url = it.thumb;
            Util.IO.execute(new Runnable() {
                public void run() {
                    try {
                        final Bitmap b = Net.thumb(act, url, 360);
                        Util.UI.post(new Runnable() {
                            public void run() { if (url.equals(bound)) img.setImageBitmap(b); }
                        });
                    } catch (Exception e) { }
                }
            });
        }
    }
}
