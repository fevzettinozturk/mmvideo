package com.mmdev.videoaraci;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Uygulama içinde web sayfası (blog yorum alanı vb.). */
class WebDialog {
    static void show(final Activity act, String title, final String url) {
        final Dialog dlg = new Dialog(act, Ui.dialogTheme());
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.col(act);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = Ui.row(act);
        bar.setPadding(Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6));
        final WebView web = new WebView(act);
        bar.addView(Ui.smallButton(act, "← Geri", new View.OnClickListener() {
            public void onClick(View v) { if (web.canGoBack()) web.goBack(); else dlg.dismiss(); }
        }));
        TextView t = Ui.text(act, title, 14, Ui.FG);
        t.setGravity(android.view.Gravity.CENTER);
        bar.addView(t, Ui.lp(0, Ui.WRAP, 1f, Ui.dp(act, 6), 0, Ui.dp(act, 6), 0));
        bar.addView(Ui.smallButton(act, "Tarayıcıda aç", new View.OnClickListener() {
            public void onClick(View v) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { }
            }
        }));
        bar.addView(Ui.smallButton(act, "✕", new View.OnClickListener() {
            public void onClick(View v) { dlg.dismiss(); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(act, 6), 0, 0, 0));
        root.addView(bar);

        final ProgressBar pb = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        root.addView(pb, Ui.lp(Ui.MATCH, Ui.dp(act, 3), 0, 0, 0, 0, 0));

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String u, Bitmap f) { pb.setVisibility(View.VISIBLE); }
            @Override public void onPageFinished(WebView v, String u) { pb.setVisibility(View.GONE); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) { pb.setProgress(p); }
        });
        root.addView(web, Ui.lp(Ui.MATCH, 0, 1f, 0, 0, 0, 0));
        dlg.setOnKeyListener(new Dialog.OnKeyListener() {
            public boolean onKey(android.content.DialogInterface d, int code, KeyEvent e) {
                if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    if (web.canGoBack()) web.goBack(); else dlg.dismiss();
                    return true;
                }
                return code == KeyEvent.KEYCODE_BACK;
            }
        });
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            public void onDismiss(android.content.DialogInterface d) { try { web.stopLoading(); web.destroy(); } catch (Exception e) { } }
        });
        dlg.setContentView(root);
        dlg.show();
        web.loadUrl(url);
    }
}
