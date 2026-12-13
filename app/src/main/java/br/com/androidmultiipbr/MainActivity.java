package br.com.androidmultiipbr;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;
import android.net.VpnService;
import android.content.Intent;
import android.net.Uri;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.webkit.JavascriptInterface;
import android.text.InputType;
import android.widget.EditText;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URL;
import java.net.HttpURLConnection;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    private static final int VPN_PERMISSION_REQUEST = 4101;
    private static final int VPN_FILE_REQUEST = 4102;
    private WebView webView;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingIpRefresh;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService vpnExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean publicIpLookupRunning = new AtomicBoolean(false);
    private final AtomicBoolean vpnRecoveryRunning = new AtomicBoolean(false);
    private Runnable pendingVpnRecovery;
    private volatile boolean autoReconnectEnabled = false;
    private String wireGuardConfig = "";
    private boolean pendingVpnConnect = false;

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
        webView.addJavascriptInterface(new SpacesBridge(), "AndroidSpaces");
        webView.setWebViewClient(new WebViewClient() {
            // As pontes nativas só podem ficar expostas à página que vem dentro do APK.
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !url.startsWith("file:///android_asset/");
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                installNetworkPanel();
            }
        });
        webView.setWebChromeClient(new WebChromeClient());
        setContentView(webView);

        if (savedInstanceState == null) webView.loadUrl("file:///android_asset/index.html");
        else webView.restoreState(savedInstanceState);
        registerNetworkMonitor();
    }

    private JSONObject getNetworkInfo() {
        JSONObject data = new JSONObject();
        try {
            Network active = connectivityManager.getActiveNetwork();
            NetworkCapabilities caps = active == null ? null : connectivityManager.getNetworkCapabilities(active);
            boolean connected = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            boolean validated = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            boolean vpn = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
            // O Android apresenta a VPN como rede padrão; consulte também as demais
            // redes para identificar o transporte físico que continua por baixo do túnel.
            boolean wifi = false;
            boolean mobile = false;
            Network[] networks = connectivityManager.getAllNetworks();
            for (Network network : networks) {
                NetworkCapabilities networkCaps = connectivityManager.getNetworkCapabilities(network);
                if (networkCaps == null || !networkCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                if (networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                if (networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifi = true;
                if (networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) mobile = true;
            }
            boolean metered = connectivityManager.isActiveNetworkMetered();
            String type = vpn ? (wifi && mobile ? "VPN (Wi-Fi + dados móveis)" :
                wifi ? "VPN sobre Wi-Fi" : mobile ? "VPN sobre dados móveis" : "VPN") :
                wifi ? "Wi-Fi" : mobile ? "Dados móveis" : connected ? "Outra rede" : "Sem conexão";
            String localIp = "Indisponível";
            String localIpv6 = "Indisponível";
            if (active != null) {
                LinkProperties links = connectivityManager.getLinkProperties(active);
                if (links != null) {
                    for (android.net.LinkAddress link : links.getLinkAddresses()) {
                        InetAddress address = link.getAddress();
                        if (address.isLoopbackAddress() || address.isLinkLocalAddress()) continue;
                        if (address instanceof Inet4Address && "Indisponível".equals(localIp)) localIp = address.getHostAddress();
                        else if (!(address instanceof Inet4Address) && "Indisponível".equals(localIpv6)) localIpv6 = address.getHostAddress();
                    }
                }
            }
            data.put("connected", connected);
            data.put("validated", validated);
            data.put("wifi", wifi);
            data.put("mobile", mobile);
            data.put("vpn", vpn);
            data.put("metered", metered);
            data.put("type", type);
            data.put("localIp", localIp);
            data.put("vpnLocalIp", vpn ? localIp : "Indisponível");
            data.put("localIpv6", localIpv6);
            data.put("status", validated ? "Internet funcionando" :
                (connected ? "Rede conectada; internet não confirmada" : "Sem internet"));
        } catch (Exception ignored) {}
        return data;
    }

    private class NetworkBridge {
        @JavascriptInterface public String getStatus() { return getNetworkInfo().toString(); }

        @JavascriptInterface public void refreshPublicIp() {
            // Evita acumular consultas quando o usuário toca várias vezes ou a rede oscila.
            if (!publicIpLookupRunning.compareAndSet(false, true)) return;
            try {
                networkExecutor.execute(() -> {
                    try {
                        boolean vpnBefore = getNetworkInfo().optBoolean("vpn", false);
                        String ip = lookupPublicIp();
                        // Se a VPN ligou ou caiu durante a consulta, o resultado é da rede antiga.
                        if (vpnBefore != getNetworkInfo().optBoolean("vpn", false)) ip = lookupPublicIp();
                        final String result = ip == null ? "" : ip;
                        runOnUiThread(() -> {
                            if (webView != null) {
                                String safe = JSONObject.quote(result);
                                webView.evaluateJavascript("window.onAndroidPublicIp && window.onAndroidPublicIp(" + safe + ");", null);
                            }
                        });
                    } finally {
                        publicIpLookupRunning.set(false);
                    }
                });
            } catch (RuntimeException rejected) {
                publicIpLookupRunning.set(false);
            }
        }
    }

    private String lookupPublicIp() {
        String ip = queryPublicIp("https://api.ipify.org");
        return ip != null ? ip : queryPublicIp("https://checkip.amazonaws.com/");
    }

    private String queryPublicIp(String endpoint) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "text/plain");
            int code = connection.getResponseCode();
            if (code != 200) return null;
            BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            String value = reader.readLine();
            reader.close();
            if (value == null) return null;
            value = value.trim();
            if (value.length() < 7 || value.length() > 45 || !value.matches("[0-9a-fA-F:.]+")) return null;
            return value;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private class VpnBridge {
        @JavascriptInterface public void openConfigDialog() { runOnUiThread(() -> openVpnFilePicker()); }
        @JavascriptInterface public void importFile() { runOnUiThread(() -> openVpnFilePicker()); }
        @JavascriptInterface public void connect() { runOnUiThread(() -> connectSelectedWireGuard()); }
        @JavascriptInterface public void disconnect() { runOnUiThread(() -> disconnectWireGuard()); }
        @JavascriptInterface public void openLockdownSettings() { runOnUiThread(() -> openVpnLockdownSettings()); }
        @JavascriptInterface public void selectProfile(String id) {
            VpnProfileStore.select(getApplicationContext(), id);
            runOnUiThread(() -> refreshVpnUi());
        }
        @JavascriptInterface public void deleteProfile(String id) {
            runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                .setTitle("Excluir configuração")
                .setMessage("Deseja remover este perfil VPN salvo?")
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("EXCLUIR", (d, w) -> { VpnProfileStore.delete(getApplicationContext(), id); refreshVpnUi(); }).show());
        }
        @JavascriptInterface public String getProfiles() { return VpnProfileStore.list(getApplicationContext()).toString(); }
        @JavascriptInterface public String getStatus() {
            JSONObject out = new JSONObject();
            try {
                out.put("wireguard", VpnManager.getState(getApplicationContext()));
                out.put("vpnTransport", getNetworkInfo().optBoolean("vpn", false));
                out.put("connected", VpnManager.isConnected(getApplicationContext()));
                out.put("selected", !VpnProfileStore.selectedConfig(getApplicationContext()).isEmpty());
            } catch (Exception e) { try { out.put("error", e.getMessage()); } catch (Exception ignored) {} }
            return out.toString();
        }
    }

    private void openVpnFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "application/octet-stream"});
        startActivityForResult(intent, VPN_FILE_REQUEST);
    }

    private void importVpnFile(Uri uri) {
        try {
            StringBuilder content = new StringBuilder();
            try (java.io.InputStream in = getContentResolver().openInputStream(uri);
                 java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) content.append(line).append("\n");
            }
            String config = content.toString().trim();
            VpnManager.validateConfig(config);
            String name = "WireGuard";
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) name = cursor.getString(index);
                }
            }
            if (name.toLowerCase().endsWith(".conf")) name = name.substring(0, name.length() - 5);
            VpnProfileStore.save(getApplicationContext(), name, config);
            wireGuardConfig = config;
            notifyVpnState("READY", "Configuração importada e protegida no aparelho.");
            refreshVpnUi();
        } catch (Exception e) {
            notifyVpnState("ERROR", "Não foi possível importar: " + (e.getMessage() == null ? "arquivo inválido" : e.getMessage()));
        }
    }

    private void refreshVpnUi() {
        if (webView == null) return;
        String profiles = VpnProfileStore.list(getApplicationContext()).toString();
        String status = new VpnBridge().getStatus();
        webView.evaluateJavascript("window.onAndroidVpnProfiles && window.onAndroidVpnProfiles(" + JSONObject.quote(profiles) +
            ");window.onAndroidVpnStatus && window.onAndroidVpnStatus(" + JSONObject.quote(status) + ");", null);
    }

    private void connectSelectedWireGuard() {
        try { wireGuardConfig = VpnProfileStore.selectedConfig(getApplicationContext()); }
        catch (Exception e) { wireGuardConfig = ""; }
        connectWireGuard();
    }

    private void showWireGuardConfigDialog() {
        EditText input = new EditText(this);
        input.setText(wireGuardConfig);
        input.setHint("[Interface]\\nPrivateKey = ...\\nAddress = ...\\nDNS = ...\\n\\n[Peer]\\nPublicKey = ...\\nAllowedIPs = 0.0.0.0/0\\nEndpoint = host:51820");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        input.setMinLines(9);
        input.setPadding(28, 20, 28, 20);
        new AlertDialog.Builder(this)
            .setTitle("Configuração WireGuard")
            .setMessage("Cole a configuração .conf fornecida pelo seu servidor ou provedor VPN. A chave privada ficará somente na memória desta sessão.")
            .setView(input)
            .setNegativeButton("CANCELAR", null)
            .setPositiveButton("SALVAR", (dialog, which) -> {
                String config = input.getText().toString().trim();
                if (!config.contains("[Interface]") || !config.contains("[Peer]")) {
                    notifyVpnState("ERROR", "Configuração incompleta: precisa conter [Interface] e [Peer].");
                    return;
                }
                wireGuardConfig = config;
                notifyVpnState("READY", "Configuração WireGuard carregada. Toque em CONECTAR VPN.");
            })
            .show();
    }

    /** Abre as configurações do Android para ativar VPN sempre ativa e bloqueio sem VPN. */
    private void openVpnLockdownSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));
        } catch (Exception e) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
            catch (Exception ignored) { notifyVpnState("ERROR", "Não foi possível abrir as configurações de VPN do Android."); }
        }
    }

    private void connectWireGuard() {
        if (wireGuardConfig.isEmpty()) {
            notifyVpnState("ERROR", "Primeiro importe uma configuração WireGuard.");
            return;
        }
        Intent prepare = VpnService.prepare(this);
        if (prepare != null) {
            pendingVpnConnect = true;
            startActivityForResult(prepare, VPN_PERMISSION_REQUEST);
            notifyVpnState("WAITING_PERMISSION", "Aguardando autorização do Android.");
        } else {
            performWireGuardConnect();
        }
    }

    private void performWireGuardConnect() {
        pendingVpnConnect = false;
        autoReconnectEnabled = true;
        notifyVpnState("CONNECTING", "Iniciando túnel WireGuard...");
        vpnExecutor.execute(() -> {
            try {
                String state = VpnManager.connect(getApplicationContext(), wireGuardConfig);
                runOnUiThread(() -> { notifyVpnState("CONNECTED", "Túnel WireGuard ativo: " + state); refreshVpnUi(); if (webView != null) webView.evaluateJavascript("AndroidNetwork.refreshPublicIp();", null); });
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Falha ao iniciar o túnel." : e.getMessage();
                runOnUiThread(() -> notifyVpnState("ERROR", message));
            }
        });
    }

    private void disconnectWireGuard() {
        autoReconnectEnabled = false;
        if (pendingVpnRecovery != null) mainHandler.removeCallbacks(pendingVpnRecovery);
        pendingVpnRecovery = null;
        notifyVpnState("DISCONNECTING", "Desconectando VPN...");
        vpnExecutor.execute(() -> {
            try {
                String state = VpnManager.disconnect(getApplicationContext());
                runOnUiThread(() -> { notifyVpnState("DISCONNECTED", "VPN desconectada: " + state); refreshVpnUi(); if (webView != null) webView.evaluateJavascript("AndroidNetwork.refreshPublicIp();", null); });
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Falha ao desconectar." : e.getMessage();
                runOnUiThread(() -> notifyVpnState("ERROR", message));
            }
        });
    }

    private void notifyVpnState(String state, String message) {
        if (webView != null) {
            String js = "window.onAndroidVpnState && window.onAndroidVpnState(" +
                JSONObject.quote(state) + "," + JSONObject.quote(message) + ");";
            webView.evaluateJavascript(js, null);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_FILE_REQUEST) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) importVpnFile(data.getData());
            return;
        }
        if (requestCode == VPN_PERMISSION_REQUEST) {
            if (resultCode == RESULT_OK && pendingVpnConnect) performWireGuardConnect();
            else { pendingVpnConnect = false; notifyVpnState("ERROR", "A autorização VPN não foi concedida."); }
            refreshVpnUi();
        }
    }

    private void installNetworkPanel() {
        String js = "(function(){if(document.getElementById('native-network-status'))return;" +
            "var p=document.createElement('section');p.id='native-network-status';" +
            "p.style.cssText='margin:14px;padding:14px;border:1px solid #e02028;border-radius:12px;background:#171717;color:#fff;font:14px Arial,sans-serif;';" +
            "p.innerHTML=`<div style='color:#e02028;font-weight:bold;margin-bottom:8px'>DIAGNÓSTICO NATIVO DE REDE</div>" +
            "<div id='nns-vpn-indicator' style='margin:0 0 12px;padding:12px;border:1px solid #555;border-radius:10px;background:#222;color:#fff;font-size:15px;font-weight:bold'>VPN: VERIFICANDO ESTADO...</div><div id='nns-type'>Rede: verificando...</div>" +
            "<div id='nns-status' style='margin-top:6px'>Internet: verificando...</div>" +
            "<div id='nns-ip' style='margin-top:6px;color:#aaa'>IP local: —</div>" +
            "<div id='nns-ip6' style='margin-top:5px;color:#aaa'>IPv6 local: —</div>" +
            "<div id='nns-vpn-ip' style='margin-top:5px;color:#aaa'>IP interno do túnel: aguardando...</div>" +
            "<div id='nns-public' style='margin-top:5px;color:#aaa'>IP público: ainda não consultado</div>" +
            "<div id='nns-links' style='margin-top:7px;color:#aaa;font-size:12px'>Wi-Fi: — | Dados móveis: — | VPN: —</div>" +
            "<button id='nns-ip-btn' style='margin-top:12px;margin-right:7px;padding:10px 12px;border:0;border-radius:8px;background:#333;color:white;font-weight:bold'>ATUALIZAR IP</button>" +
            "<div style='display:flex;flex-wrap:wrap;gap:7px;margin-top:12px'>" +
            "<button id='nns-vpn-config' style='padding:10px 12px;border:0;border-radius:8px;background:#333;color:white;font-weight:bold'>IMPORTAR CONFIG.</button>" +
            "<button id='nns-vpn-connect' style='padding:10px 12px;border:0;border-radius:8px;background:#e02028;color:white;font-weight:bold'>CONECTAR VPN</button>" +
            "<button id='nns-vpn-disconnect' style='padding:10px 12px;border:0;border-radius:8px;background:#555;color:white;font-weight:bold'>DESCONECTAR</button></div>" +
            "<div id='nns-vpn-status' style='margin-top:8px;color:#aaa'>VPN: aguardando autorização</div>" +
            "<div style='margin-top:12px;padding:10px;border:1px solid #7a4b20;border-radius:9px;background:#21190f;color:#f0c58b;font-size:12px'>PROTEÇÃO ANTI-VAZAMENTO: depois de conectar, ative no Android <b>VPN sempre ativa</b> e <b>Bloquear conexões sem VPN</b>. Sem esse bloqueio do sistema, uma queda do túnel pode expor a conexão normal.</div>" +
            "<button id='nns-vpn-lockdown' style='margin-top:9px;padding:11px 13px;border:0;border-radius:8px;background:#ed2028;color:white;font-weight:bold'>CONFIGURAR BLOQUEIO NO ANDROID</button>`;
            "window.onAndroidVpnState=function(state,message){var s=document.getElementById('nns-vpn-status');if(s){s.textContent='VPN: '+message;s.style.color=(state==='CONNECTED'||state==='READY')?'#38c879':(state==='ERROR'?'#ff5b5b':'#aaa');}};" +
            "window.onAndroidPublicIp=function(ip){window.lastPublicIp=ip||'';var e=document.getElementById('nns-public');if(e){e.textContent=ip?'IP público: '+ip:'IP público: falha na consulta';e.style.color=ip?'#38c879':'#ff5b5b';}if(window.refreshVpnIndicator)window.refreshVpnIndicator();};" +
            "window.lastVpnMonitorState=null;window.refreshVpnIndicator=function(){try{var x=JSON.parse(AndroidVpn.getStatus());var el=document.getElementById('nns-vpn-indicator');if(!el)return;var active=x.wireguard==='UP'&&x.vpnTransport;var changed=window.lastVpnMonitorState!==null&&window.lastVpnMonitorState!==active;if(changed){window.lastPublicIp=null;}var ip=document.getElementById('nns-vpn-ip');if(ip)ip.textContent='IP público de saída da VPN: '+(!active?'não conectada':window.lastPublicIp==null?'consultando...':window.lastPublicIp||'consulta falhou');el.textContent=active?'● VPN LIGADA':'● VPN DESLIGADA';el.style.color=active?'#38c879':'#ff7777';el.style.borderColor=active?'#38c879':'#773333';if(changed){var status=document.getElementById('nns-vpn-status');if(status){status.textContent=active?'VPN reconectada. Atualizando IP público...':'ALERTA: a VPN caiu ou foi desconectada!';status.style.color=active?'#38c879':'#ff5b5b';}AndroidNetwork.refreshPublicIp();}window.lastVpnMonitorState=active;}catch(e){var el=document.getElementById('nns-vpn-indicator');if(el){el.textContent='VPN: ESTADO INDISPONÍVEL';el.style.color='#ff7777';}}};var target=document.querySelector('main')||document.body;target.insertBefore(p,target.firstChild);" +
            "document.getElementById('nns-vpn-config').onclick=function(){AndroidVpn.openConfigDialog();};" +
            "document.getElementById('nns-vpn-connect').onclick=function(){AndroidVpn.connect();};" +
            "document.getElementById('nns-vpn-disconnect').onclick=function(){AndroidVpn.disconnect();};" +
            "document.getElementById('nns-vpn-lockdown').onclick=function(){AndroidVpn.openLockdownSettings();};" +
            "document.getElementById('nns-ip-btn').onclick=function(){document.getElementById('nns-public').textContent='IP público: consultando...';AndroidNetwork.refreshPublicIp();};" +
            "window.refreshAndroidNetwork=function(){try{var n=JSON.parse(AndroidNetwork.getStatus());" +
            "document.getElementById('nns-type').textContent='Rede ativa: '+n.type;" +
            "document.getElementById('nns-status').textContent='Internet: '+n.status;" +
            "document.getElementById('nns-status').style.color=n.validated?'#38c879':'#ff5b5b';" +
            "document.getElementById('nns-ip').textContent='IP local: '+n.localIp;" +
            "document.getElementById('nns-ip6').textContent='IPv6 local: '+n.localIpv6;" +
            "document.getElementById('nns-links').textContent='Wi-Fi: '+(n.wifi?'ATIVO':'não')+' | Dados móveis: '+(n.mobile?'ATIVO':'não')+' | VPN: '+(n.vpn?'ATIVA':'não')+' | Rede tarifada: '+(n.metered?'sim':'não');" +
            "}catch(e){}};window.refreshAndroidNetwork();AndroidNetwork.refreshPublicIp();" +
            "window.refreshVpnIndicator();window.nnsTimer=setInterval(function(){window.refreshAndroidNetwork();window.refreshVpnIndicator();},3000);window.nnsIpTimer=setInterval(function(){AndroidNetwork.refreshPublicIp();},60000);})();";
        webView.evaluateJavascript(js, null);
        installVpnManagerUi();
        installSpacesButton();
    }

    private class SpacesBridge {
        @JavascriptInterface public void open() {
            runOnUiThread(() -> startActivity(new Intent(MainActivity.this, SpacesActivity.class)));
        }
    }

    private void installSpacesButton() {
        String js = "(function(){if(document.getElementById('native-spaces'))return;" +
            "var b=document.createElement('button');b.id='native-spaces';b.textContent='ABRIR ESPAÇOS VIRTUAIS';" +
            "b.style.cssText='width:100%;padding:16px;border:0;border-radius:12px;background:#ed2028;color:#fff;font-weight:900;font-size:14px';" +
            "b.onclick=function(){AndroidSpaces.open();};var t=document.querySelector('main')||document.body;t.insertBefore(b,t.firstChild);})();";
        webView.evaluateJavascript(js, null);
    }

    private void installVpnManagerUi() {
        String js = "(function(){if(document.getElementById('native-vpn-manager'))return;" +
            "var p=document.createElement('div');p.id='native-vpn-manager';p.style.cssText='display:none;position:fixed;inset:0;z-index:99999;overflow:auto;background:#090909;color:#f5f5f5;padding:24px 16px;font:15px system-ui';" +
            "p.innerHTML='<div style=\"display:flex;justify-content:space-between;align-items:center\"><b style=\"font-size:20px\">GERENCIADOR VPN</b><button id=\"vpn-close\" style=\"background:#222;color:white;border:1px solid #444;border-radius:8px;padding:9px\">VOLTAR</button></div><div id=\"vpn-live\" style=\"margin-top:18px;padding:16px;border:1px solid #383838;border-radius:13px;background:#151515\">Verificando WireGuard...</div><div style=\"display:flex;gap:8px;flex-wrap:wrap;margin:14px 0\"><button id=\"vpn-import\" style=\"background:#ed2028;color:white;border:0;border-radius:9px;padding:12px;font-weight:bold\">IMPORTAR .CONF</button><button id=\"vpn-connect\" style=\"background:#ed2028;color:white;border:0;border-radius:9px;padding:12px;font-weight:bold\">CONECTAR</button><button id=\"vpn-disconnect\" style=\"background:#292929;color:white;border:1px solid #444;border-radius:9px;padding:12px;font-weight:bold\">DESCONECTAR</button></div><b>CONFIGURAÇÕES SALVAS</b><div id=\"vpn-profiles\" style=\"margin-top:10px\"></div><p style=\"color:#999;font-size:12px;margin-top:20px\">Arquivos .conf criptografados no armazenamento privado do aplicativo com Android Keystore.</p>';document.body.appendChild(p);" +
            "var show=function(){p.style.display='block';window.refreshVpnManager();};document.getElementById('vpn-close').onclick=function(){p.style.display='none';};" +
            "document.getElementById('vpn-import').onclick=function(){AndroidVpn.importFile();};document.getElementById('vpn-connect').onclick=function(){AndroidVpn.connect();};document.getElementById('vpn-disconnect').onclick=function(){AndroidVpn.disconnect();};" +
            "document.addEventListener('click',function(e){var nav=e.target.closest('nav,[role=navigation]');if(!nav)return;var item=e.target.closest('button,a,[role=button],div')||e.target;var label=(item.textContent||'').trim().toUpperCase();if(label==='VPN'||label.indexOf('VPN')===0){e.preventDefault();e.stopImmediatePropagation();show();}},true);" +
            "window.onAndroidVpnProfiles=function(raw){var a=[];try{a=JSON.parse(raw);}catch(e){}var box=document.getElementById('vpn-profiles');if(!box)return;box.innerHTML='';if(!a.length){box.textContent='Nenhuma configuração importada.';box.style.color='#999';return;}a.forEach(function(x){var row=document.createElement('div');row.style.cssText='display:flex;gap:8px;align-items:center;padding:12px;margin:7px 0;background:#171717;border:1px solid '+(x.selected?'#ed2028':'#333')+';border-radius:10px';var b=document.createElement('button');b.textContent=(x.selected?'●  ':'○  ')+x.name;b.style.cssText='flex:1;text-align:left;background:transparent;color:white;border:0;padding:6px';b.onclick=function(){AndroidVpn.selectProfile(x.id);};var d=document.createElement('button');d.textContent='EXCLUIR';d.style.cssText='background:#292929;color:#ff7777;border:1px solid #444;border-radius:7px;padding:8px';d.onclick=function(){AndroidVpn.deleteProfile(x.id);};row.append(b,d);box.appendChild(row);});};" +
            "window.onAndroidVpnStatus=function(raw){var x={};try{x=JSON.parse(raw);}catch(e){}var el=document.getElementById('vpn-live');if(!el)return;var active=x.wireguard==='UP'&&x.vpnTransport;el.innerHTML='<b style=\"color:'+(active?'#38c879':'#ff6969')+'\">'+(active?'● VPN ATIVA':'● VPN DESCONECTADA')+'</b><div style=\"margin-top:8px;color:#bbb\">WireGuard: '+(x.wireguard||'indisponível')+'</div><div style=\"color:#bbb\">Túnel reconhecido pelo Android: '+(x.vpnTransport?'SIM':'NÃO')+'</div>';};" +
            "window.refreshVpnManager=function(){window.onAndroidVpnProfiles(AndroidVpn.getProfiles());window.onAndroidVpnStatus(AndroidVpn.getStatus());};" +
            "window.onAndroidVpnState=function(st,msg){var el=document.getElementById('vpn-live');if(el)el.textContent=msg;window.refreshVpnManager();if(st==='CONNECTED'||st==='DISCONNECTED')AndroidNetwork.refreshPublicIp();};" +
            "window.refreshVpnManager();})();";
        webView.evaluateJavascript(js, null);
    }

    private void schedulePublicIpRefresh() {
        if (pendingIpRefresh != null) mainHandler.removeCallbacks(pendingIpRefresh);
        pendingIpRefresh = () -> {
            pendingIpRefresh = null;
            if (webView != null) {
                webView.evaluateJavascript(
                    "window.AndroidNetwork && AndroidNetwork.refreshPublicIp();", null);
            }
        };
        // Agrupa vários eventos de rede próximos em uma única consulta de IP.
        mainHandler.postDelayed(pendingIpRefresh, 1800);
    }

    private void notifyNetworkChanged(boolean refreshPublicIp) {
        if (webView != null) {
            webView.evaluateJavascript(
                "window.refreshAndroidNetwork && window.refreshAndroidNetwork();", null);
            if (refreshPublicIp) schedulePublicIpRefresh();
        }
    }

    // Só tenta recuperar o túnel quando há internet física validada.
    // A intenção de reconectar é ativada pelo usuário ao tocar em CONECTAR
    // e desativada imediatamente quando ele escolhe DESCONECTAR.
    private boolean hasValidatedPhysicalNetwork() {
        try {
            for (Network network : connectivityManager.getAllNetworks()) {
                NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(network);
                if (caps == null) continue;
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) continue;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void scheduleVpnRecovery() {
        if (!autoReconnectEnabled || isFinishing() || isDestroyed()) return;
        if (pendingVpnRecovery != null) mainHandler.removeCallbacks(pendingVpnRecovery);
        pendingVpnRecovery = () -> {
            pendingVpnRecovery = null;
            if (!autoReconnectEnabled || !hasValidatedPhysicalNetwork() ||
                VpnManager.isConnected(getApplicationContext())) return;
            if (!vpnRecoveryRunning.compareAndSet(false, true)) return;
            vpnExecutor.execute(() -> {
                try {
                    if (!autoReconnectEnabled || !hasValidatedPhysicalNetwork() ||
                        VpnManager.isConnected(getApplicationContext())) return;
                    String config = VpnProfileStore.selectedConfig(getApplicationContext());
                    if (config.isEmpty()) {
                        autoReconnectEnabled = false;
                        runOnUiThread(() -> notifyVpnState("ERROR", "Reconexão automática pausada: nenhum perfil selecionado."));
                        return;
                    }
                    String state = VpnManager.connect(getApplicationContext(), config);
                    runOnUiThread(() -> {
                        if (autoReconnectEnabled) {
                            notifyVpnState("CONNECTED", "VPN recuperada automaticamente: " + state);
                            refreshVpnUi();
                            if (webView != null) webView.evaluateJavascript("AndroidNetwork.refreshPublicIp();", null);
                        }
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> notifyVpnState("WAITING_NETWORK", "Aguardando rede estável para recuperar a VPN."));
                } finally {
                    vpnRecoveryRunning.set(false);
                }
            });
        };
        // Aguarda o Android estabilizar a rede antes de reabrir o túnel.
        mainHandler.postDelayed(pendingVpnRecovery, 2200);
    }

    private void registerNetworkMonitor() {
        try {
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    runOnUiThread(() -> { notifyNetworkChanged(true); scheduleVpnRecovery(); });
                }
                @Override public void onLost(Network network) {
                    runOnUiThread(() -> notifyNetworkChanged(true));
                }
                @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    runOnUiThread(() -> { notifyNetworkChanged(true); scheduleVpnRecovery(); });
                }
                @Override public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
                    runOnUiThread(() -> notifyNetworkChanged(false));
                }
            };
            // Observa redes físicas e VPN, não apenas a rede padrão do aparelho.
            android.net.NetworkRequest request = new android.net.NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
            connectivityManager.registerNetworkCallback(request, networkCallback);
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
        if (pendingIpRefresh != null) mainHandler.removeCallbacks(pendingIpRefresh);
        if (pendingVpnRecovery != null) mainHandler.removeCallbacks(pendingVpnRecovery);
        pendingVpnRecovery = null;
        autoReconnectEnabled = false;
        pendingIpRefresh = null;
        if (networkCallback != null) {
            try { connectivityManager.unregisterNetworkCallback(networkCallback); } catch (Exception ignored) {}
        }
        if (webView != null) webView.destroy();
        networkExecutor.shutdownNow();
        vpnExecutor.shutdownNow();
        super.onDestroy();
    }
}