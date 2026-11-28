package com.blogspot.sontx.chatsocket.testsupport;

import com.blogspot.sontx.chatsocket.lib.platform.Platform;
import com.blogspot.sontx.chatsocket.lib.settings.SettingsLoader;
import com.blogspot.sontx.chatsocket.lib.thread.ThreadInvoker;
import com.blogspot.sontx.chatsocket.lib.view.ViewFactory;
import com.blogspot.sontx.chatsocket.server.event.LookupWorkerEvent;
import com.blogspot.sontx.chatsocket.server.model.Worker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Platform stub that records posted events instead of dispatching them on an event bus.
 */
public class PlatformStub implements Platform {
    private final List<Object> events = Collections.synchronizedList(new ArrayList<>());
    private volatile Worker lookupResponse;

    /**
     * Makes every {@link LookupWorkerEvent} report the given worker as the one already logged
     * in with the account.
     */
    public void respondToLookupWith(Worker worker) {
        lookupResponse = worker;
    }

    public List<Object> getEvents() {
        synchronized (events) {
            return new ArrayList<>(events);
        }
    }

    public void clearEvents() {
        events.clear();
    }

    @Override
    public void postEvent(Object event) {
        events.add(event);
        Worker worker = lookupResponse;
        if (worker != null && event instanceof LookupWorkerEvent) {
            ((LookupWorkerEvent) event).setMatchedWorker(worker);
        }
    }

    @Override
    public ViewFactory getViewFactory() {
        return null;
    }

    @Override
    public ThreadInvoker getThreadInvoker() {
        return null;
    }

    @Override
    public SettingsLoader getSettings() {
        return null;
    }

    @Override
    public void attach(Object service) {
    }

    @Override
    public void detach(Object service) {
    }

    @Override
    public void exit() {
    }
}
