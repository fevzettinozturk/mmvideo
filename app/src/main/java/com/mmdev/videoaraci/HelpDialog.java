package com.mmdev.videoaraci;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Uygulama içi kullanım kılavuzu. */
class HelpDialog {
    static void show(final Activity act) {
        final Dialog dlg = new Dialog(act, Ui.dialogTheme());
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.col(act);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = Ui.row(act);
        bar.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10), Ui.dp(act, 8));
        bar.addView(Ui.text(act, "📖 Kullanım kılavuzu", 18, Ui.FG), Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        bar.addView(Ui.smallButton(act, "Kapat", new View.OnClickListener() {
            public void onClick(View v) { dlg.dismiss(); }
        }));
        root.addView(bar);
        root.addView(Ui.button(act, "🎥 Videolu anlatım ve daha fazla bilgi (blog)", new View.OnClickListener() {
            public void onClick(View v) { WebDialog.show(act, "Kullanım rehberi", AboutDialog.COMMENT_PAGE); }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, Ui.dp(act, 10), 0, Ui.dp(act, 10), Ui.dp(act, 4)));

        ScrollView sv = new ScrollView(act);
        LinearLayout col = Ui.col(act);
        int p = Ui.dp(act, 12);
        col.setPadding(p, 0, p, p);
        for (String[] sec : HelpData.SECTIONS) {
            TextView h = Ui.text(act, sec[0], 16, Ui.ACCENT);
            h.setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 4));
            col.addView(h);
            for (int i = 1; i < sec.length; i++) {
                TextView t = Ui.text(act, sec[i], 13, Ui.FG);
                t.setLineSpacing(0, 1.15f);
                t.setPadding(0, Ui.dp(act, 3), 0, Ui.dp(act, 3));
                android.text.util.Linkify.addLinks(t, android.text.util.Linkify.WEB_URLS);
                t.setLinkTextColor(Ui.ACCENT);
                col.addView(t);
            }
        }
        sv.addView(col);
        root.addView(sv, Ui.lp(Ui.MATCH, 0, 1f, 0, 0, 0, 0));
        dlg.setContentView(root);
        dlg.show();
    }
}
