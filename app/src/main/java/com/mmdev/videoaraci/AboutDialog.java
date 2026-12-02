package com.mmdev.videoaraci;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Hakkında: sürüm, kılavuz, teşekkür / sorun bildir (blog yorum alanı). */
class AboutDialog {
    static final String COMMENT_PAGE = "https://dev.meraklimercek.com.tr/2026/11/mm-video-olusturma-ve-seslendirme.html";
    static final String COMMENT_URL = COMMENT_PAGE + "#comments";
    static final String COFFEE_URL = "https://banabicoffee.com/@mmdev";
    static final String TEAM_URL = "https://dev.meraklimercek.com.tr/p/ekip.html";

    static String version(Activity act) {
        try { return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private static void copy(Activity act, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Exception e) { }
    }

    static void show(final Activity act, final String logTail) {
        final Dialog dlg = new Dialog(act, Ui.dialogTheme());
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView sv = new ScrollView(act);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.col(act);
        int p = Ui.dp(act, 14);
        root.setPadding(p, p, p, p);
        sv.addView(root);

        root.addView(Ui.text(act, "MM Video Aracı", 24, Ui.FG));
        root.addView(Ui.text(act, "Sürüm " + version(act) + "  ·  MM Dev Ekibi", 12, Ui.MUTED));
        TextView about = Ui.text(act, "Yaz, seslendir, görsel seç, MP4 al. Ücretsiz ve reklamsız.\n\nBeğendiysen bir teşekkür yorumu bırakman ekibe çok güç verir. Hata, istek ya da fikrin varsa da aynı yorum alanından yaz.", 14, Ui.FG);
        about.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 8));
        root.addView(about);

        root.addView(Ui.button(act, "🙏 Teşekkür et / yorum yap", new View.OnClickListener() {
            public void onClick(View v) {
                copy(act, "teşekkür", "MM Video Aracı için emeği geçen MM Dev Ekibi'ne çok teşekkürler! 🙏");
                Toast.makeText(act, "Teşekkür metni kopyalandı. Yorum kutusuna yapıştırıp gönder.", Toast.LENGTH_LONG).show();
                WebDialog.show(act, "Yorumlar", COMMENT_URL);
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 6), 0, 0));

        root.addView(Ui.button(act, "🐞 Sorun bildir", new View.OnClickListener() {
            public void onClick(View v) {
                StringBuilder sb = new StringBuilder();
                sb.append("Sorun bildirimi: MM Video Aracı v").append(version(act))
                        .append(" | Android ").append(Build.VERSION.RELEASE).append(" | ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
                sb.append("Sorun: (ne olduğunu buraya yaz)\n");
                if (logTail != null && logTail.length() > 0) {
                    String t = logTail.length() > 1200 ? logTail.substring(logTail.length() - 1200) : logTail;
                    sb.append("\nHata kaydı:\n").append(t);
                }
                copy(act, "sorun", sb.toString());
                Toast.makeText(act, "Sorun metni kopyalandı. Yorum kutusuna yapıştır, ne olduğunu yaz ve gönder.", Toast.LENGTH_LONG).show();
                WebDialog.show(act, "Sorun bildir", COMMENT_URL);
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 8), 0, 0));

        root.addView(Ui.button(act, "☕ Bana bir kahve ısmarla", new View.OnClickListener() {
            public void onClick(View v) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(COFFEE_URL))); } catch (Exception e) { }
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 8), 0, 0));

        root.addView(Ui.smallButton(act, "📖 Kullanım kılavuzu", new View.OnClickListener() {
            public void onClick(View v) { HelpDialog.show(act); }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 8), 0, 0));

        root.addView(Ui.smallButton(act, "🌐 Yorum sayfasını tarayıcıda aç", new View.OnClickListener() {
            public void onClick(View v) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(COMMENT_URL))); } catch (Exception e) { }
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 8), 0, 0));

        root.addView(Ui.smallButton(act, "MM Dev Ekibi sayfası", new View.OnClickListener() {
            public void onClick(View v) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(TEAM_URL))); } catch (Exception e) { }
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 8), 0, 0));

        TextView note = Ui.text(act, "Not: Google hesabıyla yorum bırakmak uygulama içinde engellenebilir. Yorum açılmazsa \"Tarayıcıda aç\"ı kullan; metin zaten kopyalı.", 11, Ui.MUTED);
        note.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 10));
        root.addView(note);

        root.addView(Ui.smallButton(act, "Kapat", new View.OnClickListener() {
            public void onClick(View v) { dlg.dismiss(); }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(act, 4), 0, 0));
        dlg.setContentView(sv);
        dlg.show();
    }
}
