package com.stickers.sonido;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Abre WhatsApp Web dentro de un WebView y le inyecta el script de stickers con sonido
 * (assets/script.js). Incluye barra de progreso, pantalla de "sin conexión" y un botón
 * para cambiar entre vista móvil y vista de escritorio.
 */
public class MainActivity extends Activity {
    private static final String HOME = "https://web.whatsapp.com/";
    // WhatsApp Web solo carga con un navegador de escritorio.
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Safari/537.36";
    private static final int REQ_FILE = 1001;
    private static final String PREFS = "cfg";
    private static final String PREF_VIEW = "vista_modo";

    private static final String ERROR_HTML =
            "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                    + "<body style='font-family:sans-serif;text-align:center;padding:48px 24px;color:#222'>"
                    + "<h2>Sin conexi\u00F3n</h2>"
                    + "<p>No se pudo cargar WhatsApp Web. Revisa tu internet.</p>"
                    + "<p><a href='" + HOME + "' style='display:inline-block;padding:14px 28px;"
                    + "background:#00a884;color:#fff;border-radius:28px;text-decoration:none;"
                    + "font-weight:bold'>Reintentar</a></p></body></html>";

    private WebView web;
    private ProgressBar progress;
    private TextView toggle;
    private int viewMode = 0; // 0 = móvil, 1 = medio, 2 = escritorio
    private ValueCallback<Uri[]> pendingChooser;
    private String script = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        script = readAsset("script.js");
        final SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        viewMode = prefs.getInt(PREF_VIEW, 0); // por defecto: vista móvil

        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        float d = getResources().getDisplayMetrics().density;

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(0xFF00A884));
        root.addView(progress, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (4 * d), Gravity.TOP));

        // Botón redondo para cambiar de vista (abajo a la izquierda)
        toggle = new TextView(this);
        toggle.setGravity(Gravity.CENTER);
        toggle.setTextSize(22);
        toggle.setTextColor(0xFFFFFFFF);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xCC00A884);
        toggle.setBackground(bg);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                (int) (48 * d), (int) (48 * d), Gravity.BOTTOM | Gravity.START);
        tp.leftMargin = (int) (12 * d);
        tp.bottomMargin = (int) (96 * d);
        root.addView(toggle, tp);
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUserAgentString(DESKTOP_UA);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        applyView();

        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                viewMode = (viewMode + 1) % 3;
                prefs.edit().putInt(PREF_VIEW, viewMode).apply();
                applyView();
                String[] names = {"Vista m\u00F3vil", "Vista media", "Vista de escritorio"};
                Toast.makeText(MainActivity.this, names[viewMode], Toast.LENGTH_SHORT).show();
                web.loadUrl(HOME);
            }
        });

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        WebView.setWebContentsDebuggingEnabled(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                String host = u.getHost() == null ? "" : u.getHost();
                if (host.endsWith("whatsapp.com") || host.endsWith("whatsapp.net")) {
                    return false; // se queda dentro de la app
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                // El script se protege solo contra doble ejecución (WAAS._started).
                if (url != null && url.startsWith(HOME)) {
                    forceViewportWidth(view);
                    if (!script.isEmpty()) view.evaluateJavascript(script, null);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    view.loadDataWithBaseURL(null, ERROR_HTML, "text/html", "utf-8", null);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (pendingChooser != null) pendingChooser.onReceiveValue(null);
                pendingChooser = callback;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    pendingChooser = null;
                    return false;
                }
                return true;
            }
        });

        web.loadUrl(HOME);
    }

    /**
     * Vista móvil: la página se maqueta al ancho real del teléfono.
     * Vista media y de escritorio: la página se maqueta a un ancho mayor (640 / 1000 px) y se
     * reduce para que quepa en la pantalla. El botón muestra el ícono de la vista actual.
     */
    private void applyView() {
        WebSettings s = web.getSettings();
        boolean fit = viewMode != 0;
        s.setUseWideViewPort(fit);
        s.setLoadWithOverviewMode(fit);
        String[] icons = {"\uD83D\uDCF1", "\uD83D\uDCBB", "\uD83D\uDDA5"}; // móvil, laptop, escritorio
        toggle.setText(icons[viewMode]);
    }

    private void forceViewportWidth(final WebView view) {
        if (viewMode == 0) return;
        final String w = viewMode == 1 ? "640" : "1000";
        final String js = "(function(){var m=document.querySelector('meta[name=viewport]');"
                + "if(!m){m=document.createElement('meta');m.name='viewport';"
                + "(document.head||document.documentElement).appendChild(m);}"
                + "m.setAttribute('content','width=" + w + "');})();";
        view.evaluateJavascript(js, null);
        view.postDelayed(new Runnable() {
            @Override
            public void run() {
                view.evaluateJavascript(js, null);
            }
        }, 1500);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE && pendingChooser != null) {
            pendingChooser.onReceiveValue(
                    WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            pendingChooser = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
