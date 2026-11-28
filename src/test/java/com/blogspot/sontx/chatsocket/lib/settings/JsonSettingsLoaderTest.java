package com.blogspot.sontx.chatsocket.lib.settings;

import com.blogspot.sontx.chatsocket.client.ClientSettings;
import com.blogspot.sontx.chatsocket.server.ServerSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonSettingsLoaderTest {
    @TempDir
    Path directory;

    @Test
    void loadsSettingsWrittenByAnOlderVersion() throws Exception {
        Path file = directory.resolve("app.json");
        Files.write(file, ("{\"modified\":1580791811962,\"settings\":["
                + "{\"key\":\"server\",\"data\":{\"ip\":\"10.0.0.1\",\"port\":3393,\"keyStorePassword\":\"changeit\"}},"
                + "{\"key\":\"client\",\"data\":{\"serverIp\":\"10.0.0.2\",\"serverPort\":3394,"
                + "\"loggedUserName\":\"sontx\",\"trustStorePassword\":\"changeit\"}}]}")
                .getBytes(StandardCharsets.UTF_8));

        JsonSettingsLoader loader = new JsonSettingsLoader(file.toString());
        ServerSettings server = loader.get(ServerSettings.class);
        ClientSettings client = loader.get(ClientSettings.class);

        assertEquals("10.0.0.1", server.getIp());
        assertEquals(3393, server.getPort());
        assertEquals("server-keystore.p12", server.getKeyStoreFile());
        assertEquals("10.0.0.2", client.getServerIp());
        assertEquals(3394, client.getServerPort());
        assertEquals("client-truststore.p12", client.getTrustStoreFile());
    }

    @Test
    void fallsBackToTheDefaultsWithoutASettingsFile() {
        JsonSettingsLoader loader = new JsonSettingsLoader(directory.resolve("missing.json").toString());

        assertEquals("server-keystore.p12", loader.get(ServerSettings.class).getKeyStoreFile());
        assertEquals("client-truststore.p12", loader.get(ClientSettings.class).getTrustStoreFile());
    }
}
