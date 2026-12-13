package br.com.androidmultiipbr;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Process;

import com.lody.virtual.client.core.InstallStrategy;
import com.lody.virtual.client.core.VirtualCore;
import com.lody.virtual.client.ipc.VActivityManager;
import com.lody.virtual.client.ipc.VPackageManager;
import com.lody.virtual.os.VUserInfo;
import com.lody.virtual.os.VUserManager;
import com.lody.virtual.remote.InstallResult;
import com.lody.virtual.remote.InstalledAppInfo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Operações sobre os espaços virtuais. Chamar sempre fora da thread principal. */
final class VirtualSpaces {
    private static final String SECOND_SPACE = "ANDROID 02";

    static final class App {
        final String packageName;
        final String label;
        App(String packageName, String label) { this.packageName = packageName; this.label = label; }
    }

    static final class LinkTarget {
        final String label;
        final ComponentName component;
        LinkTarget(String label, ComponentName component) { this.label = label; this.component = component; }
    }

    private VirtualSpaces() {}

    /** Espaço 0 é o usuário padrão do motor; o espaço 1 é criado no primeiro uso. */
    private static int userId(int space) {
        VirtualCore.get().waitForEngine();
        if (space == 0) return 0;
        for (VUserInfo user : VUserManager.get().getUsers()) {
            if (SECOND_SPACE.equals(user.name)) return user.id;
        }
        VUserInfo created = VUserManager.get().createUser(SECOND_SPACE, VUserInfo.FLAG_ADMIN);
        if (created == null) throw new IllegalStateException("Não foi possível criar o espaço " + SECOND_SPACE);
        return created.id;
    }

    static List<App> list(Context context, int space) {
        int user = userId(space);
        PackageManager pm = context.getPackageManager();
        List<App> apps = new ArrayList<>();
        for (InstalledAppInfo info : VirtualCore.get().getInstalledApps(0)) {
            if (!VirtualCore.get().isAppInstalledAsUser(user, info.packageName)) continue;
            String label = info.packageName;
            PackageInfo archive = pm.getPackageArchiveInfo(info.apkPath, 0);
            if (archive != null) {
                archive.applicationInfo.sourceDir = info.apkPath;
                archive.applicationInfo.publicSourceDir = info.apkPath;
                label = String.valueOf(archive.applicationInfo.loadLabel(pm));
            }
            apps.add(new App(info.packageName, label));
        }
        return apps;
    }

    /**
     * Copia o aplicativo para o espaço escolhido.
     * @param path APK único, ou a pasta do app quando ele usa APKs divididos.
     */
    static void add(String path, String packageName, int space) {
        checkArchitecture(path);
        int user = userId(space);
        VirtualCore core = VirtualCore.get();
        boolean existed = core.isAppInstalled(packageName);
        if (!existed) {
            InstallResult result = core.installPackage(path,
                    InstallStrategy.COMPARE_VERSION | InstallStrategy.SKIP_DEX_OPT);
            if (!result.isSuccess) throw new IllegalStateException(result.error);
        }
        if (!core.isAppInstalledAsUser(user, packageName) && !core.installPackageAsUser(user, packageName)) {
            throw new IllegalStateException("O motor não conseguiu adicionar o app a este espaço.");
        }
        // Na primeira instalação o motor sempre inclui o usuário 0; desfaz se o destino é outro.
        if (!existed && user != 0) core.uninstallPackageAsUser(packageName, 0);
    }

    /** O motor não tem auxiliar 32 bits: em aparelho 64 bits, app só 32 bits não abre. */
    private static void checkArchitecture(String path) {
        if (!Process.is64Bit()) return;
        File source = new File(path);
        File[] apks = source.isDirectory()
                ? source.listFiles((dir, name) -> name.endsWith(".apk"))
                : new File[]{source};
        if (apks == null) return;
        boolean hasNative = false;
        for (File apk : apks) {
            try (ZipFile zip = new ZipFile(apk)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (!name.startsWith("lib/") || !name.endsWith(".so")) continue;
                    if (name.startsWith("lib/arm64-v8a/")) return;
                    hasNative = true;
                }
            } catch (IOException e) {
                throw new IllegalStateException("Não foi possível ler o APK.", e);
            }
        }
        if (hasNative) {
            throw new IllegalStateException("Este app é só 32 bits e não funciona nos espaços virtuais.");
        }
    }

    static void open(String packageName, int space) {
        int user = userId(space);
        Intent intent = VirtualCore.get().getLaunchIntent(packageName, user);
        if (intent == null) throw new IllegalStateException("Este app não tem tela para abrir.");
        int result = VActivityManager.get().startActivity(intent, user);
        if (result < 0) throw new IllegalStateException("O Android recusou a abertura (código " + result + ").");
    }

    /** Apps deste espaço que sabem abrir o link (navegador ou o próprio jogo). */
    static List<LinkTarget> linkTargets(Context context, Uri link, int space) {
        int user = userId(space);
        List<ResolveInfo> found = VPackageManager.get().queryIntentActivities(viewIntent(link), null, 0, user);
        List<LinkTarget> targets = new ArrayList<>();
        if (found == null) return targets;
        List<App> apps = list(context, space);
        for (ResolveInfo info : found) {
            for (App app : apps) {
                if (!app.packageName.equals(info.activityInfo.packageName)) continue;
                targets.add(new LinkTarget(app.label,
                        new ComponentName(app.packageName, info.activityInfo.name)));
                break;
            }
        }
        return targets;
    }

    static void openLink(Uri link, ComponentName target, int space) {
        Intent intent = viewIntent(link).setComponent(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int result = VActivityManager.get().startActivity(intent, userId(space));
        if (result < 0) throw new IllegalStateException("O Android recusou a abertura (código " + result + ").");
    }

    private static Intent viewIntent(Uri link) {
        return new Intent(Intent.ACTION_VIEW, link).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    static void remove(String packageName, int space) {
        if (!VirtualCore.get().uninstallPackageAsUser(packageName, userId(space))) {
            throw new IllegalStateException("Não foi possível remover o app.");
        }
    }
}
