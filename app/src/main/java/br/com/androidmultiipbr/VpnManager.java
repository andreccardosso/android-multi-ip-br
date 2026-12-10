package br.com.androidmultiipbr;

import android.content.Context;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Gerencia um túnel WireGuard no próprio aparelho. */
public final class VpnManager {
    private static GoBackend backend;
    private static final Tunnel TUNNEL = new Tunnel() {
        @Override public String getName() { return "AndroidMultiIPBR"; }
        @Override public void onStateChange(State newState) { }
    };

    private VpnManager() { }

    private static synchronized GoBackend getBackend(Context context) {
        if (backend == null) backend = new GoBackend(context.getApplicationContext());
        return backend;
    }

    public static synchronized String connect(Context context, String configText) throws Exception {
        if (configText == null || configText.trim().isEmpty()) {
            throw new IllegalArgumentException("Importe uma configuração WireGuard antes de conectar.");
        }
        Config config = Config.parse(new ByteArrayInputStream(configText.getBytes(StandardCharsets.UTF_8)));
        Tunnel.State state = getBackend(context).setState(TUNNEL, Tunnel.State.UP, config);
        if (state != Tunnel.State.UP) throw new IllegalStateException("O WireGuard não confirmou a conexão.");
        return state.name();
    }

    public static synchronized String disconnect(Context context) throws Exception {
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
