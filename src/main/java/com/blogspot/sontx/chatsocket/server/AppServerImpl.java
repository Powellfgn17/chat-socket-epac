package com.blogspot.sontx.chatsocket.server;

import com.blogspot.sontx.chatsocket.AppConfig;
import com.blogspot.sontx.chatsocket.lib.Component;
import com.blogspot.sontx.chatsocket.lib.event.AppShutdownEvent;
import com.blogspot.sontx.chatsocket.lib.platform.Platform;
import com.blogspot.sontx.chatsocket.lib.service.event.ShowMessageBoxEvent;
import com.blogspot.sontx.chatsocket.lib.service.message.MessageType;
import com.blogspot.sontx.chatsocket.lib.utils.StreamUtils;
import com.blogspot.sontx.chatsocket.lib.utils.TlsSupport;
import com.blogspot.sontx.chatsocket.server.event.ServerStatusChangedEvent;
import com.blogspot.sontx.chatsocket.server.event.StartServerEvent;
import com.blogspot.sontx.chatsocket.server.event.StopServerEvent;
import com.blogspot.sontx.chatsocket.server.model.RequestRouter;
import com.blogspot.sontx.chatsocket.server.model.Server;
import com.blogspot.sontx.chatsocket.server.model.SocketServer;
import com.blogspot.sontx.chatsocket.server.model.account.AccountManager;
import com.blogspot.sontx.chatsocket.server.model.account.AccountManagerImpl;
import com.blogspot.sontx.chatsocket.server.model.account.JsonAccountStorage;
import com.blogspot.sontx.chatsocket.server.model.auth.Authenticator;
import com.blogspot.sontx.chatsocket.server.model.handler.RequestHandlerFactory;
import com.blogspot.sontx.chatsocket.server.presenter.MainPresenter;
import com.blogspot.sontx.chatsocket.server.view.LogView;
import com.blogspot.sontx.chatsocket.server.view.MainView;
import com.google.common.eventbus.Subscribe;
import lombok.extern.log4j.Log4j;

import javax.net.ssl.SSLContext;
import java.io.File;
import java.io.IOException;

/**
 * Default implementation of {@link AppServer} that uses:
 * <pre>
 * Connection: tls socket.
 * Store: json file.
 * Serialization: json.
 * Components communication: guava.
 * </pre>
 */
@Log4j
public class AppServerImpl extends Component implements AppServer {
    private AccountManager accountManager;
    private Authenticator authenticator;
    private RequestRouter requestRouter;
    private Server server;

    @Override
    public void start(Platform platform) {
        setPlatform(platform);
        platform.attach(this);
        initializeComponents();
        showUI();
    }

    private void initializeComponents() {
        initializeAccountManager();
        initializeAuthenticator();
        initializeRequestRouter();
    }

    private void initializeAuthenticator() {
        if (accountManager != null) {
            authenticator = new Authenticator(accountManager);
            authenticator.setPlatform(getPlatform());
        }
    }

    private void initializeAccountManager() {
        try {
            accountManager = new AccountManagerImpl(new JsonAccountStorage("user.json"));
        } catch (IOException e) {
            log.error("Error while initializing account manager", e);
            post(new ShowMessageBoxEvent("Can not initialize account manager", AppConfig.getDefault().getAppName(), MessageType.Error));
        }
    }

    private void initializeRequestRouter() {
        if (accountManager != null) {
            requestRouter = new RequestRouter(new RequestHandlerFactory(accountManager, getPlatform())).build(getPlatform());
        }
    }

    private void showUI() {
        Platform platform = getPlatform();
        MainView mainView = platform.getViewFactory().create(MainView.class);
        LogView logView = platform.getViewFactory().create(LogView.class);
        MainPresenter presenter = new MainPresenter(mainView, logView);
        presenter.setPlatform(platform);
        presenter.show();
    }

    @Subscribe
    public void onStartServer(StartServerEvent event) {
        StreamUtils.tryCloseStream(server);
        try {
            startServer(event.getIp(), event.getPort());
            post(new ServerStatusChangedEvent(true));
        } catch (IOException e) {
            log.error("Error while starting server", e);
            post(new ShowMessageBoxEvent(e.getMessage(), AppConfig.getDefault().getAppName(), MessageType.Error));
        }
    }

    private void startServer(String listenOnIp, int port) throws IOException {
        ServerSettings settings = getSetting(ServerSettings.class);
        SSLContext tlsContext = TlsSupport.serverContext(new File(settings.getKeyStoreFile()));

        server = new SocketServer(port, listenOnIp, 100, tlsContext, authenticator).build(getPlatform());
        server.start();

        if (requestRouter != null) {
            requestRouter.start();
        }
    }

    @Subscribe
    public void onStopServer(StopServerEvent event) {
        StreamUtils.tryCloseStream(server);
        if (requestRouter != null) {
            requestRouter.stop();
        }

        post(new ServerStatusChangedEvent(false));
    }

    @Subscribe
    public void onAppShutdown(AppShutdownEvent event) {
        getPlatform().exit();
    }
}
