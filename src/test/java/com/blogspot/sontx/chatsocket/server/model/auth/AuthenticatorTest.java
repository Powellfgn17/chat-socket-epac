package com.blogspot.sontx.chatsocket.server.model.auth;

import com.blogspot.sontx.chatsocket.lib.bean.LoginInfo;
import com.blogspot.sontx.chatsocket.lib.bean.Profile;
import com.blogspot.sontx.chatsocket.lib.bean.RegisterInfo;
import com.blogspot.sontx.chatsocket.lib.bean.Request;
import com.blogspot.sontx.chatsocket.lib.bean.RequestCode;
import com.blogspot.sontx.chatsocket.lib.bean.Response;
import com.blogspot.sontx.chatsocket.lib.bean.ResponseCode;
import com.blogspot.sontx.chatsocket.lib.utils.Security;
import com.blogspot.sontx.chatsocket.server.model.account.AccountManagerImpl;
import com.blogspot.sontx.chatsocket.server.model.account.JsonAccountStorage;
import com.blogspot.sontx.chatsocket.testsupport.PlatformStub;
import com.blogspot.sontx.chatsocket.testsupport.WorkerStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class AuthenticatorTest {
    @TempDir
    Path directory;

    private final PlatformStub platform = new PlatformStub();
    private final WorkerStub worker = new WorkerStub();
    private Authenticator authenticator;

    @BeforeEach
    void setUp() throws Exception {
        AccountManagerImpl accounts = new AccountManagerImpl(
                new JsonAccountStorage(directory.resolve("user.json").toString()));
        accounts.addAccount("bob", Security.getPasswordHash("secret"), "Bob");

        authenticator = new Authenticator(accounts);
        authenticator.setPlatform(platform);
    }

    @Test
    void rejectsAWrongPassword() {
        Response response = login("bob", "wrong-password");

        assertEquals(ResponseCode.Fail, response.getCode());
        assertEquals("Wrong username or password", response.getExtra());
        assertNull(worker.getAccount());
    }

    @Test
    void acceptsAValidLoginAndBindsTheAccountToTheWorker() {
        Response response = login("bob", "secret");

        assertEquals(ResponseCode.OK, response.getCode());
        Profile profile = (Profile) response.getExtra();
        assertNotNull(profile.getId());
        assertEquals("Bob", profile.getDisplayName());
        assertEquals(Profile.STATE_ONLINE, profile.getState());
        assertSame(profile, worker.getAccount());
    }

    @Test
    void refusesAnAccountAlreadyLoggedInElsewhere() {
        platform.respondToLookupWith(new WorkerStub());

        Response response = login("bob", "secret");

        assertEquals(ResponseCode.Fail, response.getCode());
        assertEquals("Already logged in other place", response.getExtra());
        assertNull(worker.getAccount());
    }

    @Test
    void registersANewAccountWithoutAuthenticatingIt() {
        Response response = authenticate(new Request(RequestCode.Register,
                new RegisterInfo("eve", "secret2", "Eve")));

        assertEquals(ResponseCode.OK, response.getCode());
        assertEquals("Eve", ((Profile) response.getExtra()).getDisplayName());
        assertNull(worker.getAccount());
    }

    @Test
    void rejectsAnInvalidDisplayNameOnRegistration() {
        Response response = authenticate(new Request(RequestCode.Register,
                new RegisterInfo("eve", "secret2", "ab")));

        assertEquals(ResponseCode.Fail, response.getCode());
        assertEquals("Invalid register info.", response.getExtra());
    }

    @Test
    void rejectsADuplicateUsername() {
        Response response = authenticate(new Request(RequestCode.Register,
                new RegisterInfo("bob", "secret2", "Bobby")));

        assertEquals(ResponseCode.Fail, response.getCode());
        assertEquals("Username already exists", response.getExtra());
    }

    @Test
    void rejectsAnApplicationRequestDuringTheHandshake() {
        Response response = authenticate(new Request(RequestCode.FriendList, null));

        assertEquals(ResponseCode.Fail, response.getCode());
        assertEquals("Authentication required", response.getExtra());
    }

    private Response login(String username, String password) {
        return authenticate(new Request(RequestCode.Login, new LoginInfo(username, password)));
    }

    private Response authenticate(Request request) {
        return authenticator.authenticate(request, worker);
    }
}
