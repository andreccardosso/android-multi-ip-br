package br.com.androidmultiipbr;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.ClipData;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.lody.virtual.client.core.VirtualCore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tela dos espaços ANDROID 01 e ANDROID 02. */
public class SpacesActivity extends Activity {
    private static final int PICK_APK = 4201;
    private static final int PERMISSIONS = 4202;
    private static final String EXTRA_INSTALL = "install_path";
    private static final int RED = Color.rgb(237, 32, 40);
    private static final int PANEL = Color.rgb(29, 29, 29);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Button[] tabs = new Button[2];
    private LinearLayout list;
    private TextView status;
    private int space = 0;
    private int apkSpace = 0;

    private interface Task { void run() throws Exception; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) { space = state.getInt("space"); apkSpace = state.getInt("apkSpace"); }

        LinearLayout root = column();
        root.setPadding(dp(16), dp(16), dp(16), dp(16));

        root.addView(text("ESPAÇOS VIRTUAIS", 20, Color.WHITE));
        LinearLayout tabRow = new LinearLayout(this);
        for (int i = 0; i < 2; i++) {
            final int index = i;
            tabs[i] = button("ANDROID 0" + (i + 1), PANEL, v -> { space = index; reload(); });
            tabRow.addView(tabs[i], new LinearLayout.LayoutParams(0, dp(52), 1));
        }
        root.addView(tabRow);
        root.addView(button("CLONAR APP INSTALADO", RED, v -> pickInstalledApp()));
        root.addView(button("INSTALAR ARQUIVO APK", PANEL, v -> pickApk()));
        root.addView(button("INSTALAR TESTE DE VPN NESTE ESPAÇO", RED, v -> installNetworkProbe()));

        root.addView(button("ABRIR LINK NESTE ESPAÇO", PANEL, v -> askLink()));

        status = text("", 13, Color.LTGRAY);
        status.setPadding(0, dp(8), 0, dp(8));
        root.addView(status);

        list = column();
        root.addView(list);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(9, 9, 9));
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
        reload();
        if (state == null) requestClonePermissions();
        listenInstallRequests(getApplicationContext());
        if (state == null) handleInstallRequest(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleInstallRequest(intent);
    }

    /** Sem isto, o pedido de instalação de um app clonado segue para o Android principal. */
    private void listenInstallRequests(Context app) {
        executor.execute(() -> {
            if (MultiIpApp.engineError() != null) return;
            VirtualCore.get().waitForEngine();
            VirtualCore.get().setAppRequestListener(new VirtualCore.AppRequestListener() {
                @Override public void onRequestInstall(String path) {
                    app.startActivity(new Intent(app, SpacesActivity.class)
                            .putExtra(EXTRA_INSTALL, path)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                }

                @Override public void onRequestUninstall(String packageName) {
                    Toast.makeText(app, "Remova o app pela tela dos espaços.", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void handleInstallRequest(Intent intent) {
        String path = intent.getStringExtra(EXTRA_INSTALL);
        if (path == null) return;
        intent.removeExtra(EXTRA_INSTALL);
        new AlertDialog.Builder(this)
                .setTitle("Instalar APK em qual espaço?")
                .setItems(new String[]{"ANDROID 01", "ANDROID 02"}, (d, which) -> {
                    space = which;
                    run("Instalando no espaço virtual...", () -> {
                        String packageName = ApkManifest.read(new File(path)).packageName;
                        VirtualSpaces.add(path, packageName, which);
                        runOnUiThread(() -> reload("APK instalado no ANDROID 0" + (which + 1) + "."));
                    });
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private boolean vpnActive() {
        ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        NetworkCapabilities caps = manager.getNetworkCapabilities(manager.getActiveNetwork());
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    /** A partir do Android 13, notificações e mídia precisam ser pedidas em tempo de execução. */
    private void requestClonePermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        requestPermissions(new String[]{
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO}, PERMISSIONS);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("space", space);
        out.putInt("apkSpace", apkSpace);
    }

    @Override protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private void run(String message, Task task) {
        status.setText(message);
        executor.execute(() -> {
            try {
                String error = MultiIpApp.engineError();
                if (error != null) throw new IllegalStateException(error);
                task.run();
            } catch (Throwable e) {
                runOnUiThread(() -> status.setText("Erro: " + (e.getMessage() == null ? e : e.getMessage())));
            }
        });
    }

    private void reload() {
        reload(null);
    }

    private void reload(String notice) {
        final int current = space;
        for (int i = 0; i < 2; i++) tabs[i].setBackgroundColor(i == current ? RED : PANEL);
        list.removeAllViews();
        run("Carregando...", () -> {
            List<VirtualSpaces.App> apps = VirtualSpaces.list(this, current);
            runOnUiThread(() -> {
                if (current != space) return;
                show(apps, current);
                if (notice != null) status.setText(notice);
            });
        });
    }

    private void show(List<VirtualSpaces.App> apps, int current) {
        list.removeAllViews();
        status.setText(apps.isEmpty() ? "Nenhum app neste espaço." : apps.size() + " app(s) neste espaço.");
        for (VirtualSpaces.App app : apps) {
            LinearLayout row = new LinearLayout(this);
            TextView name = text(app.label, 15, Color.WHITE);
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            row.addView(button("ABRIR", RED, v -> run("Abrindo " + app.label + "...",
                    () -> VirtualSpaces.open(app.packageName, current))));
            row.addView(button("REMOVER", PANEL, v -> new AlertDialog.Builder(this)
                    .setTitle("Remover " + app.label + "?")
                    .setMessage("Os dados deste app neste espaço serão apagados.")
                    .setNegativeButton("CANCELAR", null)
                    .setPositiveButton("REMOVER", (d, w) -> run("Removendo...", () -> {
                        VirtualSpaces.remove(app.packageName, current);
                        runOnUiThread(() -> reload());
                    }))
                    .show()));
            list.addView(row);
        }
    }

    private void askLink() {
        if (!vpnActive()) {
            status.setText("Ligue a VPN antes de abrir o link.");
            return;
        }
        final int target = space;
        final EditText field = new EditText(this);
        field.setHint("https://...");
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setTitle("Abrir link no ANDROID 0" + (target + 1))
                .setMessage("Copie o link no WhatsApp e cole aqui.")
                .setView(field)
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("ABRIR", (d, w) -> openLink(field.getText().toString().trim(), target))
                .show();
    }

    private void openLink(String typed, int target) {
        final Uri link = Uri.parse(typed).normalizeScheme();
        if (!("http".equals(link.getScheme()) || "https".equals(link.getScheme())) || link.getHost() == null) {
            status.setText("Cole um link completo, começando com https://");
            return;
        }
        run("Procurando quem abre o link...", () -> {
            List<VirtualSpaces.LinkTarget> targets = VirtualSpaces.linkTargets(this, link, target);
            if (targets.isEmpty()) {
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    new AlertDialog.Builder(this)
                            .setTitle("Nenhum navegador neste espaço")
                            .setMessage("Deseja escolher um navegador instalado no celular para cloná-lo no ANDROID 0" + (target + 1) + "?")
                            .setNegativeButton("CANCELAR", null)
                            .setPositiveButton("CLONAR NAVEGADOR", (d, w) -> pickBrowserToClone(target))
                            .show();
                });
                return;
            }
            runOnUiThread(() -> {
                if (isFinishing()) return;
                status.setText("");
                String[] names = new String[targets.size()];
                for (int i = 0; i < names.length; i++) names[i] = targets.get(i).label;
                new AlertDialog.Builder(this)
                        .setTitle("Abrir com")
                        .setItems(names, (d, which) -> run("Abrindo link...",
                                () -> VirtualSpaces.openLink(link, targets.get(which).component, target)))
                        .show();
            });
        });
    }

    /** Oferece clonar um navegador do aparelho quando o espaço ainda não tem um. */
    private void pickBrowserToClone(int target) {
        run("Procurando navegadores instalados no celular...", () -> {
            PackageManager pm = getPackageManager();
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                    .addCategory(Intent.CATEGORY_BROWSABLE);
            List<ResolveInfo> found = pm.queryIntentActivities(browserIntent, 0);
            found.sort((a, b) -> Collator.getInstance().compare(
                    a.loadLabel(pm).toString(), b.loadLabel(pm).toString()));
            List<ResolveInfo> browsers = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            for (ResolveInfo info : found) {
                String pkg = info.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || seen.contains(pkg)) continue;
                seen.add(pkg);
                browsers.add(info);
                names.add(info.loadLabel(pm).toString());
            }
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (browsers.isEmpty()) {
                    status.setText("Nenhum navegador compatível foi encontrado no celular. Instale um navegador primeiro.");
                    return;
                }
                new AlertDialog.Builder(this)
                        .setTitle("Clonar navegador para ANDROID 0" + (target + 1))
                        .setItems(names.toArray(new String[0]), (d, which) -> {
                            android.content.pm.ApplicationInfo ai = browsers.get(which).activityInfo.applicationInfo;
                            boolean split = ai.splitSourceDirs != null && ai.splitSourceDirs.length > 0;
                            String path = split ? new File(ai.sourceDir).getParent() : ai.sourceDir;
                            install(path, ai.packageName, target);
                        })
                        .setNegativeButton("CANCELAR", null)
                        .show();
            });
        });
    }

    private void pickInstalledApp() {
        final int target = space;
        run("Lendo apps instalados...", () -> {
            PackageManager pm = getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(launcher, 0);
            found.sort((a, b) -> Collator.getInstance().compare(
                    a.loadLabel(pm).toString(), b.loadLabel(pm).toString()));
            List<ResolveInfo> apps = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            for (ResolveInfo info : found) {
                String pkg = info.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || seen.contains(pkg)) continue;
                seen.add(pkg);
                apps.add(info);
                names.add(info.loadLabel(pm).toString());
            }
            runOnUiThread(() -> {
                if (isFinishing()) return;
                status.setText("");
                new AlertDialog.Builder(this)
                        .setTitle("Clonar para ANDROID 0" + (target + 1))
                        .setItems(names.toArray(new String[0]), (d, which) -> {
                            android.content.pm.ApplicationInfo ai = apps.get(which).activityInfo.applicationInfo;
                            boolean split = ai.splitSourceDirs != null && ai.splitSourceDirs.length > 0;
                            String path = split ? new File(ai.sourceDir).getParent() : ai.sourceDir;
                            install(path, ai.packageName, target);
                        })
                        .show();
            });
        });
    }

    private void pickApk() {
        apkSpace = space;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/vnd.android.package-archive");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, PICK_APK);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_APK || resultCode != RESULT_OK || data == null) return;

        List<Uri> selected = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !selected.contains(uri)) selected.add(uri);
            }
        } else if (data.getData() != null) {
            selected.add(data.getData());
        }
        if (selected.isEmpty()) {
            status.setText("Nenhum arquivo APK foi selecionado.");
            return;
        }

        final int target = apkSpace;
        run(selected.size() == 1 ? "Importando APK..." : "Validando Split APKs...", () -> {
            File folder = new File(getCacheDir(), "importacao_" + System.currentTimeMillis());
            if (!folder.mkdirs()) throw new IllegalStateException("Não foi possível preparar a importação.");
            try {
                String packageName = null;
                long versionCode = -1L;
                boolean hasBase = false;
                List<String> splitNames = new ArrayList<>();

                for (int i = 0; i < selected.size(); i++) {
                    File temp = new File(folder, "validar_" + i + ".apk");
                    copyUri(selected.get(i), temp);
                    ApkManifest info;
                    try {
                        info = ApkManifest.read(temp);
                    } catch (java.io.IOException e) {
                        throw new IllegalStateException("Um dos arquivos selecionados não é um APK válido.", e);
                    }
                    if (packageName == null) {
                        packageName = info.packageName;
                        versionCode = info.versionCode;
                    } else if (!packageName.equals(info.packageName) || versionCode != info.versionCode) {
                        throw new IllegalStateException("Selecione somente APKs do mesmo aplicativo e da mesma versão.");
                    }

                    String splitName = info.splitName;
                    if (splitName != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                        throw new IllegalStateException("Importação de Split APKs exige Android 8 ou superior.");
                    }

                    String destinationName;
                    if (splitName == null || splitName.isEmpty()) {
                        if (hasBase) throw new IllegalStateException("Foi selecionado mais de um APK principal.");
                        hasBase = true;
                        destinationName = "base.apk";
                    } else {
                        if (splitNames.contains(splitName)) throw new IllegalStateException("Há arquivos divididos repetidos.");
                        splitNames.add(splitName);
                        destinationName = "split_" + splitName.replaceAll("[^a-zA-Z0-9_.-]", "_") + ".apk";
                    }

                    File destination = new File(folder, destinationName);
                    if (!temp.renameTo(destination)) {
                        copyFile(temp, destination);
                        temp.delete();
                    }
                }

                if (!hasBase) {
                    throw new IllegalStateException("O APK principal não foi selecionado. Marque também o arquivo base.");
                }

                String installPath = selected.size() == 1
                        ? new File(folder, "base.apk").getAbsolutePath()
                        : folder.getAbsolutePath();
                VirtualSpaces.add(installPath, packageName, target);
            } finally {
                deleteTree(folder);
            }
            runOnUiThread(() -> reload());
        });
    }

    private void copyUri(Uri uri, File destination) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(destination)) {
            if (in == null) throw new IllegalStateException("Não foi possível abrir um dos arquivos selecionados.");
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

    private void copyFile(File source, File destination) throws Exception {
        try (InputStream in = new java.io.FileInputStream(source);
             OutputStream out = new FileOutputStream(destination)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

    private void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    private void install(String path, String packageName, int target) {
        run("Instalando no espaço virtual...", () -> {
            VirtualSpaces.add(path, packageName, target);
            runOnUiThread(() -> reload());
        });
    }

    private void installNetworkProbe() {
        final int target = space;
        run("Preparando diagnóstico de rede...", () -> {
            File apk = new File(getCacheDir(), "multi-ip-network-probe.apk");
            try (InputStream in = getAssets().open("network-probe.apk");
                 OutputStream out = new FileOutputStream(apk)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            VirtualSpaces.add(apk.getAbsolutePath(), "br.com.androidmultiipbr.probe", target);
            runOnUiThread(() -> {
                reload("Diagnóstico instalado no ANDROID 0" + (target + 1) + ". Toque em ABRIR para testar.");
            });
        });
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(10), dp(6), dp(10));
        return view;
    }

    private Button button(String label, int background, View.OnClickListener action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(background);
        button.setOnClickListener(action);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
