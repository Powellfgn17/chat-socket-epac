package com.blogspot.sontx.chatsocket.lib.bo;

import com.blogspot.sontx.chatsocket.lib.bean.*;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class JsonObjectAdapterTest {
    private final ObjectAdapter adapter = new JsonObjectAdapter();

    @Test
    void roundTripsALoginRequest() {
        Request request = request(new Request(RequestCode.Login, new LoginInfo("bob", "secret")));

        assertEquals(RequestCode.Login, request.getCode());
        assertEquals(new LoginInfo("bob", "secret"), request.getExtra());
    }

    @Test
    void roundTripsARegisterRequest() {
        Request request = request(new Request(RequestCode.Register, new RegisterInfo("bob", "secret1", "Bob")));

        assertEquals(new RegisterInfo("bob", "secret1", "Bob"), request.getExtra());
    }

    @Test
    void roundTripsAChatMessage() {
        Request request = request(new Request(RequestCode.ChatMessage, new ChatMessage("id-1", "hello")));

        assertEquals(new ChatMessage("id-1", "hello"), request.getExtra());
    }

    @Test
    void keepsTheIdAndTheStateOfAProfile() {
        Request request = request(new Request(RequestCode.UpdateProfile,
                profile("p1", "Bob", "busy", Profile.STATE_ONLINE)));

        Profile sent = (Profile) request.getExtra();
        assertEquals("p1", sent.getId());
        assertEquals("Bob", sent.getDisplayName());
        assertEquals("busy", sent.getStatus());
        assertEquals(Profile.STATE_ONLINE, sent.getState());
    }

    @Test
    void roundTripsANullExtra() {
        Request request = request(new Request(RequestCode.FriendList, null));

        assertEquals(RequestCode.FriendList, request.getCode());
        assertNull(request.getExtra());
    }

    @Test
    void roundTripsAFriendList() {
        Response response = response(build(ResponseCode.OK, RequestCode.FriendList,
                Arrays.asList(profile("p1", "Bob", "online", Profile.STATE_ONLINE),
                        profile("p2", "Eve", "away", Profile.STATE_OFFLINE))));

        List<?> friends = (List<?>) response.getExtra();
        assertEquals(2, friends.size());
        assertEquals("p2", ((Profile) friends.get(1)).getId());
        assertEquals(Profile.STATE_OFFLINE, ((Profile) friends.get(1)).getState());
    }

    @Test
    void roundTripsAFailureMessage() {
        Response response = response(build(ResponseCode.Fail, RequestCode.Login, "Wrong username or password"));

        assertEquals("Wrong username or password", response.getExtra());
    }

    @Test
    void ignoresAClassNameSentByThePeer() {
        assertNull(adapter.bytesToObject("{\"@class\":\"java.lang.Runtime\"}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsMalformedJson() {
        assertNull(adapter.bytesToObject("not json".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void ignoresAnUnknownPayloadType() {
        Request request = request("{\"code\":\"Login\",\"extraType\":\"somethingElse\",\"extra\":{\"a\":1}}");

        assertNotNull(request);
        assertNull(request.getExtra());
    }

    @Test
    void refusesAnUnknownRequestCode() {
        assertNull(adapter.bytesToObject("{\"code\":\"NotACode\"}".getBytes(StandardCharsets.UTF_8)));
    }

    private Request request(Object value) {
        return (Request) adapter.bytesToObject(adapter.objectToBytes(value));
    }

    private Request request(String json) {
        return (Request) adapter.bytesToObject(json.getBytes(StandardCharsets.UTF_8));
    }

    private Response response(Object value) {
        return (Response) adapter.bytesToObject(adapter.objectToBytes(value));
    }

    private static Response build(ResponseCode code, RequestCode requestCode, Object extra) {
        Response response = new Response();
        response.setCode(code);
        response.setRequestCode(requestCode);
        response.setExtra(extra);
        return response;
    }

    private static Profile profile(String id, String displayName, String status, int state) {
        Profile profile = new Profile();
        profile.setId(id);
        profile.setDisplayName(displayName);
        profile.setStatus(status);
        profile.setState(state);
        return profile;
    }
}
