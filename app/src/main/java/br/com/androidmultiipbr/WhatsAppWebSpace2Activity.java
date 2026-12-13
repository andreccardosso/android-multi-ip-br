package br.com.androidmultiipbr;

import android.os.Build;
import android.os.Bundle;
import android.webkit.WebView;

/** Sessão Web independente para o espaço ANDROID 02. */
public class WhatsAppWebSpace2Activity extends WhatsAppWebActivity {
    @Override protected void onCreate(Bundle state) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WebView.setDataDirectorySuffix("whatsapp_space_02");
        }
        super.onCreate(state);
    }
}
