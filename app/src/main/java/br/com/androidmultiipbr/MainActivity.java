package br.com.androidmultiipbr;

import android.app.Activity;
import android.os.Bundle;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;
import android.net.VpnService;
import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.View;
import org.json.JSONObject;
import java.net.Inet4Address;
import java.net.InetAddress;

public class MainActivity extends Activity {
    private static final int VPN_PERMISSION_REQUEST = 4101;
    private WebView webView;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(android.graphics.Color.BLACK);
        getWindow().setNavigationBarColor(android.graphics.Color.BLACK);

        connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        webView = new WebView(this);
        webView.setBackgroundColor(android.graphics.Color.BLACK);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(false);
        webView.addJavascriptInterface(new NetworkBridge(), "AndroidNetwork");
        webView.addJavascriptInterface(new VpnBridge(), "AndroidVpn");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                installNetworkPanel();
            }
        });
        webView.setWebChromeClient(new WebChromeClient());
        setContentView(webView);

        if (savedInstanceState == null) {
            webView.loadUrl("https://android-multi-ip-br.vercel.app/");
        } else {
            webView.restoreState(savedInstanceState);
        }
        registerNetworkMonitor();
    }

    private JSONObject getNetworkInfo() {
        JSONObject data = new JSONObject();
        try {
            Network active = connectivityManager.getActiveNetwork();
            NetworkCapabilities caps = active == null ? null :
                connectivityManager.getNetworkCapabilities(active);
            boolean connected = caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            boolean validated = caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            String type = "Sem conexão";
            if (caps != null) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) type = "Wi-Fi";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) type = "Dados móveis";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) type = "Ethernet";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) type = "VPN";
                else type = "Outra rede";
            }
            String localIp = "Indisponível";
            if (active != null) {
                LinkProperties links = connectivityManager.getLinkProperties(active);
                if (links != null) {
                    for (InetAddress address : links.getLinkAddresses().stream()
                            .map(link -> link.getAddress()).toArray(InetAddress[]::new)) {
                        if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                            localIp = address.getHostAddress();
                            break;
                        }
                    }
                }
            }
            data.put("connected", connected);
            data.put("validated", validated);
            data.put("type", type);
            data.put("localIp", localIp);
            data.put("status", validated ? "Internet funcionando" :
                (connected ? "Rede conectada; internet não confirmada" : "Sem internet"));
        } catch (Exception ignored) {}
        return data;
    }


    private class VpnBridge {
        @JavascriptInterface
        public void requestPermission() {
            runOnUiThread(() -> {
                Intent permissionIntent = VpnService.prepare(MainActivity.this);
                if (permissionIntent == null) notifyVpnPermission(true);
                else startActivityForResult(permissionIntent, VPN_PERMISSION_REQUEST);
            });
        }
    }

    private void notifyVpnPermission(boolean granted) {
        if (webView != null) {
            webView.evaluateJavascript(
                "window.onAndroidVpnPermissionResult && window.onAndroidVpnPermissionResult(" + granted + ");",
                null
            );
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_PERMISSION_REQUEST) notifyVpnPermission(resultCode == RESULT_OK);
    }

    private class NetworkBridge {
        @JavascriptInterface
        public String getStatus() {
            return getNetworkInfo().toString();
        }
    }

    private void installNetworkPanel() {
        String js = "(function(){if(document.getElementById('native-network-status'))return;" +
            "var p=document.createElement('section');p.id='native-network-status';" +
            "p.style.cssText='margin:14px;padding:14px;border:1px solid #e02028;border-radius:12px;background:#171717;color:#fff;font:14px Arial,sans-serif;';" +
            "p.innerHTML='<div style=\"color:#e02028;font-weight:bold;margin-bottom:8px\">DIAGNÓSTICO NATIVO DE REDE</div>'+" +
            "'<div id=\"nns-type\">Rede: verificando...</div>'+" +
            "'<div id=\"nns-status\" style=\"margin-top:6px\">Internet: verificando...</div>'+" +
            "'<div id=\"nns-ip\" style=\"margin-top:6px;color:#aaa\">IP local: —</div>'+" +
            "'<button id=\"nns-vpn-btn\" style=\"margin-top:12px;padding:10px 14px;border:0;border-radius:8px;background:#e02028;color:white;font-weight:bold\">PREPARAR VPN</button>'+" +
            "'<div id=\"nns-vpn-status\" style=\"margin-top:8px;color:#aaa\">VPN: aguardando autorização</div>';" +
            "window.onAndroidVpnPermissionResult=function(ok){var s=document.getElementById('nns-vpn-status');if(s){s.textContent=ok?'VPN: autorização do Android concedida':'VPN: autorização não concedida';s.style.color=ok?'#38c879':'#ff5b5b';}};" +
            "var target=document.querySelector('main')||document.body;target.insertBefore(p,target.firstChild);" +
            "document.getElementById('nns-vpn-btn').onclick=function(){AndroidVpn.requestPermission();document.getElementById('nns-vpn-status').textContent='VPN: aguardando confirmação do Android';};" +
            "function refresh(){try{var n=JSON.parse(AndroidNetwork.getStatus());" +
            "document.getElementById('nns-type').textContent='Rede: '+n.type;" +
            "document.getElementById('nns-status').textContent='Internet: '+n.status;" +
            "document.getElementById('nns-status').style.color=n.validated?'#38c879':'#ff5b5b';" +
            "document.getElementById('nns-ip').textContent='IP local: '+n.localIp;" +
            "}catch(e){}}refresh();setInterval(refresh,3000);})();";
        webView.evaluateJavascript(js, null);
    }

    private void registerNetworkMonitor() {
        try {
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    runOnUiThread(() -> { if (webView != null) installNetworkPanel(); });
                }
                @Override public void onLost(Network network) {
                    runOnUiThread(() -> { if (webView != null) installNetworkPanel(); });
                }
                @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    runOnUiThread(() -> { if (webView != null) installNetworkPanel(); });
                }
            };
            connectivityManager.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception ignored) {}
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        if (webView != null) webView.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override protected void onDestroy() {
        if (networkCallback != null) {
            try { connectivityManager.unregisterNetworkCallback(networkCallback); }
            catch (Exception ignored) {}
        }
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}