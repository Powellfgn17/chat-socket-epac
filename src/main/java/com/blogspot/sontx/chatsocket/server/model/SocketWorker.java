package com.blogspot.sontx.chatsocket.server.model;

import com.blogspot.sontx.chatsocket.lib.bean.*;
import com.blogspot.sontx.chatsocket.lib.bo.DefaultObjectTransmission;
import com.blogspot.sontx.chatsocket.lib.bo.JsonObjectAdapter;
import com.blogspot.sontx.chatsocket.lib.bo.SocketByteTransmission;
import com.blogspot.sontx.chatsocket.lib.service.BackgroundService;
import com.blogspot.sontx.chatsocket.lib.utils.StreamUtils;
import com.blogspot.sontx.chatsocket.server.event.*;
import com.blogspot.sontx.chatsocket.server.model.auth.Authenticator;
import com.google.common.eventbus.Subscribe;
import lombok.extern.log4j.Log4j;

import javax.net.ssl.SSLException;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;

/**
 * Default implementation of {@link Worker} based on {@link Socket}.
 * Each {@link SocketWorker} will be started in a separated thread.
 */
@Log4j
public class SocketWorker extends BackgroundService implements Worker {
    /**
     * Maximum time a connection may stay unauthenticated, so a silent peer can not hold a
     * server thread forever. Overridable with {@code -Dchatsocket.auth.timeoutMs}. It has to
     * cover the time a user needs to type his credentials on the login screen.
     */
    private static final int DEFAULT_AUTHENTICATION_TIMEOUT_MS = 120_000;

    private final DefaultObjectTransmission objectTransmission;
    private final Socket socket;
    private final int sessionId;
    private final Authenticator authenticator;
    private final Object lock = new Object();
    private Profile account;
    private volatile boolean closing;
    private volatile boolean alreadyShutdown;

    SocketWorker(Socket socket, int sessionId, Authenticator authenticator) throws IOException {
        objectTransmission = new DefaultObjectTransmission(
                new JsonObjectAdapter(),
                new SocketByteTransmission(socket));
        this.socket = socket;
        this.sessionId = sessionId;
        this.authenticator = authenticator;
    }

    @Override
    public void run() {
        try {
            if (authenticate())
                waitForRequests();
        } catch (Exception e) {
            if (!closing)
                log.error("Error while running worker", e);
        } finally {
            shutdownWorker();
        }
    }

    /**
     * Authenticates the connection before any application request is read.
     *
     * <p>Only login and register frames are accepted while the connection is unauthenticated.
     * Any other request closes the connection instead of being dispatched to the business
     * handlers, so unauthenticated peers can never reach them.</p>
     *
     * <p>The whole phase is bounded by {@link #DEFAULT_AUTHENTICATION_TIMEOUT_MS}: a client that
     * connects and then stays silent is disconnected instead of holding a server thread. Once
     * the connection is authenticated the read timeout is removed, so idle users are not
     * disconnected while chatting.</p>
     *
     * @return {@code true} once the connection is authenticated
     */
    private boolean authenticate() throws IOException {
        long deadline = System.currentTimeMillis() + authenticationTimeoutMs();
        try {
            while (!closing) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    log.warn("Authentication was not completed in time, closing the connection");
                    return false;
                }
                socket.setSoTimeout((int) remaining);

                Object receivedObject = objectTransmission.receiveObject();
                if (receivedObject == null)
                    return false;

                if (!(receivedObject instanceof Request)) {
                    response(Authenticator.failure("Authentication required", null));
                    return false;
                }

                Request request = (Request) receivedObject;
                if (!Authenticator.isAuthenticationRequest(request)) {
                    // Answer with the refused code so the client can tell which request failed.
                    response(Authenticator.failure("Authentication required", request.getCode()));
                    return false;
                }
                Response result = authenticator.authenticate(request, this);
                response(result);

                if (result.getCode() == ResponseCode.OK && request.getCode() == RequestCode.Login)
                    return true;
            }
            return false;
        } catch (SocketTimeoutException e) {
            log.warn("Authentication was not completed in time, closing the connection");
            return false;
        } finally {
            clearReadTimeout();
        }
    }

    private static int authenticationTimeoutMs() {
        return Integer.getInteger("chatsocket.auth.timeoutMs", DEFAULT_AUTHENTICATION_TIMEOUT_MS);
    }

    private void clearReadTimeout() {
        try {
            socket.setSoTimeout(0);
        } catch (IOException ignored) {
            // The connection is already gone.
        }
    }

    /**
     * All incomming requests from a individual client will be received and broadcast to higher layer.
     */
    private void waitForRequests() throws IOException {
        while (!closing) {
            Object receivedObject = objectTransmission.receiveObject();
            if (receivedObject == null)
                break;
            if (receivedObject instanceof Request) {
                post(new RequestReceivedEvent((Request) receivedObject, account, this));
            }
        }
    }

    @Subscribe
    public void onShutdownWorker(ShutdownWorkerEvent event) {
        if (event.getServerSession() == sessionId)
            shutdownWorker();
    }

    private boolean itIsMe(String accountId) {
        synchronized (lock) {
            return account != null && account.getId().equals(accountId);
        }
    }

    private synchronized void shutdownWorker() {
        if (alreadyShutdown) return;

        closing = true;

        StreamUtils.tryCloseStream(objectTransmission);
        Profile profile = account;
        if (profile != null) {
            profile.setState(Profile.STATE_OFFLINE);
            post(new AccountInfoChangedEvent(profile));
        }

        alreadyShutdown = true;

        stop();
    }

    @Subscribe
    public void onForwardChatMessage(ForwardChatMessageEvent event) {
        if (itIsMe(event.getReceiverId())) {
            Response result = new Response();
            result.setRequestCode(RequestCode.ChatMessage);
            try {
                sendChatMessage(event.getForwardMessage());
                result.setCode(ResponseCode.OK);
            } catch (Exception e) {
                logSendFailure("Error while forwarding chat message", e);
                result.setExtra("Friend's connection broken down.");
                result.setCode(ResponseCode.Fail);
                shutdownWorker();
            } finally {
                event.setResponseResult(result);
            }
        }
    }

    private void sendChatMessage(ChatMessage forwardMessage) throws IOException {
        Response response = new Response();
        response.setCode(ResponseCode.OK);
        response.setRequestCode(RequestCode.ChatMessage);
        response.setExtra(forwardMessage);
        response(response);
    }

    @Subscribe
    public void onLookupWorker(LookupWorkerEvent event) {
        if (itIsMe(event.getMatchedAccount().getId())) {
            event.setMatchedWorker(this);
        }
    }

    @Override
    public void response(Object obj) throws IOException {
        try {
            objectTransmission.sendObject(obj);
        } catch (Exception e) {
            shutdownWorker();
            logSendFailure("Error while response to client", e);
            throw e;
        }
    }

    /**
     * Logs a failure to write to a client, without a stack trace when the cause is simply that
     * the peer is gone: a user closing his window is normal, not an error worth a red trace.
     */
    private void logSendFailure(String message, Exception e) {
        if (closing || peerIsGone(e)) {
            log.debug(message + ": the client is no longer connected");
        } else {
            log.error(message, e);
        }
    }

    /**
     * Tells a transport failure caused by a disconnected peer from a genuine protocol error.
     */
    private static boolean peerIsGone(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketException
                    || cause instanceof EOFException
                    || cause instanceof SocketTimeoutException
                    || cause instanceof SSLException) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void setAccount(Profile account) {
        synchronized (lock) {
            this.account = account;
        }
    }

    @Subscribe
    public void onAccountInfoChanged(AccountInfoChangedEvent event) {
        runAsync(() -> {
            if (!itIsMe(event.getProfile().getId())) {
                Response result = new Response();
                result.setCode(ResponseCode.OK);
                result.setRequestCode(RequestCode.FriendInfoUpdated);
                result.setExtra(event.getProfile());
                try {
                    response(result);
                } catch (IOException e) {
                    logSendFailure("Error while broadcast account info changed to workers", e);
                    shutdownWorker();
                }
            }
        });
    }
}
