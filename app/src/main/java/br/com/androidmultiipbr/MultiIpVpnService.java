package br.com.androidmultiipbr;

import android.net.VpnService;
import android.content.Intent;
import android.os.ParcelFileDescriptor;

/**
 * Base nativa do serviço VPN.
 * Nenhum túnel é criado até existir configuração de servidor/protocolo.
 */
public class MultiIpVpnService extends VpnService {
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Segurança: não cria uma interface TUN vazia que poderia cortar a internet.
        // A conexão real será adicionada junto da configuração de um servidor VPN.
        stopSelf(startId);
        return START_NOT_STICKY;
    }
}
