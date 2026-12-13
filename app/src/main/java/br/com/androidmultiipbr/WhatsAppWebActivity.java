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
import android.widget.TextView;

/** Abre o WhatsApp Web e facilita o método oficial de vinculação por número. */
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
        toolbar.setPadding(dp(6), dp(4), dp(6), dp(4));
        toolbar.setBackgroundColor(Color.rgb(20, 20, 20));

        Button back = button("VOLTAR", Color.rgb(45, 45, 45));
        back.setOnClickListener(v -> finish());
        toolbar.addView(back);

        Button refresh = button("ATUALIZAR", Color.rgb(70, 70, 70));
        refresh.setOnClickListener(v -> {
            status.setText("Atualizando WhatsApp Web...");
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
                if (result != null) status.setText(result.replace("\\\"", ""));
            });
        });
        toolbar.addView(linkByPhone);
        root.addView(toolbar);

        TextView instructions = new TextView(this);
        instructions.setText(
                "VINCULAÇÃO SEM QR CODE\\n" +
                "1. Toque em VINCULAR POR NÚMERO quando a tela de entrada aparecer.\\n" +
                "2. O WhatsApp Web mostrará um código.\\n" +
                "3. No WhatsApp principal: Dispositivos conectados > Conectar dispositivo > Vincular com número de telefone.\\n" +
                "4. Digite o código mostrado nesta tela.\\n" +
                "A opção depende de estar disponível oficialmente no WhatsApp Web.");
        instructions.setTextColor(Color.WHITE);
        instructions.setTextSize(13);
        instructions.setPadding(dp(12), dp(10), dp(12), dp(10));
        instructions.setBackgroundColor(Color.rgb(29, 29, 29));
        root.addView(instructions);

        status = new TextView(this);
        status.setText("Abrindo WhatsApp Web...");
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
                status.setText("WhatsApp Web carregado. Procure a opção de vincular com número de telefone.");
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
