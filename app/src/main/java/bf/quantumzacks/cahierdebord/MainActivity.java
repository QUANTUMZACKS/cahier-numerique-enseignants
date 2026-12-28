package bf.education.cahierdebord;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.print.PrintJob;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.view.View;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Page HTML locale : impression Android, export PDF et Excel, sauvegardes JSON. */
public class MainActivity extends Activity {
    private static final String INDEX_URL = "file:///android_asset/index.html";
    private static final int REQUEST_OPEN_FILE = 701;
    private static final int REQUEST_SAVE_JSON = 702;
    private static final int REQUEST_SAVE_PDF = 703;
    private static final int REQUEST_SAVE_EXCEL = 704;
    private static final int MAX_EXCEL_BYTES = 25 * 1024 * 1024;
    private static final String STATE_EXCEL = "pendingExcel";
    private static final String EXCEL_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final int MAX_PDF_BYTES = 25 * 1024 * 1024;
    private static final String STATE_PDF = "pendingPdf";

    private WebView webView;
    private FrameLayout rootLayout;
    private final java.util.ArrayList<WebView> pdfWebViews = new java.util.ArrayList<>();
    private boolean pdfHtmlPreparing = false;
    private final Handler printCleanupHandler = new Handler(Looper.getMainLooper());
    private ValueCallback<Uri[]> pendingFileChooser;
    private String pendingJson;
    private File pendingPdf;
    private File pendingExcel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            String name = savedInstanceState.getString(STATE_PDF);
            if (name != null && name.matches("school-pdf-[a-zA-Z0-9._-]+\\.tmp")) {
                File f = new File(getCacheDir(), name);
                if (f.isFile()) pendingPdf = f;
            }
        }
        if (savedInstanceState != null) {
            String name = savedInstanceState.getString(STATE_EXCEL);
            if (name != null && name.matches("school-xlsx-[a-zA-Z0-9._-]+\\.tmp")) {
                File f = new File(getCacheDir(), name);
                if (f.isFile()) pendingExcel = f;
            }
        }
        webView = new WebView(this);
        rootLayout = new FrameLayout(this);
        rootLayout.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(rootLayout);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view,
                    ValueCallback<Uri[]> filePathCallback,
                    FileChooserParams fileChooserParams) {
                if (!isLocalPage()) {
                    filePathCallback.onReceiveValue(null);
                    return true;
                }
                if (pendingFileChooser != null) pendingFileChooser.onReceiveValue(null);
                pendingFileChooser = filePathCallback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try {
                    startActivityForResult(intent, REQUEST_OPEN_FILE);
                } catch (ActivityNotFoundException e) {
                    pendingFileChooser.onReceiveValue(null);
                    pendingFileChooser = null;
                    toast("Sélecteur de fichiers indisponible");
                }
                return true;
            }
        });
        webView.addJavascriptInterface(new AndroidBridge(), "AndroidPdf");
        webView.loadUrl(INDEX_URL);
    }

    private boolean isLocalPage() {
        return webView != null && INDEX_URL.equals(webView.getUrl());
    }

    public final class AndroidBridge {
        @JavascriptInterface
        public void printPage() {
            runOnUiThread(() -> {
                if (isLocalPage()) launchPrintDialog(false);
            });
        }

        @JavascriptInterface
        public void printSynoptique() { printPage(); }

        @JavascriptInterface
        public void saveSynoptique() {
            runOnUiThread(() -> {
                if (isLocalPage()) launchPrintDialog(true);
            });
        }

        /**
         * Reçoit un document HTML à imprimer directement par le service PDF Android.
         * Cette méthode est utilisée par les exports PDF des listes et tableaux.
         */
        @JavascriptInterface
        public void savePdfHtml(String html, String fileName, boolean landscape) {
            runOnUiThread(() -> {
                if (!isLocalPage()) return;
                if (html == null || html.length() > 8 * 1024 * 1024) {
                    toast("Document PDF vide ou trop volumineux");
                    return;
                }
                if (pdfHtmlPreparing) {
                    toast("Préparation d'un autre PDF en cours");
                    return;
                }
                pdfHtmlPreparing = true;
                try {
                    String candidateName = fileName == null ? "Document.pdf" :
                            fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
                    if (candidateName.isEmpty()) candidateName = "Document.pdf";
                    if (!candidateName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
                        candidateName += ".pdf";
                    }
                    // Variable effectivement finale : utilisée par le callback WebView.
                    final String safeName = candidateName;

                    WebView printView = new WebView(MainActivity.this);
                    WebSettings printSettings = printView.getSettings();
                    printSettings.setJavaScriptEnabled(false);
                    printSettings.setDomStorageEnabled(false);
                    printView.setBackgroundColor(android.graphics.Color.WHITE);
                    // Le WebView doit rester visible pour que le moteur d’impression
                    // Android puisse réellement peindre son contenu. On le place
                    // derrière le WebView principal pour ne pas masquer l’application.
                    printView.setAlpha(1f);
                    printView.setVisibility(View.VISIBLE);
                    printView.setClickable(false);
                    printView.setFocusable(false);
                    printView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                    rootLayout.addView(printView, 0, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT));
                    pdfWebViews.add(printView);

                    printView.setWebViewClient(new WebViewClient() {
                        private boolean started = false;

                        @Override
                        public void onPageFinished(WebView view, String url) {
                            if (started) return;
                            started = true;
                            try {
                                PrintManager manager = (PrintManager) getSystemService(PRINT_SERVICE);
                                if (manager == null) {
                                    toast("Service d'impression indisponible");
                                    retirerWebViewImpression(view);
                                    return;
                                }
                                PrintAttributes.MediaSize media = landscape
                                        ? PrintAttributes.MediaSize.ISO_A4.asLandscape()
                                        : PrintAttributes.MediaSize.ISO_A4;
                                PrintAttributes attributes = new PrintAttributes.Builder()
                                        .setMediaSize(media)
                                        .setResolution(new PrintAttributes.Resolution("pdf", "PDF", 300, 300))
                                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                        .build();
                                PrintJob printJob = manager.print(safeName,
                                        view.createPrintDocumentAdapter(safeName), attributes);
                                surveillerFinImpression(printView, printJob);
                                toast("Choisis « Enregistrer au format PDF » pour sauvegarder le document");
                            } catch (RuntimeException e) {
                                retirerWebViewImpression(view);
                                toast("Impossible d'ouvrir l'export PDF : " + e.getMessage());
                            } finally {
                                pdfHtmlPreparing = false;
                            }
                        }
                    });
                    printView.loadDataWithBaseURL("file:///android_asset/", html,
                            "text/html", "UTF-8", null);
                } catch (RuntimeException e) {
                    pdfHtmlPreparing = false;
                    toast("Impossible de préparer le PDF : " + e.getMessage());
                }
            });
        }

        /** Reçoit les octets PDF générés localement, encodés en Base64. */
        @JavascriptInterface
        public void savePdfFile(String fileName, String base64) {
            runOnUiThread(() -> {
                if (!isLocalPage()) return;
                if (pendingPdf != null || pendingJson != null || pendingExcel != null) {
                    toast("Terminez d'abord l'enregistrement en cours");
                    return;
                }
                if (base64 == null || base64.length() > ((MAX_PDF_BYTES + 2) / 3) * 4) {
                    toast("PDF absent ou supérieur à 25 Mo");
                    return;
                }
                try {
                    byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                    if (bytes.length < 5 || bytes.length > MAX_PDF_BYTES ||
                            bytes[0] != '%' || bytes[1] != 'P' || bytes[2] != 'D' ||
                            bytes[3] != 'F' || bytes[4] != '-') {
                        toast("Fichier PDF invalide ou supérieur à 25 Mo");
                        return;
                    }
                    // Fichier temporaire privé : aucun droit de stockage nécessaire.
                    pendingPdf = File.createTempFile("school-pdf-", ".tmp", getCacheDir());
                    try (FileOutputStream output = new FileOutputStream(pendingPdf)) {
                        output.write(bytes);
                    }
                    String safeName = "Etat_nominatif.pdf".equals(fileName)
                            ? "Etat_nominatif.pdf" : "Effectif_ecole.pdf";
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/pdf");
                    intent.putExtra(Intent.EXTRA_TITLE, safeName);
                    startActivityForResult(intent, REQUEST_SAVE_PDF);
                } catch (IOException | RuntimeException e) {
                    clearPendingPdf();
                    toast("Impossible de préparer le PDF : " + e.getMessage());
                }
            });
        }

        /** Enregistrement natif du classeur Excel produit dans la page locale. */
        @JavascriptInterface
        public void saveExcelFile(String fileName, String base64) {
            runOnUiThread(() -> {
                if (!isLocalPage()) return;
                if (pendingExcel != null || pendingPdf != null || pendingJson != null) {
                    toast("Terminez d'abord l'enregistrement en cours");
                    return;
                }
                if (base64 == null || base64.length() > ((MAX_EXCEL_BYTES + 2) / 3) * 4) {
                    toast("Classeur Excel absent ou supérieur à 25 Mo");
                    return;
                }
                try {
                    byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                    // Un classeur OpenXML (.xlsx) est une archive ZIP.
                    if (bytes.length < 4 || bytes.length > MAX_EXCEL_BYTES ||
                            bytes[0] != 'P' || bytes[1] != 'K' || bytes[2] != 3 || bytes[3] != 4) {
                        toast("Fichier Excel invalide ou supérieur à 25 Mo");
                        return;
                    }
                    pendingExcel = File.createTempFile("school-xlsx-", ".tmp", getCacheDir());
                    try (FileOutputStream output = new FileOutputStream(pendingExcel)) {
                        output.write(bytes);
                    }
                    String safeName = fileName != null && fileName.matches("Tableau_synoptique_ecole_[0-9-]{1,20}\\.xlsx")
                            ? fileName : "Tableau_synoptique_ecole.xlsx";
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(EXCEL_MIME);
                    intent.putExtra(Intent.EXTRA_TITLE, safeName);
                    startActivityForResult(intent, REQUEST_SAVE_EXCEL);
                } catch (IOException | RuntimeException e) {
                    clearPendingExcel();
                    toast("Impossible de préparer le fichier Excel : " + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void saveJsonFile(String fileName, String json) {
            runOnUiThread(() -> {
                if (!isLocalPage() || json == null) return;
                if (pendingJson != null || pendingPdf != null || pendingExcel != null) {
                    toast("Terminez d'abord l'enregistrement en cours");
                    return;
                }
                if (json.length() > 25 * 1024 * 1024) {
                    toast("La sauvegarde dépasse la limite de 25 Mo");
                    return;
                }
                pendingJson = json;
                String safeName = fileName == null ? "sauvegarde.json" :
                    fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
                if (safeName.isEmpty()) safeName = "sauvegarde.json";
                if (!safeName.endsWith(".json")) safeName += ".json";

                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE, safeName);
                try {
                    startActivityForResult(intent, REQUEST_SAVE_JSON);
                } catch (ActivityNotFoundException e) {
                    pendingJson = null;
                    toast("Enregistrement de fichiers indisponible");
                }
            });
        }
    }

    private void retirerWebViewImpression(WebView printView) {
        try {
            if (rootLayout != null) rootLayout.removeView(printView);
            pdfWebViews.remove(printView);
            printView.stopLoading();
            printView.destroy();
        } catch (RuntimeException ignored) { }
    }

    /** Retire le WebView temporaire lorsque le service d’impression a terminé. */
    private void surveillerFinImpression(WebView printView, PrintJob printJob) {
        final long deadline = android.os.SystemClock.uptimeMillis() + 5 * 60 * 1000L;
        Runnable checker = new Runnable() {
            @Override public void run() {
                boolean finished = printJob == null || printJob.isCompleted()
                        || printJob.isCancelled() || printJob.isFailed();
                boolean expired = android.os.SystemClock.uptimeMillis() >= deadline;
                if (finished || expired || isFinishing() || isDestroyed()) {
                    retirerWebViewImpression(printView);
                } else {
                    printCleanupHandler.postDelayed(this, 1500);
                }
            }
        };
        printCleanupHandler.postDelayed(checker, 1500);
    }

    private void launchPrintDialog(boolean saveAsPdf) {
        if (webView == null || !isLocalPage()) return;
        PrintManager manager = (PrintManager) getSystemService(PRINT_SERVICE);
        if (manager == null) {
            toast("Service d'impression indisponible");
            return;
        }
        if (saveAsPdf) toast("Sélectionnez « Enregistrer au format PDF » comme destination");
        PrintAttributes attributes = new PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
            .setResolution(new PrintAttributes.Resolution("pdf", "PDF", 300, 300))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build();
        try {
            manager.print("Cahier de bord numérique",
                webView.createPrintDocumentAdapter("Cahier de bord numérique"), attributes);
        } catch (Exception e) {
            toast("Impossible d'ouvrir l'impression : " + e.getMessage());
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (pendingPdf != null) outState.putString(STATE_PDF, pendingPdf.getName());
        if (pendingExcel != null) outState.putString(STATE_EXCEL, pendingExcel.getName());
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OPEN_FILE) {
            if (pendingFileChooser != null) {
                Uri[] selected = null;
                if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    selected = new Uri[]{data.getData()};
                }
                pendingFileChooser.onReceiveValue(selected);
                pendingFileChooser = null;
            }
        } else if (requestCode == REQUEST_SAVE_JSON) {
            String json = pendingJson;
            pendingJson = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && json != null) {
                try (OutputStream output = getContentResolver().openOutputStream(data.getData())) {
                    if (output == null) throw new IOException("Impossible d'ouvrir le fichier");
                    output.write(json.getBytes(StandardCharsets.UTF_8));
                    output.flush();
                    toast("Sauvegarde JSON enregistrée");
                } catch (IOException e) {
                    toast("Échec de la sauvegarde : " + e.getMessage());
                }
            }
        } else if (requestCode == REQUEST_SAVE_EXCEL) {
            try {
                if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    if (pendingExcel == null || !pendingExcel.isFile()) {
                        toast("Classeur temporaire introuvable. Relancez l'export Excel.");
                        return;
                    }
                    try (FileInputStream input = new FileInputStream(pendingExcel);
                         OutputStream output = getContentResolver().openOutputStream(data.getData(), "w")) {
                        if (output == null) throw new IOException("Impossible d'ouvrir le fichier");
                        byte[] buffer = new byte[8192];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                        output.flush();
                    }
                    toast("Fichier Excel enregistré avec succès");
                }
            } catch (IOException | RuntimeException e) {
                toast("Échec de l'enregistrement Excel : " + e.getMessage());
            } finally {
                clearPendingExcel();
            }
        } else if (requestCode == REQUEST_SAVE_PDF) {
            try {
                if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    if (pendingPdf == null || !pendingPdf.isFile()) {
                        toast("PDF temporaire introuvable. Relancez l'export.");
                        return;
                    }
                    try (FileInputStream input = new FileInputStream(pendingPdf);
                         OutputStream output = getContentResolver().openOutputStream(data.getData(), "w")) {
                        if (output == null) throw new IOException("Impossible d'ouvrir le fichier");
                        byte[] buffer = new byte[8192];
                        int count;
                        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                        output.flush();
                    }
                    toast("PDF enregistré avec succès");
                }
            } catch (IOException | RuntimeException e) {
                toast("Échec de l'enregistrement PDF : " + e.getMessage());
            } finally {
                clearPendingPdf();
            }
        }
    }

    private void clearPendingExcel() {
        if (pendingExcel != null) pendingExcel.delete();
        pendingExcel = null;
    }

    private void clearPendingPdf() {
        if (pendingPdf != null) pendingPdf.delete();
        pendingPdf = null;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        printCleanupHandler.removeCallbacksAndMessages(null);
        if (pendingFileChooser != null) {
            pendingFileChooser.onReceiveValue(null);
            pendingFileChooser = null;
        }
        if (isFinishing()) {
            clearPendingPdf();
            clearPendingExcel();
        }
        for (WebView printView : pdfWebViews) {
            try {
                rootLayout.removeView(printView);
                printView.destroy();
            } catch (RuntimeException ignored) { }
        }
        pdfWebViews.clear();
        if (webView != null) {
            webView.removeJavascriptInterface("AndroidPdf");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
