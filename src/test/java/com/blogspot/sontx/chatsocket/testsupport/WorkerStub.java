package com.blogspot.sontx.chatsocket.testsupport;

import com.blogspot.sontx.chatsocket.lib.bean.Profile;
import com.blogspot.sontx.chatsocket.server.model.Worker;

import java.util.ArrayList;
import java.util.List;

/**
 * Worker stub recording what would have been sent to a client.
 */
public class WorkerStub implements Worker {
    private final List<Object> responses = new ArrayList<>();
    private volatile Profile account;

    @Override
    public void start() {
    }

    @Override
    public void response(Object obj) {
        responses.add(obj);
    }

    @Override
    public void setAccount(Profile account) {
        this.account = account;
    }

    public Profile getAccount() {
        return account;
    }

    public List<Object> getResponses() {
        return responses;
    }
}
