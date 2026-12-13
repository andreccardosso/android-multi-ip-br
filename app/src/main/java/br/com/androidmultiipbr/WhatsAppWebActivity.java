package br.com.androidmultiipbr;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Abre o WhatsApp Web e facilita o método oficial de vinculação por número. */
public class WhatsAppWebActivity extends Activity {
    private WebView webView;
    private static final String WHATSAPP_WEB = "https://web.whatsapp.com/";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(9, 9, 9));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setPadding(dp(6), dp(4), dp(6), dp(4));
        toolbar.setBackgroundColor(Color.rgb(20, 20, 20));

        Button back = button("VOLTAR", Color.rgb(45, 45, 45));
        back.setOnClickListener(v -> finish());
        toolbar.addView(back);

        Button refresh = button("ATUALIZAR", Color.rgb(70, 70, 70));
        refresh.setOnClickListener(v -> {
            webView.reload();
        });
        toolbar.addView(refresh);

        Button linkByPhone = button("VINCULAR POR NÚMERO", Color.rgb(237, 32, 40));
        linkByPhone.setOnClickListener(v -> {
            String script = "(function(){"
                    + "var els=Array.from(document.querySelectorAll('a,button,[role=button]'));"
                    + "var el=els.find(function(e){var t=(e.innerText||e.textContent||'').trim().toLowerCase();"
                    + "return t.indexOf('link with phone number')>=0 || t.indexOf('vincular com número de telefone')>=0 || t.indexOf('vincular com numero de telefone')>=0;});"
                    + "if(el){el.click();return 'Opção por número selecionada. Siga o código exibido pelo WhatsApp.';}"
                    + "return 'A opção por número não está disponível nesta tela. Confira se o WhatsApp Web oferece esse método.';"
                    + "})()";
            webView.evaluateJavascript(script, result -> {
                if (result != null) Toast.makeText(this, result.replace("\\\"", ""), Toast.LENGTH_LONG).show();
            });
        });
        toolbar.addView(linkByPhone);
        root.addView(toolbar);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(false);
        settings.setLoadsImagesAutomatically(true);
        // Permite navegar pelo WhatsApp Web em layout desktop no celular.
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUserAgentString(
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        webView.setBackgroundColor(Color.rgb(9, 9, 9));
        webView.setHorizontalScrollBarEnabled(true);
        webView.setVerticalScrollBarEnabled(true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            }

            @Override public void onPageFinished(WebView view, String url) {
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
