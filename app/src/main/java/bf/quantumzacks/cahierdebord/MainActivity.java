package bf.quantumzacks.cahierdebord;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.ViewGroup;
import android.widget.FrameLayout;

public class MainActivity extends Activity {

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private static final int PICK_PDF = 4102;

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

        view.addJavascriptInterface(new PrintBridge(view), "NativePrint");

        view.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void imprimer() {
                new PrintBridge(view).print();
            }
        }, "Android");

        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                String url = request.getUrl().toString();
                return !(url.startsWith("file:") || url.startsWith("https://"));
            }
            @Override
            public void onPageStarted(WebView v, String url, Bitmap favicon) {
                super.onPageStarted(v, url, favicon);
            }
            @Override
            public void onPageFinished(WebView v, String url) {
                super.onPageFinished(v, url);
            }
        });

        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (fileCallback != null) {
                    fileCallback.onReceiveValue(null);
                }
                fileCallback = filePathCallback;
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
                container.addView(newWebView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                setContentView(container);
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(newWebView);
                resultMsg.sendToTarget();
                return true;
            }
        });

        view.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                startActivity(intent);
            } catch (Exception e) {
            }
        });
    }

  private class PrintBridge {
    private final WebView target;
    PrintBridge(WebView target) { this.target = target; }

    @JavascriptInterface
    public void print() {
        // ✅ VRAI TÉLÉCHARGEMENT : pas d'aperçu, ça va direct dans Téléchargements
        runOnUiThread(() -> {
            try {
                String name = "Tableau-Synoptique-" + System.currentTimeMillis();
                String fileName = name + ".pdf";

                java.io.File dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                java.io.File file = new java.io.File(dir, fileName);

                android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_WRITE | android.os.ParcelFileDescriptor.MODE_CREATE | android.os.ParcelFileDescriptor.MODE_TRUNCATE);

                android.print.PrintAttributes attrs = new android.print.PrintAttributes.Builder()
                        .setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4.asLandscape())
                        .setResolution(new android.print.PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                        .setMinMargins(android.print.PrintAttributes.Margins.NO_MARGINS)
                        .setColorMode(android.print.PrintAttributes.COLOR_MODE_COLOR)
                        .build();

                android.print.PrintDocumentAdapter adapter = target.createPrintDocumentAdapter(name);

                adapter.onLayout(null, attrs, null, new android.print.PrintDocumentAdapter.LayoutResultCallback() {
                    @Override
                    public void onLayoutFinished(android.print.PrintDocumentInfo info, boolean changed) {
                        adapter.onWrite(new android.print.PageRange[]{android.print.PageRange.ALL_PAGES}, fd, new android.os.CancellationSignal(), new android.print.PrintDocumentAdapter.WriteResultCallback() {
                            @Override
                            public void onWriteFinished(android.print.PageRange[] pages) {
                                try { fd.close(); } catch (Exception e) {}
                                android.widget.Toast.makeText(MainActivity.this, "PDF téléchargé : " + fileName, android.widget.Toast.LENGTH_LONG).show();
                            }
                            @Override
                            public void onWriteFailed(CharSequence error) {
                                android.widget.Toast.makeText(MainActivity.this, "Échec PDF", android.widget.Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }, null);

            } catch (Exception e) {
                android.widget.Toast.makeText(MainActivity.this, "Erreur : " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            }
        });
    }
}
