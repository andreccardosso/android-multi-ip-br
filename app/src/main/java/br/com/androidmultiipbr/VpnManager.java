package br.com.androidmultiipbr;

import android.content.Context;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import android.content.SharedPreferences;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Gerencia um túnel WireGuard no próprio aparelho. */
public final class VpnManager {
    private static GoBackend backend;
    private static final String RECOVERY_PREFS = "vpn_recovery";
    private static final String RECOVERY_ENABLED = "enabled";
    private static final ScheduledExecutorService RECOVERY_EXECUTOR = Executors.newSingleThreadScheduledExecutor();
    private static ScheduledFuture<?> recoveryTask;
    private static int recoveryAttempt;
    private static volatile Context appContext;
    private static final Tunnel TUNNEL = new Tunnel() {
        @Override public String getName() { return "AndroidMultiIPBR"; }
        @Override public void onStateChange(State newState) {
            if (newState == State.UP) {
                cancelRecovery();
            } else {
                Context context = appContext;
                if (context != null && isAutoReconnectEnabled(context)) scheduleRecovery(context, 5);
            }
        }
    };

    private VpnManager() { }

    private static synchronized GoBackend getBackend(Context context) {
        appContext = context.getApplicationContext();
        if (backend == null) backend = new GoBackend(context.getApplicationContext());
        return backend;
    }

    /**
     * Os apps virtualizados usam a identidade de rede do app hospedeiro.
     * Para que também não escapem pela rede física, o perfil precisa rotear
     * todo IPv4 e IPv6 para o túnel WireGuard.
     */
    private static void requireFullTunnel(String configText) {
        boolean inPeer = false;
        boolean ipv4Default = false;
        boolean ipv6Default = false;
        for (String raw : configText.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                inPeer = "peer".equals(line.substring(1, line.length() - 1).trim().toLowerCase(Locale.ROOT));
                continue;
            }
            if (!inPeer) continue;
            int equals = line.indexOf('=');
            if (equals < 0 || !"allowedips".equals(line.substring(0, equals).trim().toLowerCase(Locale.ROOT))) continue;
            String[] routes = line.substring(equals + 1).split(",");
            for (String route : routes) {
                String value = route.trim();
                if ("0.0.0.0/0".equals(value)) ipv4Default = true;
                if ("::/0".equals(value)) ipv6Default = true;
            }
        }
        if (!ipv4Default || !ipv6Default) {
            throw new IllegalArgumentException(
                "Este perfil não protege todo o tráfego. Em [Peer], configure AllowedIPs = 0.0.0.0/0, ::/0. " +
                "As duas rotas são necessárias para evitar que IPv4 ou IPv6 usem a internet normal do celular."
            );
        }
    }

    public static void setAutoReconnect(Context context, boolean enabled) {
        context.getApplicationContext().getSharedPreferences(RECOVERY_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(RECOVERY_ENABLED, enabled).apply();
        if (!enabled) cancelRecovery();
        else if (!isConnected(context)) scheduleRecovery(context.getApplicationContext(), 5);
    }

    public static boolean isAutoReconnectEnabled(Context context) {
        return context.getApplicationContext().getSharedPreferences(RECOVERY_PREFS, Context.MODE_PRIVATE)
            .getBoolean(RECOVERY_ENABLED, false);
    }

    public static void startRecoveryMonitor(Context context) {
        Context app = context.getApplicationContext();
        appContext = app;
        if (isAutoReconnectEnabled(app) && !isConnected(app)) scheduleRecovery(app, 5);
    }

    private static synchronized void cancelRecovery() {
        if (recoveryTask != null) recoveryTask.cancel(false);
        recoveryTask = null;
        recoveryAttempt = 0;
    }

    private static synchronized void scheduleRecovery(Context context, int delaySeconds) {
        if (!isAutoReconnectEnabled(context) || (recoveryTask != null && !recoveryTask.isDone())) return;
        recoveryTask = RECOVERY_EXECUTOR.schedule(() -> {
            try {
                if (!isAutoReconnectEnabled(context) || isConnected(context)) return;
                String config = VpnProfileStore.selectedConfig(context);
                if (config == null || config.trim().isEmpty()) return;
                connect(context, config);
            } catch (Throwable error) {
                android.util.Log.e("AndroidMultiIPBR", "Tentativa de reconexão VPN falhou", error);
            } finally {
                synchronized (VpnManager.class) {
                    recoveryTask = null;
                    if (isAutoReconnectEnabled(context) && !isConnected(context)) {
                        recoveryAttempt = Math.min(recoveryAttempt + 1, 4);
                        int[] delays = {10, 20, 40, 60};
                        scheduleRecovery(context, delays[recoveryAttempt - 1]);
                    } else if (isConnected(context)) {
                        recoveryAttempt = 0;
                    }
                }
            }
        }, delaySeconds, TimeUnit.SECONDS);
    }

    public static synchronized String connect(Context context, String configText) throws Exception {
        if (configText == null || configText.trim().isEmpty()) {
            throw new IllegalArgumentException("Importe uma configuração WireGuard antes de conectar.");
        }
        requireFullTunnel(configText);
        Config config = Config.parse(new ByteArrayInputStream(configText.getBytes(StandardCharsets.UTF_8)));
        Tunnel.State state = getBackend(context).setState(TUNNEL, Tunnel.State.UP, config);
        if (state != Tunnel.State.UP) throw new IllegalStateException("O WireGuard não confirmou a conexão.");
        return state.name();
    }

    public static synchronized String disconnect(Context context) throws Exception {
        setAutoReconnect(context, false);
        Tunnel.State state = getBackend(context).setState(TUNNEL, Tunnel.State.DOWN, null);
        return state.name();
    }

    public static synchronized void validateConfig(String configText) throws Exception {
        if (configText == null || configText.trim().isEmpty()) throw new IllegalArgumentException("Arquivo vazio.");
        Config.parse(new ByteArrayInputStream(configText.getBytes(StandardCharsets.UTF_8)));
    }

    public static synchronized String getState(Context context) {
        try { return backend == null ? "DOWN" : backend.getState(TUNNEL).name(); }
        catch (Exception ignored) { return "UNKNOWN"; }
    }

    public static synchronized boolean isConnected(Context context) {
        try { return backend != null && backend.getState(TUNNEL) == Tunnel.State.UP; }
        catch (Exception ignored) { return false; }
    }
}
