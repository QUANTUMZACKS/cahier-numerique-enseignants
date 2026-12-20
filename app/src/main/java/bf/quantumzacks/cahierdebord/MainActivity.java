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
            if (mimeFinal == null || mimeFinal.isEmpty() || mimeFinal.equals("
