package com.blogspot.sontx.chatsocket.server.model;

import com.blogspot.sontx.chatsocket.lib.bean.LoginInfo;
import com.blogspot.sontx.chatsocket.lib.bean.RegisterInfo;
import com.blogspot.sontx.chatsocket.lib.bean.Request;
import com.blogspot.sontx.chatsocket.lib.bean.RequestCode;
import com.blogspot.sontx.chatsocket.lib.bean.Response;
import com.blogspot.sontx.chatsocket.lib.bean.ResponseCode;
import com.blogspot.sontx.chatsocket.lib.bo.DefaultObjectTransmission;
import com.blogspot.sontx.chatsocket.lib.bo.JsonObjectAdapter;
import com.blogspot.sontx.chatsocket.lib.bo.ObjectTransmission;
import com.blogspot.sontx.chatsocket.lib.bo.SocketByteTransmission;
import com.blogspot.sontx.chatsocket.lib.utils.Security;
import com.blogspot.sontx.chatsocket.server.event.RequestReceivedEvent;
import com.blogspot.sontx.chatsocket.server.model.account.AccountManagerImpl;
import com.blogspot.sontx.chatsocket.server.model.account.JsonAccountStorage;
import com.blogspot.sontx.chatsocket.server.model.auth.Authenticator;
import com.blogspot.sontx.chatsocket.testsupport.PlatformStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocketWorkerAuthenticationTest {
    @TempDir
    Path directory;

    private PlatformStub platform;
    private Authenticator authenticator;
    private ServerSocket serverSocket;
    private int sessionId;

    @BeforeEach
    void setUp() throws Exception {
        AccountManagerImpl accounts = new AccountManagerImpl(
                new JsonAccountStorage(directory.resolve("user.json").toString()));
        accounts.addAccount("bob", Security.getPasswordHash("secret"), "Bob");

        platform = new PlatformStub();
        authenticator = new Authenticator(accounts);
        authenticator.setPlatform(platform);
        serverSocket = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
    }

    @AfterEach
    void tearDown() throws IOException {
        System.clearProperty("chatsocket.auth.timeoutMs");
        serverSocket.close();
    }

    @Test
    void refusesAnApplicationRequestReceivedBeforeAuthentication() throws Exception {
        ObjectTransmission transmission = connect();

        transmission.sendObject(new Request(RequestCode.FriendList, null));

        Response response = (Response) transmission.receiveObject();
        assertEquals(ResponseCode.Fail, response.getCode());
        assertEquals("Authentication required", response.getExtra());
        assertTrue(dispatchedRequests().isEmpty(), "the frame must not reach the business handlers");
        assertNull(transmission.receiveObject(), "the connection must be closed");
    }

    @Test
    void unlocksTheProtocolOnlyAfterAValidLogin() throws Exception {
        ObjectTransmission transmission = connect();

        transmission.sendObject(new Request(RequestCode.Login, new LoginInfo("bob", "wrong-password")));
        assertEquals(ResponseCode.Fail, ((Response) transmission.receiveObject()).getCode());
        assertTrue(dispatchedRequests().isEmpty());

        transmission.sendObject(new Request(RequestCode.Login, new LoginInfo("bob", "secret")));
        assertEquals(ResponseCode.OK, ((Response) transmission.receiveObject()).getCode());

        transmission.sendObject(new Request(RequestCode.FriendList, null));
        awaitDispatch();
        assertEquals(1, dispatchedRequests().size());
        assertNotNull(dispatchedRequests().get(0).getProfile());
    }

    @Test
    void allowsRegistrationDuringTheHandshakeWithoutAuthenticating() throws Exception {
        ObjectTransmission transmission = connect();

        transmission.sendObject(new Request(RequestCode.Register, new RegisterInfo("eve", "secret2", "Eve")));
        assertEquals(ResponseCode.OK, ((Response) transmission.receiveObject()).getCode());

        transmission.sendObject(new Request(RequestCode.AccountInfo, null));
        Response refused = (Response) transmission.receiveObject();
        assertEquals(ResponseCode.Fail, refused.getCode());
        assertEquals("Authentication required", refused.getExtra());
    }

    @Test
    void closesASilentConnectionWhenTheAuthenticationTimesOut() throws Exception {
        System.setProperty("chatsocket.auth.timeoutMs", "300");
        Socket client = openClient();

        client.setSoTimeout(5_000);
        assertEquals(-1, client.getInputStream().read(),
                "a silent client must be disconnected instead of holding a server thread");
    }

    private ObjectTransmission connect() throws IOException {
        return new DefaultObjectTransmission(new JsonObjectAdapter(),
                new SocketByteTransmission(openClient()));
    }

    private Socket openClient() throws IOException {
        Socket client = new Socket("127.0.0.1", serverSocket.getLocalPort());
        Socket serverSide = serverSocket.accept();

        SocketWorker worker = new SocketWorker(serverSide, ++sessionId, authenticator);
        worker.build(platform);
        Thread thread = new Thread(worker);
        thread.setDaemon(true);
        thread.start();
        return client;
    }

    private List<RequestReceivedEvent> dispatchedRequests() {
        return platform.getEvents().stream()
                .filter(event -> event instanceof RequestReceivedEvent)
                .map(event -> (RequestReceivedEvent) event)
                .collect(Collectors.toList());
    }

    private void awaitDispatch() throws InterruptedException {
        for (int i = 0; i < 100 && dispatchedRequests().isEmpty(); i++) {
            Thread.sleep(20);
        }
    }
}
