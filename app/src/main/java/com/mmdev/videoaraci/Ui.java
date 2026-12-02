package com.mmdev.videoaraci;

import android.content.Context;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.HapticFeedbackConstants;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.List;

/** Küçük arayüz yardımcıları (XML kullanmadan). */
class Ui {
    static boolean dark = true;
    static int BG = 0xFF0F172A, CARD = 0xFF1E293B, FG = 0xFFE2E8F0, MUTED = 0xFF94A3B8,
            ACCENT = 0xFF3B82F6, GOOD = 0xFF22C55E, BAD = 0xFFEF4444,
            EDIT = 0xFF0B1220, BTN2 = 0xFF334155, WARN_BG = 0xFF422006, WARN_FG = 0xFFFDBA74;

    /** Koyu / açık tema renklerini kurar (arayüz kurulmadan önce çağrılır). */
    static void apply(boolean d) {
        dark = d;
        if (d) {
            BG = 0xFF0F172A; CARD = 0xFF1E293B; FG = 0xFFE2E8F0; MUTED = 0xFF94A3B8;
            ACCENT = 0xFF3B82F6; GOOD = 0xFF22C55E; BAD = 0xFFEF4444;
            EDIT = 0xFF0B1220; BTN2 = 0xFF334155; WARN_BG = 0xFF422006; WARN_FG = 0xFFFDBA74;
        } else {
            BG = 0xFFF1F5F9; CARD = 0xFFFFFFFF; FG = 0xFF0F172A; MUTED = 0xFF475569;
            ACCENT = 0xFF2563EB; GOOD = 0xFF15803D; BAD = 0xFFDC2626;
            EDIT = 0xFFE2E8F0; BTN2 = 0xFF64748B; WARN_BG = 0xFFFEF3C7; WARN_FG = 0xFF92400E;
        }
    }

    static int dialogTheme() {
        return dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar;
    }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable round(int color, int radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** Basınca dalga efekti veren arka plan. */
    static void setBg(View b, int color, Context c) {
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), round(color, 8, c), null));
    }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static Button button(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        setBg(b, ACCENT, c);
        b.setPadding(dp(c, 10), 0, dp(c, 10), 0);
        b.setMinHeight(dp(c, 40));
        b.setMinimumHeight(dp(c, 40));
        b.setStateListAnimator(null);
        final View.OnClickListener inner = l;
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (inner != null) inner.onClick(v);
            }
        });
        return b;
    }

    static Button smallButton(Context c, String s, View.OnClickListener l) {
        Button b = button(c, s, l);
        setBg(b, BTN2, c);
        b.setMinWidth(dp(c, 40));
        b.setMinimumWidth(dp(c, 40));
        b.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        return b;
    }

    static EditText edit(Context c, String hint, int lines) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(FG);
        e.setTextSize(14);
        e.setBackground(round(EDIT, 8, c));
        e.setPadding(dp(c, 10), dp(c, 8), dp(c, 10), dp(c, 8));
        if (lines > 1) { e.setMinLines(lines); e.setGravity(android.view.Gravity.TOP); }
        return e;
    }

    static Spinner spinner(Context c, List<String> items) {
        Spinner s = new Spinner(c);
        ArrayAdapter<String> a = new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        return s;
    }

    static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return r;
    }

    static LinearLayout col(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.VERTICAL);
        return r;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(l, t, r, b);
        return p;
    }

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
}
