package br.com.androidmultiipbr;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Armazena perfis WireGuard no espaço privado do app, criptografando as configurações com Android Keystore. */
public final class VpnProfileStore {
    private static final String PREFS = "vpn_profiles_secure";
    private static final String DATA = "profiles";
    private static final String SELECTED = "selected";
    private static final String KEY_ALIAS = "android_multi_ip_br_vpn_profiles";
    private VpnProfileStore() {}

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        java.security.Key existing = ks.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());
        return gen.generateKey();
    }

    private static String encrypt(String value) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP);
    }

    private static String decrypt(String value) throws Exception {
        String[] parts = value.split(":", 2);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(),
            new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }

    private static JSONArray data(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DATA, "[]");
        try { return new JSONArray(raw); } catch (Exception e) { return new JSONArray(); }
    }

    public static synchronized String save(Context context, String name, String config) throws Exception {
        JSONArray old = data(context);
        JSONArray next = new JSONArray();
        String id = UUID.randomUUID().toString();
        JSONObject added = new JSONObject();
        added.put("id", id);
        added.put("name", name);
        added.put("encrypted", encrypt(config));
        for (int i = 0; i < old.length(); i++) next.put(old.getJSONObject(i));
        next.put(added);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(DATA, next.toString()).putString(SELECTED, id).apply();
        return id;
    }

    public static synchronized JSONArray list(Context context) {
        JSONArray source = data(context);
        JSONArray result = new JSONArray();
        String selected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SELECTED, "");
        for (int i = 0; i < source.length(); i++) {
            JSONObject item = source.optJSONObject(i);
            if (item == null) continue;
            JSONObject safe = new JSONObject();
            try {
                safe.put("id", item.optString("id"));
                safe.put("name", item.optString("name"));
                safe.put("selected", item.optString("id").equals(selected));
                result.put(safe);
            } catch (Exception ignored) {}
        }
        return result;
    }

    public static synchronized String selectedConfig(Context context) throws Exception {
        String selected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SELECTED, "");
        JSONArray source = data(context);
        for (int i = 0; i < source.length(); i++) {
            JSONObject item = source.optJSONObject(i);
            if (item != null && selected.equals(item.optString("id")))
                return decrypt(item.getString("encrypted"));
        }
        return "";
    }

    public static synchronized void select(Context context, String id) {
        JSONArray source = data(context);
        for (int i = 0; i < source.length(); i++) {
            JSONObject item = source.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SELECTED, id).apply();
                return;
            }
        }
    }

    public static synchronized void delete(Context context, String id) {
        JSONArray source = data(context);
        JSONArray next = new JSONArray();
        String selected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SELECTED, "");
        for (int i = 0; i < source.length(); i++) {
            JSONObject item = source.optJSONObject(i);
            if (item == null || id.equals(item.optString("id"))) continue;
            next.put(item);
        }
        android.content.SharedPreferences.Editor edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(DATA, next.toString());
        if (id.equals(selected)) edit.remove(SELECTED);
        edit.apply();
    }
}
