package hu.notesexport.pdf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String SUPPORT_EMAIL = "alogergely@gmail.com";
    private static final String SUPPORT_RETENTION =
            "Support emails and their attachments are deleted one month after the support case is closed.";
    private static final int PICK_NOTE = 100;
    private static final int SAVE_PDF = 101;
    private static final int PICK_PDFS = 102, SAVE_TEXT = 103, SAVE_ANALYSIS = 105, PICK_EDIT_PDF = 106, SAVE_PNG = 107, PICK_OCR_IMAGE = 108, SAVE_PPTX = 109, PICK_STUDY_TSV = 110, SAVE_APKG = 111, PICK_APKG = 112;
    private static final String HOST = "notes-export.invalid";
    private static final String ORIGIN = "https://" + HOST;
    private static final int GREEN = Color.rgb(23, 77, 68);
    private static final int INK = Color.rgb(25, 42, 37);
    private static final int MUTED = Color.rgb(72, 92, 84);

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final PdfBridge bridge = new PdfBridge();
    private final HandwritingRecognizer handwriting = new HandwritingRecognizer();
    private volatile boolean cancelled, merging, cancellable;
    private volatile java.util.List<Uri> mergeInputs = Collections.emptyList();
    private String pageSpec = "", textFormat = "txt";
    private String analysisContent = "", analysisFormat = "csv";
    private Button analysisButton, editPdfButton, studyButton, pngButton, ocrButton, pptxButton, nativeButton;
    private boolean nativeMode=false,nativeAttached=false,fallbackNativeInput=false;
    private long nativeStartDeadline;
    private final android.os.Handler nativeHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable nativePoll=new Runnable(){public void run(){checkNativeJob();if(!isDestroyed())nativeHandler.postDelayed(this,500);}};
    private Button recoverNativeButton;
    private int pngPage=1;
    private volatile String recognizedText = "[]";
    private boolean bookmarks;
    private String chapterSpec = "";
    private Button pageButton, bookmarkButton, previewButton, mergeButton, cancelButton, textButton, indexButton, searchButton;
    private long phaseStart;
    private String currentPhase = "";
    private String handwritingLanguage = "";
    private Button handwritingButton;
    private volatile Uri note;
    private Uri pendingNote;
    private volatile File stagedPdf;
    private WebView engine;
    private LinearLayout root;
    private final LinearLayout[] workspaces=new LinearLayout[5];
    private final Button[] workspaceButtons=new Button[5];
    private ScrollView workspaceScroll;
    private int workspaceIndex;
    private TextView fileLabel;
    private TextView status;
    private Button choose;
    private Button save, imageExport, vectorExport, privacyButton, ageButton;
    private int ageGroup = AgePolicy.UNKNOWN;
    private boolean ageDialogOpen;
    private AdsController ads;
    private boolean vectorUnlocked, vectorMode, adShowing, destinationOpen;
    private int generation;
    private ProgressBar progress;
    private String pdfName = "Note.pdf";
    private String renderedStatus = "";
    private boolean ready;
    private boolean engineStartupFailed;
    private boolean busy;
    private boolean converted;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        if (state != null) {
            restorePdf(state);
            note = state.getParcelable("selected_note");
            vectorUnlocked = state.getBoolean("unlocked");
            vectorMode = state.getBoolean("vector_mode");
            pageSpec = state.getString("page_spec", ""); bookmarks = state.getBoolean("bookmarks"); chapterSpec = state.getString("chapter_spec", "");
            pageButton.setText(pageLabel()); bookmarkButton.setText(bookmarkLabel());
            if (converted) save.setText(vectorMode ? "Save vector PDF" : "Save image PDF");
            fileLabel.setText(state.getString("label", "Choose a note to begin."));
        } else if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
            pendingNote = sharedNote(getIntent());
            if (pendingNote == null) {
                status.setText("In Samsung Notes, choose Share, then Samsung Notes file (.sdocx), then this app.");
            }
        }
        ageGroup = AgePolicy.normalize(getPreferences(MODE_PRIVATE).getInt("age_group", AgePolicy.UNKNOWN));
        ads = new AdsController(this, () -> updateButtons(), ageGroup);
        setupEngine();
        ads.start();
        updateButtons();
        if (ageGroup == AgePolicy.UNKNOWN) showAgeGroup();
    }

    private int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(dp(3), 1f);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private void add(LinearLayout parent, View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(view, params);
    }

    private GradientDrawable rounded(int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(16);
        button.setAllCaps(false);
        button.setMinHeight(dp(52));
        button.setTextColor(primary ? Color.WHITE : GREEN);
        button.setBackground(rounded(primary ? GREEN : Color.rgb(222, 238, 231), 14));
        return button;
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(243, 247, 242));

        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.VERTICAL);header.setPadding(dp(18),dp(12),dp(18),dp(6));
        add(header,text("Notes to PDF",26,INK,true),0);add(header,text(tr("Convert · Understand · Study","Konvertálás · Feldolgozás · Tanulás"),14,GREEN,false),2);
        add(root,header,0);
        android.widget.HorizontalScrollView tabs=new android.widget.HorizontalScrollView(this);tabs.setHorizontalScrollBarEnabled(false);
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.HORIZONTAL);nav.setPadding(dp(12),dp(4),dp(12),dp(6));tabs.addView(nav);
        String[] names={tr("Convert","Konvertálás"),tr("Documents","Dokumentumok"),tr("Science","Tudomány"),tr("Study","Tanulás"),tr("Settings","Beállítások")};
        for(int i=0;i<names.length;i++){final int index=i;Button b=button(names[i],false);b.setTextSize(13);b.setMinHeight(dp(44));b.setPadding(dp(12),dp(4),dp(12),dp(4));
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);params.setMarginEnd(dp(6));nav.addView(b,params);b.setOnClickListener(v->selectWorkspace(index));workspaceButtons[i]=b;}
        add(root,tabs,0);
        workspaceScroll=new ScrollView(this);workspaceScroll.setFillViewport(true);
        root.addView(workspaceScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout stack=new LinearLayout(this);stack.setOrientation(LinearLayout.VERTICAL);stack.setPadding(dp(18),dp(8),dp(18),dp(16));workspaceScroll.addView(stack);
        for(int i=0;i<workspaces.length;i++){
            LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setVisibility(View.GONE);
            stack.addView(panel,new LinearLayout.LayoutParams(-1,-2));workspaces[i]=panel;
        }
        LinearLayout column=workspaces[0];

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackground(rounded(Color.WHITE, 22));
        add(column, card, 4);
        add(card, text(tr("Samsung Notes file","Samsung Notes fájl"), 18, INK, true), 0);
        fileLabel = text(tr("Choose a .sdocx file, or share a note from Samsung Notes.","Válassz .sdocx fájlt, vagy ossz meg egy jegyzetet a Samsung Notes alkalmazásból."), 15, MUTED, false);
        add(card, fileLabel, 6);
        choose = button(tr("Choose note","Jegyzet kiválasztása"), true);
        choose.setOnClickListener(v -> pickNote());
        add(card, choose, 18);
        imageExport = button(tr("Convert to image PDF · Free","Konvertálás képes PDF-be · ingyenes"), true);
        imageExport.setOnClickListener(v -> startConversion(false));
        add(card, imageExport, 10);
        vectorExport = button(tr("Watch ad for vector PDF","Reklám megtekintése a vektoros PDF-hez"), false);
        vectorExport.setOnClickListener(v -> requestVector());
        add(card, vectorExport, 10);
        nativeButton=button(tr("Experimental native Rust: Off","Kísérleti natív Rust: Ki"),false);
        nativeButton.setOnClickListener(v->{
            if(!NativeRenderer.available())return;
            if(nativeMode){nativeMode=false;nativeButton.setText(tr("Experimental native Rust: Off","Kísérleti natív Rust: Ki"));return;}
            new AlertDialog.Builder(this).setTitle(tr("Experimental native rendering","Kísérleti natív renderelés"))
                .setMessage(tr("Uses the direct Rust renderer without WebView composition repairs. Uses Samsung-style page sizing; fonts and complex objects may still differ. Handwriting text layers and bookmarks use the existing engine instead. Original file unchanged.",
                    "Közvetlen Rust-renderelés a WebView kompozíciós javításai nélkül. Samsung-stílusú oldalméretet használ; a betűk és összetett objektumok továbbra is eltérhetnek. Kézírásréteg és könyvjelzők esetén a meglévő motor működik. Az eredeti fájl változatlan."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,w)->{
                    nativeMode=true;nativeButton.setText(tr("Experimental native Rust: On","Kísérleti natív Rust: Be"));
                }).show();
        });add(card,nativeButton,8);
        if(!NativeRenderer.available()){nativeButton.setVisibility(View.GONE);}
        recoverNativeButton=button(tr("Recover interrupted native export","Megszakadt natív export folytatása"),false);
        recoverNativeButton.setVisibility(View.GONE);recoverNativeButton.setOnClickListener(v->recoverNativeJob());add(card,recoverNativeButton,8);
        handwritingButton = button(tr("Handwriting search: Off","Kézíráskeresés: Ki"), false);
        handwritingButton.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(tr("Searchable handwriting (experimental)","Kereshető kézírás (kísérleti)"))
                .setItems(new String[]{tr("Off","Ki"),tr("English","Angol"),tr("Hungarian","Magyar")}, (dialog, which) -> {
                    handwritingLanguage = new String[]{"", "en-US", "hu"}[which];
                    handwritingButton.setText(tr("Handwriting search: ","Kézíráskeresés: ") + new String[]{tr("Off","Ki"),tr("English","Angol"),tr("Hungarian","Magyar")}[which]);
                    status.setText(which == 0 ? "Handwriting search disabled." : "Applies to vector export. First use downloads a language model; recognition then works offline.");
                }).show());
        add(card, handwritingButton, 8);
        pageButton = button(tr("Pages: All", "Oldalak: Mind"), false);
        pageButton.setOnClickListener(v -> choosePages()); add(card, pageButton, 8);
        bookmarkButton = button(tr("Page bookmarks: Off", "Oldalkönyvjelzők: Ki"), false);
        bookmarkButton.setOnClickListener(v -> chooseBookmarks()); add(card, bookmarkButton, 8);
        save = button(tr("Save PDF","PDF mentése"), false);
        save.setOnClickListener(v -> pickDestination());
        add(card, save, 10);
        previewButton = button(tr("Preview PDF", "PDF előnézete"), false);
        previewButton.setOnClickListener(v -> previewPdf()); add(card, previewButton, 8);
        column=workspaces[1];
        add(column,text(tr("Document tools","Dokumentumeszközök"),21,INK,true),4);
        pngButton=button(tr("Export PDF page as PNG","PDF-oldal exportálása PNG-ként"),false);
        pngButton.setOnClickListener(v->choosePng());add(column,pngButton,8);
        pptxButton=button(tr("Export PDF as PowerPoint","PDF exportálása PowerPointként"),false);
        pptxButton.setOnClickListener(v->choosePptx());add(column,pptxButton,8);
        textButton = button(tr("Export recognized text", "Felismert szöveg exportja"), false);
        textButton.setOnClickListener(v -> chooseTextFormat()); add(column, textButton, 8);
        indexButton = button(tr("Add recognized text to local search", "Felismert szöveg hozzáadása a helyi keresőhöz"), false);
        indexButton.setOnClickListener(v -> indexText()); add(workspaces[3], indexButton, 8);
        LinearLayout footer=new LinearLayout(this);footer.setOrientation(LinearLayout.VERTICAL);footer.setPadding(dp(18),dp(4),dp(18),dp(10));footer.setBackgroundColor(Color.WHITE);add(root,footer,0);
        cancelButton = button(tr("Cancel conversion", "Konvertálás megszakítása"), false);
        cancelButton.setOnClickListener(v -> { cancelled = true; if(nativeAttached)NativeJobService.cancelRequested=true;else ConversionService.cancelRequested = true; status.setText(tr("Cancelling after current step…", "Megszakítás az aktuális lépés után…")); updateButtons(); }); add(footer, cancelButton, 4);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(GREEN));
        add(footer, progress, 2);
        status = text(tr("Loading PDF engine…","PDF-motor betöltése…"), 15, MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setMaxLines(5);add(footer, status, 4);

        column=workspaces[1];
        mergeButton = button(tr("Merge existing PDFs", "Meglévő PDF-ek egyesítése"), false);
        mergeButton.setOnClickListener(v -> pickPdfs()); add(column, mergeButton, 12);

        editPdfButton=button(tr("Edit PDF pages","PDF-oldalak szerkesztése"),false);
        editPdfButton.setOnClickListener(v->{
            destinationOpen=true;updateButtons();
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/pdf").addCategory(Intent.CATEGORY_OPENABLE),PICK_EDIT_PDF);
        });add(column,editPdfButton,8);
        ocrButton=button(tr("Image / PDF page OCR","Kép / PDF-oldal OCR"),false);ocrButton.setOnClickListener(v->chooseOcr());add(column,ocrButton,8);
        column=workspaces[2];
        add(column,text(tr("Scientific recognition","Tudományos felismerés"),21,INK,true),4);
        add(column,text(tr("Select and unlock a source note in Convert before analyzing ink.","A tollvonások elemzése előtt válassz és oldj fel egy jegyzetet a Konvertálás fülön."),14,MUTED,false),6);
        analysisButton=button(tr("Formulas, tables, molecules, diagrams","Képletek, táblázatok, molekulák, ábrák"),false);analysisButton.setOnClickListener(v->chooseAnalysis());add(column,analysisButton,8);
        column=workspaces[3];
        add(column,text(tr("Library and study","Jegyzettár és tanulás"),21,INK,true),8);
        searchButton=button(tr("Search local note index","Keresés a helyi jegyzetindexben"),false);searchButton.setOnClickListener(v->searchIndex());add(column,searchButton,8);
        studyButton=button(tr("Study tools from recognized text","Tanulási segédletek a felismert szövegből"),false);
        studyButton.setOnClickListener(v->chooseStudy());add(column,studyButton,8);

        column=workspaces[4];
        add(column,text(tr("Settings and help","Beállítások és súgó"),21,INK,true),4);
        if (Build.VERSION.SDK_INT >= 33) {
            Button notifications = button(tr("Enable background progress notifications", "Háttérfolyamat-értesítések engedélyezése"), false);
            notifications.setOnClickListener(v -> requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 104)); add(column, notifications, 8);
        }
        add(column, text("Vector export preserves supported pen strokes and embedded image resolution. Some note elements may render differently.", 15, MUTED, false), 18);
        add(column, text(tr("Conversion happens on your device.","A konvertálás az eszközödön történik."), 15, MUTED, false), 8);
        add(column, text(tr("How to use","Használat"), 21, INK, true), 22);
        add(column, text("1. Open your note in Samsung Notes.\n2. Tap Share and choose Samsung Notes file (.sdocx).\n3. Send it to Notes to PDF: Vector Export.\n4. Choose free image export or unlock vector export, then save your PDF.", 15, MUTED, false), 8);
        add(column, text("Free image export is unlimited and works offline. Complete a rewarded ad to unlock vector export for the selected note.", 15, MUTED, false), 12);
        privacyButton = button(tr("Ad privacy choices","Hirdetési adatvédelmi beállítások"), false);
        privacyButton.setOnClickListener(v -> ads.privacy()); add(column, privacyButton, 8);
        ageButton = button(tr("Age group & ad settings","Korcsoport és hirdetési beállítások"), false);
        ageButton.setOnClickListener(v -> showAgeGroup()); add(column, ageButton, 8);
        Button support = button(tr("Contact support","Kapcsolat az ügyfélszolgálattal"), false);
        support.setOnClickListener(v -> showSupport());
        add(column, support, 8);
        Button notices = button(tr("Privacy & open-source notices","Adatvédelem és nyílt forráskód"), false);
        notices.setOnClickListener(v -> showPrivacy()); add(column, notices, 8);
        add(column, text("Independent app. Not affiliated with or endorsed by Samsung. Samsung Notes is a trademark of its owner.", 13, MUTED, false), 18);
        if (BuildConfig.DEMO_ADS) add(column, text(tr("Test version · Google demo ads","Tesztverzió · Google demóhirdetések"), 13, MUTED, false), 8);
        // Android 15+ lays target-35+ windows behind the bars. Older versions
        // fit this activity's content to the available window automatically.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        setContentView(root);selectWorkspace(0);
    }

    private void selectWorkspace(int index){
        if(index<0||index>=workspaces.length||workspaceScroll==null)return;workspaceIndex=index;
        for(int i=0;i<workspaces.length;i++){
            boolean active=i==index;workspaces[i].setVisibility(active?View.VISIBLE:View.GONE);workspaceButtons[i].setSelected(active);workspaceButtons[i].setTextColor(active?Color.WHITE:GREEN);workspaceButtons[i].setBackground(rounded(active?GREEN:Color.rgb(222,238,231),14));
        }
        workspaceScroll.scrollTo(0,0);
    }

    private void setupEngine() {
        engineStartupFailed = false;
        engine = new WebView(this);
        engine.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        root.addView(engine, new LinearLayout.LayoutParams(1, 1));
        engine.getSettings().setJavaScriptEnabled(true);
        engine.getSettings().setAllowFileAccess(false);
        engine.getSettings().setAllowContentAccess(false);
        engine.addJavascriptInterface(bridge, "NotesApp");
        engine.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if (!"https".equals(url.getScheme()) || !HOST.equals(url.getHost()) ||
                        !("GET".equals(request.getMethod()))) return missing();
                try {
                    switch (url.getPath()) {
                        case "/engine-startup.js": return asset("engine-startup.js", "text/javascript", "utf-8");
                        case "/engine.html": return asset("engine.html", "text/html", "utf-8");
                        case "/page-size.js": return asset("page-size.js", "text/javascript", "utf-8");
                        case "/pdf-lib.js": return asset("pdf-lib.js", "text/javascript", "utf-8");
                        case "/compose.js": return asset("compose.js", "text/javascript", "utf-8");
                        case "/pako.js": return asset("pako.js", "text/javascript", "utf-8");
                        case "/fontkit.js": return asset("fontkit.js", "text/javascript", "utf-8");
                        case "/Roboto-Regular.ttf": return asset("Roboto-Regular.ttf", "font/ttf", null);
                        case "/fflate.js": return asset("fflate.js", "text/javascript", "utf-8");
                        case "/engine.js": return asset("engine.js", "text/javascript", "utf-8");
                        case "/extractive-tools.js": return asset("extractive-tools.js", "text/javascript", "utf-8");
                        case "/extractive-model.js": return asset("extractive-model.js", "text/javascript", "utf-8");
                        case "/assistant-tools.js": return asset("assistant-tools.js", "text/javascript", "utf-8");
                        case "/assistant-neural.js": return asset("assistant-neural.js", "text/javascript", "utf-8");
                        case "/semantic-tools.js": return asset("semantic-tools.js", "text/javascript", "utf-8");
                        case "/semantic-neural.js": return asset("semantic-neural.js", "text/javascript", "utf-8");
                        case "/math-quality.js": return asset("math-quality.js", "text/javascript", "utf-8");
                        case "/math-direct.js": return asset("math-direct.js", "text/javascript", "utf-8");
                        case "/math-neural.js": return asset("math-neural.js", "text/javascript", "utf-8");
                        case "/math-ink.js": return asset("math-ink.js", "text/javascript", "utf-8");
                        case "/table-tools.js": return asset("table-tools.js", "text/javascript", "utf-8");
                        case "/source-exports.js": return asset("source-exports.js", "text/javascript", "utf-8");
                        case "/diagram-tools.js": return asset("diagram-tools.js", "text/javascript", "utf-8");
                        case "/science-tools.js": return asset("science-tools.js", "text/javascript", "utf-8");
                        case "/ink-analysis.js": return asset("ink-analysis.js", "text/javascript", "utf-8");
                        case "/pdf-tools.js": return asset("pdf-tools.js", "text/javascript", "utf-8");
                        case "/handwriting.js": return asset("handwriting.js", "text/javascript", "utf-8");
                        case "/sdocx.js": return asset("sdocx.js", "text/javascript", "utf-8");
                        case "/sdocx_bg.wasm": return asset("sdocx_bg.wasm", "application/wasm", null);
                        case "/note":
                            if(fallbackNativeInput&&NativeJob.UNSUPPORTED.equals(NativeJob.state(MainActivity.this))&&NativeJob.completeInput(MainActivity.this))
                                return new WebResourceResponse("application/octet-stream",null,200,"OK",Collections.singletonMap("Cache-Control","no-store"),new FileInputStream(NativeJob.input(MainActivity.this)));
                            Uri selected = note;
                            if (selected == null) return missing();
                            InputStream data = getContentResolver().openInputStream(selected);
                            if (data == null) return missing();
                            return new WebResourceResponse("application/octet-stream", null, 200, "OK",
                                    Collections.singletonMap("Cache-Control", "no-store"), data);
                        default:
                            String path = url.getPath();
                            if(BuildConfig.DEMO_ADS && path!=null && path.matches("/ml/[A-Za-z0-9_./-]+") && !path.contains("..")){
                                String mime=path.endsWith(".wasm")?"application/wasm":path.endsWith(".js")||path.endsWith(".mjs")?"text/javascript":path.endsWith(".json")?"application/json":"application/octet-stream";
                                return asset(path.substring(1),mime,null);
                            }
                            if (merging && path != null && path.matches("/merge/[0-9]{1,2}")) {
                                int index = Integer.parseInt(path.substring(7));
                                java.util.List<Uri> sources = mergeInputs;
                                if (index >= sources.size()) return missing();
                                InputStream pdf = getContentResolver().openInputStream(sources.get(index));
                                if (pdf == null) return missing();
                                return new WebResourceResponse("application/pdf", null, 200, "OK", Collections.singletonMap("Cache-Control", "no-store"), pdf);
                            }
                            return missing();
                    }
                } catch (IOException | RuntimeException error) {
                    return missing();
                }
            }

            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                root.removeView(view);
                view.destroy();
                engine = null;
                ready = false;
                if (!converted && !nativeAttached) {
                    bridge.discard();
                    generation++;
                    busy = false; cancellable = false; merging = false; mergeInputs = Collections.emptyList(); recognizedText = "[]"; ConversionService.stop(MainActivity.this);
                }
                setupEngine();
                updateButtons();
                status.setText("The PDF engine is restarting. For large files, try a smaller note.");
                return true;
            }
        });
        engine.loadUrl(ORIGIN + "/engine.html");
    }

    private WebResourceResponse asset(String name, String mime, String encoding) throws IOException {
        return new WebResourceResponse(mime, encoding, getAssets().open(name));
    }

    private WebResourceResponse missing() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private void updateButtons() {
        boolean idle = ready && !busy && !adShowing && !destinationOpen && !ageDialogOpen;
        choose.setEnabled(idle);
        handwritingButton.setEnabled(idle);
        nativeButton.setEnabled(idle && NativeRenderer.available());
        recoverNativeButton.setEnabled(!busy && !destinationOpen && !adShowing && !ageDialogOpen);
        pageButton.setEnabled(idle && note != null);
        bookmarkButton.setEnabled(idle);
        mergeButton.setEnabled(idle);
        searchButton.setEnabled(idle);
        editPdfButton.setEnabled(idle);studyButton.setEnabled(idle);ocrButton.setEnabled(idle);
        analysisButton.setEnabled(idle && note != null && vectorUnlocked);
        previewButton.setEnabled(converted && idle);
        pngButton.setEnabled(converted && idle);pptxButton.setEnabled(converted && idle);
        textButton.setEnabled(converted && idle && !recognizedText.equals("[]"));
        indexButton.setEnabled(textButton.isEnabled());
        cancelButton.setVisibility(cancellable && busy ? View.VISIBLE : View.GONE);
        cancelButton.setEnabled(cancellable && busy && !isConversionCancelled());
        imageExport.setEnabled(idle && note != null);
        vectorExport.setEnabled(idle && note != null);
        boolean entitled = vectorUnlocked;
        vectorExport.setText(entitled ? tr("Convert to vector PDF","Konvertálás vektoros PDF-be") : tr("Watch ad for vector PDF","Reklám megtekintése a vektoros PDF-hez"));
        privacyButton.setVisibility(ads != null && ads.privacyRequired() ? View.VISIBLE : View.GONE);
        privacyButton.setEnabled(!busy && !adShowing && !ageDialogOpen && !destinationOpen);
        ageButton.setEnabled(!busy && !adShowing && !destinationOpen && !ageDialogOpen);
        choose.setAlpha(choose.isEnabled() ? 1f : .5f);
        save.setEnabled(converted && !busy && !adShowing && !destinationOpen);
        save.setAlpha(save.isEnabled() ? 1f : .5f);
        progress.setVisibility(busy || (!ready && !engineStartupFailed) ? View.VISIBLE : View.GONE);
    }

    private void pickNote() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_NOTE);
    }

    private void pickDestination() {
        if (!converted || busy || adShowing || destinationOpen) return;
        destinationOpen = true; updateButtons();
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType("application/pdf").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_TITLE, pdfName);
        startActivityForResult(intent, SAVE_PDF);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SAVE_PDF || request == SAVE_TEXT || request == PICK_PDFS || request == SAVE_ANALYSIS || request == PICK_EDIT_PDF || request == SAVE_PNG || request == PICK_OCR_IMAGE || request == SAVE_PPTX || request == PICK_STUDY_TSV || request == SAVE_APKG || request == PICK_APKG) { destinationOpen = false; updateButtons(); }
        if (result != RESULT_OK || data == null) return;
        if (request == PICK_PDFS) { startMerge(data); return; }
        if (data.getData() == null) return;
        if (request == SAVE_TEXT) { writeText(data.getData()); return; }
        if (request == SAVE_ANALYSIS) { writeAnalysis(data.getData()); return; }
        if (request == PICK_EDIT_PDF) { editExistingPdf(data.getData()); return; }
        if (request == SAVE_PNG) { writePng(data.getData()); return; }
        if (request == PICK_OCR_IMAGE) { runOcr(data.getData(),0); return; }
        if (request == SAVE_PPTX) { writePptx(data.getData()); return; }
        if (request == PICK_STUDY_TSV) { importStudyTsv(data.getData()); return; }
        if (request == SAVE_APKG) { writeAnkiPackage(data.getData()); return; }
        if (request == PICK_APKG) { importAnkiPackage(data.getData()); return; }
        if (request == PICK_NOTE) {
            if (ready) openNote(data.getData());
            else pendingNote = data.getData();
        }
        if (request == SAVE_PDF) writePdf(data.getData());
    }

    static Uri sharedNote(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return null;
        Object stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        Uri uri = stream instanceof Uri ? (Uri) stream : null;
        ClipData clip = intent.getClipData();
        if (uri == null && clip != null && clip.getItemCount() == 1) {
            uri = clip.getItemAt(0).getUri();
        }
        return uri != null && "content".equals(uri.getScheme()) ? uri : null;
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                return cursor.getString(0);
            }
        } catch (RuntimeException ignored) { }
        return "Note.sdocx";
    }

    private void openNote(Uri uri) {
        if (!ready || busy || adShowing || destinationOpen) return;
        String name = displayName(uri);
        if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".sdoc")) {
            new AlertDialog.Builder(this)
                    .setMessage("Open the legacy .sdoc file in Samsung Notes and save it as .sdocx.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        bridge.discard();
        recognizedText = "[]"; pageSpec = ""; chapterSpec = ""; bookmarkButton.setText(bookmarkLabel()); pageButton.setText(tr("Pages: All", "Oldalak: Mind"));
        note = uri;
        pdfName = name.replaceFirst("(?i)\\.sdocx$", "") + ".pdf";
        fileLabel.setText(name);
        selectWorkspace(0);
        vectorUnlocked = false;
        converted = false;
        generation++;
        status.setText(tr("Choose image or vector export.","Válassz képes vagy vektoros exportálást."));
        updateButtons();
    }

    private void requestVector() {
        if (!ready || busy || adShowing || note == null) return;
        if (vectorUnlocked) { startConversion(true); return; }
        if (ageGroup == AgePolicy.UNKNOWN) { showAgeGroup(); return; }
        if (!AgePolicy.adsEligible(ageGroup)) {
            status.setText("Rewarded ads are unavailable for this age setting. Free image PDF export is available.");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Unlock vector export")
            .setMessage("Complete a rewarded ad to unlock vector export for this note. Closing it before earning the reward will not unlock export. Free image export remains available.")
            .setNegativeButton("Cancel", null).setPositiveButton("Watch ad", (dialog, which) -> {
                if (busy || adShowing || note == null) return;
                adShowing = true; updateButtons();
                ads.show((earned, message) -> {
                    adShowing = false; status.setText(message);
                    if (earned) { vectorUnlocked = true; startConversion(true); }
                    updateButtons();
                });
            }).show();
    }

    private void startConversion(boolean vector) {
        if (!ready || busy || note == null || adShowing || destinationOpen) return;
        if (vector && !vectorUnlocked) return;
        if(NativeJob.DONE.equals(NativeJob.state(this))&&NativeJob.saved(this)){bridge.discard();NativeJob.clear(this);}
        if(!NativeJob.NONE.equals(NativeJob.state(this))){recoverNativeJob();return;}
        bridge.discard(); generation++;
        vectorMode = vector; busy = true; converted = false;
        cancelled = false; cancellable = true; merging = false; recognizedText = "[]"; currentPhase = "";
        progress.setIndeterminate(true);
        pdfName = displayName(note).replaceFirst("(?i)\\.sdocx$", "") + (vector ? "-vector.pdf" : "-image.pdf");
        status.setText(tr("Converting note…","Jegyzet konvertálása…")); updateButtons();
        if(vector&&nativeMode&&NativeRenderer.available()&&handwritingLanguage.isEmpty()&&!bookmarks){
            startNativeConversion(note,pageSpec,generation);return;
        }
        ConversionService.start(this);runExistingEngine(vector);
    }
    private void runExistingEngine(boolean vector){
        engine.evaluateJavascript("globalThis.exportNote(" + org.json.JSONObject.quote(vector ? handwritingLanguage : "") + "," + org.json.JSONObject.quote(pageSpec) + "," + (vector && bookmarks) + "," + org.json.JSONObject.quote(chapterSpec) + ")", null);
    }
    private void startNativeConversion(Uri source,String selection,int job){
        boolean created=false;
        try{
            NativeJob.begin(this,pdfName,selection);created=true;
            nativeAttached=true;NativeJobService.cancelRequested=false;
            nativeStartDeadline=android.os.SystemClock.elapsedRealtime()+15000;NativeJobService.start(this,source);
            status.setText(tr("Native background export…","Natív háttérexport…"));
        }catch(IOException|RuntimeException ex){
            nativeAttached=false;
            if(created)NativeJob.clear(this);
            if(!NativeJob.NONE.equals(NativeJob.state(this))){busy=false;cancellable=false;updateButtons();recoverNativeJob();return;}
            ConversionService.start(this);runExistingEngine(true);
        }
    }
    @Override protected void onResume(){
        super.onResume();nativeHandler.removeCallbacks(nativePoll);nativeHandler.post(nativePoll);
    }
    @Override protected void onPause(){
        nativeHandler.removeCallbacks(nativePoll);super.onPause();
    }
    private void checkNativeJob(){
        if(isDestroyed())return;
        String s=NativeJob.state(this);
        if(NativeJob.NONE.equals(s)||fallbackNativeInput&&(busy||converted)){recoverNativeButton.setVisibility(View.GONE);return;}
        if(NativeJob.DONE.equals(s)&&NativeJob.result(this).equals(stagedPdf)){recoverNativeButton.setVisibility(View.GONE);return;}
        if(NativeJob.DONE.equals(s)&&NativeJob.saved(this)&&!nativeAttached){recoverNativeButton.setVisibility(View.GONE);return;}
        if(NativeJobService.running||nativeAttached&&NativeJob.active(s)&&android.os.SystemClock.elapsedRealtime()<nativeStartDeadline){
            nativeAttached=true;busy=true;cancellable=true;converted=false;vectorMode=true;
            recoverNativeButton.setVisibility(View.GONE);
            int total=NativeJobService.totalPages,done=NativeJobService.completedPages;
            progress.setIndeterminate(total<=0);if(total>0){progress.setMax(total);progress.setProgress(Math.min(done,total));}
            status.setText(NativeJob.COPYING.equals(s)?tr("Preparing background input…","Háttérexport bemenetének előkészítése…"):total>0?tr("Native pages: ","Natív oldalak: ")+done+" / "+total:tr("Native background export…","Natív háttérexport…"));
            updateButtons();return;
        }
        if(NativeJobPolicy.canCollect(s,NativeJob.result(this).isFile(),nativeAttached,!busy&&!converted&&!destinationOpen&&!adShowing&&!ageDialogOpen&&note==null)){
            attachNativeResult();return;
        }
        if(nativeAttached){nativeAttached=false;busy=false;cancellable=false;cancelled=false;updateButtons();}
        if(busy||destinationOpen||adShowing)return;
        recoverNativeButton.setVisibility(View.VISIBLE);
        recoverNativeButton.setText(NativeJob.UNSUPPORTED.equals(s)?tr("Use compatible PDF engine","Kompatibilis PDF-motor használata"):NativeJob.DONE.equals(s)&&NativeJob.result(this).isFile()?tr("Recover unsaved PDF","Még nem mentett PDF visszaállítása"):NativeJob.canRestart(this)?tr("Recover interrupted native export","Megszakadt natív export folytatása"):tr("Discard incomplete native job","Hiányos natív export elvetése"));
    }
    private void attachNativeResult(){
        if(!NativeJob.DONE.equals(NativeJob.state(this))||!NativeJob.result(this).isFile())return;
        bridge.discard();stagedPdf=NativeJob.result(this);pdfName=NativeJob.name(this);
        renderedStatus=NativeJob.pages(this)+tr(" pages ready. Native background export."," oldal kész. Natív háttérexport.");
        nativeAttached=false;busy=false;cancellable=false;converted=true;vectorMode=true;cancelled=false;
        save.setText(tr("Save vector PDF","Vektoros PDF mentése"));selectWorkspace(0);status.setText(renderedStatus);updateButtons();
    }
    private void startNativeFallback(){
        if(!ready||busy||!NativeJob.UNSUPPORTED.equals(NativeJob.state(this))||!NativeJob.completeInput(this))return;
        bridge.discard();generation++;fallbackNativeInput=true;nativeAttached=false;vectorMode=true;busy=true;converted=false;cancelled=false;cancellable=true;
        recognizedText="[]";merging=false;pageSpec=NativeJob.selection(this);pdfName=NativeJob.name(this);
        bookmarks=false;chapterSpec="";ConversionService.cancelRequested=false;ConversionService.start(this);updateButtons();
        status.setText(tr("Compatible export from private staged note…","Kompatibilis export a privát jegyzetmásolatból…"));runExistingEngine(true);
    }
    private void recoverNativeJob(){
        if(busy||NativeJobService.running)return;
        String state=NativeJob.state(this);
        if(NativeJob.UNSUPPORTED.equals(state)&&NativeJob.completeInput(this)){
            new AlertDialog.Builder(this).setTitle(tr("Native compatibility check","Natív kompatibilitás ellenőrzése"))
                .setMessage(tr("This note may lose content in native export. Continue with the compatible renderer without another ad. Original input remains private.","A natív export ennél a jegyzetnél tartalomvesztést okozhat. Folytasd a kompatibilis motorral újabb reklám nélkül. A bemenet helyben marad.")+"\n"+NativeJob.reason(this))
                .setNegativeButton(android.R.string.cancel,null).setNeutralButton(tr("Discard","Elvetés"),(d,w)->{NativeJob.clear(this);recoverNativeButton.setVisibility(View.GONE);})
                .setPositiveButton(tr("Use compatible engine","Kompatibilis motor"),(d,w)->startNativeFallback()).show();return;
        }
        if(NativeJob.DONE.equals(state)&&NativeJob.result(this).isFile()){
            new AlertDialog.Builder(this).setTitle(tr("Completed native PDF","Elkészült natív PDF"))
                .setMessage(tr("Keep the completed PDF until it is saved or explicitly discarded.","A kész PDF megmarad mentésig vagy kifejezett elvetésig."))
                .setNegativeButton(android.R.string.cancel,null).setNeutralButton(tr("Discard","Elvetés"),(d,w)->{
                    if(NativeJob.result(this).equals(stagedPdf)){bridge.discard();converted=false;}NativeJob.clear(this);updateButtons();
                }).setPositiveButton(tr("Open result","Eredmény megnyitása"),(d,w)->attachNativeResult()).show();return;
        }
        final boolean can=NativeRenderer.available()&&NativeJob.canRestart(this);
        new AlertDialog.Builder(this).setTitle(tr("Previous native export","Korábbi natív export"))
            .setMessage(can?tr("The complete private input is available. Resume rendering without watching another ad. Completed page checkpoints are reused; an incomplete page is rendered again.","A teljes privát bemenet elérhető. Újabb reklám nélkül folytatható a renderelés. A teljesen elkészült oldalak megmaradnak; a félkész oldal újrarenderelődik."):
                tr("No complete restartable input is available. Discard the incomplete job.","Nincs teljes, újraindítható bemenet. Vesd el a hiányos feladatot."))
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(tr("Discard","Elvetés"),(d,w)->{NativeJob.clear(this);recoverNativeButton.setVisibility(View.GONE);})
            .setPositiveButton(can?tr("Restart","Újraindítás"):tr("Discard","Elvetés"),(d,w)->{
                if(!can){NativeJob.clear(this);recoverNativeButton.setVisibility(View.GONE);return;}
                try{nativeAttached=true;busy=true;cancellable=true;converted=false;cancelled=false;NativeJobService.cancelRequested=false;nativeStartDeadline=android.os.SystemClock.elapsedRealtime()+15000;NativeJobService.start(this,null);updateButtons();}
                catch(RuntimeException ex){nativeAttached=false;busy=false;cancellable=false;updateButtons();}
            }).show();
    }

    private void conversionFinished() {
        if (isConversionCancelled()) { cancelFinished(); return; }
        if (vectorMode) { selectWorkspace(0);converted = true; busy = false; cancellable = false; ConversionService.stop(this); save.setText(merging ? tr("Save processed PDF", "Feldolgozott PDF mentése") : tr("Save vector PDF", "Vektoros PDF mentése")); merging = false; mergeInputs = Collections.emptyList(); updateButtons(); status.setText(renderedStatus); return; }
        File source = stagedPdf;
        int job = generation;
        status.setText(tr("Preparing image PDF…","Képes PDF előkészítése…"));
        if (engine != null) { root.removeView(engine); engine.destroy(); engine = null; ready = false; }
        io.execute(() -> {
            File target = null;
            try {
                target = File.createTempFile("note-", ".pdf", getCacheDir());
                RasterPdf.convert(source, target, this::isConversionCancelled, (done,total) -> runOnUiThread(() -> showProgress("Preparing image PDF",done,total)));
                File result = target;
                runOnUiThread(() -> {
                    if (isDestroyed() || job != generation) { result.delete(); return; }
                    if (isConversionCancelled()) { result.delete(); cancelFinished(); setupEngine(); return; }
                    source.delete(); stagedPdf = result; converted = true; busy = false; cancellable = false; ConversionService.stop(this);
                    save.setText(tr("Save image PDF","Képes PDF mentése"));selectWorkspace(0); setupEngine(); updateButtons(); status.setText(renderedStatus);
                });
            } catch (IOException | RuntimeException | OutOfMemoryError error) {
                if (target != null) target.delete();
                runOnUiThread(() -> {
                    if (isDestroyed() || job != generation) return;
                    if (isConversionCancelled()) { cancelFinished(); setupEngine(); return; }
                    bridge.discard(); busy = false; converted = false; cancellable = false; ConversionService.stop(this);
                    setupEngine(); updateButtons(); status.setText("Image export failed. Try a smaller note. Your original note is unchanged.");
                });
            }
        });
    }


    private String tr(String en, String hu) { return java.util.Locale.getDefault().getLanguage().equals("hu") ? hu : en; }
    private String pageLabel() { return tr("Pages: ", "Oldalak: ") + (pageSpec.isEmpty() ? tr("All","Mind") : pageSpec); }
    private String bookmarkLabel() { return tr("PDF bookmarks: ", "PDF-könyvjelzők: ") + (!bookmarks ? tr("Off","Ki") : chapterSpec.isEmpty() ? tr("Page numbers","Oldalszámok") : chapterSpec.equals("@auto") ? tr("Detected headings","Felismert címsorok") : tr("Chapter titles","Fejezetcímek")); }
    private void chooseBookmarks(){
        new AlertDialog.Builder(this).setTitle(tr("PDF table of contents","PDF tartalomjegyzék"))
            .setItems(new String[]{tr("Off","Ki"),tr("Page bookmarks","Oldalkönyvjelzők"),tr("Custom chapter names","Egyéni fejezetcímek"),tr("Experimental numbered headings from handwriting","Kísérleti számozott címsorok kézírásból")},(d,w)->{
                if(w<2){bookmarks=w==1;chapterSpec="";bookmarkButton.setText(bookmarkLabel());return;}
                if(w==3){if(handwritingLanguage.isEmpty()){status.setText(tr("Enable handwriting recognition first.","Először engedélyezd a kézírás-felismerést."));return;}bookmarks=true;chapterSpec="@auto";bookmarkButton.setText(bookmarkLabel());return;}
                android.widget.EditText field=new android.widget.EditText(this);
                field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);field.setMinLines(4);
                field.setText(chapterSpec.equals("@auto")?"":chapterSpec);field.setHint("1: # "+tr("Introduction","Bevezetés")+"\n2: ## "+tr("Methods","Módszerek")+"\n5: # "+tr("Results","Eredmények"));
                AlertDialog editor=new AlertDialog.Builder(this).setTitle(tr("Chapter titles","Fejezetcímek"))
                    .setMessage(tr("One line per chapter: original output page: title. Optional #, ## or ### before title indicates nesting. Omitted pages are skipped; unnamed pages retain page bookmarks. Vector export only.","Fejezetenként egy sor: eredeti kimeneti oldalszám: cím. A cím előtti #, ## vagy ### jelöli a hierarchiaszintet. A kihagyott oldalak kimaradnak, a név nélküli oldalak oldalszámot kapnak. Csak vektoros exportnál."))
                    .setView(field).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
                editor.setOnShowListener(v->editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                    String spec=field.getText().toString().trim();
                    if(spec.length()>12000){field.setError(tr("List too long","Túl hosszú lista"));return;}
                    java.util.HashSet<Integer> pages=new java.util.HashSet<>();
                    for(String line:spec.split("\\r?\\n")){
                        if(line.trim().isEmpty())continue;
                        java.util.regex.Matcher match=java.util.regex.Pattern.compile("^\\s*(\\d+)\\s*:\\s*(\\S.*?)\\s*$").matcher(line);
                        try{if(!match.matches()||Integer.parseInt(match.group(1))<1||!pages.add(Integer.parseInt(match.group(1)))||match.group(2).length()>160)throw new IllegalArgumentException();}
                        catch(RuntimeException ex){field.setError(tr("Invalid or duplicate chapter entry","Hibás vagy ismétlődő fejezetbejegyzés"));return;}
                    }
                    bookmarks=true;chapterSpec=spec;bookmarkButton.setText(bookmarkLabel());editor.dismiss();
                }));editor.show();
            }).show();
    }

    private void chooseAnalysis(){
        if(!ready||busy||note==null||!vectorUnlocked)return;
        new AlertDialog.Builder(this).setTitle(tr("Experimental drawing tools","Kísérleti rajzfeldolgozás"))
            .setItems(new String[]{tr("Calibrated chart → CSV","Kalibrált diagram → CSV"),tr("Unlabeled carbon skeleton → MOL","Jelöletlen szénváz → MOL"),tr("Stored formulas → LaTeX","Tárolt képletek → LaTeX"),tr("Source page → SVG","Forrásoldal → SVG"),tr("Calibrated handwritten table → Excel","Kalibrált kézírásos táblázat → Excel"),tr("Handwritten formula → LaTeX (experimental)","Kézzel írt képlet → LaTeX (kísérleti)"),tr("Simple skeletal reaction → RXN","Egyszerű szénvázas reakció → RXN"),tr("Control block diagram → Draw.io","Szabályozási blokkdiagram → Draw.io"),tr("Suggest ink regions → JSON","Tollvonás-régiók elkülönítése → JSON"),tr("Offline formula recognition → LaTeX","Offline képletfelismerés → LaTeX"),tr("Molecule with selected atom labels","Molekula kijelölt atomjelekkel")},(d,w)->{
                if(w==9&&!neuralModelAvailable()){status.setText(tr("The offline formula model requires at least 2500 MiB of available memory on a supported device.","Az offline képletfelismeréshez támogatott készülék és legalább 2500 MiB szabad memória szükséges."));return;}
                analysisParameters(new String[]{"csv","mol","tex","svg","xlsx","texink","rxn","drawio","json","texneural","mollabel"}[w]);
            }).show();
    }
    private boolean assistantModelAvailable(){
        if(!semanticModelAvailable())return false;
        if(modelMemoryAvailable(2500))try(InputStream ignored=getAssets().open("ml/models/onnx-community/xlm-roberta-base-squad2-distilled-ONNX/config.json")){return true;}catch(IOException ex){}
        if(!modelMemoryAvailable(4000))return false;
        try(InputStream ignored=getAssets().open("ml/models/onnx-community/Qwen2.5-0.5B-Instruct/config.json")){return true;}catch(IOException ex){return false;}
    }
    private boolean semanticModelAvailable(){
        if(!modelMemoryAvailable(1800))return false;
        try(InputStream ignored=getAssets().open("ml/models/Xenova/paraphrase-multilingual-MiniLM-L12-v2/config.json")){return true;}catch(IOException ex){return false;}
    }
    private boolean modelMemoryAvailable(int mib){
        if(!BuildConfig.DEMO_ADS)return false;
        android.app.ActivityManager am=getSystemService(android.app.ActivityManager.class);if(am==null||am.isLowRamDevice())return false;
        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(info);
        return !info.lowMemory&&info.availMem>=(long)mib*1024*1024;
    }
    private boolean neuralModelAvailable(){
        if(!modelMemoryAvailable(2500))return false;
        try(InputStream ignored=getAssets().open("ml/models/onnx-community/TexTeller3-ONNX/config.json")){return true;}catch(IOException ex){return false;}
    }
    private void analysisParameters(String kind){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(20),dp(8),dp(20),dp(8));
        android.widget.EditText page=new android.widget.EditText(this);page.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);page.setText("1");
        add(form,text(tr("Source note page number","Forrásjegyzet oldalszáma"),14,INK,false),0);add(form,page,0);
        android.widget.EditText limits=new android.widget.EditText(this);limits.setSingleLine(true);limits.setText("0,10,0,10");
        android.widget.CheckBox xlog=new android.widget.CheckBox(this),ylog=new android.widget.CheckBox(this),scatter=new android.widget.CheckBox(this);
        scatter.setText(tr("Isolated data points (scatter plot)","Különálló adatpontok (szórásdiagram)"));
        xlog.setText(tr("Logarithmic X","Logaritmikus X"));ylog.setText(tr("Logarithmic Y","Logaritmikus Y"));
        android.widget.EditText manual=new android.widget.EditText(this);manual.setSingleLine(true);manual.setHint("10, 90, 90, 10");
        if(kind.equals("csv")){
            add(form,text(tr("Axis limits: xmin, xmax, ymin, ymax (decimal point)","Tengelyhatárok: xmin, xmax, ymin, ymax (tizedespont)"),14,INK,false),4);add(form,limits,0);
            add(form,xlog,0);add(form,ylog,0);add(form,scatter,0);
            add(form,text(tr("Optional manual axes (% of source page): left X, bottom Y, right X, top Y. Y starts at the top. Blank = automatic.","Opcionális kézi tengelyek (a forrásoldal %-ában): bal X, alsó Y, jobb X, felső Y. Y felülről indul. Üres = automatikus."),13,MUTED,false),4);add(form,manual,0);
        }
        android.widget.CheckBox multiple=new android.widget.CheckBox(this);
        multiple.setText(tr("Experimental parallel double/triple bonds","Kísérleti párhuzamos kettős/hármas kötések"));
        if(kind.equals("mol")||kind.equals("rxn")||kind.equals("mollabel"))add(form,multiple,4);
        android.widget.EditText grid=new android.widget.EditText(this),bounds=new android.widget.EditText(this),xEdges=new android.widget.EditText(this),yEdges=new android.widget.EditText(this);
        android.widget.CheckBox autoGrid=new android.widget.CheckBox(this),borderless=new android.widget.CheckBox(this);autoGrid.setText(tr("Automatically detect ruled cells","Vonalazott cellák automatikus felismerése"));borderless.setText(tr("Borderless table: detect clear gutters","Vonalazás nélküli táblázat: üres sávok felismerése"));
        grid.setSingleLine(true);grid.setText("3,4");bounds.setSingleLine(true);bounds.setText("10,10,90,90");
        android.widget.EditText labelRegions=new android.widget.EditText(this);labelRegions.setHint("30,10,35,15; 60,20,65,25");
        if(kind.equals("mollabel")){add(form,text(tr("Atom-label regions (page %, left, top, right, bottom; semicolon separated)","Atomjel-régiók (oldal %, bal, felső, jobb, alsó; pontosvesszővel elválasztva)"),14,INK,false),4);add(form,labelRegions,0);}
        if(kind.equals("xlsx")){
            add(form,text(tr("Rows, columns (max 100 cells; borderless: 0 = infer)","Sorok, oszlopok (maximum 100 cella; vonalazás nélkül: 0 = becslés)"),14,INK,false),4);add(form,grid,0);
            add(form,text(tr("Table bounds in page percentages: left, top, right, bottom","Táblázat határai az oldal %-ában: bal, felső, jobb, alsó"),14,INK,false),4);add(form,bounds,0);
            add(form,autoGrid,4);add(form,borderless,4);xEdges.setHint("0,25,70,100");yEdges.setHint("0,15,50,100");xEdges.setSingleLine(true);yEdges.setSingleLine(true);
            add(form,text(tr("Optional unequal column and row edges (% within table, 0 to 100). Leave both blank for equal cells.","Opcionális eltérő oszlop- és sorhatárok (táblázaton belüli %, 0–100). Mindkettő üres: egyenletes cellák."),13,MUTED,false),4);add(form,xEdges,0);add(form,yEdges,0);
        }
        String warning=kind.equals("csv")?tr("Use an isolated chart. Automatic calibration requires straight axes meeting at the lower-left. Logarithmic limits must be positive. Verify candidate curves.","Különálló diagramot használj. Automatikus kalibrációhoz egyenes, bal alul találkozó tengelyek szükségesek. Logaritmikus határok pozitívak legyenek. Ellenőrizd a jelölt görbéket."):
            tr("Use an isolated unlabeled carbon skeleton. Parallel-bond detection is optional and experimental; atom labels, charges and stereochemistry are not recognized. Verify every bond.","Különálló, jelöletlen szénvázat használj. A párhuzamos többszörös kötések felismerése opcionális és kísérleti; atomjelölés, töltés és sztereokémia nem felismerhető. Ellenőrizd minden kötést.");
        if(kind.equals("texink")||kind.equals("texneural")){bounds.setText("0,0,100,100");add(form,text(tr("Formula bounds (%): left, top, right, bottom","Képlet határai (%): bal, felső, jobb, alsó"),14,INK,false),4);add(form,bounds,0);}
        if(kind.equals("mollabel"))warning=tr("Select isolated terminal atom labels only. Bonds must not cross label regions. English ink OCR may download its model; check every proposed label.","Csak elkülönített végállású atomjeleket jelölj ki. A kötések ne keresztezzék a régiókat. Az angol kézírásmodell letöltődhet; ellenőrizz minden javasolt jelet.");
        android.widget.CheckBox undirected=new android.widget.CheckBox(this);
        if(kind.equals("drawio")){
            bounds.setText("0,0,100,100");
            add(form,text(tr("Diagram bounds as page percentages (left, top, right, bottom)","Az ábra határai az oldal százalékában (bal, felső, jobb, alsó)"),14,INK,false),4);
            add(form,bounds,0);
            undirected.setText(tr("Include lines without a clear arrowhead as undirected connections","A bizonytalan vagy hiányzó nyílhegyű vonalak megtartása irány nélkül"));
            add(form,undirected,4);
            warning=tr("Select one complete diagram. Supports rectangular blocks, crossed circles and straight or right-angle connections. Check the links and add signs, names and transfer functions in Draw.io.",
                       "Egy teljes ábrát jelölj ki. Téglalap alakú blokkokat, áthúzott köröket, egyenes és derékszögben megtört összekötéseket ismer fel. A Draw.io-ban ellenőrizd a kapcsolatokat, és add meg az előjeleket, neveket és átviteli függvényeket.");
        }
        if(kind.equals("json"))warning=tr("Suggests spatial ink clusters; unclassified regions are retained.","Térbeli tollvonáscsoportokat javasol; a nem besorolható régiókat megőrzi.");
        if(kind.equals("rxn"))warning=tr("Unlabeled carbon skeletons on each side of one horizontal arrow, optionally separated by isolated two-stroke plus signs. No chemical label or reagent OCR.","Jelöletlen szénvázak egy vízszintes reakciónyíl két oldalán, opcionálisan elkülönített, két vonásból álló pluszjelekkel. Nincs atomjel- vagy reagensfelismerés.");
        if(kind.equals("texink"))warning=tr("Select one complete formula. English handwriting model may download on first use. Fractions and simple indices are experimental; verify every symbol. No arbitrary equation recognition yet.","Egy teljes képletet jelölj ki. Az angol kézírásmodell első használatkor letöltődhet. A törtek és egyszerű indexek felismerése kísérleti; ellenőrizz minden jelet. Általános képletfelismerés még nincs.");
        if(kind.equals("texneural"))warning=tr("Experimental offline neural model. Select one complete handwritten formula. Memory intensive; verify raw LaTeX.","Kísérleti offline neurális modell. Egy teljes képletet jelölj ki. Nagy memóriaigényű; ellenőrizd a nyers LaTeX kimenetet.");
        if(kind.equals("xlsx"))warning=tr("Equal or unequal rectangular cells. Auto detection requires a tightly selected ruled table; ambiguous broken borders are rejected. Select handwriting language first. Review results.","Egyforma vagy eltérő méretű téglalap alakú cellák. Automatikus felismeréshez szorosan körülhatárolt, vonalazott táblázat szükséges; a bizonytalan határokat elutasítja. Válaszd ki előre a kézírás nyelvét. Ellenőrizd az eredményt.");
        if(kind.equals("tex"))warning=tr("Exports existing Samsung Formula LaTeX metadata, not arbitrary handwriting OCR.","A Samsung Formula objektumok meglévő LaTeX-adatait exportálja, nem általános képlet-OCR.");
        if(kind.equals("svg"))warning=tr("Native vector page output. Some PDF-specific corrections are not applied.","Natív vektoros oldalkimenet. Bizonyos PDF-specifikus korrekciók nem érvényesülnek.");
        add(form,text(warning,13,MUTED,false),6);
        ScrollView fields=new ScrollView(this);fields.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Analysis parameters","Felismerési paraméterek")).setView(fields)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try{
                int p=Integer.parseInt(page.getText().toString().trim());if(p<1)throw new IllegalArgumentException();
                org.json.JSONObject cal=new org.json.JSONObject();
                if(kind.equals("csv")){
                    String[] a=limits.getText().toString().split(",");if(a.length!=4)throw new IllegalArgumentException();
                    String[] keys={"xmin","xmax","ymin","ymax"};for(int i=0;i<4;i++){double n=Double.parseDouble(a[i].trim());if(!Double.isFinite(n))throw new IllegalArgumentException();cal.put(keys[i],n);}
                    cal.put("xlog",xlog.isChecked());cal.put("ylog",ylog.isChecked());cal.put("scatter",scatter.isChecked());
                    if(!manual.getText().toString().trim().isEmpty()){
                        String[] coordinates=manual.getText().toString().split(",");if(coordinates.length!=4)throw new IllegalArgumentException();
                        org.json.JSONArray array=new org.json.JSONArray();
                        for(String coord:coordinates){double value=Double.parseDouble(coord.trim());if(!Double.isFinite(value)||value<0||value>100)throw new IllegalArgumentException();array.put(value);}
                        cal.put("manual",array);
                    }
                }
                if(kind.equals("mol")||kind.equals("rxn")||kind.equals("mollabel"))cal.put("multipleBonds",multiple.isChecked());
                if(kind.equals("mollabel")){
                    String[] regions=labelRegions.getText().toString().split(";");if(regions.length>12)throw new IllegalArgumentException();org.json.JSONArray all=new org.json.JSONArray();
                    for(String region:regions){String[] coordinates=region.split(",");if(coordinates.length!=4)throw new IllegalArgumentException();org.json.JSONArray r=new org.json.JSONArray();for(String coord:coordinates){double value=Double.parseDouble(coord.trim());if(!Double.isFinite(value)||value<0||value>100)throw new IllegalArgumentException();r.put(value);}all.put(r);}cal.put("labelRegions",all);
                }
                if(kind.equals("drawio"))cal.put("undirected",undirected.isChecked());
                if(kind.equals("texink")||kind.equals("texneural")||kind.equals("drawio")){
                    String[] bb=bounds.getText().toString().split(",",-1);if(bb.length!=4)throw new IllegalArgumentException();
                    org.json.JSONArray border=new org.json.JSONArray();for(String s:bb){double n=Double.parseDouble(s.trim());if(!Double.isFinite(n)||n<0||n>100)throw new IllegalArgumentException();border.put(n);}
                    if(border.getDouble(0)>=border.getDouble(2)||border.getDouble(1)>=border.getDouble(3))throw new IllegalArgumentException();
                    cal.put("bounds",border);
                }
                if(kind.equals("xlsx")){
                    if(handwritingLanguage.isEmpty()){page.setError(tr("Enable handwriting recognition first.","Először engedélyezd a kézírás-felismerést."));return;}
                    String[] rc=grid.getText().toString().split(","),bb=bounds.getText().toString().split(",");
                    if(rc.length!=2||bb.length!=4)throw new IllegalArgumentException();
                    int rows=Integer.parseInt(rc[0].trim()),cols=Integer.parseInt(rc[1].trim());
                    if(rows<(borderless.isChecked()?0:1)||cols<(borderless.isChecked()?0:1)||rows>100||cols>100||(long)rows*cols>100)throw new IllegalArgumentException();
                    org.json.JSONArray border=new org.json.JSONArray();for(String s:bb){double n=Double.parseDouble(s.trim());if(!Double.isFinite(n)||n<0||n>100)throw new IllegalArgumentException();border.put(n);}
                    cal.put("rows",rows);cal.put("cols",cols);cal.put("bounds",border);cal.put("language",handwritingLanguage);cal.put("auto",autoGrid.isChecked());cal.put("borderless",borderless.isChecked());if(autoGrid.isChecked()&&borderless.isChecked())throw new IllegalArgumentException();
                    if(!autoGrid.isChecked()&&!borderless.isChecked()&&(!xEdges.getText().toString().trim().isEmpty()||!yEdges.getText().toString().trim().isEmpty())){
                        String[] axes={xEdges.getText().toString(),yEdges.getText().toString()};String[] keys={"xEdges","yEdges"};
                        for(int k=0;k<2;k++){org.json.JSONArray values=new org.json.JSONArray();for(String token:axes[k].split(",")){double n=Double.parseDouble(token.trim());if(!Double.isFinite(n)||n<0||n>100)throw new IllegalArgumentException();values.put(n);}cal.put(keys[k],values);}
                    }
                }
                dialog.dismiss();busy=true;cancelled=false;ConversionService.cancelRequested=false;analysisContent="";status.setText(tr("Analyzing drawing…","Rajz elemzése…"));updateButtons();
                engine.evaluateJavascript("globalThis.analyzeInk("+org.json.JSONObject.quote(kind)+","+p+","+cal+")",null);
            }catch(Exception e){page.setError(tr("Check page number and axis limits.","Ellenőrizd az oldalszámot és a tengelyhatárokat."));}
        }));dialog.show();
    }
    private void showAnalysis(String kind,String content,String summary){
        if(isDestroyed())return;busy=false;updateButtons();
        if(content.isEmpty()){new AlertDialog.Builder(this).setTitle(tr("No reliable candidate","Nincs megbízható jelölt")).setMessage(summary).setPositiveButton("OK",null).show();return;}
        if(kind.equals("cards")){showCardCandidates(content,summary);return;}
        analysisFormat=kind;analysisContent=content;
        AlertDialog.Builder review=new AlertDialog.Builder(this).setTitle(tr("Review experimental candidate","Kísérleti eredmény ellenőrzése"));
        if(kind.equals("mol")){
            LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(8),dp(16),dp(8));
            add(panel,text(summary,14,INK,false),0);
            try{panel.addView(new MoleculePreview(this,content),new LinearLayout.LayoutParams(-1,dp(260)));}
            catch(RuntimeException ex){add(panel,text(tr("Preview unavailable; inspect MOL text.","Az előnézet nem érhető el; ellenőrizd a MOL szövegét."),14,MUTED,false),4);}
            TextView raw=text(content.substring(0,Math.min(1800,content.length())),11,MUTED,false);
            raw.setTypeface(Typeface.MONOSPACE);add(panel,raw,4);
            ScrollView scroll=new ScrollView(this);scroll.addView(panel);review.setView(scroll);
            review.setNeutralButton(tr("Molecule tools","Molekulaeszközök"),(d,w)->new AlertDialog.Builder(this).setTitle(tr("Molecule tools","Molekulaeszközök"))
                .setItems(new String[]{tr("Edit atom labels","Atomjelek javítása"),tr("Formula and molar mass","Összegképlet és moláris tömeg")},(x,y)->{
                    if(y==0){editAtomLabels(content);return;}busy=true;updateButtons();engine.evaluateJavascript("globalThis.moleculeProperties("+org.json.JSONObject.quote(content)+")",null);
                }).setNegativeButton(android.R.string.cancel,null).show());
        }else {
            review.setMessage(kind.equals("xlsx")?summary:summary+"\n\n"+content.substring(0,Math.min(1800,content.length())));
            if(kind.equals("tex"))review.setNeutralButton(tr("Edit LaTeX","LaTeX szerkesztése"),(d,w)->{
                android.widget.EditText field=new android.widget.EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);field.setText(content);
                new AlertDialog.Builder(this).setTitle(tr("Correct LaTeX candidate","LaTeX-jelölt javítása")).setView(field).setNegativeButton(android.R.string.cancel,(x,y)->showAnalysis("tex",content,summary))
                    .setPositiveButton("OK",(x,y)->{String edited=field.getText().toString();if(edited.length()<=300000)showAnalysis("tex",edited,tr("Manually edited LaTeX; raw text only.","Kézzel javított LaTeX; nyers szöveg."));}).show();
            });
            if(kind.equals("csv"))review.setNeutralButton(tr("Analyze data","Adatok kiértékelése"),(d,w)->{
                new AlertDialog.Builder(this).setTitle(tr("Numerical analysis","Numerikus kiértékelés"))
                    .setItems(new String[]{tr("Regression, statistics, integration","Regresszió, statisztika, integrálás"),tr("Arrhenius: X in kelvin, Y = k","Arrhenius: X kelvinben, Y = k"),tr("Arrhenius: X in Celsius, Y = k","Arrhenius: X Celsiusban, Y = k")},(x,y)->{
                        busy=true;updateButtons();
                        String csv=org.json.JSONObject.quote(content);
                        engine.evaluateJavascript(y==0?"globalThis.analyzePlotData("+csv+")":"globalThis.analyzeArrhenius("+csv+","+org.json.JSONObject.quote(y==1?"K":"C")+")",null);
                    }).show();
            });
        }
        review.setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Export candidate","Jelölt exportálása"),(d,w)->{
                destinationOpen=true;updateButtons();
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(kind.equals("csv")?"text/csv":kind.equals("mol")?"chemical/x-mdl-molfile":kind.equals("rxn")?"chemical/x-mdl-rxnfile":kind.equals("drawio")?"application/xml":kind.equals("json")?"application/json":kind.equals("tsv")?"text/tab-separated-values":kind.equals("svg")?"image/svg+xml":kind.equals("tex")?"application/x-tex":kind.equals("xlsx")?"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":kind.equals("txt")?"text/plain":"text/markdown")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"drawing-candidate."+kind),SAVE_ANALYSIS);
            }).show();
    }
    private void editAtomLabels(String content){
        android.widget.EditText field=new android.widget.EditText(this);
        field.setHint("2: O, 4: N");
        new AlertDialog.Builder(this).setTitle(tr("Correct atom labels","Atomjelölések javítása"))
            .setMessage(tr("Use the atom numbers in the preview: 2: O, 4: N. Supported neutral elements: C, N, O, S, P, B, F, Cl, Br, I. The original drawing and bonds are unchanged.",
                "Az előnézet atomszámai alapján add meg: 2: O, 4: N. Támogatott semleges elemek: C, N, O, S, P, B, F, Cl, Br, I. Az eredeti rajz és a kötések változatlanok."))
            .setView(field).setNegativeButton(android.R.string.cancel,(d,w)->showAnalysis("mol",content,tr("Original candidate","Eredeti jelölt")))
            .setPositiveButton("OK",(d,w)->{
                if(!ready||busy)return;
                String labels=field.getText().toString();
                if(labels.length()>2000){showAnalysis("mol",content,tr("Label list too long","Túl hosszú atomlista"));return;}
                busy=true;updateButtons();
                engine.evaluateJavascript("globalThis.relabelCandidate("+org.json.JSONObject.quote(content)+","+org.json.JSONObject.quote(labels)+")",null);
            }).show();
    }
    private void writeAnalysis(Uri dest){
        String content=analysisContent,format=analysisFormat;analysisContent="";busy=true;updateButtons();
        io.execute(()->{
            boolean ok=false;
            try(OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException();out.write(format.equals("xlsx")?Base64.decode(content,Base64.DEFAULT):content.getBytes(java.nio.charset.StandardCharsets.UTF_8));ok=true;}catch(Exception ignored){}
            final boolean saved=ok;runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(saved?tr("Candidate saved.","Jelölt mentve."):tr("Save failed.","A mentés sikertelen."));}});
        });
    }

    private void choosePages() {
        android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true); field.setText(pageSpec); field.setHint("1-3, 5");
        AlertDialog d = new AlertDialog.Builder(this).setTitle(tr("Select output pages","Exportálandó oldalak"))
            .setMessage(tr("Use final PDF page numbers, e.g. 1-3, 5. Leave blank for all. Pages are exported in original order.","A kész PDF oldalszámai, pl. 1-3, 5. Üresen hagyva minden oldal. Az eredeti oldalsorrend megmarad."))
            .setView(field).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
        d.setOnShowListener(v -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
            String s = field.getText().toString().trim();
            if(s.length()>5000 || (!s.isEmpty() && !s.matches("\\d+(\\s*-\\s*\\d+)?(\\s*,\\s*\\d+(\\s*-\\s*\\d+)?)*"))) { field.setError(tr("Invalid page range","Hibás oldaltartomány")); return; }
            pageSpec=s; pageButton.setText(pageLabel()); d.dismiss();
        })); d.show();
    }
    private String studySubject=null;
    private void chooseStudy(){
        if(!ready||busy)return;
        final boolean hasText=!recognizedText.equals("[]");
        String[] items=hasText?new String[]{tr("Review due cards","Esedékes kártyák ismétlése"),tr("Browse / edit local cards","Helyi kártyák böngészése / szerkesztése"),tr("Create cards from recognized text","Kártyák készítése felismert szövegből"),tr("Extractive overview (Markdown)","Kivonatos áttekintés (Markdown)"),tr("Export local deck (Anki TSV)","Helyi pakli exportálása (Anki TSV)"),tr("Clear local deck","Helyi pakli törlése"),tr("Study statistics","Tanulási statisztikák"),tr("Practice exam","Gyakorlóteszt"),tr("Import plain Anki TSV","Egyszerű Anki TSV importálása"),tr("Create image occlusion card","Képkitakarásos kártya készítése"),tr("Export Anki package (experimental)","Anki csomag exportja (kísérleti)"),tr("Import legacy APKG text cards","Régi APKG szöveges kártyák importja")}:
            new String[]{tr("Review due cards","Esedékes kártyák ismétlése"),tr("Browse / edit local cards","Helyi kártyák böngészése / szerkesztése"),tr("Export local deck (Anki TSV)","Helyi pakli exportálása (Anki TSV)"),tr("Clear local deck","Helyi pakli törlése"),tr("Study statistics","Tanulási statisztikák"),tr("Practice exam","Gyakorlóteszt"),tr("Import plain Anki TSV","Egyszerű Anki TSV importálása"),tr("Create image occlusion card","Képkitakarásos kártya készítése"),tr("Export Anki package (experimental)","Anki csomag exportja (kísérleti)"),tr("Import legacy APKG text cards","Régi APKG szöveges kártyák importja")};
        new AlertDialog.Builder(this).setTitle(tr("Local study tools","Helyi tanulási segédletek"))
            .setItems(items,(d,w)->{
                if(w==0){chooseStudySubject(true);return;}
                if(w==1){chooseStudySubject(false);return;}
                if(w==(hasText?4:2)){exportCards();return;}
                if(w==(hasText?11:9)){chooseApkgImport();return;}
                if(w==(hasText?10:8)){chooseAnkiPackage();return;}
                if(w==(hasText?9:7)){chooseOcclusion();return;}
                if(w==(hasText?8:6)){destinationOpen=true;updateButtons();startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),PICK_STUDY_TSV);return;}
                if(w==(hasText?7:5)){chooseExam();return;}
                if(w==(hasText?6:4)){showStudyStats();return;}
                if(w==(hasText?5:3)){
                    new AlertDialog.Builder(this).setMessage(tr("Delete all local cards and review progress?","Törlöd az összes helyi kártyát és ismétlési előzményt?"))
                        .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(x,y)->StudyDeck.clear(this)).show();return;
                }
                busy=true;updateButtons();
                engine.evaluateJavascript("globalThis.studyText("+org.json.JSONObject.quote(recognizedText)+","+org.json.JSONObject.quote(w==2?"cards":"md")+")",null);
            }).show();
    }
    private void showCardCandidates(String json,String summary){
        try{
            org.json.JSONArray candidates=new org.json.JSONArray(json);
            if(candidates.length()<1||candidates.length()>100)throw new org.json.JSONException("Invalid card count");
            String[] labels=new String[candidates.length()];boolean[] selected=new boolean[candidates.length()];java.util.Arrays.fill(selected,true);
            for(int i=0;i<labels.length;i++){
                org.json.JSONObject c=candidates.getJSONObject(i);
                labels[i]=c.getString("front")+"\n→ "+c.getString("back")+"\n"+tr("Page ","Oldal ")+c.getInt("page");
            }
            new AlertDialog.Builder(this).setTitle(tr("Review candidate cards","Kártyajelöltek ellenőrzése"))
                .setMultiChoiceItems(labels,selected,(d,w,checked)->selected[w]=checked)
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Store selected locally","Kiválasztottak helyi mentése"),(d,w)->{
                    try{
                        android.widget.EditText subject=new android.widget.EditText(this);subject.setSingleLine(true);subject.setHint(tr("Subject (optional)","Tantárgy (opcionális)"));
                        new AlertDialog.Builder(this).setTitle(tr("Assign subject","Tantárgy megadása")).setView(subject).setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(x,y)->{
                            try{String group=subject.getText().toString().trim();int added=StudyDeck.add(this,pdfName,candidates,selected,group);studySubject=group;status.setText(added+tr(" cards stored on this device."," kártya mentve az eszközön."));browseCards();}
                            catch(Exception ex){status.setText(tr("Deck limit or invalid cards.","Paklikorlát vagy érvénytelen kártyák."));}
                        }).show();
                    }catch(Exception ex){status.setText(tr("Deck limit or invalid cards.","Paklikorlát vagy érvénytelen kártyák."));}
                }).show();
        }catch(Exception ex){status.setText(tr("Invalid card candidates.","Érvénytelen kártyajelöltek."));}
    }
    private void chooseOcclusion(){
        if(!converted||stagedPdf==null){status.setText(tr("Convert a PDF first.","Először konvertálj egy PDF-et."));return;}
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(16),dp(8),dp(16),dp(8));
        android.widget.EditText page=new android.widget.EditText(this),bounds=new android.widget.EditText(this),question=new android.widget.EditText(this),subject=new android.widget.EditText(this);
        page.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);page.setText("1");bounds.setSingleLine(true);bounds.setText("10,10,50,35");
        question.setText(tr("What is hidden?","Mi van kitakarva?"));subject.setHint(tr("Subject (optional)","Tantárgy (opcionális)"));
        add(form,text(tr("Exported PDF page","Exportált PDF oldalszáma"),14,INK,false),0);add(form,page,0);
        add(form,text(tr("Mask left, top, right, bottom (% of page)","Kitakarás bal, felső, jobb, alsó határa (oldal %)"),14,INK,false),4);add(form,bounds,0);
        add(form,question,4);add(form,subject,4);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Image occlusion","Képkitakarás")).setView(form).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{
            try{
                int n=Integer.parseInt(page.getText().toString().trim());if(n<1)throw new IllegalArgumentException();
                String mask=bounds.getText().toString();OcclusionBounds.parse(mask);
                String q=question.getText().toString().trim(),group=subject.getText().toString().trim();
                if(q.length()<2||q.length()>300||group.length()>80)throw new IllegalArgumentException();
                dialog.dismiss();createOcclusion(n,mask,q,group);
            }catch(RuntimeException ex){bounds.setError(tr("Invalid page, question or mask.","Hibás oldal, kérdés vagy kitakarás."));}
        }));dialog.show();
    }
    private void createOcclusion(int index,String mask,String question,String subject){
        File source=stagedPdf;String title=pdfName;busy=true;updateButtons();
        io.execute(()->{
            android.graphics.Bitmap bitmap=null;
            try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(source,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
                if(index>renderer.getPageCount())throw new IOException("Page out of range");
                try(android.graphics.pdf.PdfRenderer.Page p=renderer.openPage(index-1)){
                    int[] s=ExportDimensions.fit(p.getWidth(),p.getHeight(),144,2000000);
                    bitmap=android.graphics.Bitmap.createBitmap(s[0],s[1],android.graphics.Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);p.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
                    if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,data))throw new IOException("Image encode failed");
                    byte[] png=data.toByteArray();
                    runOnUiThread(()->{
                        if(isDestroyed())return;busy=false;updateButtons();
                        previewOcclusion(png,index,title,mask,question,subject);
                    });
                }
            }catch(Exception|OutOfMemoryError ex){runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(tr("Image card failed.","A képes kártya elkészítése sikertelen."));}});}
            finally{if(bitmap!=null)bitmap.recycle();}
        });
    }
    private android.graphics.Bitmap maskedBitmap(byte[] png,String mask,boolean reveal)throws IOException{
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inMutable=true;
        android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(png,0,png.length,options);
        if(bitmap==null)throw new IOException("Invalid image");
        if(!reveal){int[] r=OcclusionBounds.parse(mask).pixels(bitmap.getWidth(),bitmap.getHeight());android.graphics.Paint paint=new android.graphics.Paint();paint.setColor(Color.rgb(38,72,65));new android.graphics.Canvas(bitmap).drawRect(r[0],r[1],r[2],r[3],paint);}
        return bitmap;
    }
    private android.widget.ImageView cardImage(android.graphics.Bitmap bitmap){
        android.widget.ImageView image=new android.widget.ImageView(this);image.setImageBitmap(bitmap);image.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);image.setAdjustViewBounds(true);
        image.setMaxHeight(dp(420));return image;
    }
    private void previewOcclusion(byte[] png,int page,String title,String mask,String question,String subject){
        try{
            android.graphics.Bitmap bitmap=maskedBitmap(png,mask,false);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Review mask","Kitakarás ellenőrzése")).setView(cardImage(bitmap))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Store card","Kártya mentése"),(d,w)->{
                    try{StudyDeck.addImage(this,question,tr("Revealed region","Felfedett terület"),subject,title+" · p. "+page,mask,png);status.setText(tr("Image card stored locally.","A képes kártya helyben mentve."));}
                    catch(Exception ex){status.setText(tr("Image card storage limit or error.","Képkártya-tárhelykorlát vagy hiba."));}
                }).create();dialog.setOnDismissListener(d->bitmap.recycle());dialog.show();
        }catch(Exception|OutOfMemoryError ex){status.setText(tr("Image preview failed.","A kép előnézete sikertelen."));}
    }
    private void showImageCard(org.json.JSONObject card,boolean reveal){
        try{
            File source=StudyDeck.imageFile(this,card);if(source.length()<8||source.length()>5000000)throw new IOException("Image unavailable");
            byte[] png;try(InputStream in=new FileInputStream(source);java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int count;while((count=in.read(buffer))!=-1){if(bytes.size()+count>5000000)throw new IOException("Image too large");bytes.write(buffer,0,count);}png=bytes.toByteArray();}
            android.graphics.Bitmap bitmap=maskedBitmap(png,card.getString("mask"),reveal);
            LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(4),dp(12),dp(4));add(panel,cardImage(bitmap),0);
            add(panel,text(card.optString("source"),12,MUTED,false),4);
            ScrollView scroll=new ScrollView(this);scroll.addView(panel);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(card.getString("front")).setView(scroll).setNegativeButton(tr("Stop","Befejezés"),null)
                .setPositiveButton(reveal?tr("Rate","Értékelés"):tr("Reveal","Felfedés"),(d,w)->{
                    if(!reveal){showImageCard(card,true);return;}
                    new AlertDialog.Builder(this).setTitle(tr("Rate your recall","Felidézés értékelése"))
                        .setItems(new String[]{tr("Again","Újra"),tr("Hard","Nehéz"),tr("Good","Jó"),tr("Easy","Könnyű")},(x,y)->rateCard(card,y+1)).setNegativeButton(android.R.string.cancel,null).show();
                }).create();dialog.setOnDismissListener(d->bitmap.recycle());dialog.show();
        }catch(Exception|OutOfMemoryError ex){status.setText(tr("Card image unavailable.","A kártya képe nem érhető el."));}
    }
    private void importStudyTsv(Uri uri){
        busy=true;updateButtons();
        io.execute(()->{
            try(InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("Missing file");
                // Limit raw bytes before decoding any long lines.
                java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
                while((count=in.read(buffer))!=-1){if(data.size()+count>1000000)throw new IOException("Import too large");data.write(buffer,0,count);}
                String text=java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data.toByteArray())).toString();
                java.util.List<String[]> rows=StudyTsv.parse(new java.io.StringReader(text));
                if(rows.size()>100)throw new IOException("Import at most 100 cards at once");
                org.json.JSONArray candidates=new org.json.JSONArray();
                for(String[] pair:rows)candidates.put(new org.json.JSONObject().put("front",pair[0]).put("back",pair[1]).put("page",0));
                runOnUiThread(()->{
                    if(isDestroyed())return;busy=false;updateButtons();
                    showImportedCards(candidates);
                });
            }catch(Exception ex){runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(tr("TSV import failed. Use plain UTF-8, two columns, maximum 100 cards.","TSV-import sikertelen. Egyszerű UTF-8, két oszlop, legfeljebb 100 kártya."));}});}
        });
    }
    private void showImportedCards(org.json.JSONArray cards){showImportedCards(cards,"TSV import",0);}
    private void showImportedCards(org.json.JSONArray cards,String source,int skipped){
        String[] labels=new String[cards.length()];boolean[] chosen=new boolean[cards.length()];java.util.Arrays.fill(chosen,true);
        for(int i=0;i<cards.length();i++){org.json.JSONObject c=cards.optJSONObject(i);labels[i]=c.optString("front")+"\n"+c.optString("back");}
        new AlertDialog.Builder(this).setTitle(tr("Review imported cards","Importált kártyák ellenőrzése")+(skipped>0?" · "+skipped+tr(" skipped"," kihagyva"):"")).setMultiChoiceItems(labels,chosen,(d,w,b)->chosen[w]=b)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Store selected","Kiválasztottak mentése"),(d,w)->{
                try{int n=StudyDeck.add(this,source,cards,chosen,studySubject==null?"":studySubject);status.setText(n+tr(" cards imported."," kártya importálva."));}
                catch(Exception ex){status.setText(tr("Import failed or deck full.","Import sikertelen vagy a pakli megtelt."));}
            }).show();
    }
    private void chooseExam(){
        try{
            java.util.List<String> groups=StudyDeck.subjects(this);String[] labels=new String[groups.size()+1];labels[0]=tr("All subjects","Összes tantárgy");
            for(int i=0;i<groups.size();i++)labels[i+1]=groups.get(i).isEmpty()?tr("Unassigned","Besorolatlan"):groups.get(i);
            new AlertDialog.Builder(this).setTitle(tr("Practice exam subject","Gyakorlóteszt tantárgya")).setItems(labels,(d,w)->{
                try{
                    org.json.JSONArray cards=StudyDeck.filtered(this,w==0?null:groups.get(w-1));
                    java.util.ArrayList<ExamQuestions.Pair> pairs=new java.util.ArrayList<>();
                    for(int i=0;i<cards.length();i++){org.json.JSONObject c=cards.getJSONObject(i);if(!StudyDeck.hasImage(c))pairs.add(new ExamQuestions.Pair(c.getString("front"),c.getString("back"),c.optString("source")));}
                    java.util.List<ExamQuestions.Question> exam=ExamQuestions.build(pairs,20,new java.util.Random());
                    if(exam.isEmpty()){status.setText(tr("Need at least four distinct reviewed card answers.","Legalább négy különböző, ellenőrzött kártyaválasz szükséges."));return;}
                    examStep(exam,0,0);
                }catch(Exception ex){status.setText(tr("Could not generate test.","A teszt nem készíthető el."));}
            }).show();
        }catch(Exception ex){status.setText(tr("Cannot read subjects.","A tantárgyak nem olvashatók."));}
    }
    private void examStep(java.util.List<ExamQuestions.Question> exam,int i,int score){
        if(isDestroyed())return;
        if(i==exam.size()){
            new AlertDialog.Builder(this).setTitle(tr("Practice result","Gyakorlóteszt eredménye")).setMessage(score+" / "+exam.size()+" ("+Math.round(score*100.0/exam.size())+"%)\n"+tr("Does not alter FSRS review history.","Az FSRS ismétlési előzményeket nem módosítja.")).setPositiveButton("OK",null).show();return;
        }
        ExamQuestions.Question q=exam.get(i);
        new AlertDialog.Builder(this).setTitle((i+1)+"/"+exam.size()+" · "+q.front)
            .setItems(q.options,(d,w)->{
                boolean correct=w==q.correct;
                new AlertDialog.Builder(this).setTitle(correct?tr("Correct","Helyes"):tr("Review answer","Válasz ellenőrzése"))
                    .setMessage(q.options[q.correct]+"\n\n"+q.source+"\n\n"+tr("Other options are taken from different cards and may sometimes also be valid.","A többi válasz más kártyáról származik, ezért esetenként szintén helyes lehet."))
                    .setPositiveButton(tr("Next","Tovább"),(x,y)->examStep(exam,i+1,score+(correct?1:0))).setNegativeButton(android.R.string.cancel,null).show();
            }).setNegativeButton(tr("End practice","Gyakorlás befejezése"),null).show();
    }
    private void chooseStudySubject(boolean review){
        try{
            java.util.List<String> groups=StudyDeck.subjects(this);String[] labels=new String[groups.size()+1];labels[0]=tr("All subjects","Összes tantárgy");
            for(int i=0;i<groups.size();i++){String g=groups.get(i);labels[i+1]=g.isEmpty()?tr("Unassigned","Besorolatlan"):g;}
            new AlertDialog.Builder(this).setTitle(tr("Select subject","Tantárgy kiválasztása")).setItems(labels,(d,w)->{
                studySubject=w==0?null:groups.get(w-1);if(review)reviewNextCard();else browseCards();
            }).show();
        }catch(Exception ex){status.setText(tr("Cannot read subjects.","A tantárgyak nem olvashatók."));}
    }
    private void showStudyStats(){
        try{
            StringBuilder out=new StringBuilder();long now=System.currentTimeMillis();
            java.util.List<String> groups=StudyDeck.subjects(this);groups.add(0,null);
            for(String group:groups){
                StudyStats s=StudyDeck.stats(this,group,now);
                out.append(group==null?tr("All subjects","Összes tantárgy"):group.isEmpty()?tr("Unassigned","Besorolatlan"):group).append('\n')
                    .append(tr("Cards: ","Kártyák: ")).append(s.cards).append(tr(" · Due: "," · Esedékes: ")).append(s.due)
                    .append(tr(" · 30-day box: "," · 30 napos szint: ")).append(s.mastered).append('\n')
                    .append(tr("Reviews: ","Ismétlések: ")).append(s.reviews).append(tr(" · Correct: "," · Helyes: ")).append(s.correct)
                    .append(s.reviews==0?"":" ("+Math.round(s.accuracy()*100)+"%)").append("\n\n");
            }
            new AlertDialog.Builder(this).setTitle(tr("Study statistics","Tanulási statisztikák")).setMessage(out.toString()).setPositiveButton("OK",null).show();
        }catch(Exception ex){status.setText(tr("Cannot read statistics.","A statisztikák nem olvashatók."));}
    }
    private void reviewNextCard(){
        if(isDestroyed())return;
        try{
            org.json.JSONObject card=StudyDeck.nextDue(this,System.currentTimeMillis(),studySubject);
            if(card==null){new AlertDialog.Builder(this).setTitle(tr("No due cards","Nincs esedékes kártya"))
                .setMessage(tr("Review is complete for now. You can browse or edit stored cards.","Jelenleg nincs ismétlendő kártya. A tárolt kártyákat böngészheted és szerkesztheted."))
                .setPositiveButton("OK",null).show();return;}
            if(StudyDeck.hasImage(card)){showImageCard(card,false);return;}
            new AlertDialog.Builder(this).setTitle(card.getString("front")).setMessage(card.optString("source"))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Reveal answer","Válasz megjelenítése"),(d,w)->{
                    new AlertDialog.Builder(this).setTitle(card.optString("front")+"\n"+card.optString("back"))
                        .setItems(new String[]{tr("Again · 10 min","Újra · 10 perc"),tr("Hard","Nehéz"),tr("Good","Jó"),tr("Easy","Könnyű")},(x,y)->rateCard(card,y+1))
                        .setNegativeButton(tr("Stop","Befejezés"),null).show();
                }).show();
        }catch(Exception ex){status.setText(tr("Could not load local cards.","A helyi kártyák nem tölthetők be."));}
    }
    private void rateCard(org.json.JSONObject card,int grade){
        try{StudyDeck.rate(this,card.getString("id"),grade,System.currentTimeMillis());reviewNextCard();}
        catch(Exception ex){status.setText(tr("Could not save review.","Az ismétlés nem menthető."));}
    }
    private void browseCards(){
        try{
            org.json.JSONArray cards=StudyDeck.filtered(this,studySubject);
            if(cards.length()==0){
                new AlertDialog.Builder(this).setTitle(tr("Local deck is empty","A helyi pakli üres"))
                    .setPositiveButton(tr("Add card","Kártya hozzáadása"),(d,w)->editCard(null)).setNegativeButton(android.R.string.cancel,null).show();return;
            }
            String[] labels=new String[cards.length()];
            for(int i=0;i<labels.length;i++){org.json.JSONObject c=cards.getJSONObject(i);labels[i]=c.getString("front")+"\n"+c.getString("back")+"\n"+c.optString("source");}
            new AlertDialog.Builder(this).setTitle(cards.length()+tr(" local cards"," helyi kártya"))
                .setItems(labels,(d,w)->editCard(cards.optJSONObject(w)))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Add card","Kártya hozzáadása"),(d,w)->editCard(null)).show();
        }catch(Exception ex){status.setText(tr("Cannot read deck.","A pakli nem olvasható."));}
    }
    private void editCard(org.json.JSONObject card){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(16),dp(8),dp(16),dp(8));
        android.widget.EditText front=new android.widget.EditText(this),back=new android.widget.EditText(this),subject=new android.widget.EditText(this);
        subject.setHint(tr("Subject","Tantárgy"));subject.setSingleLine(true);subject.setText(card==null?(studySubject==null?"":studySubject):StudyDeck.subject(card));
        front.setHint(tr("Question","Kérdés"));back.setHint(tr("Answer","Válasz"));
        front.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);back.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if(card!=null){front.setText(card.optString("front"));back.setText(card.optString("back"));}
        add(form,front,0);add(form,back,4);add(form,subject,4);
        AlertDialog.Builder editor=new AlertDialog.Builder(this).setTitle(tr("Edit study card","Tanulókártya szerkesztése")).setView(form)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",null);
        if(card!=null)editor.setNeutralButton(tr("Delete","Törlés"),(d,w)->new AlertDialog.Builder(this).setMessage(tr("Delete this card?","Törlöd ezt a kártyát?"))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(x,y)->{
                try{StudyDeck.delete(this,card.optString("id"));browseCards();}catch(Exception ex){status.setText(tr("Delete failed.","A törlés sikertelen."));}
            }).show());
        AlertDialog dialog=editor.create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            try{StudyDeck.edit(this,card==null?null:card.optString("id"),front.getText().toString(),back.getText().toString(),subject.getText().toString());dialog.dismiss();browseCards();}
            catch(Exception ex){front.setError(tr("Invalid or duplicate card (question 2–300, answer 1–500 characters).","Hibás vagy ismétlődő kártya (kérdés 2–300, válasz 1–500 karakter)."));}
        }));dialog.show();
    }
    private void chooseApkgImport(){
        new AlertDialog.Builder(this).setTitle(tr("Legacy APKG text import","Régi APKG szöveges import"))
            .setMessage(tr("Only legacy Basic Front/Back text cards are imported. Images, sound, cloze cards, custom templates and review history are not imported. Review all candidates before saving.","Csak régi Basic Front/Back szöveges kártyák importálhatók. Képek, hangok, cloze kártyák, egyéni sablonok és ismétlési előzmények nem kerülnek át. Mentés előtt ellenőrizd a jelölteket."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Choose package","Csomag kiválasztása"),(d,w)->{
                destinationOpen=true;updateButtons();startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),PICK_APKG);
            }).show();
    }
    private void importAnkiPackage(Uri uri){
        busy=true;updateButtons();io.execute(()->{
            try(InputStream input=getContentResolver().openInputStream(uri)){
                if(input==null)throw new IOException("Missing source");
                AnkiImport.Result result=AnkiImport.read(this,input);
                runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();showImportedCards(result.cards,"APKG import",result.skipped);}});
            }catch(Exception|OutOfMemoryError ex){
                runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(tr("APKG import failed; use a legacy Basic deck with at most 100 supported cards.","APKG-import sikertelen; használj régi Basic paklit legfeljebb 100 támogatott kártyával."));}});
            }
        });
    }
    private void chooseAnkiPackage(){
        if(busy||destinationOpen)return;
        new AlertDialog.Builder(this).setTitle(tr("Anki package export","Anki csomagexport"))
            .setMessage(tr("Exports all cards and available image media in a legacy APKG package. Review schedules are not exported. Compatibility with your Anki version must be checked.","Az összes kártyát és a képfájlokat régi formátumú APKG csomagba exportálja. Az ismétlési előzmények nem kerülnek át. Az Anki-verzióval való kompatibilitást ellenőrizni kell."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Export","Exportálás"),(d,w)->{
                destinationOpen=true;updateButtons();startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"notes-study.apkg"),SAVE_APKG);
            }).show();
    }
    private void writeAnkiPackage(Uri destination){
        busy=true;updateButtons();io.execute(()->{
            File temp=null;String message;
            try{
                org.json.JSONArray cards=StudyDeck.read(this);
                temp=File.createTempFile("anki-package-",".apkg",getCacheDir());
                int count=AnkiPackage.write(this,temp,cards);
                try(InputStream in=new FileInputStream(temp);OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
                    if(out==null)throw new IOException("Destination unavailable");byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                }
                message=count+tr(" cards exported to APKG."," kártya APKG-ba exportálva.");
            }catch(Exception|OutOfMemoryError ex){message=tr("APKG export failed; check media and storage.","Az APKG-export sikertelen; ellenőrizd a képeket és tárhelyet.");}
            finally{if(temp!=null)temp.delete();}
            final String result=message;runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(result);}});
        });
    }
    private void exportCards(){
        try{String tsv=StudyDeck.exportTsv(this);if(tsv.isEmpty()){status.setText(tr("No cards to export.","Nincs exportálható kártya."));return;}
            showAnalysis("tsv",tsv,tr("Two-column Anki TSV with source references. Image cards are excluded. Review before import.","Kétoszlopos Anki TSV forráshivatkozásokkal. A képes kártyák kimaradnak. Importálás előtt ellenőrizd."));
        }catch(Exception ex){status.setText(tr("Deck export failed.","A pakli exportálása sikertelen."));}
    }
    private void editExistingPdf(Uri source){
        if(!ready||busy||source==null||!"content".equals(source.getScheme()))return;
        android.widget.EditText field=new android.widget.EditText(this);field.setSingleLine(true);field.setHint("3, 1-2, 5@90");
        AlertDialog editor=new AlertDialog.Builder(this).setTitle(tr("New page order","Új oldalsorrend"))
            .setMessage(tr("Enter page numbers in output order. Omit pages to remove them; @90, @180, @270 rotate clockwise. Blank keeps all. Original file unchanged. Forms and existing bookmarks may not survive.",
                "Add meg az oldalszámokat a kívánt sorrendben. A kihagyott oldalak kimaradnak; @90, @180, @270 forgatást jelöl. Üresen minden oldal megmarad. Az eredeti fájl változatlan. Az űrlapok és régi könyvjelzők elveszhetnek."))
            .setView(field).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
        editor.setOnShowListener(v->editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            String spec=field.getText().toString().trim();
            if(spec.length()>5000||(!spec.isEmpty()&&!spec.matches("\\d+(\\s*-\\s*\\d+)?(\\s*@\\s*(0|90|180|270))?(\\s*,\\s*\\d+(\\s*-\\s*\\d+)?(\\s*@\\s*(0|90|180|270))?)*"))){field.setError(tr("Invalid page plan","Hibás oldalsorrend"));return;}
            editor.dismiss();bridge.discard();generation++;note=null;vectorUnlocked=false;recognizedText="[]";
            merging=true;mergeInputs=Collections.singletonList(source);vectorMode=true;cancelled=false;cancellable=true;busy=true;converted=false;
            currentPhase="";ConversionService.start(this);progress.setIndeterminate(true);
            pdfName="Edited.pdf";fileLabel.setText(displayName(source));status.setText(tr("Editing PDF…","PDF szerkesztése…"));updateButtons();
            engine.evaluateJavascript("globalThis.editSelectedPdf("+org.json.JSONObject.quote(spec)+","+bookmarks+")",null);
        }));editor.show();
    }
    private void pickPdfs() {
        destinationOpen=true; updateButtons();
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/pdf").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),PICK_PDFS);
    }
    private void startMerge(Intent data) {
        if(!ready||busy||adShowing)return;
        java.util.ArrayList<Uri> list=new java.util.ArrayList<>();
        ClipData clip=data.getClipData();
        if(clip!=null)for(int i=0;i<clip.getItemCount();i++){Uri u=clip.getItemAt(i).getUri();if(u!=null&&"content".equals(u.getScheme()))list.add(u);}
        else if(data.getData()!=null&&"content".equals(data.getData().getScheme()))list.add(data.getData());
        if(list.size()<2||list.size()>30){status.setText(tr("Select 2–30 PDFs.","Válassz ki 2–30 PDF-et."));return;}
        StringBuilder order=new StringBuilder();for(Uri u:list)order.append(displayName(u)).append('\n');
        new AlertDialog.Builder(this).setTitle(tr("Merge in this order?","Egyesítés ebben a sorrendben?")).setMessage(order.toString())
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,w)->{
                bridge.discard(); generation++; note=null; vectorUnlocked=false; recognizedText="[]";
                merging=true; mergeInputs=Collections.unmodifiableList(list); vectorMode=true; cancelled=false; cancellable=true; busy=true; converted=false;
                currentPhase=""; ConversionService.start(this); progress.setIndeterminate(true); pdfName="Merged.pdf"; fileLabel.setText(tr("Selected PDF files","Kiválasztott PDF-ek"));
                status.setText(tr("Merging PDFs…","PDF-ek egyesítése…")); updateButtons();
                engine.evaluateJavascript("globalThis.mergeSelectedPdfs("+list.size()+","+bookmarks+")",null);
            }).show();
    }
    private boolean isConversionCancelled(){return cancelled || (nativeAttached?NativeJobService.cancelRequested:ConversionService.cancelRequested);}
    private void showProgress(String phase,int done,int total) {
        if(isDestroyed()||!busy||isConversionCancelled())return;
        String localized=phase;
        switch(phase){
            case "Inspecting pages": localized=tr(phase,"Oldalak vizsgálata");break;
            case "Recognizing handwriting": localized=tr(phase,"Kézírás felismerése");break;
            case "Recognizing table cells": localized=tr(phase,"Táblázatcellák felismerése");break;
            case "Loading local formula model": localized=tr(phase,"Helyi képletmodell betöltése");break;
            case "Recognizing formula": localized=tr(phase,"Képlet felismerése");break;
            case "Semantic indexing": localized=tr(phase,"Szemantikus indexelés");break;
            case "Loading local assistant": localized=tr(phase,"Helyi asszisztens betöltése");break;
            case "Generating source-based draft": localized=tr(phase,"Forrásalapú választervezet készítése");break;
            case "Rendering PDF": localized=tr(phase,"PDF renderelése");break;
            case "Preparing render": localized=tr(phase,"Renderelés előkészítése");break;
            case "Writing PDF": localized=tr(phase,"PDF írása");break;
            case "Finalizing PDF": localized=tr(phase,"PDF véglegesítése");break;
            case "Composing PDF": localized=tr(phase,"PDF összeállítása");break;
            case "Merging PDFs": localized=tr(phase,"PDF-ek egyesítése");break;
            case "Preparing image PDF": localized=tr(phase,"Képes PDF előkészítése");break;
        }
        ConversionService.update(localized,done,total);
        long now=android.os.SystemClock.elapsedRealtime();
        if(!phase.equals(currentPhase)){currentPhase=phase;phaseStart=now;}
        if(total<=0){progress.setIndeterminate(true);status.setText(localized+"…");return;}
        progress.setIndeterminate(false);progress.setMax(total);progress.setProgress(Math.min(total,done));
        String eta="";
        if(done>0&&done<total){long seconds=Math.max(1,(now-phaseStart)*(total-done)/done/1000);eta=tr(" · estimated phase remaining: "," · becsült hátralévő idő ebben a lépésben: ")+seconds+" s";}
        status.setText(localized+": "+done+"/"+total+eta);
    }
    private void cancelFinished() {
        ConversionService.stop(this); bridge.discard(); recognizedText="[]"; merging=false; mergeInputs=Collections.emptyList(); busy=false; cancellable=false; converted=false;
        progress.setIndeterminate(true); status.setText(tr("Conversion cancelled. Original files unchanged.","Konvertálás megszakítva. Az eredeti fájlok változatlanok.")); updateButtons();
    }
    private void chooseOcr(){
        if(busy)return;
        String[] options=converted&&stagedPdf!=null?new String[]{tr("Choose image","Kép kiválasztása"),tr("Current PDF page","Aktuális PDF-oldal")}:new String[]{tr("Choose image","Kép kiválasztása")};
        new AlertDialog.Builder(this).setTitle(tr("Offline Latin-script OCR","Offline latin betűs OCR"))
            .setItems(options,(dialog,which)->{
                if(which==0){destinationOpen=true;updateButtons();
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),PICK_OCR_IMAGE);
                }else{
                    android.widget.EditText field=new android.widget.EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setText("1");
                    AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("PDF page number","PDF-oldalszám")).setView(field).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
                    d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                        try{int page=Integer.parseInt(field.getText().toString().trim());if(page<1)throw new IllegalArgumentException();d.dismiss();runOcr(null,page);}
                        catch(RuntimeException ex){field.setError(tr("Invalid page","Hibás oldalszám"));}
                    }));d.show();
                }
            }).show();
    }
    private void runOcr(Uri image,int page){
        if(busy||(image!=null&&!"content".equals(image.getScheme())))return;
        File source=stagedPdf;busy=true;updateButtons();status.setText(tr("Recognizing image text…","Képszöveg felismerése…"));
        io.execute(()->{
            try{
                String output=image!=null?ImageOcr.fromImage(this,image):ImageOcr.fromPdf(source,page);
                if(output.trim().isEmpty())throw new IOException("No text recognized");
                if(output.length()>500000)throw new IOException("Text too long");
                runOnUiThread(()->showAnalysis("txt",output,tr("Recognized text from image pixels. Check errors before using; no searchable PDF layer is added.","Képpontokból felismert szöveg. Felhasználás előtt ellenőrizd a hibákat; nem hoz létre kereshető PDF-réteget.")));
            }catch(Exception|OutOfMemoryError ex){
                runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(tr("Image OCR failed or no text found.","A kép OCR-feldolgozása sikertelen, vagy nincs felismerhető szöveg."));}});
            }
        });
    }
    private void choosePptx(){
        if(!converted||stagedPdf==null||busy)return;
        new AlertDialog.Builder(this).setTitle(tr("Image-based PowerPoint export","Képalapú PowerPoint-export"))
            .setMessage(tr("One PDF page per slide, fitted to 16:9 with white margins. Content is a PNG image, not individually editable objects. Maximum 50 pages.",
                "PDF-oldalanként egy dia, 16:9 arányba illesztve, fehér margókkal. A tartalom PNG-kép, nem egyenként szerkeszthető objektumok. Legfeljebb 50 oldal."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,w)->{
                destinationOpen=true;updateButtons();
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/vnd.openxmlformats-officedocument.presentationml.presentation").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE,pdfName.replaceFirst("(?i)\\.pdf$","")+".pptx"),SAVE_PPTX);
            }).show();
    }
    private void writePptx(Uri destination){
        File source=stagedPdf;busy=true;updateButtons();status.setText(tr("Preparing PowerPoint…","PowerPoint előkészítése…"));
        io.execute(()->{
            File temp=null;String result;
            try{
                temp=File.createTempFile("slides-",".pptx",getCacheDir());
                try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(source,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                    android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd);
                    OutputStream out=new FileOutputStream(temp)){
                    SlideDeck.write(out,renderer.getPageCount(),i->{
                        try(android.graphics.pdf.PdfRenderer.Page page=renderer.openPage(i)){
                            int[] s=ExportDimensions.fit(page.getWidth(),page.getHeight(),144,3000000);
                            android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(s[0],s[1],android.graphics.Bitmap.Config.ARGB_8888);
                            try{
                                bitmap.eraseColor(Color.WHITE);page.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
                                if(!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,data))throw new IOException("PNG compression failed");
                                return new SlideDeck.Image(data.toByteArray(),s[0],s[1]);
                            }finally{bitmap.recycle();}
                        }
                    });
                }
                try(InputStream in=new FileInputStream(temp);OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
                    if(out==null)throw new IOException("Destination unavailable");byte[] buffer=new byte[65536];int count;
                    while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
                }
                result=tr("PowerPoint saved.","PowerPoint mentve.");
            }catch(IOException|RuntimeException|OutOfMemoryError ex){result=tr("PowerPoint export failed; maximum 50 pages.","PowerPoint-export sikertelen; legfeljebb 50 oldal.");}
            finally{if(temp!=null)temp.delete();}
            final String message=result;runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(message);}});
        });
    }
    private void choosePng(){
        if(!converted||stagedPdf==null||busy)return;
        android.widget.EditText field=new android.widget.EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setText("1");
        AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("Export page as PNG","Oldal exportálása PNG-ként"))
            .setMessage(tr("Enter the exported PDF page number. Up to 200 DPI, limited to 8 million pixels to protect device memory.","Add meg az exportált PDF oldalszámát. Legfeljebb 200 DPI, maximum 8 millió képpont a memória védelmében."))
            .setView(field).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
        d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try{pngPage=Integer.parseInt(field.getText().toString().trim());if(pngPage<1)throw new IllegalArgumentException();}
            catch(RuntimeException ex){field.setError(tr("Invalid page","Hibás oldalszám"));return;}
            d.dismiss();destinationOpen=true;updateButtons();
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("image/png").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_TITLE,"page-"+pngPage+".png"),SAVE_PNG);
        }));d.show();
    }
    private void writePng(Uri destination){
        File source=stagedPdf;int page=pngPage;busy=true;updateButtons();status.setText(tr("Rendering PNG…","PNG renderelése…"));
        io.execute(()->{
            String result;
            android.graphics.Bitmap bitmap=null;
            try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(source,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
                if(page<1||page>renderer.getPageCount())throw new IOException("Page out of range");
                try(android.graphics.pdf.PdfRenderer.Page p=renderer.openPage(page-1)){
                    int[] size=ExportDimensions.fit(p.getWidth(),p.getHeight(),200,8000000);
                    bitmap=android.graphics.Bitmap.createBitmap(size[0],size[1],android.graphics.Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);
                    p.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    try(OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
                        if(out==null||!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG write failed");
                    }
                    result=tr("PNG saved: ","PNG mentve: ")+size[0]+" × "+size[1];
                }
            }catch(IOException|RuntimeException|OutOfMemoryError ex){result=tr("PNG export failed; check the page number and destination.","PNG-export sikertelen; ellenőrizd az oldalszámot és a célhelyet.");}
            finally{if(bitmap!=null)bitmap.recycle();}
            final String message=result;runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(message);}});
        });
    }
    private void previewPdf() {
        File pdf=stagedPdf;if(!converted||pdf==null)return;
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
        android.widget.ImageView image=new android.widget.ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        layout.addView(image,new LinearLayout.LayoutParams(-1,dp(360)));
        TextView count=text("",14,INK,false);add(layout,count,4);
        LinearLayout nav=new LinearLayout(this);
        Button prev=button("‹",false),next=button("›",false),jump=button(tr("Go to","Ugrás"),false);
        nav.addView(prev,new LinearLayout.LayoutParams(0,-2,1));nav.addView(jump,new LinearLayout.LayoutParams(0,-2,2));nav.addView(next,new LinearLayout.LayoutParams(0,-2,1));add(layout,nav,4);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("PDF preview","PDF előnézet")).setView(layout).setPositiveButton(android.R.string.ok,null).create();
        final int[] index={0}, token={0}, totalPages={0};final android.graphics.Bitmap[] shown={null};
        Runnable draw=()->{
            final int requested=index[0],job=++token[0];prev.setEnabled(false);next.setEnabled(false);jump.setEnabled(false);count.setText(tr("Loading…","Betöltés…"));
            io.execute(()->{
                try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(pdf,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                    android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd);
                    android.graphics.pdf.PdfRenderer.Page page=renderer.openPage(requested)){
                    int pages=renderer.getPageCount();double scale=Math.min(900.0/page.getWidth(),1200.0/page.getHeight());
                    android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(Math.max(1,(int)(page.getWidth()*scale)),Math.max(1,(int)(page.getHeight()*scale)),android.graphics.Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);page.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    runOnUiThread(()->{
                        if(!dialog.isShowing()||job!=token[0]||isDestroyed()){bitmap.recycle();return;}
                        image.setImageBitmap(bitmap);if(shown[0]!=null)shown[0].recycle();shown[0]=bitmap;
                        totalPages[0]=pages;jump.setEnabled(true);count.setText((requested+1)+" / "+pages);prev.setEnabled(requested>0);next.setEnabled(requested+1<pages);
                    });
                }catch(IOException|RuntimeException|OutOfMemoryError ex){runOnUiThread(()->{if(dialog.isShowing())count.setText(tr("Preview unavailable.","Az előnézet nem érhető el."));});}
            });
        };
        prev.setOnClickListener(v->{index[0]--;draw.run();});next.setOnClickListener(v->{index[0]++;draw.run();});
        jump.setOnClickListener(v->{
            android.widget.EditText field=new android.widget.EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);field.setText(String.valueOf(index[0]+1));
            AlertDialog go=new AlertDialog.Builder(this).setTitle(tr("Go to page","Ugrás oldalra")+" (1–"+totalPages[0]+")").setView(field).setPositiveButton("OK",null).setNegativeButton(android.R.string.cancel,null).create();
            go.setOnShowListener(w->go.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                try{int n=Integer.parseInt(field.getText().toString().trim());if(n<1||n>totalPages[0])throw new IllegalArgumentException();index[0]=n-1;go.dismiss();draw.run();}
                catch(RuntimeException ex){field.setError(tr("Invalid page","Hibás oldalszám"));}
            }));go.show();
        });
        dialog.setOnDismissListener(v->{token[0]++;image.setImageDrawable(null);if(shown[0]!=null)shown[0].recycle();});
        dialog.show();draw.run();
    }
    private void chooseTextFormat() {
        new AlertDialog.Builder(this).setTitle(tr("Recognized handwriting export","Felismert kézírás exportja"))
            .setItems(new String[]{"TXT","Markdown","Word (.docx)"},(d,w)->{
                textFormat=new String[]{"txt","md","docx"}[w];destinationOpen=true;updateButtons();
                String mime=w==2?"application/vnd.openxmlformats-officedocument.wordprocessingml.document":w==1?"text/markdown":"text/plain";
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(mime).addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE,pdfName.replaceFirst("(?i)\\.pdf$","")+"."+textFormat),SAVE_TEXT);
            }).show();
    }
    private void writeText(Uri destination) {
        final String json=recognizedText,format=textFormat;busy=true;updateButtons();
        io.execute(()->{
            String message;
            try(OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
                if(out==null)throw new IOException("Destination unavailable");
                NoteText.write(out,json,format);message=tr("Text saved.","Szöveg mentve.");
            }catch(Exception e){message=tr("Text export failed.","A szöveg exportja sikertelen.");}
            final String result=message;runOnUiThread(()->{if(!isDestroyed()){busy=false;updateButtons();status.setText(result);}});
        });
    }
    private void indexText() {
        if(recognizedText.equals("[]"))return;
        new AlertDialog.Builder(this).setTitle(tr("Store a local searchable copy?","Helyi kereshető másolat tárolása?"))
            .setMessage(tr("Recognized text is stored in this app on your device until you clear the index. It is not uploaded.","A felismert szöveg az eszközön, az alkalmazásban marad az index törléséig. Nem kerül feltöltésre."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,w)->{
                try {
                    NoteIndex.add(this,pdfName,recognizedText);
                    if(ready&&engine!=null)engine.evaluateJavascript("globalThis.clearSemanticCache?.()",null);
                    status.setText(tr("Added to local search.","Hozzáadva a helyi keresőhöz."));
                }catch(Exception ex){status.setText(tr("Index limit reached or invalid text.","Az index megtelt vagy a szöveg érvénytelen."));}
            }).show();
    }
    private void searchIndex() {
        android.widget.EditText field=new android.widget.EditText(this);field.setSingleLine(true);
        android.widget.CheckBox question=new android.widget.CheckBox(this);question.setText(tr("Question mode: source excerpts (not an AI answer)","Kérdésmód: forrásrészletek (nem AI-válasz)"));
        android.widget.CheckBox semantic=new android.widget.CheckBox(this);semantic.setText(tr("Offline semantic search","Offline szemantikus keresés"));semantic.setEnabled(semanticModelAvailable());
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(16),dp(8),dp(16),dp(8));add(form,field,0);add(form,question,4);add(form,semantic,4);
        android.widget.CheckBox assistant=new android.widget.CheckBox(this);assistant.setText(tr("Offline assistant · answer from notes","Offline asszisztens · válasz a jegyzetekből"));assistant.setEnabled(assistantModelAvailable());add(form,assistant,4);
        // A single query uses exactly one retrieval mode. Unchecking the
        // selected mode restores the ordinary keyword search.
        android.widget.CheckBox[] modes={question,semantic,assistant};
        for(android.widget.CheckBox choice:modes)choice.setOnCheckedChangeListener((button,checked)->{
            if(checked)for(android.widget.CheckBox other:modes)if(other!=button)other.setChecked(false);
        });
        if(BuildConfig.DEMO_ADS&&(!semantic.isEnabled()||!assistant.isEnabled())){
            add(form,text(tr("Offline search needs 1800 MiB of free memory and the assistant needs 2500 MiB. Close other apps and reopen search to check again.",
                             "Az offline kereséshez 1800 MiB, az asszisztenshez 2500 MiB szabad memória kell. Zárj be más alkalmazásokat, majd nyisd meg újra a keresőt."),13,MUTED,false),4);
        }
        new AlertDialog.Builder(this).setTitle(tr("Search recognized notes","Keresés a felismert jegyzetekben")).setView(form)
            .setNegativeButton(android.R.string.cancel,null).setNeutralButton(tr("Clear index","Index törlése"),(d,w)->
                new AlertDialog.Builder(this).setMessage(tr("Delete all locally indexed text?","Törlöd az összes helyi indexelt szöveget?"))
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(x,y)->{NoteIndex.clear(this);if(ready&&engine!=null)engine.evaluateJavascript("globalThis.clearSemanticCache?.()",null);}).show())
            .setPositiveButton(tr("Search","Keresés"),(d,w)->{
                String query=field.getText().toString();boolean mode=question.isChecked();
                if((assistant.isChecked()&&!assistantModelAvailable())||(semantic.isChecked()&&!semanticModelAvailable())){
                    status.setText(tr("The selected model is unavailable. Free some memory and retry.","A kiválasztott modell nem érhető el. Szabadíts fel memóriát, és próbáld újra."));return;
                }
                busy=true;updateButtons();
                if(assistant.isChecked()){cancelled=false;ConversionService.cancelRequested=false;cancellable=false;engine.evaluateJavascript("globalThis.localAssistant("+org.json.JSONObject.quote(query)+")",null);return;}
                if(semantic.isChecked()){cancelled=false;ConversionService.cancelRequested=false;cancellable=false;engine.evaluateJavascript("globalThis.semanticSearch("+org.json.JSONObject.quote(query)+")",null);return;}
                io.execute(()->{
                    String result;
                    try{result=NoteIndex.search(this,query,mode);}catch(Exception ex){result=null;}
                    final String matches=result;runOnUiThread(()->{
                        if(isDestroyed())return;busy=false;updateButtons();
                        if(matches==null){status.setText(tr("Search failed.","A keresés sikertelen."));return;}
                        new AlertDialog.Builder(this).setTitle(mode?tr("Relevant source excerpts","Releváns forrásrészletek"):tr("Search results","Találatok"))
                            .setMessage(matches.isEmpty()?tr("No matches.","Nincs találat."):matches).setPositiveButton("OK",null).show();
                    });
                });
            }).show();
    }

    private void showAgeGroup() {
        if (ageDialogOpen || busy || adShowing || destinationOpen || isFinishing()) return;
        ageDialogOpen = true;
        if (ads != null) ads.close(); // Discard in-flight/cached ads before changing profile.
        updateButtons();
        String[] choices = {tr("Under 13","13 év alatt"),"13–15","16–17",tr("18 or older","18 éves vagy idősebb")};
        final int[] selected = {AgePolicy.UNKNOWN};
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(tr("Choose your age group","Korcsoport kiválasztása"))
            .setSingleChoiceItems(choices, -1, (d, which) -> {
                selected[0] = which;
                ((AlertDialog) d).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            })
            .setPositiveButton(tr("Continue","Folytatás"), (d, which) -> applyAgeGroup(selected[0]))
            .setNegativeButton(tr("Skip ads","Hirdetések kihagyása"), (d, which) -> applyAgeGroup(AgePolicy.UNKNOWN))
            .setOnCancelListener(d -> applyAgeGroup(AgePolicy.UNKNOWN))
            .create();
        TextView explanation = text(tr("Choose your age group\n\nUsed for age-appropriate advertising. Only the age group is stored on this device, not your date of birth. You can skip this and use free image export.","Korcsoport kiválasztása\n\nA korosztálynak megfelelő hirdetésekhez szükséges. Csak a korcsoportot tároljuk az eszközön, nem a születési dátumot. Kihagyható; az ingyenes képes export továbbra is használható."), 15, MUTED, false);
        explanation.setPadding(dp(24), dp(12), dp(24), dp(12));
        dialog.setCustomTitle(explanation);
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false));
        dialog.show();
    }

    private void applyAgeGroup(int value) {
        if (isDestroyed()) return;
        int next = AgePolicy.normalize(value);
        if (ageGroup != next) vectorUnlocked = false;
        ageGroup = next;
        getPreferences(MODE_PRIVATE).edit().putInt("age_group", ageGroup).apply();
        ageDialogOpen = false;
        ads = new AdsController(this, () -> updateButtons(), ageGroup);
        ads.start(); updateButtons();
    }

    private void showSupport() {
        new AlertDialog.Builder(this).setTitle(tr("Contact support","Kapcsolat az ügyfélszolgálattal"))
                .setMessage(SUPPORT_EMAIL + "\n\n" + SUPPORT_RETENTION)
                .setNegativeButton("Close", null)
                .setPositiveButton("Write email", (dialog, which) -> {
                    Intent email = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + SUPPORT_EMAIL));
                    email.putExtra(Intent.EXTRA_SUBJECT, "Notes to PDF support");
                    try { startActivity(email); }
                    catch (android.content.ActivityNotFoundException error) {
                        status.setText("Email support at " + SUPPORT_EMAIL);
                    }
                }).show();
    }

    private void showPrivacy() {
        java.util.List<String> labels = new java.util.ArrayList<>();
        java.util.List<Runnable> actions = new java.util.ArrayList<>();
        labels.add("Privacy summary (available offline)");
        actions.add(this::showDataSummary);
        if (!BuildConfig.PRIVACY_URL.isEmpty()) {
            labels.add("Full privacy policy");
            actions.add(() -> openLink(BuildConfig.PRIVACY_URL));
        }
        if (ads.privacyRequired()) {
            labels.add("Ad privacy choices");
            actions.add(() -> ads.privacy());
        }
        labels.add("Open-source licenses");
        actions.add(this::showLicenses);
        if (!BuildConfig.SOURCE_URL.isEmpty()) {
            labels.add("Source code");
            actions.add(() -> openLink(BuildConfig.SOURCE_URL));
        }
        new AlertDialog.Builder(this).setTitle("Privacy & open source")
                .setItems(labels.toArray(new String[0]), (dialog, index) -> actions.get(index).run())
                .setNegativeButton("Close", null).show();
    }

    private void showDataSummary() {
        new AlertDialog.Builder(this).setTitle("Privacy summary")
                .setMessage("Publisher: Balog Gergely Sándor. Privacy contact: " + SUPPORT_EMAIL + ". " + SUPPORT_RETENTION
                        + "\n\nNotes are processed on your device. The app reads the files you select or share and writes PDFs to the location you choose. Temporary PDFs are stored in the app cache. You can clear that cache in Android settings. Saved PDFs remain at the location you chose. If you explicitly add recognized text to the local search index, it stays on your device until you clear that index or app data. You can clear it from the search dialog. Native recovery retains selected input and page checkpoints in private app storage until completion or discard. Study cards and optional PDF page images are stored locally until you delete the cards or deck. Clear app data to remove all private copies."
                        + "\n\nGoogle AdMob is the only integrated advertising service. It may process device and ad interaction data. The app is intended for high-school and university students. Your age group is stored locally. Under-18 users receive restricted advertising; under-13 users and users who skip the age choice receive no rewarded ads. Change your selection in Age group & ad settings. Use Ad privacy choices when available to change your preferences. Free image export works offline."
                        + "\n\nThis is an independent app and is not affiliated with Samsung.")
                .setPositiveButton("OK", null).show();
    }

    private void showLicenses() {
        String[] names = {"sdocx (GPL-3.0)", "pdf-lib", "fontkit", "fflate", "pako", "Roboto"};
        String[] files = {"LICENSE", "PDF-LIB-LICENSE.md", "FONTKIT-NOTICE.txt",
                "FFLATE-LICENSE", "PAKO-LICENSE", "Roboto-LICENSE.txt"};
        new AlertDialog.Builder(this).setTitle("Open-source licenses")
                .setItems(names, (dialog, index) -> showLicense(names[index], files[index]))
                .setNegativeButton("Close", null).show();
    }

    private void showLicense(String title, String filename) {
        String content;
        try (InputStream input = getAssets().open(filename);
             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            content = new String(output.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException error) {
            content = "This license text could not be opened.";
        }
        new AlertDialog.Builder(this).setTitle(title).setMessage(content)
                .setPositiveButton("OK", null).show();
    }

    private void openLink(String url) {
        if (!url.startsWith("https://")) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (RuntimeException error) { status.setText("No browser is available to open this link."); }
    }

    private void writePdf(Uri destination) {
        File pdf = stagedPdf;
        if (!converted || pdf == null) return;
        busy = true;
        status.setText("Save PDF…");
        updateButtons();
        io.execute(() -> {
            try (InputStream from = new FileInputStream(pdf);
                 OutputStream to = getContentResolver().openOutputStream(destination, "wt")) {
                if (to == null) throw new IOException("The destination is not writable.");
                byte[] buffer = new byte[65536];
                int read;
                while ((read = from.read(buffer)) != -1) to.write(buffer, 0, read);
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    updateButtons();
                    status.setText("Saving failed. Please choose another destination.");
                });
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                updateButtons();
                if(NativeJob.result(this).equals(pdf)){try{NativeJob.markSaved(this);}catch(IOException ignored){}}
                if(fallbackNativeInput){NativeJob.clear(this);fallbackNativeInput=false;}
                status.setText("PDF saved.\n" + renderedStatus);
            });
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("workspace",workspaceIndex);
        state.putParcelable("selected_note", pendingNote != null ? pendingNote : note);
        state.putBoolean("unlocked", vectorUnlocked);
        state.putBoolean("vector_mode", vectorMode);
        state.putString("label", fileLabel.getText().toString());
        state.putString("page_spec", pageSpec); state.putBoolean("bookmarks", bookmarks); state.putString("chapter_spec", chapterSpec);
        File pdf = stagedPdf;
        if (converted && pdf != null) {
            state.putString("pdf", pdf.getName());
            state.putString("name", pdfName);
            state.putString("label", fileLabel.getText().toString());
            state.putString("status", renderedStatus);
        }
    }

    private void restorePdf(Bundle state) {
        String name = state.getString("pdf", "");
        if (!name.matches("note-[0-9]+\\.pdf") && !("native-job.pdf".equals(name)&&NativeJob.DONE.equals(NativeJob.state(this)))) return;
        File candidate = "native-job.pdf".equals(name)?NativeJob.result(this):new File(getCacheDir(), name);
        if (!candidate.isFile()) return;
        stagedPdf = candidate;
        converted = true;
        pdfName = state.getString("name", pdfName);
        renderedStatus = state.getString("status", "");
        selectWorkspace(state.getInt("workspace",0));
        fileLabel.setText(state.getString("label", "Note"));
        status.setText(renderedStatus);
    }

    @Override protected void onDestroy() {
        nativeHandler.removeCallbacks(nativePoll);
        generation++; cancelled = true; ConversionService.stop(this);
        if (ads != null) ads.close();
        if (engine != null) {
            root.removeView(engine);
            engine.destroy();
        }
        io.shutdownNow();
        // Closing can wait for an in-flight model download; do not block the UI thread.
        new Thread(handwriting::close, "ink-close").start();
        if (isFinishing() || !converted) bridge.discard();
        super.onDestroy();
    }

    private final class PdfBridge {
        private FileOutputStream stream;

        @JavascriptInterface public void startupFailed() {
            runOnUiThread(() -> {
                if (isDestroyed() || ready || engineStartupFailed) return;
                engineStartupFailed = true;
                updateButtons();
                if (!converted) {
                    status.setText("The PDF engine could not start. Update Android System WebView or Google Chrome in your app store, then reopen Notes to PDF.");
                }
            });
        }

        @JavascriptInterface public void ready() {
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                boolean recovered = engineStartupFailed;
                engineStartupFailed = false;
                ready = true;
                updateButtons();
                if (pendingNote != null && !nativeAttached && !NativeJobService.running) {
                    Uri uri = pendingNote;
                    pendingNote = null;
                    openNote(uri);
                } else if (!converted && (recovered || status.getText().toString().equals(tr("Loading PDF engine…","PDF-motor betöltése…")))) {
                    status.setText(tr("Choose a note to begin.","Válassz jegyzetet a kezdéshez."));
                }
            });
        }

        @JavascriptInterface public void analysisResult(String kind,String content,String summary) {
            if (!(kind.equals("csv") || kind.equals("mol") || kind.equals("md") || kind.equals("tsv") || kind.equals("tex") || kind.equals("svg") || kind.equals("xlsx") || kind.equals("txt") || kind.equals("cards") || kind.equals("rxn") || kind.equals("drawio") || kind.equals("json")) || content.length()>2000000) { content=""; summary="Invalid analysis output."; }
            final String output=content, message=summary;
            runOnUiThread(() -> showAnalysis(kind,output,message));
        }
        @JavascriptInterface public void relabelError(String message) {
            runOnUiThread(() -> showAnalysis("mol",analysisContent,message));
        }
        @JavascriptInterface public boolean isCancelled() { return isConversionCancelled() || isDestroyed(); }
        @JavascriptInterface public void workProgress(String phase, int done, int total) { runOnUiThread(() -> showProgress(phase,done,total)); }
        @JavascriptInterface public String semanticPages(){
            try{return NoteIndex.semanticPages(MainActivity.this);}catch(Exception ex){return "[]";}
        }
        @JavascriptInterface public void setRecognizedText(String value) { if (!isConversionCancelled() && value != null && value.length() <= 2000000) recognizedText = value; }
        @JavascriptInterface public boolean prepareInk(String language) {
            runOnUiThread(() -> { if (!isDestroyed()) status.setText(tr("Preparing handwriting model…","Kézírásmodell előkészítése…")); });
            return handwriting.prepare(language);
        }
        @JavascriptInterface public String recognizeInk(String data, float width, float height) {
            return handwriting.recognize(data, width, height);
        }
        @JavascriptInterface public void inkProgress(int page, int total) {
            runOnUiThread(() -> { if (!isDestroyed()) status.setText("Recognizing handwriting: page " + page + " of " + total); });
        }
        @JavascriptInterface public synchronized boolean begin() {
            if (isConversionCancelled() || (!merging && note == null && !fallbackNativeInput) || stagedPdf != null) return false;
            try {
                stagedPdf = File.createTempFile("note-", ".pdf", getCacheDir());
                stream = new FileOutputStream(stagedPdf);
                return true;
            } catch (IOException error) {
                discard();
                return false;
            }
        }

        @JavascriptInterface public synchronized boolean chunk(String base64) {
            if (isConversionCancelled() || stream == null || base64.length() > 32768) return false;
            try {
                stream.write(Base64.decode(base64, Base64.NO_WRAP));
                return true;
            } catch (IOException | IllegalArgumentException error) {
                return false;
            }
        }

        @JavascriptInterface public synchronized void finish(int pages, String affected, boolean missingImages, String handwritingReport) {
            try {
                if (stream == null) throw new IOException("Missing PDF.");
                stream.close();
                stream = null;
            } catch (IOException error) {
                error("Could not prepare the PDF.", error.toString());
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (isConversionCancelled()) { cancelFinished(); return; }
                renderedStatus = pages + tr(" pages ready to save."," oldal mentésre kész.");
                if (!handwritingReport.isEmpty()) renderedStatus += "\n" + handwritingReport;
                if (!affected.isEmpty()) {
                    renderedStatus += "\nSome elements may differ or be missing on these pages: " + affected + ".";
                }
                if (missingImages) {
                    renderedStatus += "\nAt least one referenced image is missing or unavailable.";
                }
                conversionFinished();
            });
        }

        @JavascriptInterface public void error(String message, String details) {
            discard();
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (isConversionCancelled()) { cancelFinished(); return; }
                busy = false; cancellable = false; merging = false; mergeInputs = Collections.emptyList(); recognizedText = "[]"; ConversionService.stop(MainActivity.this);
                updateButtons();
                progress.setVisibility(View.GONE);
                status.setText(message);
                new AlertDialog.Builder(MainActivity.this).setTitle(message)
                        .setMessage(details.length() > 1000 ? details.substring(0, 1000) : details)
                        .setPositiveButton("OK", null).show();
            });
        }

        private synchronized void discard() {
            if (stream != null) {
                try { stream.close(); } catch (IOException ignored) { }
                stream = null;
            }
            if (stagedPdf != null) {
                if(!NativeJob.result(MainActivity.this).equals(stagedPdf))stagedPdf.delete();
                stagedPdf = null;
            }
            fallbackNativeInput=false;
        }
    }
}
