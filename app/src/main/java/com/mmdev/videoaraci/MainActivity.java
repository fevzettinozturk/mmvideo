package com.mmdev.videoaraci;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    static final int REQ_MEDIA = 1, REQ_SCENE_AUDIO = 2, REQ_MUSIC = 3, REQ_INTRO = 4, REQ_OUTRO = 5, PERM_REC = 11, PERM_STORAGE = 12;
    static final float[] RATES = {0.8f, 0.9f, 1.0f, 1.1f, 1.2f, 1.3f};
    static final String[] FORMATS = {"Yatay 16:9 (720p)", "Dikey 9:16 (Shorts/Reels)", "Kare 1:1"};
    static final int[][] SIZES = {{1280, 720}, {720, 1280}, {720, 720}};
    static final int[][] PSIZES = {{640, 360}, {360, 640}, {480, 480}};
    static final String[] VMODES = {"ai", "rec", "file", "none"};
    static final String[] VLABELS = {"Telefon sesi (YZ)", "Kendi sesim (kayıt)", "Ses dosyası", "Sessiz"};

    Prefs prefs;
    TtsHelper tts;
    final List<Scene> scenes = new ArrayList<Scene>();

    EditText script;
    Button apiBtn;
    static boolean splashShown = false;
    boolean apiBlinkOn = false, apiBlinkState = false;
    LinearLayout sceneBox, warnBox;
    PreviewView preview;
    SeekBar seek;
    TextView timeLbl, statusLbl, musicLbl, doneLbl;
    ProgressBar bar;
    Button playBtn, exportBtn, cancelBtn, openBtn, shareBtn, creditBtn;
    Spinner voiceSp, fmtSp;
    final List<String> voiceIds = new ArrayList<String>();
    // adlar cinsiyete göre seçilir (kadın sese erkek adı gelmesin)
    static final String[] NAMES_TR_F = {"Emel", "Ayşe", "Selin", "Elif", "Zeynep", "Defne", "Merve", "Esra"};
    static final String[] NAMES_TR_M = {"Ahmet", "Mehmet", "Can", "Burak", "Kerem", "Murat", "Emre", "Onur"};
    static final String[] NAMES_TR_U = {"Deniz", "Derya", "Ege", "Umut", "Yağmur", "Tuna", "Doğa", "Gün"};
    static final String[] NAMES_EN_F = {"Jenny", "Aria", "Emma", "Mia", "Ella", "Ruby", "Grace", "Nora"};
    static final String[] NAMES_EN_M = {"Guy", "Ryan", "Tom", "Liam", "Jack", "Noah", "Ben", "Leo"};
    static final String[] NAMES_EN_U = {"Alex", "Sam", "Jordan", "Taylor", "Casey", "Riley", "Morgan", "Jamie"};
    final List<TtsHelper.VInfo> voiceInfos = new ArrayList<TtsHelper.VInfo>();
    final List<String[]> engineList = new ArrayList<String[]>();
    Spinner engineSp;
    ScrollView scroll;
    // ekranın üstünde sabit duran "ses işleniyor" şeridi
    LinearLayout busyBar;
    TextView busyTxt;
    Button busyBtn;
    ProgressBar busySpin;
    boolean busyActive, voicesBusy;
    long busyT0;
    String busyBase = "";
    int busyPct = -1;
    final Runnable busyTick = new Runnable() {
        public void run() {
            if (!busyActive) return;
            updateBusyText();
            Util.UI.postDelayed(this, 1000);
        }
    };
    LinearLayout editBar;
    Button editBtn;
    boolean editMode;
    Overlay selOv;
    Clip pendingClip;
    static final int MAX_CLIPS = Scene.MAX_CLIPS;
    boolean uiBuilt;

    // pending işlemler
    Scene pendingScene;
    Scene pendingRec;
    boolean pendingExport;
    MediaRecorder recorder;
    MediaPlayer player;

    // önizleme durumu
    Lay[] pLay;
    double pTotal;
    short[] pMix;
    Renderer pRend;
    volatile boolean playing;
    AudioSession audio;
    double baseT;
    boolean preparing;
    boolean resumeAfterSeek;
    static boolean crashHook;

    // dışa aktarma
    final AtomicBoolean cancel = new AtomicBoolean(false);
    boolean exporting;
    Uri lastUri;
    String lastCredits = "";

    // ======================================================================= yaşam döngüsü
    @Override
    protected void onCreate(Bundle b) {
        boolean dk = new Prefs(this).isDark(this);
        Ui.apply(dk);
        setTheme(dk ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        Util.appCtx = getApplicationContext();
        if (!crashHook) {
            crashHook = true;
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                public void uncaughtException(Thread t, Throwable e) {
                    Util.log(null, "ÇÖKME (" + t.getName() + "): " + Util.stack(e));
                    if (prev != null) prev.uncaughtException(t, e);
                }
            });
        }
        prefs = new Prefs(this);
        tts = new TtsHelper(this, prefs.ttsEngine());
        buildUi();
        loadProject();
        rebuildScenes();
        refreshVoices();
        Util.UI.post(new Runnable() { public void run() { checkLastCrash(); } });
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveProject();
        stopPlayback();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlayback();
        releasePreview();
        if (preview != null) preview.shutdown();
        if (player != null) { try { player.release(); } catch (Exception e) { } }
        if (recorder != null) { try { recorder.release(); } catch (Exception e) { } }
        tts.shutdown();
    }

    // ======================================================================= arayüz
    void buildUi() {
        ScrollView sv = new ScrollView(this);
        scroll = sv;
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        LinearLayout root = Ui.col(this);
        int pad = Ui.dp(this, 12);
        root.setPadding(pad, pad, pad, pad);
        sv.addView(root);

        // başlık
        LinearLayout head = Ui.row(this);
        LinearLayout titles = Ui.col(this);
        titles.addView(Ui.text(this, "MM Video Aracı", 22, Ui.FG));
        titles.addView(Ui.text(this, "Metinden video: yaz, seslendir, görsel seç, MP4 al", 12, Ui.MUTED));
        head.addView(titles, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        head.addView(Ui.smallButton(this, "ℹ", new View.OnClickListener() {
            public void onClick(View v) { AboutDialog.show(MainActivity.this, readLogTail(1500)); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 4), 0));
        head.addView(Ui.smallButton(this, "📖", new View.OnClickListener() {
            public void onClick(View v) { HelpDialog.show(MainActivity.this); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 4), 0));
        apiBtn = Ui.smallButton(this, "⚙ API", new View.OnClickListener() {
            public void onClick(View v) { openApiSettings(); }
        });
        head.addView(apiBtn);
        root.addView(head);

        warnBox = Ui.col(this);
        root.addView(warnBox);

        // senaryo
        root.addView(label("1) Senaryo"));
        HorizontalScrollView tagScroll = new HorizontalScrollView(this);
        tagScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tagRow = Ui.row(this);
        tagRow.addView(Ui.smallButton(this, "⏱ Ara", new View.OnClickListener() {
            public void onClick(View v) { askPause(); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 6), 0));
        tagRow.addView(Ui.smallButton(this, "🖼 Görsel", new View.OnClickListener() {
            public void onClick(View v) { askVisual(); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 6), 0));
        tagRow.addView(Ui.smallButton(this, "❓ Soru", new View.OnClickListener() {
            public void onClick(View v) { insertTag("[soru]"); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 6), 0));
        tagRow.addView(Ui.smallButton(this, "❗ Ünlem", new View.OnClickListener() {
            public void onClick(View v) { insertTag("[ünlem]"); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 6), 0));
        tagRow.addView(Ui.smallButton(this, "🧹 Etiketleri sil", new View.OnClickListener() {
            public void onClick(View v) { clearTags(); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 6), 0));
        tagScroll.addView(tagRow);
        root.addView(tagScroll, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 4), 0, 0));
        root.addView(Ui.text(this, "Metinde imleci istediğin yere koy, düğmeye bas. ⏱ sessizlik · 🖼 aranacak görsel · ❓ soru gibi oku · ❗ ünlemle oku", 11, Ui.MUTED));
        script = Ui.edit(this, "Metni buraya yaz ya da yapıştır (uzun bas → Yapıştır)…", 5);
        script.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        root.addView(script, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 4), 0, 0));

        LinearLayout r = Ui.row(this);
        r.addView(Ui.button(this, "Sahnelere böl", new View.OnClickListener() {
            public void onClick(View v) { splitScript(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 6), Ui.dp(this, 6), 0));
        r.addView(Ui.smallButton(this, "Temizle", new View.OnClickListener() {
            public void onClick(View v) { confirmClear(); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        root.addView(r);

        // seçenekler
        root.addView(label("2) Ayarlar"));
        LinearLayout o1 = Ui.row(this);
        fmtSp = Ui.spinner(this, Arrays.asList(FORMATS));
        fmtSp.setSelection(prefs.format());
        fmtSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos != prefs.format()) { prefs.setFormat(pos); invalidatePreview(); }
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        o1.addView(fmtSp, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        List<String> langs = Arrays.asList(Langs.NAMES);
        Spinner langSp = Ui.spinner(this, langs);
        langSp.setSelection(Langs.index(prefs.lang()));
        langSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                String l = Langs.CODES[pos];
                if (!l.equals(prefs.lang())) { prefs.setLang(l); prefs.setVoice(""); refreshVoices(); }
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        o1.addView(langSp, Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, 0, 0));
        root.addView(o1);

        LinearLayout o0 = Ui.row(this);
        o0.addView(Ui.text(this, "Tema:", 12, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 8), 0));
        Spinner themeSp = Ui.spinner(this, Arrays.asList("Sistem", "Koyu", "Açık"));
        themeSp.setSelection(prefs.theme());
        themeSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos != prefs.theme()) { prefs.setTheme(pos); saveProject(); recreate(); }
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        o0.addView(themeSp, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        root.addView(o0);

        LinearLayout o2 = Ui.row(this);
        voiceSp = Ui.spinner(this, Arrays.asList("Varsayılan ses"));
        o2.addView(voiceSp, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        o2.addView(Ui.smallButton(this, "✎", new View.OnClickListener() {
            public void onClick(View v) { renameVoice(); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 4), 0));
        List<String> rl = new ArrayList<String>();
        for (float f : RATES) rl.add(f + "x");
        Spinner rateSp = Ui.spinner(this, rl);
        for (int i = 0; i < RATES.length; i++) if (Math.abs(RATES[i] - prefs.rate()) < 0.01) rateSp.setSelection(i);
        rateSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (Math.abs(RATES[pos] - prefs.rate()) > 0.01) { prefs.setRate(RATES[pos]); invalidatePreview(); }
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        o2.addView(rateSp);
        root.addView(o2);

        LinearLayout o2b = Ui.row(this);
        o2b.addView(Ui.text(this, "Ses motoru:", 12, Ui.MUTED));
        engineSp = Ui.spinner(this, Arrays.asList("Varsayılan motor"));
        o2b.addView(engineSp, Ui.lp(0, Ui.WRAP, 1f, Ui.dp(this, 6), 0, 0, 0));
        root.addView(o2b);
        root.addView(Ui.text(this, "★ = daha doğal ses (Edge: internet ister). Ad/cinsiyet yanlışsa ✎ ile düzelt.", 11, Ui.MUTED));

        LinearLayout o3 = Ui.row(this);
        CheckBox subs = new CheckBox(this);
        subs.setText("Altyazı");
        subs.setTextColor(Ui.FG);
        subs.setChecked(prefs.subs());
        subs.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean on) { prefs.setSubs(on); invalidatePreview(); }
        });
        o3.addView(subs, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        CheckBox uv = new CheckBox(this);
        uv.setText("Video klip de kullan");
        uv.setTextColor(Ui.FG);
        uv.setChecked(prefs.useVideo());
        uv.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean on) { prefs.setUseVideo(on); }
        });
        o3.addView(uv, Ui.lp(0, Ui.WRAP, 1.3f, 0, 0, 0, 0));
        root.addView(o3);

        LinearLayout o4 = Ui.row(this);
        final Spinner allTr = Ui.spinner(this, Arrays.asList(Lay.TRANS_LABELS));
        allTr.setSelection(Math.max(0, Arrays.asList(Lay.TRANS_IDS).indexOf(prefs.defTrans())));
        o4.addView(allTr, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        o4.addView(Ui.smallButton(this, "Tüm geçişlere uygula", new View.OnClickListener() {
            public void onClick(View v) {
                String id = Lay.TRANS_IDS[allTr.getSelectedItemPosition()];
                prefs.setDefTrans(id);
                for (Scene s : scenes) s.trans = id;
                invalidatePreview();
                rebuildScenes();
            }
        }));
        root.addView(o4);

        // görseller
        root.addView(label("3) Görseller"));
        LinearLayout g = Ui.row(this);
        g.addView(Ui.button(this, "Görselleri otomatik bul", new View.OnClickListener() {
            public void onClick(View v) { autoFill(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, 0, Ui.dp(this, 6), 0));
        root.addView(g);
        root.addView(Ui.button(this, "🔊 Sesleri hazırla (seslendirmeyi önceden işle)", new View.OnClickListener() {
            public void onClick(View v) {
                if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
                if (pRend != null) { toast("Sesler zaten hazır."); return; }
                prepare(false, null);
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        statusSource = Ui.text(this, "", 11, Ui.MUTED);
        root.addView(statusSource);
        updateSourceLabel();

        // önizleme
        root.addView(label("4) Önizleme"));
        preview = new PreviewView(this);
        setPreviewSize();
        LinearLayout pw = Ui.row(this);
        pw.setGravity(android.view.Gravity.CENTER);
        pw.addView(preview);
        root.addView(pw, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 4), 0, 0));
        LinearLayout tr = Ui.row(this);
        playBtn = Ui.button(this, "▶", new View.OnClickListener() {
            public void onClick(View v) { togglePlay(); }
        });
        tr.addView(playBtn, Ui.lp(Ui.dp(this, 56), Ui.WRAP, 0, 0, 0, Ui.dp(this, 8), 0));
        seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser || pRend == null) return;
                double t = pTotal * p / 1000.0;
                preview.request(t);
                updateTime(t);
            }
            public void onStartTrackingTouch(SeekBar s) {
                if (pRend == null) return;
                resumeAfterSeek = playing;
                if (playing) { playing = false; stopAudioOnly(); playBtn.setText("▶"); }
            }
            public void onStopTrackingTouch(SeekBar s) {
                if (pRend != null && resumeAfterSeek) playFrom(pTotal * s.getProgress() / 1000.0);
                resumeAfterSeek = false;
            }
        });
        tr.addView(seek, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        timeLbl = Ui.text(this, "0:00 / 0:00", 12, Ui.MUTED);
        tr.addView(timeLbl, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 8), 0, 0, 0));
        root.addView(tr);

        LinearLayout pubRow = Ui.row(this);
        pubRow.addView(Ui.smallButton(this, "🖼 Kapak karesini kaydet", new View.OnClickListener() {
            public void onClick(View v) { saveCover(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 6), Ui.dp(this, 6), 0));
        pubRow.addView(Ui.smallButton(this, "📝 Açıklama + etiket", new View.OnClickListener() {
            public void onClick(View v) { showDescription(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 6), 0, 0));
        root.addView(pubRow);

        editBtn = Ui.button(this, "✎ Önizlemede düzenle (kaydır, yazı, ikon)", new View.OnClickListener() {
            public void onClick(View v) { toggleEdit(); }
        });
        root.addView(editBtn, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        buildEditBar(root);

        // sahneler
        root.addView(label("5) Sahneler"));
        buildFixedUi(root);
        sceneBox = Ui.col(this);
        root.addView(sceneBox);
        root.addView(Ui.smallButton(this, "＋ Sahne ekle", new View.OnClickListener() {
            public void onClick(View v) {
                Scene s = newScene("");
                scenes.add(s);
                invalidatePreview();
                rebuildScenes();
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));

        // müzik
        root.addView(label("6) Arka plan müziği"));
        musicLbl = Ui.text(this, "", 12, Ui.MUTED);
        root.addView(musicLbl);
        LinearLayout m1 = Ui.row(this);
        m1.addView(Ui.button(this, "🎵 Ücretsiz müzik ara", new View.OnClickListener() {
            public void onClick(View v) { openMusicSearch(); }
        }), Ui.lp(0, Ui.WRAP, 1.4f, 0, Ui.dp(this, 4), Ui.dp(this, 6), 0));
        m1.addView(Ui.button(this, "Telefondan seç", new View.OnClickListener() {
            public void onClick(View v) { pickAudio(REQ_MUSIC); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), 0, 0));
        root.addView(m1);
        LinearLayout m2 = Ui.row(this);
        m2.addView(Ui.smallButton(this, "▶ Dinle", new View.OnClickListener() {
            public void onClick(View v) { playMusicPreview(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), Ui.dp(this, 6), 0));
        m2.addView(Ui.smallButton(this, "Kaldır", new View.OnClickListener() {
            public void onClick(View v) { prefs.setMusic(""); prefs.setMusicCredit(""); updateMusicLabel(); invalidatePreview(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), Ui.dp(this, 6), 0));
        m2.addView(Ui.smallButton(this, "Pixabay Müzik ↗", new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://pixabay.com/music/"))); }
                catch (Exception e) { toast("Tarayıcı açılamadı"); }
            }
        }), Ui.lp(0, Ui.WRAP, 1.3f, 0, Ui.dp(this, 4), 0, 0));
        root.addView(m2);
        root.addView(Ui.text(this, "Pixabay Müzik'ten indirdiğin parçayı 'Telefondan seç' ile ekleyebilirsin (kaynak göstermek gerekmez).", 11, Ui.MUTED));
        LinearLayout mv = Ui.row(this);
        mv.addView(Ui.text(this, "Müzik ses seviyesi", 12, Ui.MUTED));
        SeekBar vol = new SeekBar(this);
        vol.setMax(60);
        vol.setProgress(prefs.musicVol());
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { if (u) prefs.setMusicVol(p); }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { invalidatePreview(); }
        });
        mv.addView(vol, Ui.lp(0, Ui.WRAP, 1f, Ui.dp(this, 8), 0, 0, 0));
        root.addView(mv);
        CheckBox duckCb = new CheckBox(this);
        duckCb.setText("Konuşurken müziği kıs (daha net anlaşılır)");
        duckCb.setTextColor(Ui.FG);
        duckCb.setChecked(prefs.duck());
        duckCb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { prefs.setDuck(on); invalidatePreview(); }
        });
        root.addView(duckCb);
        updateMusicLabel();

        // dışa aktar
        root.addView(label("7) Videoyu oluştur"));
        exportBtn = Ui.button(this, "🎬  MP4 oluştur", new View.OnClickListener() {
            public void onClick(View v) { startExport(); }
        });
        Ui.setBg(exportBtn, Ui.GOOD, this);
        root.addView(exportBtn, Ui.lp(Ui.MATCH, Ui.dp(this, 52), 0, 0, Ui.dp(this, 4), 0, 0));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        root.addView(bar, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        statusLbl = Ui.text(this, "", 12, Ui.MUTED);
        root.addView(statusLbl);
        cancelBtn = Ui.smallButton(this, "İptal", new View.OnClickListener() {
            public void onClick(View v) { cancel.set(true); statusLbl.setText("İptal ediliyor..."); }
        });
        cancelBtn.setVisibility(View.GONE);
        root.addView(cancelBtn);
        doneLbl = Ui.text(this, "", 13, Ui.GOOD);
        root.addView(doneLbl);
        LinearLayout dr = Ui.row(this);
        openBtn = Ui.button(this, "▶ Aç", new View.OnClickListener() {
            public void onClick(View v) { openLast(false); }
        });
        shareBtn = Ui.button(this, "Paylaş", new View.OnClickListener() {
            public void onClick(View v) { openLast(true); }
        });
        creditBtn = Ui.smallButton(this, "Kaynakları kopyala", new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("kaynaklar", lastCredits));
                Toast.makeText(MainActivity.this, "Kopyalandı", Toast.LENGTH_SHORT).show();
            }
        });
        dr.addView(openBtn, Ui.lp(0, Ui.WRAP, 1f, 0, 0, Ui.dp(this, 6), 0));
        dr.addView(shareBtn, Ui.lp(0, Ui.WRAP, 1f, 0, 0, Ui.dp(this, 6), 0));
        dr.addView(creditBtn, Ui.lp(0, Ui.WRAP, 1.3f, 0, 0, 0, 0));
        dr.setVisibility(View.GONE);
        dr.setTag("doneRow");
        root.addView(dr);
        doneRow = dr;

        root.addView(Ui.smallButton(this, "Hata kaydını paylaş", new View.OnClickListener() {
            public void onClick(View v) {
                String t = readLogTail(6000);
                if (t.length() == 0) toast("Kayıt boş: hata kaydedilmemiş."); else shareText(t);
            }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 14), 0, 0));
        // alt imza
        TextView foot = Ui.text(this, "MM Dev Ekibi (dev.meraklimercek.com.tr/p/ekip.html)", 12, Ui.ACCENT);
        foot.setGravity(android.view.Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
        foot.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://dev.meraklimercek.com.tr/p/ekip.html"))); }
                catch (Exception e) { }
            }
        });
        root.addView(foot);

        FrameLayout frame = new FrameLayout(this);
        frame.addView(sv, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        busyBar = Ui.row(this);
        busyBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        busyBar.setBackgroundColor(0xFF1D4ED8);
        int bp = Ui.dp(this, 10);
        busyBar.setPadding(bp, bp, bp, bp);
        busyBar.setElevation(Ui.dp(this, 8));
        busySpin = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        busyBar.addView(busySpin, Ui.lp(Ui.dp(this, 22), Ui.dp(this, 22), 0, 0, 0, Ui.dp(this, 10), 0));
        busyTxt = Ui.text(this, "", 14, Color.WHITE);
        busyBar.addView(busyTxt, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        busyBtn = Ui.smallButton(this, "İptal", new View.OnClickListener() {
            public void onClick(View v) {
                if (busyActive) { cancel.set(true); busyBase = "İptal ediliyor..."; updateBusyText(); }
                else busyEnd();
            }
        });
        busyBar.addView(busyBtn, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 8), 0, 0, 0));
        busyBar.setVisibility(View.GONE);
        frame.addView(busyBar, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, android.view.Gravity.TOP));
        if (!splashShown) {
            splashShown = true;
            final View sp = buildSplash();
            frame.addView(sp, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            sp.setElevation(Ui.dp(this, 20));
            final Runnable hide = new Runnable() {
                boolean done = false;
                public void run() {
                    if (done) return;
                    done = true;
                    sp.animate().alpha(0f).setDuration(350).withEndAction(new Runnable() {
                        public void run() {
                            sp.setVisibility(View.GONE);
                            if (noApiKeys()) showApiWarning();
                        }
                    }).start();
                }
            };
            sp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hide.run(); } });
            Util.UI.postDelayed(hide, 2300);
        } else if (noApiKeys()) {
            Util.UI.post(new Runnable() { public void run() { showApiWarning(); } });
        }
        setContentView(frame);
        updateApiAlert();
        tts.cancel = cancel;
        uiBuilt = true;
    }

    // ======================================================================= üst şerit (bekleme / hata bildirimi)
    void updateBusyText() {
        long sec = (android.os.SystemClock.elapsedRealtime() - busyT0) / 1000;
        busyTxt.setText("⏳ " + busyBase + (busyPct >= 0 ? " %" + busyPct : "") + (sec >= 2 ? "  (" + sec + " sn)" : "") + "\nLütfen bekle...");
    }

    void busyStart(String msg, boolean cancellable) {
        cancel.set(false);
        busyActive = true;
        busyBase = msg;
        busyPct = -1;
        busyT0 = android.os.SystemClock.elapsedRealtime();
        busyBar.setBackgroundColor(0xFF1D4ED8);
        busySpin.setVisibility(View.VISIBLE);
        busyBtn.setText("İptal");
        busyBtn.setVisibility(cancellable ? View.VISIBLE : View.GONE);
        busyBar.setVisibility(View.VISIBLE);
        updateBusyText();
        Util.UI.removeCallbacks(busyTick);
        Util.UI.postDelayed(busyTick, 1000);
    }

    void busyMsg(String msg) {
        busyBase = msg;
        if (busyActive) updateBusyText();
    }

    void busyEnd() {
        busyActive = false;
        Util.UI.removeCallbacks(busyTick);
        busyBar.setVisibility(View.GONE);
    }

    /** Hata: şerit kırmızı olur, "Tamam"a basılana dek kalır. */
    void busyError(String msg) {
        busyActive = false;
        Util.UI.removeCallbacks(busyTick);
        busyBar.setBackgroundColor(0xFFB91C1C);
        busySpin.setVisibility(View.GONE);
        busyTxt.setText("⚠ " + msg);
        busyBtn.setText("Tamam");
        busyBtn.setVisibility(View.VISIBLE);
        busyBar.setVisibility(View.VISIBLE);
    }

    /** Başarı: yeşil şerit 3 sn görünüp kapanır. */
    void busyDone(String msg) {
        busyActive = false;
        Util.UI.removeCallbacks(busyTick);
        busyBar.setBackgroundColor(0xFF15803D);
        busySpin.setVisibility(View.GONE);
        busyTxt.setText("✔ " + msg);
        busyBtn.setVisibility(View.GONE);
        busyBar.setVisibility(View.VISIBLE);
        final View b = busyBar;
        Util.UI.postDelayed(new Runnable() {
            public void run() { if (!busyActive && busyBtn.getVisibility() != View.VISIBLE) b.setVisibility(View.GONE); }
        }, 3000);
    }

    String sampleText() {
        return Langs.sample(prefs.lang());
    }

    TextView statusSource;
    LinearLayout doneRow;

    TextView label(String s) {
        TextView t = Ui.text(this, s, 15, Ui.FG);
        t.setPadding(0, Ui.dp(this, 14), 0, 0);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    void updateSourceLabel() {
        String pid = prefs.primary();
        Providers.Info i = Providers.INFO.get(pid);
        String k = i.key && prefs.key(pid).length() == 0 ? "  ⚠ anahtar yok" : "";
        statusSource.setText("Görsel kaynağı: " + i.name + k);
    }

    void updateMusicLabel() {
        String m = prefs.music();
        String cr = prefs.musicCredit();
        musicLbl.setText(m.length() == 0 ? "Müzik yok" : "♪ " + (cr.length() > 0 ? cr : new File(m).getName()));
    }

    void setPreviewSize() {
        int[] p = PSIZES[prefs.format()];
        preview.setSize(p[0], p[1]);
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ======================================================================= ses motoru / sesler
    void refreshVoices() {
        final String lang = prefs.lang();
        Util.IO.execute(new Runnable() {
            public void run() {
                final int st = EdgeTts.isEdge(prefs.voice()) ? 0 : tts.langStatus(lang);
                final List<TtsHelper.VInfo> vl = tts.voices(lang);
                final List<String[]> engs = tts.engines();
                Util.UI.post(new Runnable() {
                    public void run() {
                        if (!uiBuilt) return;
                        voiceInfos.clear();
                        voiceInfos.addAll(vl);
                        voiceIds.clear();
                        for (TtsHelper.VInfo v : vl) voiceIds.add(v.id);
                        List<String> items = new ArrayList<String>();
                        items.add("Varsayılan ses");
                        items.addAll(voiceLabels());
                        voiceSp.setOnItemSelectedListener(null);
                        voiceSp.setAdapter(new android.widget.ArrayAdapter<String>(MainActivity.this, android.R.layout.simple_spinner_dropdown_item, items));
                        int sel = Math.max(0, voiceIds.indexOf(prefs.voice()) + 1);
                        voiceSp.setSelection(sel);
                        voiceSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                                String nv = pos == 0 ? "" : voiceIds.get(pos - 1);
                                if (!nv.equals(prefs.voice())) { prefs.setVoice(nv); invalidatePreview(); refreshVoices(); sampleVoice(nv, sampleText()); }
                            }
                            public void onNothingSelected(AdapterView<?> p) { }
                        });
                        engineList.clear();
                        engineList.addAll(engs);
                        List<String> en = new ArrayList<String>();
                        en.add("Varsayılan motor");
                        int esel = 0;
                        for (int i = 0; i < engineList.size(); i++) {
                            en.add(engineList.get(i)[1]);
                            if (engineList.get(i)[0].equals(prefs.ttsEngine())) esel = i + 1;
                        }
                        engineSp.setOnItemSelectedListener(null);
                        engineSp.setAdapter(new android.widget.ArrayAdapter<String>(MainActivity.this, android.R.layout.simple_spinner_dropdown_item, en));
                        engineSp.setSelection(esel);
                        engineSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                                String pkg = pos == 0 ? "" : engineList.get(pos - 1)[0];
                                if (!pkg.equals(prefs.ttsEngine()) && !exporting) {
                                    prefs.setTtsEngine(pkg);
                                    prefs.setVoice("");
                                    invalidatePreview();
                                    tts.shutdown();
                                    tts = new TtsHelper(MainActivity.this, pkg);
                                    tts.cancel = cancel;
                                    voicesBusy = true;
                                    busyStart("Ses motoru yükleniyor", false);
                                    refreshVoices();
                                }
                            }
                            public void onNothingSelected(AdapterView<?> p) { }
                        });
                        showTtsWarning(st);
                        if (voicesBusy) { voicesBusy = false; busyEnd(); }
                    }
                });
            }
        });
    }

    String[] namePool(String g, boolean en) {
        if (en) return g.equals("f") ? NAMES_EN_F : g.equals("m") ? NAMES_EN_M : NAMES_EN_U;
        return g.equals("f") ? NAMES_TR_F : g.equals("m") ? NAMES_TR_M : NAMES_TR_U;
    }

    String effGender(TtsHelper.VInfo v) {
        String g = prefs.voiceGender(v.id);
        return g.length() > 0 ? g : v.gender;
    }

    /** "★ Emel  (kadın · Edge, internet)" gibi etiketler. Ad, cinsiyete uygun havuzdan gelir. */
    List<String> voiceLabels() {
        List<String> out = new ArrayList<String>();
        boolean en = Langs.foreignNames(prefs.lang());
        int cf = 0, cm = 0, cu = 0;
        for (TtsHelper.VInfo v : voiceInfos) {
            String g = effGender(v);
            int idx = g.equals("f") ? cf++ : g.equals("m") ? cm++ : cu++;
            String custom = prefs.voiceName(v.id);
            String name;
            if (custom.length() > 0) name = custom;
            else if (v.edge) name = v.edgeName;
            else {
                String[] pool = namePool(g, en);
                name = pool[idx % pool.length] + (idx >= pool.length ? " " + (idx / pool.length + 1) : "");
            }
            String code;
            if (v.edge) code = "Edge";
            else {
                code = v.id.replaceAll("(?i)^[a-z]{2,3}[-_][a-z]{2,3}[-_]?", "").replace("-local", "").replace("-network", "");
                if (code.length() == 0) code = v.id;
                if (code.length() > 12) code = code.substring(0, 12);
            }
            String gt = g.equals("f") ? "kadın" : g.equals("m") ? "erkek" : "cinsiyet ?";
            boolean star = v.edge || v.quality >= 400;
            out.add((star ? "★ " : "") + name + "  (" + gt + " · " + code + (v.net ? ", internet" : "") + ")");
        }
        return out;
    }

    TtsHelper.VInfo infoOf(String id) {
        for (TtsHelper.VInfo v : voiceInfos) if (v.id.equals(id)) return v;
        return null;
    }

    void renameVoice() {
        int pos = voiceSp.getSelectedItemPosition();
        if (pos <= 0 || pos > voiceIds.size()) { toast("Önce bir ses seç (Varsayılan ses düzenlenemez)."); return; }
        final String id = voiceIds.get(pos - 1);
        final TtsHelper.VInfo vi = infoOf(id);
        LinearLayout box = Ui.col(this);
        int pd = Ui.dp(this, 16);
        box.setPadding(pd, Ui.dp(this, 8), pd, 0);
        final EditText e = Ui.edit(this, "Ses adı (örn. Ahmet Abi)", 1);
        e.setSingleLine(true);
        e.setText(prefs.voiceName(id));
        box.addView(e);
        final RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.HORIZONTAL);
        String cur = vi != null ? effGender(vi) : prefs.voiceGender(id);
        String[] gl = {"Kadın", "Erkek", "Bilmiyorum"};
        String[] gv = {"f", "m", ""};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(gl[i]);
            rb.setTextColor(Ui.FG);
            rb.setId(200 + i);
            rg.addView(rb);
            if (gv[i].equals(cur)) rb.setChecked(true);
        }
        box.addView(rg);
        final boolean en = Langs.foreignNames(prefs.lang());
        box.addView(Ui.smallButton(this, "▶ Bu sesi dinle (cinsiyetini kulağınla anla)", new View.OnClickListener() {
            public void onClick(View v) { sampleVoice(id, sampleText()); }
        }), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        new AlertDialog.Builder(this).setTitle("Ses adı ve cinsiyeti").setView(box)
                .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.setVoiceName(id, e.getText().toString());
                        int c = rg.getCheckedRadioButtonId() - 200;
                        prefs.setVoiceGender(id, c == 0 ? "f" : c == 1 ? "m" : "");
                        refreshVoices();
                    }
                }).setNegativeButton("Vazgeç", null).show();
    }

    /** Seçilen sesten kısa bir örnek çalar (kayıtlı ayarlardan bağımsız, verilen ses kimliğiyle). */
    void sampleVoice(final String id, final String sample) {
        if (exporting || preparing || busyActive) { toast("Bir işlem sürüyor, bitmesini bekle (üstteki şeride bak)."); return; }
        stopPlayback();
        busyStart(EdgeTts.isEdge(id) ? "Edge sesi işleniyor (internetten)" : "Ses işleniyor", true);
        final String lang = prefs.lang();
        final float rate = prefs.rate();
        Util.IO.execute(new Runnable() {
            public void run() {
                try {
                    final String fp = tts.synth(sample, lang, id, rate).getPath();
                    Util.UI.post(new Runnable() {
                        public void run() {
                            if (cancel.get()) { busyEnd(); toast("İptal edildi."); return; }
                            busyEnd();
                            playPath(fp);
                        }
                    });
                } catch (final Exception ex) {
                    Util.UI.post(new Runnable() {
                        public void run() {
                            if (cancel.get()) { busyEnd(); toast("İptal edildi."); return; }
                            busyError("Ses işlenemedi: " + ex.getMessage());
                        }
                    });
                }
            }
        });
    }

    // ======================================================================= çökme kaydı
    String readLogTail(int max) {
        try {
            File f = new File(getExternalFilesDir(null), "hata.log");
            if (!f.exists()) return "";
            long len = f.length();
            long skip = Math.max(0, len - max);
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                long sk = 0;
                while (sk < skip) { long n = in.skip(skip - sk); if (n <= 0) break; sk += n; }
                byte[] b = new byte[(int) (len - sk)];
                int o = 0;
                while (o < b.length) { int n = in.read(b, o, b.length - o); if (n <= 0) break; o += n; }
                return new String(b, 0, o, "UTF-8");
            } finally { in.close(); }
        } catch (Exception e) { return ""; }
    }

    void shareText(String t) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, t);
            startActivity(Intent.createChooser(i, "Hata kaydını gönder"));
        } catch (Exception e) { toast("Paylaşılamadı"); }
    }

    /** Uygulama önceki açılışta çöktüyse, kaydı gösterir: kopyala / paylaş. */
    void checkLastCrash() {
        try {
            File f = new File(getExternalFilesDir(null), "hata.log");
            if (!f.exists()) return;
            long len = f.length(), seen = prefs.logSeen();
            if (len < seen) seen = 0;
            if (len <= seen) return;
            String tail = readLogTail((int) Math.min(len - seen, 8000));
            prefs.setLogSeen(len);
            int i = tail.lastIndexOf("ÇÖKME");
            if (i < 0) return;
            String t = tail.substring(i);
            if (t.length() > 3500) t = t.substring(0, 3500);
            final String txt = t;
            new AlertDialog.Builder(this).setTitle("Uygulama daha önce kapandı")
                    .setMessage("Nedenini bulmam için aşağıdaki kaydı bana gönder ('Paylaş' ya da 'Kopyala').\n\n" + txt)
                    .setPositiveButton("Paylaş", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { shareText(txt); }
                    })
                    .setNeutralButton("Kopyala", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("hata", txt));
                                toast("Kopyalandı, bana yapıştır.");
                            } catch (Exception e) { }
                        }
                    })
                    .setNegativeButton("Kapat", null).show();
        } catch (Exception e) { }
    }

    void openMusicSearch() {
        stopPlayback();   // önizleme ya da başka ses çalıyorsa durdur: iki oynatıcı aynı anda çalışmasın
        if (player != null) { try { player.release(); } catch (Exception e) { } player = null; }
        new MusicDialog(this, new MusicDialog.Result() {
            public void picked(File f, String credit) {
                prefs.setMusic(f.getPath());
                prefs.setMusicCredit(credit);
                updateMusicLabel();
                invalidatePreview();
                busyDone("Müzik eklendi. Kaynak bilgisi 'Kaynakları kopyala'ya yazılır.");
            }
        }).show(prefs.lang().equals("en") ? "calm" : "calm ambient");
    }

    void playMusicPreview() {
        String m = prefs.music();
        if (m.length() == 0 || !new File(m).exists()) { toast("Önce bir müzik seç."); return; }
        if (player != null && player.isPlaying()) {
            try { player.release(); } catch (Exception e) { }
            player = null;
            return;
        }
        playPath(m);
    }

    void playPath(String fp) {
        try {
            if (player != null) { try { player.release(); } catch (Exception e) { } player = null; }
            player = new MediaPlayer();
            player.setDataSource(fp);
            player.prepare();
            player.start();
            statusLbl.setText("");
        } catch (Exception e) { statusLbl.setText("Çalınamadı: " + e.getMessage()); }
    }

    void showTtsWarning(int st) {
        warnBox.removeAllViews();
        if (st <= 0) return;
        LinearLayout c = Ui.col(this);
        c.setBackground(Ui.round(Ui.WARN_BG, 10, this));
        c.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        String lg = Langs.trName(prefs.lang());
        c.addView(Ui.text(this, st == 1
                ? "Telefonda " + lg + " ses verisi yüklü değil. Ayarlar > Metinden sese > Google > Dil verisini yükle."
                : "Telefonda " + lg + " seslendirme desteklenmiyor ya da ses motoru yok. Google 'Konuşma Servisi'ni kur.", 12, Ui.WARN_FG));
        c.addView(Ui.smallButton(this, "Ses ayarlarını aç", new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
                catch (Exception e) {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Exception e2) { }
                }
            }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        warnBox.addView(c, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 8), 0, 0));
    }

    // ======================================================================= senaryo / sahneler
    Scene newScene(String text) {
        Scene s = new Scene();
        s.text = Util.stripHints(text);
        s.kw = text.length() > 0 ? Util.guessKeywords(text, prefs.lang().equals("tr")) : "";
        s.trans = prefs.defTrans();
        return s;
    }

    void splitScript() {
        String t = script.getText().toString();
        List<String> parts = Util.splitScenes(t, 40);
        if (parts.isEmpty()) { toast("Önce bir metin yaz."); return; }
        if (!scenes.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Mevcut sahnelerin yerine geçsin mi?")
                    .setMessage("Şu anki sahneler ve seçtiğin görseller silinir.")
                    .setPositiveButton("Evet", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { doSplit(); }
                    }).setNegativeButton("Hayır", null).show();
        } else doSplit();
    }

    void doSplit() {
        List<String> parts = Util.splitScenes(script.getText().toString(), 40);
        scenes.clear();
        for (String p : parts) scenes.add(newScene(p));
        refreshFixed();
        invalidatePreview();
        rebuildScenes();
        saveProject();
        toast(scenes.size() + " sahne oluştu. Şimdi 'Görselleri otomatik bul'a bas.");
    }

    void confirmClear() {
        new AlertDialog.Builder(this).setTitle("Hepsini temizle?")
                .setPositiveButton("Evet", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        scenes.clear(); script.setText(""); invalidatePreview(); rebuildScenes(); saveProject();
                    }
                }).setNegativeButton("Hayır", null).show();
    }

    void rebuildScenes() {
        sceneBox.removeAllViews();
        if (scenes.isEmpty()) {
            sceneBox.addView(Ui.text(this, "Henüz sahne yok. Metni yazıp 'Sahnelere böl'e bas.", 12, Ui.MUTED));
            return;
        }
        for (int i = 0; i < scenes.size(); i++) sceneBox.addView(sceneCard(i), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 8), 0, 0));
    }

    View sceneCard(final int idx) {
        final Scene s = scenes.get(idx);
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.round(Ui.CARD, 12, this));
        int p = Ui.dp(this, 10);
        card.setPadding(p, p, p, p);

        LinearLayout h = Ui.row(this);
        h.addView(Ui.text(this, s.fixed.equals("intro") ? "🔒 Sabit giriş klibi" : s.fixed.equals("outro") ? "🔒 Sabit çıkış klibi" : "Sahne " + (idx + 1), 14, Ui.FG), Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        h.addView(Ui.smallButton(this, "✎", new View.OnClickListener() {
            public void onClick(View v) { goEdit(idx); }
        }));
        h.addView(Ui.smallButton(this, "⧉", new View.OnClickListener() {
            public void onClick(View v) { duplicateScene(idx); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        h.addView(Ui.smallButton(this, "↑", new View.OnClickListener() {
            public void onClick(View v) { move(idx, -1); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        h.addView(Ui.smallButton(this, "↓", new View.OnClickListener() {
            public void onClick(View v) { move(idx, 1); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        h.addView(Ui.smallButton(this, "✕", new View.OnClickListener() {
            public void onClick(View v) {
                scenes.remove(idx); invalidatePreview(); rebuildScenes(); saveProject();
            }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        card.addView(h);

        EditText te = Ui.edit(this, "Sahne metni", 2);
        te.setText(s.text);
        te.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(Editable e) {
                s.text = e.toString();
                String hh = Util.hintOf(s.text);
                if (hh.length() > 0) s.kw = Util.trLower(hh);
                invalidatePreview();
            }
        });
        card.addView(te, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));

        // görsel / video klipleri: her birinin süresi ayrı (boş = otomatik)
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = Ui.row(this);
        strip.setGravity(android.view.Gravity.TOP);
        for (Clip c : s.clips) strip.addView(clipTile(s, c), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, 0, Ui.dp(this, 8), 0));
        if (s.clips.size() < MAX_CLIPS) {
            Button add = Ui.smallButton(this, "＋ Ekle", new View.OnClickListener() {
                public void onClick(View v) { chooseMedia(s, null); }
            });
            strip.addView(add, Ui.lp(Ui.dp(this, 80), Ui.dp(this, 58), 0, 0, 0, 0, 0));
        }
        hs.addView(strip);
        card.addView(hs, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        card.addView(Ui.text(this, s.clips.isEmpty()
                ? "Görsel yok: 'Görselleri otomatik bul' ya da ＋ Ekle."
                : "Klibe dokun: değiştir / sil / sırala. Altındaki kutu süre (sn); boş = otomatik.", 10, Ui.MUTED));

        LinearLayout k = Ui.row(this);
        EditText ke = Ui.edit(this, "Arama kelimesi", 1);
        ke.setSingleLine(true);
        ke.setText(s.kw);
        ke.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(Editable e) { s.kw = e.toString(); }
        });
        k.addView(ke, Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 6), Ui.dp(this, 6), 0));
        k.addView(Ui.smallButton(this, "＋ Görsel…", new View.OnClickListener() {
            public void onClick(View v) { chooseMedia(s, null); }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
        card.addView(k);

        // ses
        LinearLayout a = Ui.row(this);
        Spinner vs = Ui.spinner(this, Arrays.asList(VLABELS));
        vs.setSelection(Math.max(0, Arrays.asList(VMODES).indexOf(s.vmode)));
        vs.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> pp, View v, int pos, long id) {
                if (!VMODES[pos].equals(s.vmode)) { s.vmode = VMODES[pos]; invalidatePreview(); rebuildScenes(); }
            }
            public void onNothingSelected(AdapterView<?> pp) { }
        });
        a.addView(vs, Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), 0, 0));
        if (s.vmode.equals("ai")) {
            a.addView(Ui.smallButton(this, "▶ Dinle", new View.OnClickListener() {
                public void onClick(View v) { listen(s); }
            }));
        } else if (s.vmode.equals("rec")) {
            a.addView(Ui.smallButton(this, "● Kaydet", new View.OnClickListener() {
                public void onClick(View v) { recordFor(s); }
            }));
            a.addView(Ui.smallButton(this, "▶", new View.OnClickListener() {
                public void onClick(View v) { listen(s); }
            }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        } else if (s.vmode.equals("file")) {
            a.addView(Ui.smallButton(this, "Dosya seç", new View.OnClickListener() {
                public void onClick(View v) { pendingScene = s; pickAudio(REQ_SCENE_AUDIO); }
            }));
            a.addView(Ui.smallButton(this, "▶", new View.OnClickListener() {
                public void onClick(View v) { listen(s); }
            }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        } else {
            final EditText de = Ui.edit(this, "sn", 1);
            de.setSingleLine(true);
            de.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            de.setText(String.valueOf(s.silentDur));
            de.setMinWidth(Ui.dp(this, 64));
            de.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence x, int b, int c, int d) { }
                public void onTextChanged(CharSequence x, int b, int c, int d) { }
                public void afterTextChanged(Editable e) {
                    try { s.silentDur = Math.max(1.0, Math.min(60.0, Double.parseDouble(e.toString()))); invalidatePreview(); } catch (Exception ex) { }
                }
            });
            a.addView(de);
            a.addView(Ui.text(this, " sn", 12, Ui.MUTED));
        }
        card.addView(a);
        if ((s.vmode.equals("rec") || s.vmode.equals("file")) && s.audioPath.length() == 0)
            card.addView(Ui.text(this, "Henüz ses yok.", 11, Ui.WARN_FG));
        String cr = creditsOf(s);
        if (cr.length() > 0) card.addView(Ui.text(this, "Kaynak: " + cr, 10, Ui.MUTED));

        // geçiş
        LinearLayout t = Ui.row(this);
        if (idx < scenes.size() - 1) {
            t.addView(Ui.text(this, "Sonraki geçiş:", 12, Ui.MUTED));
            Spinner ts = Ui.spinner(this, Arrays.asList(Lay.TRANS_LABELS));
            ts.setSelection(Math.max(0, Arrays.asList(Lay.TRANS_IDS).indexOf(s.trans)));
            ts.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> pp, View v, int pos, long id) {
                    if (!Lay.TRANS_IDS[pos].equals(s.trans)) { s.trans = Lay.TRANS_IDS[pos]; invalidatePreview(); }
                }
                public void onNothingSelected(AdapterView<?> pp) { }
            });
            t.addView(ts, Ui.lp(0, Ui.WRAP, 1f, Ui.dp(this, 6), 0, 0, 0));
        } else t.addView(new View(this), Ui.lp(0, 1, 1f, 0, 0, 0, 0));
        CheckBox kb = new CheckBox(this);
        kb.setText("Yakınlaşma");
        kb.setTextColor(Ui.FG);
        kb.setChecked(s.kb);
        kb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean on) { s.kb = on; invalidatePreview(); }
        });
        t.addView(kb);
        card.addView(t);
        return card;
    }

    void move(int idx, int d) {
        int j = idx + d;
        if (j < 0 || j >= scenes.size()) return;
        Scene s = scenes.remove(idx);
        scenes.add(j, s);
        invalidatePreview();
        rebuildScenes();
        saveProject();
    }

    void loadThumb(final ImageView iv, final Clip c) {
        iv.setImageBitmap(null);
        if (c.media.length() == 0) return;
        final String path = c.media;
        final boolean video = "video".equals(c.kind);
        iv.setTag(path);
        Util.IO.execute(new Runnable() {
            public void run() {
                Bitmap b = null;
                try {
                    if (video) {
                        MediaMetadataRetriever r = new MediaMetadataRetriever();
                        r.setDataSource(path);
                        b = r.getFrameAtTime(0);
                        r.release();
                    } else {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(path, o);
                        int sm = 1;
                        while (Math.max(o.outWidth, o.outHeight) / (sm * 2) >= 300) sm *= 2;
                        o = new BitmapFactory.Options();
                        o.inSampleSize = sm;
                        b = BitmapFactory.decodeFile(path, o);
                    }
                } catch (Throwable e) { }
                final Bitmap fb = b;
                Util.UI.post(new Runnable() {
                    public void run() { if (path.equals(iv.getTag()) && fb != null) iv.setImageBitmap(fb); }
                });
            }
        });
    }

    static String fmtDur(double d) {
        return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    /** Bir klibin küçük resmi + altında süre kutusu. */
    View clipTile(final Scene s, final Clip c) {
        LinearLayout col = Ui.col(this);
        int tw = Ui.dp(this, 88);
        FrameLayout fl = new FrameLayout(this);
        final ImageView th = new ImageView(this);
        th.setScaleType(ImageView.ScaleType.CENTER_CROP);
        th.setBackgroundColor(Ui.EDIT);
        th.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clipMenu(s, c); }
        });
        fl.addView(th, new FrameLayout.LayoutParams(tw, Ui.dp(this, 58)));
        if ("video".equals(c.kind)) {
            TextView tag = Ui.text(this, " ▶ ", 12, Color.WHITE);
            tag.setBackgroundColor(0xAA000000);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
            lp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
            fl.addView(tag, lp);
        }
        loadThumb(th, c);
        col.addView(fl);
        EditText de = Ui.edit(this, "oto sn", 1);
        de.setSingleLine(true);
        de.setTextSize(12);
        de.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        de.setText(c.dur > 0 ? fmtDur(c.dur) : "");
        de.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence x, int b, int cc, int d) { }
            public void onTextChanged(CharSequence x, int b, int cc, int d) { }
            public void afterTextChanged(Editable e) {
                String t = e.toString().trim().replace(',', '.');
                try {
                    c.dur = t.length() == 0 ? 0 : Math.max(0.5, Math.min(120.0, Double.parseDouble(t)));
                    invalidatePreview();
                } catch (Exception ex) { }
            }
        });
        col.addView(de, Ui.lp(tw, Ui.WRAP, 0, 0, Ui.dp(this, 3), 0, 0));
        return col;
    }

    void clipMenu(final Scene s, final Clip c) {
        final int pos = s.clips.indexOf(c);
        new AlertDialog.Builder(this).setTitle("Klip " + (pos + 1) + (c.credit.length() > 0 ? "  (" + c.credit + ")" : ""))
                .setItems(new String[]{"Kaynaklardan değiştir", "Telefondan değiştir (galeri)", "← Öne al", "→ Arkaya al", "Çerçeveyi sıfırla (kaydırma/yakınlaştırma)", "Sil"},
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                if (which == 0) searchMedia(s, c);
                                else if (which == 1) galleryMedia(s, c);
                                else if (which == 2 || which == 3) {
                                    int j = pos + (which == 2 ? -1 : 1);
                                    if (pos < 0 || j < 0 || j >= s.clips.size()) return;
                                    s.clips.remove(pos);
                                    s.clips.add(j, c);
                                    invalidatePreview(); rebuildScenes(); saveProject();
                                } else if (which == 4) {
                                    c.resetFrame();
                                    refreshFrame(); saveProject();
                                } else {
                                    s.clips.remove(c);
                                    invalidatePreview(); rebuildScenes(); saveProject();
                                }
                            }
                        }).show();
    }

    // ======================================================================= görsel seçimi
    /** target == null: yeni klip ekler; değilse o klibi değiştirir. */
    void chooseMedia(final Scene s, final Clip target) {
        if (target == null && s.clips.size() >= MAX_CLIPS) { toast("Bir sahneye en fazla " + MAX_CLIPS + " klip eklenir."); return; }
        new AlertDialog.Builder(this).setTitle(target == null ? "Görsel / video ekle" : "Görsel / video")
                .setItems(new String[]{"Kaynaklardan ara", "Telefondan seç (galeri)"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) searchMedia(s, target); else galleryMedia(s, target);
                    }
                }).show();
    }

    void searchMedia(final Scene s, final Clip target) {
        new GalleryDialog(MainActivity.this, prefs, prefs.format() == 1, new GalleryDialog.Result() {
            public void picked(File f, String kind, Providers.Item it) {
                applyMedia(s, target, f.getPath(), kind.equals("video") ? "video" : "image",
                        it.credit == null ? "" : it.credit, it.src == null ? "" : it.src, it.dl == null ? "" : it.dl);
            }
        }).show(s.kw.length() > 0 ? s.kw : Util.guessKeywords(s.text, prefs.lang().equals("tr")));
    }

    void galleryMedia(Scene s, Clip target) {
        pendingScene = s;
        pendingClip = target;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        startActivityForResult(i, REQ_MEDIA);
    }

    void applyMedia(Scene s, Clip target, String path, String kind, String credit, String src, String dl) {
        Clip c = target;
        if (c == null) {
            if (s.clips.size() >= MAX_CLIPS) { toast("Bir sahneye en fazla " + MAX_CLIPS + " klip eklenir."); return; }
            c = new Clip();
            s.clips.add(c);
        } else c.resetFrame();
        c.media = path; c.kind = kind; c.credit = credit; c.src = src; c.dl = dl;
        invalidatePreview(); rebuildScenes(); saveProject();
    }

    String creditsOf(Scene s) {
        StringBuilder sb = new StringBuilder();
        Set<String> seen = new HashSet<String>();
        for (Clip c : s.clips) if (c.credit.length() > 0 && seen.add(c.credit)) { if (sb.length() > 0) sb.append(", "); sb.append(c.credit); }
        return sb.toString();
    }

    void duplicateScene(int idx) {
        try {
            Scene c = Scene.fromJson(scenes.get(idx).toJson());
            c.fixed = "";
            scenes.add(idx + 1, c);
            invalidatePreview(); rebuildScenes(); saveProject();
        } catch (Exception e) { toast("Çoğaltılamadı: " + e.getMessage()); }
    }

    // ======================================================================= açılış ekranı, API uyarısı
    View buildSplash() {
        LinearLayout box = Ui.col(this);
        box.setBackgroundColor(0xFF0F172A);
        box.setGravity(android.view.Gravity.CENTER);
        final int sz = Ui.dp(this, 110);
        View logo = new View(this) {
            final Paint pa = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                pa.setColor(0xFF3B82F6);
                c.drawRoundRect(new RectF(0, 0, w, h), w * 0.24f, w * 0.24f, pa);
                pa.setColor(0xFFFFFFFF);
                android.graphics.Path pt = new android.graphics.Path();
                pt.moveTo(w * 0.38f, h * 0.28f);
                pt.lineTo(w * 0.38f, h * 0.72f);
                pt.lineTo(w * 0.74f, h * 0.50f);
                pt.close();
                c.drawPath(pt, pa);
                pa.setColor(0x66FFFFFF);
                c.drawRoundRect(new RectF(w * 0.18f, h * 0.84f, w * 0.82f, h * 0.90f), h * 0.03f, h * 0.03f, pa);
            }
        };
        box.addView(logo, Ui.lp(sz, sz, 0, 0, 0, 0, Ui.dp(this, 22)));
        TextView t1 = Ui.text(this, "MM VİDEO", 30, 0xFFFFFFFF);
        t1.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t1.setGravity(android.view.Gravity.CENTER);
        box.addView(t1);
        TextView t2 = Ui.text(this, "Yaz, seslendir, videoya dönüştür", 13, 0xFF94A3B8);
        t2.setGravity(android.view.Gravity.CENTER);
        t2.setPadding(0, Ui.dp(this, 6), 0, 0);
        box.addView(t2);
        TextView t3 = Ui.text(this, "MM Dev Ekibi", 14, 0xFF60A5FA);
        t3.setGravity(android.view.Gravity.CENTER);
        t3.setPadding(0, Ui.dp(this, 36), 0, 0);
        box.addView(t3);
        box.setClickable(true);
        return box;
    }

    /** Hiç görsel API anahtarı (Pixabay/Pexels/Unsplash) girilmemiş mi? */
    boolean noApiKeys() {
        for (String pid : Providers.ORDER) {
            Providers.Info i = Providers.INFO.get(pid);
            if (i.key && prefs.key(pid).length() > 0) return false;
        }
        return true;
    }

    void openApiSettings() {
        SettingsDialog.show(MainActivity.this, prefs, new Runnable() { public void run() { updateSourceLabel(); updateApiAlert(); } });
    }

    /** Anahtar yoksa ⚙ API düğmesi kırmızı yanıp söner. */
    void updateApiAlert() {
        if (apiBtn == null) return;
        boolean need = noApiKeys();
        if (need && !apiBlinkOn) {
            apiBlinkOn = true;
            Util.UI.post(new Runnable() {
                public void run() {
                    if (!apiBlinkOn || apiBtn == null) return;
                    apiBlinkState = !apiBlinkState;
                    Ui.setBg(apiBtn, apiBlinkState ? Ui.BAD : Ui.BTN2, MainActivity.this);
                    apiBtn.setText(apiBlinkState ? "⚠ API ekle" : "⚙ API");
                    Util.UI.postDelayed(this, 650);
                }
            });
        } else if (!need && apiBlinkOn) {
            apiBlinkOn = false;
            Ui.setBg(apiBtn, Ui.BTN2, this);
            apiBtn.setText("⚙ API");
        }
    }

    void showApiWarning() {
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setTitle("⚠ Görsel API anahtarı yok")
                .setMessage("Pixabay, Pexels ya da Unsplash için ücretsiz bir API anahtarı girmedin. Anahtar olmadan yalnız Openverse (sadece fotoğraf, video yok) çalışır.\n\nAnahtar ücretsiz ve 2 dakikada alınır; kılavuzda direkt bağlantılar var.")
                .setPositiveButton("Şimdi ekle", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { openApiSettings(); }
                })
                .setNeutralButton("Nasıl alınır?", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { HelpDialog.show(MainActivity.this); }
                })
                .setNegativeButton("Sonra", null).show();
    }

    // ======================================================================= senaryo etiket düğmeleri
    /** Etiketi imlecin olduğu yere koyar (önce boşluk, sonra boşluk bırakır). */
    void insertTag(String tag) {
        Editable ed = script.getText();
        int st = script.getSelectionStart();
        if (st < 0 || st > ed.length()) st = ed.length();
        String ins = (st > 0 && !Character.isWhitespace(ed.charAt(st - 1)) ? " " : "") + tag + " ";
        ed.insert(st, ins);
        script.requestFocus();
        script.setSelection(Math.min(ed.length(), st + ins.length()));
    }

    void askPause() {
        final EditText et = Ui.edit(this, "saniye", 1);
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText("2");
        et.selectAll();
        LinearLayout box = Ui.col(this);
        int p = Ui.dp(this, 16);
        box.setPadding(p, p / 2, p, 0);
        box.addView(Ui.text(this, "Kaç saniye sessiz kalsın? (0,2 - 10)", 12, Ui.MUTED));
        box.addView(et);
        LinearLayout q = Ui.row(this);
        String[] pre = {"0,5", "1", "2", "3", "5"};
        for (int i = 0; i < pre.length; i++) {
            final String pv = pre[i];
            q.addView(Ui.smallButton(this, pv + " sn", new View.OnClickListener() {
                public void onClick(View v) { et.setText(pv); et.setSelection(et.getText().length()); }
            }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, 0, Ui.dp(this, 6), Ui.dp(this, 4), 0));
        }
        box.addView(q);
        new AlertDialog.Builder(this).setTitle("⏱ Duraklama ekle").setView(box)
                .setPositiveButton("Ekle", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        double v;
                        try { v = Double.parseDouble(et.getText().toString().trim().replace(',', '.')); } catch (Exception e) { toast("Geçerli bir sayı yaz."); return; }
                        v = Math.max(0.2, Math.min(10.0, v));
                        String num = v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf(v).replace('.', ',');
                        insertTag("[ara" + num + "]");
                    }
                })
                .setNegativeButton("Vazgeç", null).show();
    }

    void askVisual() {
        final EditText et = Ui.edit(this, "örn. gün batımı deniz", 1);
        et.setSingleLine(true);
        int a = script.getSelectionStart(), b = script.getSelectionEnd();
        if (a >= 0 && b > a) et.setText(script.getText().subSequence(Math.min(a, b), Math.max(a, b)).toString().trim());
        LinearLayout box = Ui.col(this);
        int p = Ui.dp(this, 16);
        box.setPadding(p, p / 2, p, 0);
        box.addView(Ui.text(this, "Bu sahne için hangi görsel aransın? (1-3 kelime iyi sonuç verir)", 12, Ui.MUTED));
        box.addView(et);
        new AlertDialog.Builder(this).setTitle("🖼 Görsel kelimesi").setView(box)
                .setPositiveButton("Ekle", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String t = et.getText().toString().replace("[", "").replace("]", "").trim();
                        if (t.length() == 0) { toast("Bir kelime yaz."); return; }
                        insertTag("[" + t + "]");
                    }
                })
                .setNegativeButton("Vazgeç", null).show();
    }

    void clearTags() {
        final String cur = script.getText().toString();
        if (cur.indexOf('[') < 0) { toast("Metinde etiket yok."); return; }
        new AlertDialog.Builder(this).setTitle("Etiketleri sil?")
                .setMessage("Metindeki tüm [köşeli] etiketler (ara, görsel, soru, ünlem) silinir. Yazılar kalır.")
                .setPositiveButton("Sil", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { script.setText(Util.stripAllTags(cur)); }
                })
                .setNegativeButton("Vazgeç", null).show();
    }

    // ======================================================================= sabit giriş / çıkış klibi
    TextView fxInfoIntro, fxInfoOutro;

    void buildFixedUi(LinearLayout root) {
        root.addView(Ui.text(this, "Sabit giriş / çıkış klibi (örn. kanal reklamı). Bir kez seç, her videoya otomatik eklenir.", 11, Ui.MUTED));
        root.addView(fixedRow("intro", "Giriş"), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 4), 0, 0));
        root.addView(fixedRow("outro", "Çıkış"), Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 4), 0, Ui.dp(this, 6)));
        updateFixedUi();
    }

    View fixedRow(final String slot, String title) {
        LinearLayout box = Ui.col(this);
        box.setBackground(Ui.round(Ui.CARD, 10, this));
        int p = Ui.dp(this, 8);
        box.setPadding(p, p, p, p);
        LinearLayout r1 = Ui.row(this);
        final CheckBox cb = new CheckBox(this);
        cb.setText(title + " klibi");
        cb.setTextColor(Ui.FG);
        cb.setChecked(prefs.fxOn(slot));
        cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (on == prefs.fxOn(slot)) return;
                prefs.setFxOn(slot, on);
                refreshFixed(); invalidatePreview(); rebuildScenes(); saveProject(); updateFixedUi();
            }
        });
        r1.addView(cb, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        r1.addView(Ui.smallButton(this, "Seç…", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
                startActivityForResult(i, slot.equals("intro") ? REQ_INTRO : REQ_OUTRO);
            }
        }));
        r1.addView(Ui.smallButton(this, "Kaldır", new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setFx(slot, "", "");
                refreshFixed(); invalidatePreview(); rebuildScenes(); saveProject(); updateFixedUi();
            }
        }), Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        box.addView(r1);
        if (slot.equals("intro")) {
            final CheckBox second = new CheckBox(this);
            second.setText("2. sırada göster (1. sahne önce gelsin)");
            second.setTextColor(Ui.FG);
            second.setTextSize(12);
            second.setChecked(prefs.introSecond());
            second.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                    if (on == prefs.introSecond()) return;
                    prefs.setIntroSecond(on);
                    refreshFixed(); invalidatePreview(); rebuildScenes(); saveProject();
                }
            });
            box.addView(second);
        }
        LinearLayout r2 = Ui.row(this);
        TextView info = Ui.text(this, "", 11, Ui.MUTED);
        if (slot.equals("intro")) fxInfoIntro = info; else fxInfoOutro = info;
        r2.addView(info, Ui.lp(0, Ui.WRAP, 1f, 0, 0, 0, 0));
        r2.addView(Ui.text(this, "Süre (sn):", 11, Ui.MUTED));
        final EditText de = Ui.edit(this, "4", 1);
        de.setSingleLine(true);
        de.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        de.setText(String.valueOf(prefs.fxDur(slot)).replaceAll("\\.0$", ""));
        de.setMinWidth(Ui.dp(this, 48));
        final Runnable applyDur = new Runnable() {
            public void run() {
                try {
                    float d = Float.parseFloat(de.getText().toString().trim().replace(',', '.'));
                    d = Math.max(1f, Math.min(30f, d));
                    prefs.setFxDur(slot, d);
                    refreshFixed(); invalidatePreview(); rebuildScenes(); saveProject();
                    toast((slot.equals("intro") ? "Giriş" : "Çıkış") + " klibi süresi: " + (d == (int) d ? String.valueOf((int) d) : String.valueOf(d)) + " sn");
                } catch (Exception e) { }
            }
        };
        de.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            public void onTextChanged(CharSequence c, int a, int b, int d) { }
            public void afterTextChanged(android.text.Editable e) {
                Util.UI.removeCallbacks(applyDur);
                Util.UI.postDelayed(applyDur, 900);   // yazmayı bitirince uygula
            }
        });
        r2.addView(de, Ui.lp(Ui.WRAP, Ui.WRAP, 0, Ui.dp(this, 4), 0, 0, 0));
        box.addView(r2);
        return box;
    }

    void updateFixedUi() {
        String[] slots = {"intro", "outro"};
        for (int i = 0; i < 2; i++) {
            TextView t = i == 0 ? fxInfoIntro : fxInfoOutro;
            if (t == null) continue;
            String pth = prefs.fxPath(slots[i]);
            if (pth.length() == 0 || !new File(pth).exists()) t.setText("Seçilmedi");
            else t.setText(prefs.fxKind(slots[i]).equals("video") ? "🎬 video seçili" : "🖼 fotoğraf seçili");
        }
    }

    /** Ayara göre sahne listesinin başına/sonuna sabit klipleri koyar (eskileri silip yeniden kurar). */
    void refreshFixed() {
        for (int i = scenes.size() - 1; i >= 0; i--) if (scenes.get(i).fixed.length() > 0) scenes.remove(i);
        boolean hasBody = !scenes.isEmpty();
        Scene in = hasBody ? makeFixed("intro") : null;
        Scene out = hasBody ? makeFixed("outro") : null;
        if (in != null) scenes.add(prefs.introSecond() && !scenes.isEmpty() ? 1 : 0, in);
        if (out != null) scenes.add(out);
    }

    Scene makeFixed(String slot) {
        if (!prefs.fxOn(slot)) return null;
        String path = prefs.fxPath(slot);
        if (path.length() == 0 || !new File(path).exists()) return null;
        boolean video = prefs.fxKind(slot).equals("video");
        Scene s = new Scene();
        s.fixed = slot;
        s.trans = prefs.defTrans();
        s.kb = false;
        Clip c = new Clip();
        c.media = path; c.kind = video ? "video" : "image";
        s.clips.add(c);
        double dur = prefs.fxDur(slot);
        s.vmode = "none";
        boolean userDur = prefs.sp.contains("fx_" + slot + "_dur");
        if (video) {
            dur = 0;
            boolean hasAudio = false;
            try {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                r.setDataSource(path);
                String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                String ha = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                r.release();
                if (d != null) dur = Long.parseLong(d) / 1000.0;
                hasAudio = "yes".equals(ha);
            } catch (Throwable e) { }
            if (dur < 1) dur = 4;
            dur = Math.min(dur, 30);
            if (userDur && prefs.fxDur(slot) < dur - 0.2) { dur = prefs.fxDur(slot); hasAudio = false; } // kısaltıldı: sessiz
            if (hasAudio) { s.vmode = "file"; s.audioPath = path; }
        }
        s.silentDur = dur;
        c.dur = 0;
        return s;
    }

    void pickAudio(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        startActivityForResult(i, req);
    }

    @Override
    protected void onActivityResult(final int req, int res, final Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final Scene s = pendingScene;
        final Clip pclip = pendingClip;
        Util.IO.execute(new Runnable() {
            public void run() {
                try {
                    String mime = getContentResolver().getType(uri);
                    if (mime == null) mime = "";
                    if (req == REQ_MEDIA && s != null) {
                        boolean video = mime.startsWith("video");
                        final File f = Util.copyUri(MainActivity.this, uri, new File(getFilesDir(), "galeri"), video ? ".mp4" : ".jpg");
                        final boolean fv = video;
                        Util.UI.post(new Runnable() {
                            public void run() { applyMedia(s, pclip, f.getPath(), fv ? "video" : "image", "", "", ""); }
                        });
                    } else if (req == REQ_SCENE_AUDIO && s != null) {
                        final File f = Util.copyUri(MainActivity.this, uri, new File(getFilesDir(), "ses"), ".aud");
                        Util.UI.post(new Runnable() {
                            public void run() { s.audioPath = f.getPath(); s.vmode = "file"; invalidatePreview(); rebuildScenes(); saveProject(); }
                        });
                    } else if (req == REQ_INTRO || req == REQ_OUTRO) {
                        final String slot = req == REQ_INTRO ? "intro" : "outro";
                        final boolean video = mime.startsWith("video");
                        final File f = Util.copyUri(MainActivity.this, uri, new File(getFilesDir(), "sabit"), video ? ".mp4" : ".jpg");
                        Util.UI.post(new Runnable() {
                            public void run() {
                                prefs.setFx(slot, f.getPath(), video ? "video" : "image");
                                prefs.setFxOn(slot, true);
                                refreshFixed(); invalidatePreview(); rebuildScenes(); saveProject(); updateFixedUi();
                                toast(slot.equals("intro") ? "Giriş klibi ayarlandı." : "Çıkış klibi ayarlandı.");
                            }
                        });
                    } else if (req == REQ_MUSIC) {
                        final File f = Util.copyUri(MainActivity.this, uri, new File(getFilesDir(), "muzik"), ".aud");
                        Util.UI.post(new Runnable() {
                            public void run() { prefs.setMusic(f.getPath()); prefs.setMusicCredit(""); updateMusicLabel(); invalidatePreview(); }
                        });
                    }
                } catch (final Exception e) {
                    Util.UI.post(new Runnable() { public void run() { toast("Dosya alınamadı: " + e.getMessage()); } });
                }
            }
        });
    }

    // ======================================================================= otomatik görsel
    void autoFill() {
        if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
        final Map<String, String> keys = new HashMap<String, String>();
        for (String p : Providers.ORDER) keys.put(p, prefs.key(p));
        if (!Providers.any(keys)) {
            new AlertDialog.Builder(this).setTitle("API anahtarı gerekli")
                    .setMessage("Görselleri otomatik bulmak için en az bir kaynağın anahtarı lazım (Pixabay en kolayı). Openverse anahtarsız çalışır ama yalnız fotoğraf verir.")
                    .setPositiveButton("API ayarları", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            SettingsDialog.show(MainActivity.this, prefs, new Runnable() { public void run() { updateSourceLabel(); } });
                        }
                    }).setNegativeButton("Kapat", null).show();
            return;
        }
        final List<String> order = Providers.orderFor(prefs.primary());
        final boolean vertical = prefs.format() == 1;
        final boolean wantVideo = prefs.useVideo();
        final String lang = prefs.lang();
        final List<Scene> todo = new ArrayList<Scene>();
        for (Scene s : scenes) if (s.clips.isEmpty()) todo.add(s);
        if (todo.isEmpty()) { toast("Tüm sahnelerde zaten görsel var."); return; }
        setBusy(true, "Görseller aranıyor...");
        Util.IO.execute(new Runnable() {
            public void run() {
                Set<String> used = new HashSet<String>();
                for (Scene s : scenes) for (Clip c : s.clips) if (c.src.length() > 0) used.add(c.media);
                int done = 0, fail = 0;
                String lastErr = "";
                for (final Scene s : todo) {
                    if (cancel.get()) break;
                    String q = s.kw.trim().length() > 0 ? s.kw.trim() : Util.guessKeywords(s.text, lang.equals("tr"));
                    try {
                        List<Providers.Item> res = new ArrayList<Providers.Item>();
                        if (wantVideo) {
                            try { res = Providers.searchAny(keys, order, q, lang, "video", vertical); } catch (Exception e) { res = new ArrayList<Providers.Item>(); }
                        }
                        if (res.isEmpty()) res = Providers.searchAny(keys, order, q, lang, "photo", vertical);
                        if (res.isEmpty() && q.indexOf(' ') > 0) {
                            // iki kelimeyle bulunamadı: kelimeleri tek tek dene
                            for (String one : q.split("\\s+")) {
                                if (one.length() < 3) continue;
                                try { res = Providers.searchAny(keys, order, one, lang, wantVideo ? "all" : "photo", vertical); } catch (Exception e) { res = new ArrayList<Providers.Item>(); }
                                if (!res.isEmpty()) break;
                            }
                        }
                        if (res.isEmpty()) throw new Exception("'" + q + "' için sonuç yok");
                        res = new ArrayList<Providers.Item>(res);
                        Providers.rank(res, q);
                        Providers.Item pick = res.get(0);
                        for (Providers.Item it : res) { if (!used.contains(it.url)) { pick = it; break; } }
                        used.add(pick.url);
                        File f = Net.download(MainActivity.this, pick.url, pick.type.equals("video") ? "v" : "i", pick.type.equals("video") ? ".mp4" : ".jpg");
                        if (pick.dl != null && pick.dl.length() > 0) Providers.unsplashPing(prefs.key("unsplash"), pick.dl);
                        Clip nc = new Clip();
                        nc.media = f.getPath();
                        nc.kind = pick.type.equals("video") ? "video" : "image";
                        nc.credit = pick.credit == null ? "" : pick.credit;
                        nc.src = pick.src == null ? "" : pick.src;
                        nc.dl = pick.dl == null ? "" : pick.dl;
                        s.clips.add(nc);
                        done++;
                    } catch (Exception e) {
                        fail++;
                        lastErr = e.getMessage();
                    }
                    final int dn = done + fail, tot = todo.size();
                    Util.UI.post(new Runnable() {
                        public void run() { progress((float) dn / tot, "Görseller: " + dn + "/" + tot); }
                    });
                }
                final int fd = done, ff = fail;
                final String fe = lastErr;
                Util.UI.post(new Runnable() {
                    public void run() {
                        setBusy(false, "");
                        invalidatePreview();
                        rebuildScenes();
                        saveProject();
                        statusLbl.setText(fd + " sahneye görsel eklendi" + (ff > 0 ? ", " + ff + " tanesi bulunamadı (" + fe + ")" : "") + ".");
                        if (ff > 0 && fd == 0) busyError("Görsel bulunamadı (" + fe + ")");
                        else busyDone(fd + " sahneye görsel eklendi" + (ff > 0 ? ", " + ff + " bulunamadı" : ""));
                    }
                });
            }
        });
    }

    // ======================================================================= ses: dinle / kayıt
    void listen(final Scene s) {
        if (exporting || preparing || busyActive) { toast("Bir işlem sürüyor, bitmesini bekle (üstteki şeride bak)."); return; }
        stopPlayback();
        if (player != null) { try { player.release(); } catch (Exception e) { } player = null; }
        busyStart(s.vmode.equals("ai") ? "Seslendirme işleniyor" : "Ses hazırlanıyor", true);
        final String lang = prefs.lang(), voice = prefs.voice();
        final float rate = prefs.rate();
        Util.IO.execute(new Runnable() {
            public void run() {
                try {
                    String path;
                    if (s.vmode.equals("ai")) {
                        if (s.text.trim().length() == 0) throw new Exception("Sahne metni boş");
                        path = tts.synth(s.text.trim(), lang, voice, rate).getPath();
                    } else {
                        if (s.audioPath.length() == 0) throw new Exception("Henüz ses yok");
                        path = s.audioPath;
                    }
                    final String fp = path;
                    Util.UI.post(new Runnable() {
                        public void run() {
                            if (cancel.get()) { busyEnd(); toast("İptal edildi."); return; }
                            busyEnd();
                            playPath(fp);
                        }
                    });
                } catch (final Exception e) {
                    Util.UI.post(new Runnable() {
                        public void run() {
                            if (cancel.get()) { busyEnd(); toast("İptal edildi."); return; }
                            busyError("Ses işlenemedi: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    void recordFor(Scene s) {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingRec = s;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERM_REC);
            return;
        }
        startRecording(s);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (req == PERM_REC) {
            if (ok && pendingRec != null) startRecording(pendingRec); else toast("Mikrofon izni olmadan kayıt yapılamaz.");
            pendingRec = null;
        } else if (req == PERM_STORAGE) {
            if (ok && pendingExport) startExport(); else if (!ok) toast("Depolama izni gerekli.");
            pendingExport = false;
        }
    }

    void startRecording(final Scene s) {
        stopPlayback();
        try {
            File dir = new File(getFilesDir(), "kayit");
            dir.mkdirs();
            final File f = new File(dir, "k" + System.currentTimeMillis() + ".m4a");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setOutputFile(f.getPath());
            recorder.prepare();
            recorder.start();
            final long t0 = System.currentTimeMillis();
            final TextView tv = Ui.text(this, "● Kaydediliyor 0:00\n\n" + s.text, 15, Ui.FG);
            tv.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 4));
            final AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Kendi sesin").setView(tv).setCancelable(false)
                    .setPositiveButton("Bitir", null).setNegativeButton("Vazgeç", null).create();
            final Runnable tick = new Runnable() {
                public void run() {
                    if (recorder == null || !dlg.isShowing()) return;
                    tv.setText("● Kaydediliyor " + Util.fmtTime((System.currentTimeMillis() - t0) / 1000.0) + "\n\n" + s.text);
                    Util.UI.postDelayed(this, 500);
                }
            };
            dlg.show();
            Util.UI.postDelayed(tick, 500);
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    boolean ok = true;
                    try { recorder.stop(); } catch (Exception e) { ok = false; }
                    recorder.release(); recorder = null;
                    dlg.dismiss();
                    if (ok) { s.audioPath = f.getPath(); s.vmode = "rec"; invalidatePreview(); rebuildScenes(); saveProject(); }
                    else toast("Kayıt çok kısa oldu.");
                }
            });
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try { recorder.stop(); } catch (Exception e) { }
                    recorder.release(); recorder = null;
                    f.delete();
                    dlg.dismiss();
                }
            });
        } catch (Exception e) {
            if (recorder != null) { try { recorder.release(); } catch (Exception e2) { } recorder = null; }
            toast("Kayıt başlatılamadı: " + e.getMessage());
        }
    }

    // ======================================================================= hazırlık (ses üret + çöz)
    /** Tüm sahnelerin sesini hazırlar; arka plan iş parçacığında çağrılır. */
    void prepareScenes(final boolean forExport) throws Exception {
        final String lang = prefs.lang(), voice = prefs.voice();
        final float rate = prefs.rate();
        boolean needTts = false;
        for (Scene s : scenes) if (s.vmode.equals("ai") && s.text.trim().length() > 0) needTts = true;
        if (needTts && !EdgeTts.isEdge(voice)) {
            int st = tts.langStatus(lang);
            if (st != 0) throw new Exception("Telefonda seçili dil için ses verisi yok. 'Ses ayarlarını aç' ile yükle ya da sahneleri 'Sessiz'/'Kendi sesim' yap.");
        }
        for (int i = 0; i < scenes.size(); i++) {
            if (cancel.get()) throw new InterruptedException("iptal");
            final Scene s = scenes.get(i);
            final int fi = i;
            final boolean fx = forExport;
            Util.UI.post(new Runnable() {
                public void run() {
                    String m = "Sesler işleniyor: sahne " + (fi + 1) + "/" + scenes.size();
                    if (fx) progress(0.02f * fi / Math.max(1, scenes.size()), m);
                    else { busyBase = m; busyPct = 100 * fi / Math.max(1, scenes.size()); if (busyActive) updateBusyText(); }
                }
            });
            s.pcm = null;
            s.segText = null; s.segStart = null; s.segDur = null;
            if (s.vmode.equals("ai") && s.text.trim().length() > 0) {
                if (!Util.hasSpeechTags(s.text)) {
                    String say = Util.stripHints(s.text);
                    if (say.length() > 0) {
                        File w = tts.synth(say, lang, voice, rate);
                        s.pcm = AudioUtil.decode(w.getPath(), 0);
                    }
                } else {
                    // [araN] duraklamaları ve [soru] cümleleri: parça parça seslendirip sessizlikle birleştir
                    List<Util.Piece> ps = Util.speechPieces(s.text);
                    List<short[]> parts = new ArrayList<short[]>();
                    List<String> st = new ArrayList<String>();
                    List<Double> t0 = new ArrayList<Double>(), dd = new ArrayList<Double>();
                    int total = 0;
                    for (Util.Piece p : ps) {
                        if (cancel.get()) throw new InterruptedException("iptal");
                        short[] a;
                        if (p.text != null) {
                            File w = tts.synth(p.text, lang, voice, rate);
                            a = AudioUtil.decode(w.getPath(), 0);
                            st.add(p.text); t0.add((double) total / AudioUtil.SR); dd.add((double) a.length / AudioUtil.SR);
                        } else {
                            a = new short[(int) (p.pause * AudioUtil.SR)];
                        }
                        parts.add(a);
                        total += a.length;
                    }
                    short[] all = new short[total];
                    int off = 0;
                    for (short[] a : parts) { System.arraycopy(a, 0, all, off, a.length); off += a.length; }
                    s.pcm = all;
                    if (!st.isEmpty()) {
                        s.segText = st.toArray(new String[0]);
                        s.segStart = new double[st.size()]; s.segDur = new double[st.size()];
                        for (int q = 0; q < st.size(); q++) { s.segStart[q] = t0.get(q); s.segDur[q] = dd.get(q); }
                    }
                }
            } else if ((s.vmode.equals("rec") || s.vmode.equals("file")) && s.audioPath.length() > 0) {
                s.pcm = AudioUtil.decode(s.audioPath, 0);
            }
            if (s.pcm != null && s.pcm.length > 0) s.narr = Math.max(1.0, AudioUtil.seconds(s.pcm));
            else { s.pcm = null; s.narr = s.vmode.equals("none") ? s.silentDur : 2.0; }
        }
    }

    short[] loadMusic(double total) {
        String m = prefs.music();
        if (m.length() == 0 || !new File(m).exists()) return null;
        try { return AudioUtil.decode(m, (int) ((total + 2) * AudioUtil.SR)); }
        catch (Exception e) { Util.log(this, "müzik: " + Util.stack(e)); return null; }
    }

    // ======================================================================= önizleme
    void invalidatePreview() {
        stopPlayback();
        releasePreview();
        selOv = null;
        if (preview != null) {
            preview.clearRenderer();
            preview.selBox = null;
            preview.message = editMode ? "Düzenlemek için ▶ ya da sahne kartındaki ✎'e bas" : "Önizleme için ▶ düğmesine bas";
            setPreviewSize();
            preview.invalidate();
        }
        if (seek != null) { seek.setProgress(0); timeLbl.setText("0:00 / 0:00"); }
    }

    void releasePreview() {
        if (preview != null) preview.clearRenderer();
        pRend = null;
        pMix = null; pLay = null;
    }

    void togglePlay() {
        if (exporting) return;
        if (playing) { stopPlayback(); return; }
        if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
        if (pRend != null) {
            double t = preview.t >= pTotal - 0.05 ? 0 : preview.t;
            playFrom(t);
            return;
        }
        prepare(true, null);
    }

    /** Sesleri üretir, zaman çizelgesini ve çizicisini kurar. play: hazır olunca çalsın; after: hazır olunca çalışır. */
    void prepare(final boolean play, final Runnable after) {
        if (preparing || exporting) return;
        if (busyActive) { toast("Bir işlem sürüyor, bitmesini bekle (üstteki şeride bak)."); return; }
        if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
        preparing = true;
        playBtn.setEnabled(false);
        busyStart("Sesler işleniyor", true);
        Util.IO.execute(new Runnable() {
            public void run() {
                try {
                    prepareScenes(false);
                    final double[] tot = new double[1];
                    final Lay[] lay = Lay.compute(scenes, tot);
                    short[] music = loadMusic(tot[0]);
                    final short[] mix = AudioUtil.mix(scenes, lay, tot[0], music, prefs.musicVol() / 100f, prefs.duck());
                    Util.UI.post(new Runnable() {
                        public void run() {
                            preparing = false;
                            playBtn.setEnabled(true);
                            statusLbl.setText("");
                            if (play) busyEnd(); else busyDone("Sesler hazır. ▶ ile izleyebilirsin.");
                            int[] ps = PSIZES[prefs.format()];
                            pLay = lay; pTotal = tot[0]; pMix = mix;
                            pRend = new Renderer(ps[0], ps[1], scenes, lay, prefs.subs(), true);
                            setPreviewSize();
                            preview.setRenderer(pRend);
                            preview.editMode = editMode;
                            preview.edit = editMode ? editListener : null;
                            if (play) playFrom(0);
                            if (after != null) after.run();
                        }
                    });
                } catch (final Throwable e) {
                    Util.log(MainActivity.this, Util.stack(e));
                    Util.UI.post(new Runnable() {
                        public void run() {
                            preparing = false;
                            playBtn.setEnabled(true);
                            if (cancel.get() || e instanceof InterruptedException) { busyEnd(); toast("İptal edildi."); }
                            else busyError("Önizleme hazırlanamadı: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    // ======================================================================= önizlemede düzenleme
    void buildEditBar(LinearLayout root) {
        editBar = Ui.col(this);
        editBar.setVisibility(View.GONE);
        editBar.setBackground(Ui.round(Ui.CARD, 10, this));
        int p = Ui.dp(this, 8);
        editBar.setPadding(p, p, p, p);
        editBar.addView(Ui.text(this, "Önizlemede parmakla: yazı/ikona dokunup sürükle, iki parmakla büyüt-küçült. "
                + "Boşluğu sürüklersen görsel kayar (ilk sürüklemede biraz yakınlaşır). Sahneyi seçmek için zaman çubuğunu kaydır ya da kartta ✎'e bas.", 11, Ui.MUTED));
        LinearLayout r1 = Ui.row(this);
        r1.addView(Ui.smallButton(this, "＋ Yazı", new View.OnClickListener() {
            public void onClick(View v) { addTextOverlay(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), Ui.dp(this, 4), 0));
        r1.addView(Ui.smallButton(this, "＋ İkon", new View.OnClickListener() {
            public void onClick(View v) { addIconOverlay(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), Ui.dp(this, 4), 0));
        r1.addView(Ui.smallButton(this, "Yazıyı değiştir", new View.OnClickListener() {
            public void onClick(View v) { editOverlayText(); }
        }), Ui.lp(0, Ui.WRAP, 1.4f, 0, Ui.dp(this, 4), Ui.dp(this, 4), 0));
        r1.addView(Ui.smallButton(this, "Renk", new View.OnClickListener() {
            public void onClick(View v) { cycleColor(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), Ui.dp(this, 4), 0));
        r1.addView(Ui.smallButton(this, "Sil", new View.OnClickListener() {
            public void onClick(View v) { deleteOverlay(); }
        }), Ui.lp(0, Ui.WRAP, 1f, 0, Ui.dp(this, 4), 0, 0));
        editBar.addView(r1);
        LinearLayout r2 = Ui.row(this);
        String[] lab = {"◀", "▲", "▼", "▶", "＋", "－", "Sıfırla"};
        for (int i = 0; i < lab.length; i++) {
            final int k = i;
            r2.addView(Ui.smallButton(this, lab[i], new View.OnClickListener() {
                public void onClick(View v) { editStep(k); }
            }), Ui.lp(0, Ui.WRAP, i == 6 ? 1.6f : 1f, 0, Ui.dp(this, 4), i == 6 ? 0 : Ui.dp(this, 4), 0));
        }
        editBar.addView(r2);
        root.addView(editBar, Ui.lp(Ui.MATCH, Ui.WRAP, 0, 0, Ui.dp(this, 6), 0, 0));
    }

    void toggleEdit() {
        if (exporting) return;
        if (editMode) { setEditMode(false); return; }
        if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
        setEditMode(true);
        if (pRend == null) prepare(false, null);
    }

    void setEditMode(boolean on) {
        editMode = on;
        preview.editMode = on;
        preview.edit = on ? editListener : null;
        editBar.setVisibility(on ? View.VISIBLE : View.GONE);
        editBtn.setText(on ? "✔ Düzenlemeyi bitir" : "✎ Önizlemede düzenle (kaydır, yazı, ikon)");
        if (on) stopPlayback(); else selOv = null;
        updateSelBox();
    }

    /** Düzenlenecek sahne: önizleme çubuğunun şu an gösterdiği sahne. */
    int editSceneIdx() {
        if (pLay == null || pRend == null || pLay.length != scenes.size() || pLay.length == 0) return -1;
        double t = preview.t;
        int k = 0;
        for (int i = 0; i < pLay.length; i++) if (pLay[i].start <= t + 1e-9) k = i;
        return k;
    }

    Clip editClip(int idx) {
        Clip[] cs = scenes.get(idx).clips.toArray(new Clip[0]);
        if (cs.length == 0) return null;
        double[] st = new double[2];
        int ci = Renderer.clipAt(cs, pLay[idx].D, preview.t - pLay[idx].start, st);
        return cs[ci];
    }

    void withPreview(final Runnable r) {
        if (pRend != null && editSceneIdx() >= 0) r.run();
        else if (preparing) toast("Önizleme hazırlanıyor, biraz bekle.");
        else prepare(false, r);
    }

    void goEdit(final int idx) {
        if (exporting) return;
        if (!editMode) setEditMode(true);
        withPreview(new Runnable() {
            public void run() {
                if (idx >= pLay.length) return;
                double t = pLay[idx].start + (idx > 0 ? pLay[idx - 1].tout : 0) + 0.1;
                t = Math.min(t, Math.max(0, pTotal - 0.05));
                selOv = null;
                preview.request(t);
                seek.setProgress((int) (1000 * t / Math.max(0.1, pTotal)));
                updateTime(t);
                updateSelBox();
                try { scroll.smoothScrollTo(0, Math.max(0, ((View) preview.getParent()).getTop() - Ui.dp(MainActivity.this, 60))); } catch (Throwable e) { }
            }
        });
    }

    void refreshFrame() {
        if (pRend != null && preview != null) preview.request(preview.t);
    }

    void updateSelBox() {
        if (preview == null) return;
        if (selOv == null || pRend == null) { preview.selBox = null; }
        else {
            RectF r = selOv.bounds(pRend.W, pRend.H);
            preview.selBox = new RectF(r.left / pRend.W, r.top / pRend.H, r.right / pRend.W, r.bottom / pRend.H);
        }
        preview.postInvalidate();
    }

    static float clampF(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    void panClip(Clip c, float dx, float dy) {
        if (c.zoom < 1.05f) c.zoom = 1.3f;
        float bx = Math.max(c.maxPx, 0.1f), by = Math.max(c.maxPy, 0.1f);
        c.px = clampF(c.px + dx, -bx, bx);
        c.py = clampF(c.py + dy, -by, by);
    }

    final PreviewView.EditListener editListener = new PreviewView.EditListener() {
        public void down(float nx, float ny) {
            int idx = editSceneIdx();
            selOv = null;
            if (idx >= 0) {
                Scene s = scenes.get(idx);
                int W = pRend.W, H = pRend.H;
                Overlay[] arr = s.overlays.toArray(new Overlay[0]);
                for (int i = arr.length - 1; i >= 0; i--) {
                    RectF r = arr[i].bounds(W, H);
                    float pad = Ui.dp(MainActivity.this, 12) * W / (float) Math.max(1, preview.getWidth());
                    r.inset(-pad, -pad);
                    if (r.contains(nx * W, ny * H)) { selOv = arr[i]; break; }
                }
            }
            updateSelBox();
        }

        public void drag(float dx, float dy) {
            int idx = editSceneIdx();
            if (idx < 0) return;
            if (selOv != null) {
                selOv.x = clampF(selOv.x + dx, 0f, 1f);
                selOv.y = clampF(selOv.y + dy, 0f, 1f);
                updateSelBox();
            } else {
                Clip c = editClip(idx);
                if (c == null) return;
                panClip(c, dx, dy);
            }
            refreshFrame();
        }

        public void scale(float f) {
            int idx = editSceneIdx();
            if (idx < 0) return;
            if (selOv != null) {
                selOv.size = clampF(selOv.size * f, 0.02f, 0.6f);
                updateSelBox();
            } else {
                Clip c = editClip(idx);
                if (c == null) return;
                c.zoom = clampF(c.zoom * f, 1f, 4f);
            }
            refreshFrame();
        }

        public void up() { saveProject(); }
    };

    /** ◀ ▲ ▼ ▶ ＋ － Sıfırla: seçili yazı/ikon varsa onu, yoksa görseli oynatır. */
    void editStep(final int k) {
        withPreview(new Runnable() {
            public void run() {
                int idx = editSceneIdx();
                if (idx < 0) return;
                float step = 0.03f;
                if (k <= 3) {
                    float dx = k == 0 ? -step : k == 3 ? step : 0, dy = k == 1 ? -step : k == 2 ? step : 0;
                    if (selOv != null) { selOv.x = clampF(selOv.x + dx, 0f, 1f); selOv.y = clampF(selOv.y + dy, 0f, 1f); }
                    else { Clip c = editClip(idx); if (c == null) { toast("Bu sahnede görsel yok."); return; } panClip(c, dx, dy); }
                } else if (k == 4 || k == 5) {
                    float f = k == 4 ? 1.12f : 1f / 1.12f;
                    if (selOv != null) selOv.size = clampF(selOv.size * f, 0.02f, 0.6f);
                    else { Clip c = editClip(idx); if (c == null) { toast("Bu sahnede görsel yok."); return; } c.zoom = clampF(c.zoom * f, 1f, 4f); }
                } else {
                    if (selOv != null) { selOv.x = 0.5f; selOv.y = selOv.isIcon() ? 0.3f : 0.35f; selOv.size = selOv.isIcon() ? 0.16f : 0.07f; }
                    else { Clip c = editClip(idx); if (c != null) c.resetFrame(); }
                }
                updateSelBox();
                refreshFrame();
                saveProject();
            }
        });
    }

    void addOverlayNow(Overlay o) {
        int idx = editSceneIdx();
        if (idx < 0) return;
        scenes.get(idx).overlays.add(o);
        selOv = o;
        updateSelBox();
        refreshFrame();
        saveProject();
    }

    void addTextOverlay() {
        withPreview(new Runnable() {
            public void run() {
                final EditText e = Ui.edit(MainActivity.this, "Yazı (alt satır için Enter)", 2);
                new AlertDialog.Builder(MainActivity.this).setTitle("Sahneye yazı ekle").setView(e)
                        .setPositiveButton("Ekle", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                String t = e.getText().toString().trim();
                                if (t.length() > 0) addOverlayNow(Overlay.text(t));
                            }
                        }).setNegativeButton("Vazgeç", null).show();
            }
        });
    }

    void addIconOverlay() {
        withPreview(new Runnable() {
            public void run() {
                ScrollView sv = new ScrollView(MainActivity.this);
                LinearLayout col = Ui.col(MainActivity.this);
                col.setPadding(Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 8));
                sv.addView(col);
                final AlertDialog[] dlg = new AlertDialog[1];
                LinearLayout row = null;
                for (int i = 0; i < Overlay.ICONS.length; i++) {
                    if (i % 5 == 0) {
                        row = Ui.row(MainActivity.this);
                        col.addView(row);
                    }
                    final String ic = Overlay.ICONS[i];
                    Button b = Ui.smallButton(MainActivity.this, ic, new View.OnClickListener() {
                        public void onClick(View v) {
                            if (dlg[0] != null) dlg[0].dismiss();
                            addOverlayNow(Overlay.icon(ic));
                        }
                    });
                    b.setTextSize(24);
                    row.addView(b, Ui.lp(0, Ui.dp(MainActivity.this, 54), 1f, Ui.dp(MainActivity.this, 2), Ui.dp(MainActivity.this, 2), Ui.dp(MainActivity.this, 2), 0));
                }
                dlg[0] = new AlertDialog.Builder(MainActivity.this).setTitle("İkon seç").setView(sv).setNegativeButton("Kapat", null).show();
            }
        });
    }

    void editOverlayText() {
        final Overlay o = selOv;
        if (o == null) { toast("Önce önizlemede bir yazıya dokun."); return; }
        final EditText e = Ui.edit(this, "Yazı", 2);
        e.setText(o.text);
        new AlertDialog.Builder(this).setTitle(o.isIcon() ? "İkonu değiştir" : "Yazıyı değiştir").setView(e)
                .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String t = e.getText().toString().trim();
                        if (t.length() > 0) { o.text = t; updateSelBox(); refreshFrame(); saveProject(); }
                    }
                }).setNegativeButton("Vazgeç", null).show();
    }

    void cycleColor() {
        Overlay o = selOv;
        if (o == null) { toast("Önce önizlemede bir yazıya dokun."); return; }
        if (o.isIcon()) { toast("İkonların rengi değişmez."); return; }
        int cur = 0;
        for (int i = 0; i < Overlay.COLORS.length; i++) if (Overlay.COLORS[i] == o.color) cur = i;
        o.color = Overlay.COLORS[(cur + 1) % Overlay.COLORS.length];
        refreshFrame();
        saveProject();
    }

    void deleteOverlay() {
        Overlay o = selOv;
        int idx = editSceneIdx();
        if (o == null || idx < 0) { toast("Önce önizlemede silinecek yazı/ikona dokun."); return; }
        scenes.get(idx).overlays.remove(o);
        selOv = null;
        updateSelBox();
        refreshFrame();
        saveProject();
    }

    /** Bir çalma oturumu: kendi AudioTrack'i ve yazma iş parçacığı. AudioTrack yazma bitmeden serbest bırakılmaz. */
    static class AudioSession {
        final AudioTrack at;
        volatile boolean stop, writerDone;
        boolean released;
        AudioSession(AudioTrack a) { at = a; }

        synchronized void release() {
            if (released) return;
            released = true;
            try { at.stop(); } catch (Throwable e) { }
            try { at.release(); } catch (Throwable e) { }
        }
    }

    void playFrom(double t0) {
        stopAudioOnly();
        if (pRend == null || pMix == null) return;
        baseT = t0;
        int minBuf = AudioTrack.getMinBufferSize(AudioUtil.SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        final AudioSession ses;
        try {
            AudioTrack at = new AudioTrack(AudioManager.STREAM_MUSIC, AudioUtil.SR, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, 32768), AudioTrack.MODE_STREAM);
            if (at.getState() != AudioTrack.STATE_INITIALIZED) { at.release(); throw new IllegalStateException("Ses çıkışı başlatılamadı"); }
            ses = new AudioSession(at);
            at.play();
        } catch (Throwable e) {
            Util.log(this, "AudioTrack: " + Util.stack(e));
            playing = false;
            playBtn.setText("▶");
            toast("Ses çalınamadı, tekrar dene.");
            return;
        }
        audio = ses;
        final short[] mix = pMix;
        final int start = (int) Math.max(0, Math.min(mix.length - 1, t0 * AudioUtil.SR));
        new Thread(new Runnable() {
            public void run() {
                try {
                    int pos = start;
                    while (!ses.stop && pos < mix.length) {
                        int n = Math.min(4096, mix.length - pos);
                        int w = ses.at.write(mix, pos, n);
                        if (w < 0) break;
                        pos += n;
                    }
                } catch (Throwable e) {
                } finally {
                    ses.writerDone = true;
                    if (ses.stop) ses.release();   // durdurulmuşsa serbest bırakmayı yazan iş parçacığı yapar
                }
            }
        }).start();
        playing = true;
        playBtn.setText("⏸");
        Util.UI.post(ticker);
    }

    final Runnable ticker = new Runnable() {
        public void run() {
            try { tick(); } catch (Throwable e) {
                Util.log(MainActivity.this, "ticker: " + Util.stack(e));
                stopPlayback();
            }
        }

        void tick() {
            AudioSession a = audio;
            if (!playing || a == null || pRend == null) return;
            double t = baseT + a.at.getPlaybackHeadPosition() / (double) AudioUtil.SR;
            if (t >= pTotal) {
                preview.request(pTotal - 0.01);
                stopPlayback();
                seek.setProgress(1000);
                updateTime(pTotal);
                return;
            }
            preview.request(t);
            seek.setProgress((int) (1000 * t / Math.max(0.1, pTotal)));
            updateTime(t);
            Util.UI.postDelayed(this, 40);
        }
    };

    void updateTime(double t) { timeLbl.setText(Util.fmtTime(t) + " / " + Util.fmtTime(pTotal)); }

    void stopAudioOnly() {
        AudioSession a = audio;
        audio = null;
        if (a == null) return;
        a.stop = true;
        try { a.at.pause(); a.at.flush(); } catch (Throwable e) { }
        if (a.writerDone) a.release();   // yazan iş parçacığı çoktan bittiyse burada serbest bırak
    }

    void stopPlayback() {
        playing = false;
        stopAudioOnly();
        if (playBtn != null) playBtn.setText("▶");
    }

    // ======================================================================= dışa aktarma
    void setBusy(boolean b, String msg) {
        exporting = b;
        exportBtn.setEnabled(!b);
        cancelBtn.setVisibility(b ? View.VISIBLE : View.GONE);
        bar.setProgress(0);
        statusLbl.setText(msg);
        if (b) { busyStart(msg != null && msg.length() > 0 ? msg.replace("...", "") : "Çalışıyor", true); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
        else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (msg != null && msg.startsWith("Hata")) busyError(msg.split("\n")[0]);
            else busyEnd();
        }
    }

    void progress(float f, String msg) {
        bar.setProgress((int) (f * 1000));
        statusLbl.setText(msg);
        if (busyActive) { busyBase = msg; busyPct = (int) (f * 100); updateBusyText(); }
    }

    void startExport() {
        if (exporting) return;
        if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
        if (Build.VERSION.SDK_INT < 29 && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingExport = true;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, PERM_STORAGE);
            return;
        }
        stopPlayback();
        doneLbl.setText("");
        doneRow.setVisibility(View.GONE);
        setBusy(true, "Hazırlanıyor...");
        final int fmt = prefs.format();
        final boolean subs = prefs.subs();
        final float mvol = prefs.musicVol() / 100f;
        final boolean duckOn = prefs.duck();
        final List<Scene> sc = scenes;
        new Thread(new Runnable() {
            public void run() {
                try {
                    prepareScenes(true);
                    double[] tot = new double[1];
                    Lay[] lay = Lay.compute(sc, tot);
                    short[] music = loadMusic(tot[0]);
                    short[] mix = AudioUtil.mix(sc, lay, tot[0], music, mvol, duckOn);
                    File dir = new File(getExternalFilesDir(null), "cikti");
                    dir.mkdirs();
                    String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date());
                    File out = new File(dir, "video_" + stamp + ".mp4");
                    Exporter.run(sc, SIZES[fmt][0], SIZES[fmt][1], subs, mix, lay, tot[0], out, new Exporter.Prog() {
                        public void on(final float f, final String m) {
                            Util.UI.post(new Runnable() { public void run() { progress(f, m); } });
                        }
                    }, cancel);
                    final Uri uri = publish(out, "MM_Video_" + stamp + ".mp4");
                    final String credits = buildCredits();
                    final double dur = tot[0];
                    Util.UI.post(new Runnable() {
                        public void run() {
                            lastUri = uri;
                            lastCredits = credits;
                            setBusy(false, "");
                            busyDone("Video hazır! Galeri > Movies > MM Video Araci klasöründe.");
                            bar.setProgress(1000);
                            doneLbl.setText("✔ Video hazır (" + Util.fmtTime(dur) + "). Galeri > Movies > MM Video Araci klasöründe.");
                            doneRow.setVisibility(View.VISIBLE);
                            creditBtn.setVisibility(lastCredits.length() > 0 ? View.VISIBLE : View.GONE);
                        }
                    });
                } catch (final InterruptedException e) {
                    Util.UI.post(new Runnable() { public void run() { setBusy(false, "İptal edildi."); } });
                } catch (final Throwable e) {
                    Util.log(MainActivity.this, Util.stack(e));
                    Util.UI.post(new Runnable() {
                        public void run() {
                            setBusy(false, "Hata: " + e.getClass().getSimpleName() + ": " + e.getMessage()
                                    + "\n(ayrıntı: Android/data/com.mmdev.videoaraci/files/hata.log)");
                        }
                    });
                }
            }
        }).start();
    }

    // ======================================================================= kapak karesi
    /** Önizlemede durulan kareyi, dışa aktarma boyutunda JPG olarak Resimler > MM Video Araci'ya kaydeder. */
    void saveCover() {
        if (exporting || preparing) { toast("Bir işlem sürüyor, bitmesini bekle."); return; }
        if (pRend == null || pLay == null || pLay.length != scenes.size()) {
            toast("Önce ▶ ile önizlemeyi hazırla, durdurup kareyi seç, sonra bas.");
            return;
        }
        stopPlayback();
        final double t = preview.t;
        final Lay[] lay = pLay;
        final int[] sz = SIZES[prefs.format()];
        final boolean subs = prefs.subs();
        final List<Scene> sc = new ArrayList<Scene>(scenes);
        toast("Kapak hazırlanıyor...");
        Util.IO.execute(new Runnable() {
            public void run() {
                Renderer r = null;
                try {
                    r = new Renderer(sz[0], sz[1], sc, lay, subs, false);
                    Bitmap b = Bitmap.createBitmap(sz[0], sz[1], Bitmap.Config.ARGB_8888);
                    r.draw(new android.graphics.Canvas(b), t);
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    b.compress(Bitmap.CompressFormat.JPEG, 92, bo);
                    b.recycle();
                    savePicture(bo.toByteArray(), "kapak_" + System.currentTimeMillis() + ".jpg");
                    Util.UI.post(new Runnable() {
                        public void run() { toast("Kapak kaydedildi: Galeri > Resimler > MM Video Araci (" + Util.fmtTime(t) + ")"); }
                    });
                } catch (final Throwable e) {
                    Util.log(MainActivity.this, Util.stack(e));
                    Util.UI.post(new Runnable() {
                        public void run() { toast("Kapak kaydedilemedi: " + e.getMessage()); }
                    });
                } finally {
                    if (r != null) { try { r.release(); } catch (Throwable e2) { } }
                }
            }
        });
    }

    void savePicture(byte[] data, String name) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MM Video Araci");
            v.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("Galeriye kaydedilemedi");
            OutputStream os = getContentResolver().openOutputStream(uri);
            try { os.write(data); } finally { os.close(); }
            v.clear();
            v.put(MediaStore.Images.Media.IS_PENDING, 0);
            getContentResolver().update(uri, v, null, null);
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "MM Video Araci");
            dir.mkdirs();
            File dest = new File(dir, name);
            java.io.FileOutputStream os = new java.io.FileOutputStream(dest);
            try { os.write(data); } finally { os.close(); }
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DATA, dest.getPath());
            v.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
            getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        }
    }

    // ======================================================================= açıklama + etiket
    String buildDescription() {
        StringBuilder body = new StringBuilder();
        Map<String, Integer> freq = new HashMap<String, Integer>();
        String title = "";
        for (Scene s : scenes) {
            if (s.fixed.length() > 0) continue;
            String t = Util.plain(s.text);
            if (t.length() == 0) continue;
            if (title.length() == 0) title = t.length() > 70 ? t.substring(0, 67).trim() + "..." : t;
            if (body.length() < 260) { if (body.length() > 0) body.append(' '); body.append(t); }
            String k = s.kw.length() > 0 ? s.kw : Util.guessKeywords(t, prefs.lang().equals("tr"));
            for (String w : k.split("\\s+")) {
                if (w.length() < 3) continue;
                Integer c = freq.get(w);
                freq.put(w, c == null ? 1 : c + 1);
            }
        }
        String desc = body.toString();
        if (desc.length() > 300) {
            int cut = desc.lastIndexOf(' ', 297);
            desc = desc.substring(0, cut > 100 ? cut : 297).trim() + "...";
        }
        List<Map.Entry<String, Integer>> es = new ArrayList<Map.Entry<String, Integer>>(freq.entrySet());
        Collections.sort(es, new java.util.Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); }
        });
        StringBuilder tags = new StringBuilder();
        for (int i = 0; i < es.size() && i < 8; i++) { if (tags.length() > 0) tags.append(' '); tags.append('#').append(es.get(i).getKey()); }
        StringBuilder out = new StringBuilder();
        out.append("BAŞLIK:\n").append(title).append("\n\nAÇIKLAMA:\n").append(desc);
        if (tags.length() > 0) out.append("\n\n").append(tags);
        String cr = buildCredits();
        if (cr.length() > 0) out.append("\n\nKaynaklar:\n").append(cr);
        return out.toString();
    }

    void showDescription() {
        if (scenes.isEmpty()) { toast("Önce sahneleri oluştur."); return; }
        final EditText et = Ui.edit(this, "", 10);
        et.setText(buildDescription());
        et.setGravity(android.view.Gravity.TOP);
        new AlertDialog.Builder(this).setTitle("Açıklama + etiket (düzenleyebilirsin)").setView(et)
                .setPositiveButton("Kopyala", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("aciklama", et.getText().toString()));
                        toast("Kopyalandı");
                    }
                })
                .setNeutralButton("Paylaş", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { shareText(et.getText().toString()); }
                })
                .setNegativeButton("Kapat", null).show();
    }

    String buildCredits() {
        StringBuilder sb = new StringBuilder();
        Set<String> seen = new HashSet<String>();
        for (Scene s : scenes) for (Clip c : s.clips) if (c.credit.length() > 0 && seen.add(c.credit)) sb.append(c.credit).append('\n');
        if (prefs.music().length() > 0 && prefs.musicCredit().length() > 0) sb.append("Müzik: ").append(prefs.musicCredit()).append('\n');
        return sb.toString().trim();
    }

    Uri publish(File f, String name) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MM Video Araci");
            v.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("Galeriye kaydedilemedi");
            OutputStream os = getContentResolver().openOutputStream(uri);
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally { in.close(); os.close(); }
            v.clear();
            v.put(MediaStore.Video.Media.IS_PENDING, 0);
            getContentResolver().update(uri, v, null, null);
            return uri;
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "MM Video Araci");
            dir.mkdirs();
            File dest = new File(dir, name);
            FileInputStream in = new FileInputStream(f);
            java.io.FileOutputStream os = new java.io.FileOutputStream(dest);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally { in.close(); os.close(); }
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DATA, dest.getPath());
            v.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
            v.put(MediaStore.MediaColumns.TITLE, name);
            return getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        }
    }

    void openLast(boolean share) {
        if (lastUri == null) return;
        try {
            Intent i;
            if (share) {
                i = new Intent(Intent.ACTION_SEND);
                i.setType("video/mp4");
                i.putExtra(Intent.EXTRA_STREAM, lastUri);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Paylaş"));
            } else {
                i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(lastUri, "video/mp4");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
            }
        } catch (Exception e) { toast("Açılamadı. Galeri uygulamasından aç: Movies > MM Video Araci"); }
    }

    // ======================================================================= proje kaydı
    void saveProject() {
        try {
            JSONObject o = new JSONObject();
            o.put("script", script == null ? "" : script.getText().toString());
            JSONArray a = new JSONArray();
            for (Scene s : scenes) a.put(s.toJson());
            o.put("scenes", a);
            java.io.FileOutputStream f = new java.io.FileOutputStream(new File(getFilesDir(), "proje.json"));
            f.write(o.toString().getBytes("UTF-8"));
            f.close();
        } catch (Exception e) { }
    }

    void loadProject() {
        try {
            File pf = new File(getFilesDir(), "proje.json");
            if (!pf.exists()) return;
            byte[] b = new byte[(int) pf.length()];
            FileInputStream in = new FileInputStream(pf);
            in.read(b);
            in.close();
            JSONObject o = new JSONObject(new String(b, "UTF-8"));
            script.setText(o.optString("script", ""));
            JSONArray a = o.optJSONArray("scenes");
            for (int i = 0; a != null && i < a.length(); i++) scenes.add(Scene.fromJson(a.getJSONObject(i)));
        } catch (Exception e) { }
    }
}
