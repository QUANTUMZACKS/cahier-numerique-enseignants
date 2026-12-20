package bf.quantumzacks.cahierdebord;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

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
                Toast.makeText(this, "Enregistrement PDF annulé", Toast.LENGTH_LONG).show();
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
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);

        view.addJavascriptInterface(new PrintBridge(), "NativePrint");
        view.addJavascriptInterface(new NativeSaveBridge(), "Android");
        view.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void saveBackup(String json) { runOnUiThread(() -> beginCreateBackup(json)); }
            @JavascriptInterface
            public void chooseBackup() { runOnUiThread(() -> beginOpenBackup()); }
        }, "NativeBackup");

        view.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void imprimerPage() {
                runOnUiThread(() -> {
                    try {
                        PrintManager printManager = (PrintManager) getSystemService(PRINT_SERVICE);
                        printManager.print("CahierDeBord",
                            webView.createPrintDocumentAdapter("CahierDeBord"), null);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this,
                            "Erreur impression : " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "NativePrintDirect");

        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                return !(url.startsWith("file:") || url.startsWith("https://") || url.startsWith("http://"));
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                super.onPageFinished(v, url);
                v.evaluateJavascript(
                    "(function(){" +
                    "  if (!window.__printPatched) {" +
                    "    window.print = function(){ try{ NativePrintDirect.imprimerPage(); }catch(e){} };" +
                    "    window.__printPatched = true;" +
                    "  }" +
                    "})()",
                    null
                );
            }
        });

        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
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
            if (url.startsWith("blob:")) {
                final String nomInitial = extraireNomFichier(contentDisposition, mimetype);
                String js = "(function(){" +
                    "fetch('" + url + "').then(r=>r.blob()).then(b=>{" +
                    "  const mime = b.type || '';" +
                    "  const reader=new FileReader();" +
                    "  reader.onloadend=function(){" +
                    "    const base64=reader.result.split(',')[1];" +
                    "    Android.sauvegarderFichier(base64, " + jsQuote(nomInitial) + ", mime);" +
                    "  };" +
                    "  reader.readAsDataURL(b);" +
                    "}).catch(e=>{ console.error(e); });" +
                    "})()";
                view.evaluateJavascript(js, null);
            } else if (url.startsWith("data:")) {
                try {
                    int idx = url.indexOf(",");
                    if (idx > 0) {
                        String base64 = url.substring(idx + 1);
                        String nom = extraireNomFichier(contentDisposition, mimetype);
                        byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                        enregistrerFichierDansDownloads(bytes, nom, mimetype);
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Erreur fichier data : " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            } else {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    startActivity(intent);
                } catch (Exception ignored) {}
            }
        });
    }

    private String jsQuote(String s) {
        if (s == null) return "''";
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'")
            .replace("\n", "\\n").replace("\r", "") + "'";
    }

    private String extraireNomFichier(String contentDisposition, String mimetype) {
        String nom = null;
        if (contentDisposition != null) {
            int idx = contentDisposition.indexOf("filename=");
            if (idx >= 0) {
                nom = contentDisposition.substring(idx + 9).replace("\"", "").trim();
            }
        }
        if (nom == null || nom.isEmpty()) {
            String ext = extensionSelonMime(mimetype);
            if (ext == null) ext = ".bin";
            nom = "export_" + System.currentTimeMillis() + ext;
        }
        return nom;
    }

    private String extensionSelonMime(String mimetype) {
        if (mimetype == null) return null;
        String m = mimetype.toLowerCase(Locale.ROOT);
        if (m.contains("pdf")) return ".pdf";
        if (m.contains("spreadsheet") || m.contains("excel") || m.contains("sheet")) return ".xlsx";
        if (m.contains("json")) return ".json";
        if (m.contains("csv")) return ".csv";
        if (m.contains("image/png")) return ".png";
        if (m.contains("image/jpeg") || m.contains("image/jpg")) return ".jpg";
        return null;
    }

    private String corrigerNomAvecMime(String nom, String mimetype) {
        if (nom == null) nom = "export";
        String lower = nom.toLowerCase(Locale.ROOT);
        boolean aExtension = lower.endsWith(".pdf") || lower.endsWith(".xlsx")
            || lower.endsWith(".json") || lower.endsWith(".csv")
            || lower.endsWith(".png") || lower.endsWith(".jpg");
        if (aExtension) return nom;
        String ext = extensionSelonMime(mimetype);
        if (ext == null) ext = ".pdf";
        if (lower.endsWith(".bin")) {
            return nom.substring(0, nom.length() - 4) + ext;
        }
        return nom + ext;
    }

    private void enregistrerFichierDansDownloads(byte[] bytes, String nom, String mimetype) {
        try {
            String nomCorrige = corrigerNomAvecMime(nom, mimetype);
            String mimeFinal = mimetype;
            String lower = nomCorrige.toLowerCase(Locale.ROOT);
            if (mimeFinal == null || mimeFinal.isEmpty() || mimeFinal.equals("application/octet-stream")) {
                if (lower.endsWith(".pdf")) mimeFinal = "application/pdf";
                else if (lower.endsWith(".xlsx")) mimeFinal = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                else if (lower.endsWith(".json")) mimeFinal = "application/json";
                else if (lower.endsWith(".csv")) mimeFinal = "text/csv";
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, nomCorrige);
                values.put(MediaStore.Downloads.MIME_TYPE,
                    mimeFinal != null && !mimeFinal.isEmpty() ? mimeFinal : "application/octet-stream");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IllegalStateException("Impossible de créer le fichier dans Downloads");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(bytes);
                    out.flush();
                }
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, nomCorrige);
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write(bytes);
                    fos.flush();
                }
            }

            final String message = "Fichier enregistré : " + nomCorrige;
            runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
        } catch (Exception e) {
            final String erreur = "Erreur enregistrement : " + e.getMessage();
            runOnUiThread(() -> Toast.makeText(this, erreur, Toast.LENGTH_LONG).show());
        }
    }

    private class NativeSaveBridge {
        @JavascriptInterface
        public void sauvegarderFichier(String base64, String nom, String mimetype) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                enregistrerFichierDansDownloads(bytes, nom, mimetype);
            } catch (Exception e) {
                final String erreur = "Erreur sauvegarde : " + e.getMessage();
                runOnUiThread(() -> Toast.makeText(MainActivity.this, erreur, Toast.LENGTH_LONG).show());
            }
        }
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
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IllegalStateException("Le fichier de destination est indisponible");
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.flush();
            notifyBackup(true, "Sauvegarde enregistrée avec succès");
            Toast.makeText(this, "Sauvegarde enregistrée", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            notifyBackup(false, "Échec de la sauvegarde : " + e.getMessage());
        }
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
        } catch (Exception e) {
            notifyBackup(false, "Impossible de lire le fichier : " + e.getMessage());
        }
    }

    private void notifyBackup(boolean ok, String message) {
        final String msg = message == null ? "" : message;
        runOnUiThread(() -> {
            if (webView != null) {
                String quoted = org.json.JSONObject.quote(msg);
                webView.evaluateJavascript(
                    "window.sauvegardeNativeTerminee(null," + quoted + "," + ok + ")", null);
            }
            if (ok) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        });
    }

    private class PrintBridge {
        @JavascriptInterface
        public void savePdf(String html, String fileName, boolean landscape) {
            if (html == null || html.trim().isEmpty()) return;
            runOnUiThread(() -> {
                try {
                    destroyPdfWebView();
                    pendingPdfName = (fileName == null || fileName.trim().isEmpty())
                        ? "document" : fileName.trim();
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
                    pdfWebView.loadDataWithBaseURL(
                        "file:///android_asset/", html, "text/html", "UTF-8", null);
                } catch (Exception e) {
                    destroyPdfWebView();
                    Toast.makeText(MainActivity.this,
                        "Erreur PDF : " + e.getMessage(), Toast.LENGTH_LONG).show();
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
            Toast.makeText(this,
                "Choisis « Enregistrer au format PDF » dans la boîte d'impression",
                Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this,
                "Erreur impression PDF : " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void writePdfToUri(Uri destination) {
        destroyPdfWebView();
    }

    private void destroyPdfWebView() {
        if (pdfWebView != null) {
            try { pdfWebView.stopLoading(); pdfWebView.destroy(); } catch (Exception ignored) {}
            pdfWebView = null;
        }
    }
}
