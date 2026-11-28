package com.blogspot.sontx.chatsocket.lib.utils;

import com.blogspot.sontx.chatsocket.lib.bean.LoginInfo;
import com.blogspot.sontx.chatsocket.lib.bean.Profile;
import com.blogspot.sontx.chatsocket.lib.bean.Request;
import com.blogspot.sontx.chatsocket.lib.bean.RequestCode;
import com.blogspot.sontx.chatsocket.lib.bean.Response;
import com.blogspot.sontx.chatsocket.lib.bean.ResponseCode;
import com.blogspot.sontx.chatsocket.lib.bo.DefaultObjectTransmission;
import com.blogspot.sontx.chatsocket.lib.bo.JsonObjectAdapter;
import com.blogspot.sontx.chatsocket.lib.bo.ObjectTransmission;
import com.blogspot.sontx.chatsocket.lib.bo.SocketByteTransmission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TlsSupportTest {
    @TempDir
    Path directory;

    @AfterEach
    void clearPasswordProperties() {
        System.clearProperty("chatsocket.keystore.password");
        System.clearProperty("chatsocket.truststore.password");
    }

    @Test
    void generatesAKeyStoreWhosePasswordIsKeptInAnOwnerOnlyFile() throws Exception {
        File keyStore = directory.resolve("server-keystore.p12").toFile();

        assertNotNull(TlsSupport.serverContext(keyStore));

        assertTrue(keyStore.isFile());
        Path passwordFile = directory.resolve("server-keystore.p12.pass");
        assertTrue(Files.isRegularFile(passwordFile));
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(passwordFile));
        }
    }

    @Test
    void reopensAnExistingKeyStoreWithTheGeneratedPassword() throws Exception {
        File keyStore = directory.resolve("server-keystore.p12").toFile();

        TlsSupport.serverContext(keyStore);

        assertNotNull(TlsSupport.serverContext(keyStore));
    }

    @Test
    void explainsHowToFixAKeyStoreThePasswordDoesNotOpen() throws Exception {
        File keyStore = directory.resolve("server-keystore.p12").toFile();
        TlsSupport.serverContext(keyStore);

        System.setProperty("chatsocket.keystore.password", "not-the-password");
        IOException error = assertThrows(IOException.class, () -> TlsSupport.serverContext(keyStore));

        assertTrue(error.getMessage().contains("CHATSOCKET_KEYSTORE_PASSWORD"));
    }

    @Test
    void usesThePasswordGivenByASystemProperty() throws Exception {
        System.setProperty("chatsocket.keystore.password", "a-password-from-the-environment");
        File keyStore = directory.resolve("server-keystore.p12").toFile();

        TlsSupport.serverContext(keyStore);

        assertTrue(!Files.exists(directory.resolve("server-keystore.p12.pass")),
                "no password file may be generated when the password comes from a property");
    }

    @Test
    void connectsPinsThenRefusesADifferentServerCertificate() throws Exception {
        File trustStore = directory.resolve("client-truststore.p12").toFile();

        try (SSLServerSocket server = startServer(directory.resolve("server-a.p12").toFile())) {
            int port = server.getLocalPort();
            try (SSLSocket socket = TlsSupport.connect("127.0.0.1", port, trustStore)) {
                assertTrue(trustStore.isFile(), "the first connection must pin the certificate");
                assertEquals("server-account", login(socket));
            }
            try (SSLSocket socket = TlsSupport.connect("127.0.0.1", port, trustStore)) {
                assertEquals("server-account", login(socket));
            }
        }

        try (SSLServerSocket other = startServer(directory.resolve("server-b.p12").toFile())) {
            assertThrows(IOException.class, () -> TlsSupport.connect("127.0.0.1", other.getLocalPort(), trustStore));
        }
    }

    private static SSLServerSocket startServer(File keyStore) throws IOException {
        SSLServerSocket serverSocket = (SSLServerSocket) TlsSupport.serverContext(keyStore)
                .getServerSocketFactory()
                .createServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));

        Thread acceptor = new Thread(() -> {
            while (!serverSocket.isClosed()) {
                try {
                    SSLSocket socket = (SSLSocket) serverSocket.accept();
                    Thread handler = new Thread(() -> answerLogin(socket));
                    handler.setDaemon(true);
                    handler.start();
                } catch (IOException e) {
                    return;
                }
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
        return serverSocket;
    }

    private static void answerLogin(SSLSocket socket) {
        try (SSLSocket open = socket) {
            ObjectTransmission transmission = new DefaultObjectTransmission(
                    new JsonObjectAdapter(), new SocketByteTransmission(open));
            Request request = (Request) transmission.receiveObject();

            Profile profile = new Profile();
            profile.setId("server-account");
            Response response = new Response();
            response.setCode(ResponseCode.OK);
            response.setRequestCode(request.getCode());
            response.setExtra(profile);
            transmission.sendObject(response);
        } catch (IOException ignored) {
            // Handshake refused by the client: expected while checking the pinning.
        }
    }

    private static String login(SSLSocket socket) throws IOException {
        ObjectTransmission transmission = new DefaultObjectTransmission(
                new JsonObjectAdapter(), new SocketByteTransmission(socket));
        transmission.sendObject(new Request(RequestCode.Login, new LoginInfo("bob", "secret")));

        Response response = (Response) transmission.receiveObject();
        return ((Profile) response.getExtra()).getId();
    }
}
