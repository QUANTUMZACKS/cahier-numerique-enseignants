package bf.quantumzacks.cahierdebord;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

public class MainActivity extends Activity {

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private static final int PICK_PDF = 4102;
    private static final int CREATE_PDF = 4103;
    private static final int CREATE_BACKUP = 4104;
    private static final int OPEN_BACKUP = 4105;
    private String pendingBackupJson;
    private WebView pdfWebView;
    private String pendingPdfName = "document";
    private boolean pendingPdfLandscape = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(android.graphics.Color.rgb(10, 47, 107));
        getWindow().setNavigationBarColor(android.graphics.Color.BLACK);

        webView = new WebView(this);
        setContentView(webView);
        configure(webView, false);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_PDF && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
            return;
        }
        if (requestCode == CREATE_PDF) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                writePdfToUri(data.getData());
            } else {
                destroyPdfWebView();
                android.widget.Toast.makeText(this, "Enregistrement PDF annulé", android.widget.Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode == CREATE_BACKUP) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                writeBackup(data.getData(), pendingBackupJson);
            } else {
                notifyBackup(false, "Sauvegarde annulée : aucun fichier choisi");
            }
            pendingBackupJson = null;
            return;
        }
        if (requestCode == OPEN_BACKUP) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                readBackup(data.getData());
            }
            return;
        }
    }

    private void configure(WebView view, boolean popup) {
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setDefaultTextEncodingName("UTF-8");

        view.addJavascriptInterface(new PrintBridge(), "NativePrint");
        view.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void saveBackup(String json) { runOnUiThread(() -> beginCreateBackup(json)); }
            @JavascriptInterface
            public void chooseBackup() { runOnUiThread(() -> beginOpenBackup()); }
        }, "NativeBackup");

        view.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void imprimer() {
                runOnUiThread(() -> android.widget.Toast.makeText(MainActivity.this,
                    "Utilise le bouton d'exportation PDF du document.", android.widget.Toast.LENGTH_LONG).show());
            }
        }, "Android");

        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                return !(url.startsWith("file:") || url.startsWith("https://") || url.startsWith("http://"));
            }
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(v, url, favicon);
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                super.onPageFinished(v, url);
            }
        });

        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) {
                    fileCallback.onReceiveValue(null);
                }
                fileCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                String[] mimeTypes = {"application/pdf", "image/*"};
                intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
                try {
                    startActivityForResult(Intent.createChooser(intent, "Choisir un fichier"), PICK_PDF);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                WebView newWebView = new WebView(MainActivity.this);
                configure(newWebView, true);
                FrameLayout container = new FrameLayout(MainActivity.this);
                container.addView(newWebView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                setContentView(container);
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(newWebView);
                resultMsg.sendToTarget();
                return true;
            }
        });

        view.setDownloadListener((url, userAgent, contentDisposition, mimetype, length) -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                startActivity(intent);
            } catch (Exception e) { }
        });
    }

    private void beginCreateBackup(String json) {
        if (json == null || json.trim().isEmpty()) {
            notifyBackup(false, "Aucune donnée à sauvegarder");
            return;
        }
        pendingBackupJson = json;
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "Sauvegarde_Cahier-de-Bord_" + date + ".json");
        try { startActivityForResult(intent, CREATE_BACKUP); }
        catch (Exception e) { pendingBackupJson = null; notifyBackup(false, "Impossible de créer le fichier"); }
    }

    private void beginOpenBackup() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        try { startActivityForResult(intent, OPEN_BACKUP); }
        catch (Exception e) { notifyBackup(false, "Impossible d'ouvrir les fichiers"); }
    }

    private void writeBackup(Uri uri, String json) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IllegalStateException("Le fichier de destination est indisponible");
            out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.flush();
            notifyBackup(true, "Sauvegarde enregistrée avec succès");
            android.widget.Toast.makeText(this, "Sauvegarde enregistrée", android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) { notifyBackup(false, "Échec de la sauvegarde : " + e.getMessage()); }
    }

    private void readBackup(Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            if (in == null) throw new IllegalStateException("Le fichier est introuvable");
            byte[] data = new byte[8192];
            int n;
            while ((n = in.read(data)) != -1) buffer.write(data, 0, n);
            String quoted = org.json.JSONObject.quote(buffer.toString("UTF-8"));
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(
                    "window.sauvegardeNativeTerminee(" + quoted + ")", null);
            });
        } catch (Exception e) { notifyBackup(false, "Impossible de lire le fichier : " + e.getMessage()); }
    }

    private void notifyBackup(boolean ok, String message) {
        runOnUiThread(() -> {
            if (webView != null) {
                String quoted = org.json.JSONObject.quote(message == null ? "" : message);
                webView.evaluateJavascript("window.sauvegardeNativeTerminee(null," + quoted + "," + ok + ")", null);
            }
            if (ok) android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
        });
    }

    private class PrintBridge {
        @JavascriptInterface
        public void savePdf(String html, String fileName, boolean landscape) {
            if (html == null || html.trim().isEmpty()) return;
            runOnUiThread(() -> {
                try {
                    destroyPdfWebView();
                    pendingPdfName = (fileName == null || fileName.trim().isEmpty()) ? "document" : fileName.trim();
                    pendingPdfLandscape = landscape;
                    pdfWebView = new WebView(MainActivity.this);
                    WebSettings settings = pdfWebView.getSettings();
                    settings.setJavaScriptEnabled(false);
                    settings.setDomStorageEnabled(true);
                    settings.setAllowFileAccess(true);
                    pdfWebView.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView v, String url) {
                            super.onPageFinished(v, url);
                            printPdfViaPrintManager();
                        }
                    });
                    pdfWebView.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null);
                } catch (Exception e) {
                    destroyPdfWebView();
                    android.widget.Toast.makeText(MainActivity.this, "Erreur PDF : " + e.getMessage(),
                        android.widget.Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    private void printPdfViaPrintManager() {
        try {
            PrintAttributes.MediaSize media = pendingPdfLandscape
                ? PrintAttributes.MediaSize.ISO_A4.asLandscape()
                : PrintAttributes.MediaSize.ISO_A4;
            PrintAttributes attributes = new PrintAttributes.Builder()
                .setMediaSize(media)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build();
            PrintManager printManager = (PrintManager) getSystemService(PRINT_SERVICE);
            String jobName = pendingPdfName == null ? "document" : pendingPdfName;
            printManager.print(jobName, pdfWebView.createPrintDocumentAdapter(jobName), attributes);
            android.widget.Toast.makeText(this,
                "Choisis « Enregistrer au format PDF » dans la boîte d'impression",
                android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            android.widget.Toast.makeText(this,
                "Erreur impression PDF : " + e.getMessage(),
                android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void writePdfToUri(Uri destination) {
        // Conservé pour compatibilité : l'export passe désormais par PrintManager
        destroyPdfWebView();
    }

    private void destroyPdfWebView() {
        if (pdfWebView != null) {
            try { pdfWebView.stopLoading(); pdfWebView.destroy(); } catch (Exception ignored) {}
            pdfWebView = null;
        }
    }
}
