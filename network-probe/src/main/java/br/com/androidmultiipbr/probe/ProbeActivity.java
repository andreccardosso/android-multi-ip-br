package br.com.androidmultiipbr.probe;

import android.app.Activity;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ProbeActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextView result;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 32, 28, 28);
        root.setBackgroundColor(0xff101010);

        TextView title = new TextView(this);
        title.setText("ANDROID MULTI IP BR\nDIAGNÓSTICO DO ESPAÇO VIRTUAL");
        title.setTextColor(0xffe02028);
        title.setTextSize(20);
        title.setPadding(0, 0, 0, 22);
        root.addView(title);

        result = new TextView(this);
        result.setTextColor(0xffffffff);
        result.setTextSize(16);
        result.setText("Preparando teste...");
        root.addView(result, new LinearLayout.LayoutParams(-1, 0, 1));

        Button refresh = new Button(this);
        refresh.setText("TESTAR NOVAMENTE");
        refresh.setOnClickListener(v -> runProbe());
        root.addView(refresh);

        setContentView(root);
        runProbe();
    }

    private void runProbe() {
        result.setText("Consultando rede e IP público...");
        executor.execute(() -> {
            String report = buildReport();
            runOnUiThread(() -> result.setText(report));
        });
    }

    private String buildReport() {
        StringBuilder out = new StringBuilder();
        out.append("UID REAL DO PROCESSO: ").append(Process.myUid()).append('\n');
        out.append("PROCESSO: ").append(processName()).append('\n');
        out.append("ANDROID: ").append(Build.VERSION.RELEASE).append('\n');

        boolean vpn = false;
        boolean internet = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network active = cm.getActiveNetwork();
            NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
            if (caps != null) {
                vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
        } catch (Exception ignored) {}

        out.append("VPN RECONHECIDA PELO ANDROID: ").append(vpn ? "SIM" : "NÃO").append('\n');
        out.append("REDE COM INTERNET: ").append(internet ? "SIM" : "NÃO").append('\n');
        out.append("IP PÚBLICO VISTO PELO APP VIRTUAL: ");

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setUseCaches(false);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                String ip = reader.readLine();
                out.append(ip == null ? "RESPOSTA VAZIA" : ip.trim());
            }
        } catch (Exception e) {
            out.append("FALHA: ").append(e.getClass().getSimpleName());
        } finally {
            if (connection != null) connection.disconnect();
        }

        out.append("\n\nEste resultado foi obtido dentro do processo do aplicativo instalado no espaço virtual.");
        out.append("\nUID igual nos espaços é esperado no VirtualApp; os espaços são usuários virtuais, não usuários Android independentes.");
        return out.toString();
    }

    private String processName() {
        if (Build.VERSION.SDK_INT >= 28) return ApplicationProcessName.get();
        return "API antiga";
    }

    private static final class ApplicationProcessName {
        static String get() {
            try {
                for (android.app.ActivityManager.RunningAppProcessInfo p :
                        ((android.app.ActivityManager) ProbeHolder.activity.getSystemService(ACTIVITY_SERVICE)).getRunningAppProcesses()) {
                    if (p.pid == Process.myPid()) return p.processName;
                }
            } catch (Exception ignored) {}
            return "indisponível";
        }
    }

    private static final class ProbeHolder {
        static Activity activity;
    }

    @Override protected void onResume() {
        super.onResume();
        ProbeHolder.activity = this;
    }

    @Override protected void onDestroy() {
        ProbeHolder.activity = null;
        executor.shutdownNow();
        super.onDestroy();
    }
}
