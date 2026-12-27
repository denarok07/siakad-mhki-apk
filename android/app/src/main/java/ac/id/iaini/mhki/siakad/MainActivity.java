package ac.id.iaini.mhki.siakad;

import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowCompat;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.BridgeWebViewClient;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends BridgeActivity {

    private static final String TAG = "SIAKAD";
    private static final int MAX_PDF_BYTES = 30 * 1024 * 1024;
    private static final String PDF_DATA_PREFIX = "data:application/pdf;base64,";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);

        if (getBridge() == null || getBridge().getWebView() == null) {
            return;
        }

        WebView webView = getBridge().getWebView();
        WebSettings ws = webView.getSettings();
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setDomStorageEnabled(true);
        webView.setBackgroundColor(Color.parseColor("#F0F4F3"));
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.addJavascriptInterface(new PdfJavaScriptInterface(webView), "SIAKADAndroid");
        getBridge().setWebViewClient(new SIAKADWebViewClient(getBridge()));
        webView.setDownloadListener(new SIAKADDownloadListener());
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        WebView webView = getBridge() == null ? null : getBridge().getWebView();
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    private boolean isPdfDataUri(String url) {
        return url != null && url.regionMatches(true, 0, PDF_DATA_PREFIX, 0, PDF_DATA_PREFIX.length());
    }

    private boolean isTrustedAppPage(String url) {
        Uri uri = Uri.parse(url);
        String host = uri.getHost();
        return "script.google.com".equalsIgnoreCase(host)
            || (host != null && host.toLowerCase(Locale.ROOT).endsWith(".googleusercontent.com"));
    }

    private boolean isExternalMeetingHost(String host) {
        if (host == null) {
            return false;
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        return "zoom.us".equals(normalizedHost)
            || normalizedHost.endsWith(".zoom.us")
            || "meet.google.com".equals(normalizedHost)
            || "wa.me".equals(normalizedHost);
    }

    private boolean isPdfUrl(Uri uri) {
        String path = uri.getPath();
        return path != null && path.toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    private void openExternalUrl(String url) {
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException exception) {
            Log.e(TAG, "No app can open URL: " + uri, exception);
            showToast("Tidak ada aplikasi yang dapat membuka tautan ini.");
        }
    }

    private void savePdf(String dataUri, String requestedName) {
        if (dataUri == null || !isPdfDataUri(dataUri)) {
            showToast("Data PDF tidak valid.");
            return;
        }

        try {
            String encodedPdf = dataUri.substring(PDF_DATA_PREFIX.length());
            if (encodedPdf.length() > ((long) MAX_PDF_BYTES * 4 / 3) + 8) {
                showToast("File PDF melebihi batas ukuran 30 MB.");
                return;
            }
            byte[] pdfBytes = Base64.decode(encodedPdf, Base64.DEFAULT);
            if (pdfBytes.length == 0 || pdfBytes.length > MAX_PDF_BYTES
                || pdfBytes.length < 5
                || pdfBytes[0] != '%' || pdfBytes[1] != 'P' || pdfBytes[2] != 'D'
                || pdfBytes[3] != 'F' || pdfBytes[4] != '-') {
                showToast("File PDF kosong, terlalu besar, atau tidak valid.");
                return;
            }

            Uri savedUri = savePdfBytes(pdfBytes, sanitizePdfName(requestedName));
            mainHandler.post(() -> openPdf(savedUri));
        } catch (IllegalArgumentException | IOException | SecurityException exception) {
            Log.e(TAG, "Unable to save PDF", exception);
            showToast("PDF gagal disimpan. Periksa ruang penyimpanan perangkat.");
        }
    }

    private Uri savePdfBytes(byte[] pdfBytes, String fileName) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SIAKAD S2 MHKI");
            values.put(MediaStore.Downloads.IS_PENDING, 1);

            Uri collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            Uri fileUri = getContentResolver().insert(collection, values);
            if (fileUri == null) {
                throw new IOException("Unable to create a Downloads entry");
            }

            try (OutputStream output = getContentResolver().openOutputStream(fileUri)) {
                if (output == null) {
                    throw new IOException("Unable to open the Downloads entry");
                }
                output.write(pdfBytes);
            } catch (IOException exception) {
                getContentResolver().delete(fileUri, null, null);
                throw exception;
            }

            ContentValues completed = new ContentValues();
            completed.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(fileUri, completed, null, null);
            return fileUri;
        }

        File downloadDirectory = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (downloadDirectory == null || (!downloadDirectory.exists() && !downloadDirectory.mkdirs())) {
            throw new IOException("Unable to create the Downloads directory");
        }

        File pdfFile = new File(downloadDirectory, fileName);
        try (FileOutputStream output = new FileOutputStream(pdfFile)) {
            output.write(pdfBytes);
        } catch (IOException exception) {
            if (pdfFile.exists() && !pdfFile.delete()) {
                Log.w(TAG, "Unable to remove incomplete PDF: " + pdfFile);
            }
            throw exception;
        }
        return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", pdfFile);
    }

    private String sanitizePdfName(String requestedName) {
        String name = requestedName == null ? "" : requestedName.trim();
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            name = "SIAKAD_S2_MHKI";
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            name += ".pdf";
        }
        if (name.length() > 120) {
            name = name.substring(0, 116) + ".pdf";
        }
        return name;
    }

    private void openPdf(Uri pdfUri) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(pdfUri, "application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException exception) {
            Log.e(TAG, "PDF saved but no PDF viewer is available", exception);
            showToast("PDF tersimpan di Unduhan/SIAKAD S2 MHKI. Pasang aplikasi pembaca PDF untuk membukanya.");
        }
    }

    private void showToast(String message) {
        mainHandler.post(() -> Toast.makeText(getApplicationContext(), message, Toast.LENGTH_LONG).show());
    }

    private final class PdfJavaScriptInterface {
        private final WebView webView;

        private PdfJavaScriptInterface(WebView webView) {
            this.webView = webView;
        }

        @JavascriptInterface
        public void savePdf(String dataUri, String fileName) {
            String currentUrl = webView.getUrl();
            if (currentUrl == null || !isTrustedAppPage(currentUrl)) {
                Log.w(TAG, "Rejected PDF request from an untrusted page");
                showToast("PDF hanya dapat disimpan dari aplikasi SIAKAD.");
                return;
            }
            MainActivity.this.savePdf(dataUri, fileName);
        }
    }

    private final class SIAKADWebViewClient extends BridgeWebViewClient {
        private SIAKADWebViewClient(com.getcapacitor.Bridge bridge) {
            super(bridge);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (isPdfDataUri(uri.toString())) {
                savePdf(uri.toString(), "SIAKAD_S2_MHKI.pdf");
                return true;
            }
            if (request.isForMainFrame()
                && (isExternalMeetingHost(uri.getHost()) || isPdfUrl(uri))) {
                openExternalUrl(uri.toString());
                return true;
            }
            return super.shouldOverrideUrlLoading(view, request);
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            Uri uri = Uri.parse(url);
            if (isPdfDataUri(url)) {
                savePdf(url, "SIAKAD_S2_MHKI.pdf");
                return true;
            }
            if (isExternalMeetingHost(uri.getHost()) || isPdfUrl(uri)) {
                openExternalUrl(url);
                return true;
            }
            return super.shouldOverrideUrlLoading(view, url);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (url.equals(view.getUrl())
                && "script.google.com".equalsIgnoreCase(Uri.parse(url).getHost())) {
                view.evaluateJavascript(
                    "(function(){"
                        + "if(!document.querySelector('meta[name=\"viewport\"]')){"
                        + "var viewport=document.createElement('meta');"
                        + "viewport.name='viewport';"
                        + "viewport.content='width=device-width, initial-scale=1.0, minimum-scale=0.5, maximum-scale=5.0, user-scalable=yes';"
                        + "(document.head||document.documentElement).appendChild(viewport);"
                        + "}"
                        + "if(!document.getElementById('siakad-native-viewport-style')){"
                        + "var style=document.createElement('style');"
                        + "style.id='siakad-native-viewport-style';"
                        + "style.textContent='html, body { margin: 0 !important; padding: 0 !important; width: 100% !important; height: 100% !important; min-height: 100dvh !important; overflow: hidden !important; background: #F0F4F3 !important; } "
                        + "#sandboxFrame, iframe { position: fixed !important; top: 0 !important; left: 0 !important; right: 0 !important; bottom: 0 !important; width: 100% !important; height: 100% !important; border: none !important; }';"
                        + "(document.head||document.documentElement).appendChild(style);"
                        + "}"
                        + "})();",
                    null
                );
            }
            if (isTrustedAppPage(url)) {
                view.evaluateJavascript(
                    "(function(){"
                        + "if(window.__siakadPdfHandlerInstalled)return;"
                        + "window.__siakadPdfHandlerInstalled=true;"
                        + "var originalOpen=window.open;"
                        + "window.open=function(url){"
                        + "if(typeof url==='string'&&/^data:application\\/pdf;base64,/i.test(url)){"
                        + "window.SIAKADAndroid.savePdf(url,'SIAKAD_S2_MHKI.pdf');return null;"
                        + "}return originalOpen.apply(this,arguments);};"
                        + "document.addEventListener('click',function(event){"
                        + "var link=event.target.closest&&event.target.closest('a[href^=\"data:application/pdf;base64,\"]');"
                        + "if(link){event.preventDefault();window.SIAKADAndroid.savePdf(link.href,link.download||'SIAKAD_S2_MHKI.pdf');}"
                        + "},true);"
                        + "})();",
                    null
                );
            }
        }
    }

    private final class SIAKADDownloadListener implements DownloadListener {
        @Override
        public void onDownloadStart(
            String url,
            String userAgent,
            String contentDisposition,
            String mimeType,
            long contentLength
        ) {
            if (isPdfDataUri(url)) {
                savePdf(url, "SIAKAD_S2_MHKI.pdf");
            } else {
                openExternalUrl(url);
            }
        }
    }
}
