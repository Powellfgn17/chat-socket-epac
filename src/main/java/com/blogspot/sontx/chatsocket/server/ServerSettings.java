package com.blogspot.sontx.chatsocket.server;

import com.blogspot.sontx.chatsocket.lib.settings.Setting;
import lombok.Data;

@Data
@Setting(key = "server")
public class ServerSettings {
    private String ip = "0.0.0.0";
    private int port = 3393;
    /**
     * PKCS12 keystore holding the server certificate. It is generated with the JDK's
     * {@code keytool} the first time the server starts. Its password is never stored here, see
     * {@link com.blogspot.sontx.chatsocket.lib.utils.TlsSupport}.
     */
    private String keyStoreFile = "server-keystore.p12";
}
