package br.com.androidmultiipbr;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Sessão oficial do WhatsApp Web para vincular este aparelho como dispositivo conectado. */
public class WhatsAppWebActivity extends Activity {
    private WebView webView;
    private TextView status;
    private static final String WHATSAPP_WEB = "https://web.whatsapp.com/";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(9, 9, 9));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setPadding(dp(8), dp(6), dp(8), dp(6));
        toolbar.setBackgroundColor(Color.rgb(20, 20, 20));

        Button back = button("VOLTAR", Color.rgb(45, 45, 45));
        back.setOnClickListener(v -> finish());
        toolbar.addView(back);

        Button refresh = button("ATUALIZAR", Color.rgb(237, 32, 40));
        refresh.setOnClickListener(v -> {
            status.setText("Carregando WhatsApp Web...");
            webView.reload();
        });
        toolbar.addView(refresh);
        root.addView(toolbar);

        TextView instructions = new TextView(this);
        instructions.setText(
                "VINCULAR COMO DISPOSITIVO CONECTADO\n" +
                "No WhatsApp Web, escolha "Vincular com número de telefone" se não puder escanear o QR. " +
                "No WhatsApp principal, abra Dispositivos conectados e confirme o código.");
        instructions.setTextColor(Color.WHITE);
        instructions.setTextSize(13);
        instructions.setPadding(dp(12), dp(10), dp(12), dp(10));
        instructions.setBackgroundColor(Color.rgb(29, 29, 29));
        root.addView(instructions);

        status = new TextView(this);
        status.setText("Abrindo sessão oficial do WhatsApp Web...");
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(12);
        status.setPadding(dp(12), dp(6), dp(12), dp(6));
        root.addView(status);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUserAgentString(
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        webView.setBackgroundColor(Color.rgb(9, 9, 9));
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                status.setText("Conectando ao WhatsApp Web...");
            }

            @Override public void onPageFinished(WebView view, String url) {
                status.setText("Página carregada. Faça a vinculação pelo QR Code ou pelo número de telefone.");
                CookieManager.getInstance().flush();
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !url.startsWith("https://") && !url.startsWith("http://");
            }
        });

        root.addView(webView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        if (state == null) webView.loadUrl(WHATSAPP_WEB);
        else webView.restoreState(state);
    }

    private Button button(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        return b;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        if (webView != null) webView.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
