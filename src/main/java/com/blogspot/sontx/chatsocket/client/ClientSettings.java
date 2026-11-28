package com.blogspot.sontx.chatsocket.client;

import com.blogspot.sontx.chatsocket.lib.settings.Setting;
import lombok.Data;

@Data
@Setting(key = "client")
public class ClientSettings {
    private String serverIp = "127.0.0.1";
    private int serverPort = 3393;
    private String loggedUserName;
    /**
     * Truststore pinning the server certificate. The first connection pins the certificate
     * when this file does not exist yet. Its password is never stored here, see
     * {@link com.blogspot.sontx.chatsocket.lib.utils.TlsSupport}.
     */
    private String trustStoreFile = "client-truststore.p12";
}
