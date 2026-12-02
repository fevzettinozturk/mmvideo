package com.mmdev.videoaraci;

import java.util.List;

/** Sahne zaman çizelgesi. Önizleme ve dışa aktarma aynı hesabı kullanır. */
class Lay {
    static final double GAP = 0.2;      // seslendirme bitince sahne sonuna kadar boşluk
    static final double NONE_T = 0.05;  // karışık geçişlerde "yok" sınırının süresi

    double start, D, lead, narr, tout, piece;
    String name;

    static final String[] TRANS_IDS = {"none", "fade", "fadeblack", "slideleft", "slideright", "wipeleft", "circleopen"};
    static final String[] TRANS_LABELS = {"Yok (düz kesme)", "Solma", "Siyaha solma", "Sola kaydır", "Sağa kaydır", "Silme", "Daire açılma"};

    /** Toplam süre total[0]'a yazılır. k. sahnenin geçişi, k. ile k+1. sahne arasındadır. */
    static Lay[] compute(List<Scene> sc, double[] total) {
        int n = sc.size();
        String[] bn = new String[Math.max(0, n - 1)];
        double[] bt = new double[Math.max(0, n - 1)];
        boolean allNone = true;
        for (int k = 0; k < n - 1; k++) {
            Scene s = sc.get(k);
            if (!"none".equals(s.trans)) {
                bn[k] = s.trans;
                bt[k] = Math.max(0.2, Math.min(1.0, s.transDur));
                allNone = false;
            } else { bn[k] = "none"; bt[k] = 0; }
        }
        if (!allNone) {
            for (int k = 0; k < n - 1; k++) if ("none".equals(bn[k])) { bn[k] = "fade"; bt[k] = NONE_T; }
        }
        Lay[] lay = new Lay[n];
        double s = 0;
        for (int k = 0; k < n; k++) {
            Lay l = new Lay();
            l.lead = k > 0 ? 0.5 * bt[k - 1] : 0.15;
            l.tout = k < n - 1 ? bt[k] : 0.0;
            l.narr = sc.get(k).narr;
            double body = Math.max(l.narr + GAP, sc.get(k).minBody());   // klip süreleri uzunsa sahne uzar
            l.D = l.lead + body + l.tout + (k == n - 1 ? 0.4 : 0.0);
            l.start = s;
            l.piece = l.D - l.tout;
            l.name = k < n - 1 ? bn[k] : null;
            lay[k] = l;
            s += l.D - l.tout;
        }
        total[0] = s;
        return lay;
    }
}
