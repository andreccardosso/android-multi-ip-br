package br.com.androidmultiipbr;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

import com.lody.virtual.client.core.VirtualCore;
import com.lody.virtual.client.stub.VASettings;
import com.wireguard.android.backend.GoBackend;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Inicializa o motor virtual e restaura a VPN quando o Android inicia o modo Always-on. */
public class MultiIpApp extends Application {
    private static volatile String engineError;
    private static final ExecutorService VPN_STARTUP_EXECUTOR =
            Executors.newSingleThreadExecutor();

    static String engineError() { return engineError; }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            // O Xposed embutido no motor não é usado e pode travar no Android 14.
            File flag = base.getFileStreamPath(".disable_xposed");
            if (!flag.exists()) {
                File dir = flag.getParentFile();
                if (dir != null) dir.mkdirs();
                flag.createNewFile();
            }
            VASettings.ENABLE_IO_REDIRECT = true;
            VASettings.ENABLE_INNER_SHORTCUT = false;
            VirtualCore.get().startup(base);
        } catch (Throwable e) {
            Log.e("MultiIpApp", "Falha ao iniciar o motor virtual", e);
            engineError = String.valueOf(e.getMessage() == null ? e : e.getMessage());
        }
    }

    @Override public void onCreate() {
        super.onCreate();

        VpnManager.startRecoveryMonitor(getApplicationContext());

        // O GoBackend chama este callback quando o Android inicia o VpnService
        // por causa da opção "VPN sempre ativa" (inclusive após reinicialização).
        // O perfil permanece criptografado no VpnProfileStore; o Kill Switch do
        // Android continua bloqueando a rede se não houver perfil ou se a conexão falhar.
        GoBackend.setAlwaysOnCallback(() -> VPN_STARTUP_EXECUTOR.execute(() -> {
            try {
                VpnManager.setAutoReconnect(getApplicationContext(), true);
                String config = VpnProfileStore.selectedConfig(getApplicationContext());
                if (config == null || config.trim().isEmpty()) {
                    Log.e("MultiIpApp", "Always-on acionado, mas não há perfil WireGuard selecionado.");
                    return;
                }
                String state = VpnManager.connect(getApplicationContext(), config);
                Log.i("MultiIpApp", "VPN restaurada pelo Always-on do Android: " + state);
            } catch (Throwable e) {
                Log.e("MultiIpApp", "Falha ao restaurar a VPN pelo Always-on do Android", e);
            }
        }));

        if (engineError != null) return;
        try {
            VirtualCore.get().initialize(new VirtualCore.VirtualInitializer() {});
            if (VirtualCore.get().isMainProcess()) listenInstallRequests();
        } catch (Throwable e) {
            Log.e("MultiIpApp", "Falha ao inicializar o motor virtual", e);
            engineError = String.valueOf(e.getMessage() == null ? e : e.getMessage());
        }
    }

    /** Registrado ao iniciar o app, para o pedido de instalação não se perder. */
    private void listenInstallRequests() {
        VirtualCore.get().waitForEngine();
        VirtualCore.get().setAppRequestListener(new VirtualCore.AppRequestListener() {
            @Override public void onRequestInstall(String path) {
                startActivity(new Intent(MultiIpApp.this, SpacesActivity.class)
                        .putExtra(SpacesActivity.EXTRA_INSTALL, path)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }

            @Override public void onRequestUninstall(String packageName) {
                Toast.makeText(MultiIpApp.this, "Remova o app pela tela dos espaços.", Toast.LENGTH_LONG).show();
            }
        });
    }
}
