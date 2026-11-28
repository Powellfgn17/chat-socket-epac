package com.blogspot.sontx.chatsocket.server.model.auth;

import com.blogspot.sontx.chatsocket.lib.Component;
import com.blogspot.sontx.chatsocket.lib.bean.*;
import com.blogspot.sontx.chatsocket.lib.utils.Security;
import com.blogspot.sontx.chatsocket.server.event.AccountInfoChangedEvent;
import com.blogspot.sontx.chatsocket.server.event.LookupWorkerEvent;
import com.blogspot.sontx.chatsocket.server.model.Worker;
import com.blogspot.sontx.chatsocket.server.model.account.AccountManager;

/**
 * Authenticates a connection before any application request is processed.
 *
 * <p>Only {@link RequestCode#Login} and {@link RequestCode#Register} are accepted here. A
 * successful login binds the account to the {@link Worker}, which is the only way for the rest
 * of the protocol to reach an authenticated state.</p>
 */
public class Authenticator extends Component {
    private final AccountManager accountManager;

    public Authenticator(AccountManager accountManager) {
        this.accountManager = accountManager;
    }

    public static boolean isAuthenticationRequest(Request request) {
        return request != null
                && (request.getCode() == RequestCode.Login || request.getCode() == RequestCode.Register);
    }

    /**
     * Handles a login or register request.
     *
     * @return the response to send back; its extra is the {@link Profile} on success
     */
    public Response authenticate(Request request, Worker sender) {
        switch (request.getCode()) {
            case Login:
                return login(request, sender);
            case Register:
                return register(request);
            default:
                return failure("Authentication required", request.getCode());
        }
    }

    /**
     * Builds a failure response, also used for the frames refused before authentication.
     */
    public static Response failure(String message, RequestCode requestCode) {
        return response(ResponseCode.Fail, requestCode, message);
    }

    private Response login(Request request, Worker sender) {
        if (!(request.getExtra() instanceof LoginInfo)) {
            return failure("Extra must be login info", RequestCode.Login);
        }

        Profile profile = accountManager.findAccountByLoginInfo((LoginInfo) request.getExtra());
        if (profile == null) {
            return failure("Wrong username or password", RequestCode.Login);
        }

        LookupWorkerEvent event = new LookupWorkerEvent();
        event.setMatchedAccount(profile);
        post(event);
        if (event.getMatchedWorker() != null) {
            return failure("Already logged in other place", RequestCode.Login);
        }

        profile.setState(Profile.STATE_ONLINE);
        sender.setAccount(profile);
        post(new AccountInfoChangedEvent(profile));
        return response(ResponseCode.OK, RequestCode.Login, profile);
    }

    private Response register(Request request) {
        if (!(request.getExtra() instanceof RegisterInfo)) {
            return failure("Extra must be register info", RequestCode.Register);
        }

        RegisterInfo registerInfo = (RegisterInfo) request.getExtra();
        if (!Security.checkValidUsername(registerInfo.getUsername())
                || !Security.checkValidPassword(registerInfo.getPassword())
                || !Security.checkValidDisplayName(registerInfo.getDisplayName())) {
            return failure("Invalid register info.", RequestCode.Register);
        }

        String username = registerInfo.getUsername().trim();
        if (accountManager.findAccountByUserName(username) != null) {
            return failure("Username already exists", RequestCode.Register);
        }

        String passwordHash = Security.getPasswordHash(registerInfo.getPassword());
        String displayName = registerInfo.getDisplayName().trim();
        Profile profile = accountManager.addAccount(username, passwordHash, displayName);
        post(new AccountInfoChangedEvent(profile));
        return response(ResponseCode.OK, RequestCode.Register, profile);
    }

    private static Response response(ResponseCode code, RequestCode requestCode, Object extra) {
        Response response = new Response();
        response.setCode(code);
        response.setRequestCode(requestCode);
        response.setExtra(extra);
        return response;
    }
}
