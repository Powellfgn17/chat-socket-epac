package com.blogspot.sontx.chatsocket.lib.bo;

import com.blogspot.sontx.chatsocket.lib.bean.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Converts protocol messages to JSON and back.
 *
 * <p>Only {@link Request} and {@link Response} are accepted. The type of the {@code extra}
 * payload is carried by a short symbolic name ({@code extraType}), never by a class name, and
 * an unknown name is ignored: a peer can not make the other side instantiate an arbitrary
 * class.</p>
 */
public class JsonObjectAdapter implements ObjectAdapter {
    private static final String CODE = "code";
    private static final String REQUEST_CODE = "requestCode";
    private static final String EXTRA = "extra";
    private static final String EXTRA_TYPE = "extraType";

    private static final String TEXT = "text";
    private static final String PROFILE = "profile";
    private static final String PROFILES = "profiles";
    private static final String CHAT_MESSAGE = "chatMessage";
    private static final String LOGIN_INFO = "loginInfo";
    private static final String REGISTER_INFO = "registerInfo";
    private static final String UPDATE_PASSWORD = "updatePassword";

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public byte[] objectToBytes(Object obj) {
        try {
            if (obj instanceof Request) {
                return mapper.writeValueAsBytes(toNode((Request) obj));
            } else if (obj instanceof Response) {
                return mapper.writeValueAsBytes(toNode((Response) obj));
            }
        } catch (IOException e) {
            // Reported to the caller by returning null: sendObject turns it into an IOException.
        }
        return null;
    }

    @Override
    public Object bytesToObject(byte[] bytes) {
        try {
            JsonNode node = mapper.readTree(bytes);
            if (node == null || !node.isObject()) {
                return null;
            }
            return node.has(REQUEST_CODE) ? toResponse(node) : toRequest(node);
        } catch (IOException e) {
            return null;
        }
    }

    private ObjectNode toNode(Request request) {
        ObjectNode node = mapper.createObjectNode();
        putEnum(node, CODE, request.getCode());
        putExtra(node, request.getExtra());
        return node;
    }

    private ObjectNode toNode(Response response) {
        ObjectNode node = mapper.createObjectNode();
        putEnum(node, CODE, response.getCode());
        putEnum(node, REQUEST_CODE, response.getRequestCode());
        putExtra(node, response.getExtra());
        return node;
    }

    private void putExtra(ObjectNode node, Object extra) {
        String type = extraType(extra);
        if (type != null) {
            node.put(EXTRA_TYPE, type);
        }
        node.set(EXTRA, extraToNode(extra));
    }

    private static String extraType(Object extra) {
        if (extra instanceof String) {
            return TEXT;
        } else if (extra instanceof Profile) {
            return PROFILE;
        } else if (extra instanceof List) {
            return PROFILES;
        } else if (extra instanceof ChatMessage) {
            return CHAT_MESSAGE;
        } else if (extra instanceof LoginInfo) {
            return LOGIN_INFO;
        } else if (extra instanceof RegisterInfo) {
            return REGISTER_INFO;
        } else if (extra instanceof UpdatePassword) {
            return UPDATE_PASSWORD;
        }
        return null;
    }

    private JsonNode extraToNode(Object extra) {
        if (extra == null) {
            return NullNode.getInstance();
        }
        if (extra instanceof Profile) {
            return toNode((Profile) extra);
        }
        if (extra instanceof List) {
            ArrayNode array = mapper.createArrayNode();
            for (Object item : (List<?>) extra) {
                if (item instanceof Profile) {
                    array.add(toNode((Profile) item));
                }
            }
            return array;
        }
        if (extra instanceof String) {
            return mapper.getNodeFactory().textNode((String) extra);
        }
        return mapper.valueToTree(extra);
    }

    /**
     * {@link Profile#getId()} and {@link Profile#getState()} are ignored by the account store
     * mapper, but the protocol needs them, so they are written explicitly here.
     */
    private ObjectNode toNode(Profile profile) {
        ObjectNode node = mapper.createObjectNode();
        node.put("id", profile.getId());
        node.put("displayName", profile.getDisplayName());
        node.put("status", profile.getStatus());
        node.put("state", profile.getState());
        return node;
    }

    private Request toRequest(JsonNode node) throws IOException {
        Request request = new Request();
        request.setCode(toEnum(RequestCode.class, node.path(CODE).asText(null)));
        if (request.getCode() == null) {
            return null;
        }
        request.setExtra(extraFromNode(node));
        return request;
    }

    private Response toResponse(JsonNode node) throws IOException {
        Response response = new Response();
        response.setCode(toEnum(ResponseCode.class, node.path(CODE).asText(null)));
        if (response.getCode() == null) {
            return null;
        }
        response.setRequestCode(toEnum(RequestCode.class, node.path(REQUEST_CODE).asText(null)));
        response.setExtra(extraFromNode(node));
        return response;
    }

    private Object extraFromNode(JsonNode node) throws IOException {
        JsonNode extra = node.get(EXTRA);
        String type = node.path(EXTRA_TYPE).asText(null);
        if (type == null || extra == null || extra.isNull()) {
            return null;
        }

        switch (type) {
            case TEXT:
                return extra.asText();
            case PROFILE:
                return profileFromNode(extra);
            case PROFILES:
                return profilesFromNode(extra);
            case CHAT_MESSAGE:
                return mapper.treeToValue(extra, ChatMessage.class);
            case LOGIN_INFO:
                return mapper.treeToValue(extra, LoginInfo.class);
            case REGISTER_INFO:
                return mapper.treeToValue(extra, RegisterInfo.class);
            case UPDATE_PASSWORD:
                return mapper.treeToValue(extra, UpdatePassword.class);
            default:
                // Unknown payload type: ignore it rather than instantiating anything.
                return null;
        }
    }

    private List<Profile> profilesFromNode(JsonNode node) {
        List<Profile> profiles = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) {
                profiles.add(profileFromNode(item));
            }
        }
        return profiles;
    }

    private Profile profileFromNode(JsonNode node) {
        Profile profile = new Profile();
        profile.setId(node.path("id").asText(null));
        profile.setDisplayName(node.path("displayName").asText(null));
        profile.setStatus(node.path("status").asText(null));
        profile.setState(node.path("state").asInt(Profile.STATE_OFFLINE));
        return profile;
    }

    private static void putEnum(ObjectNode node, String field, Enum<?> value) {
        if (value != null) {
            node.put(field, value.name());
        } else {
            node.putNull(field);
        }
    }

    private static <E extends Enum<E>> E toEnum(Class<E> type, String name) {
        if (name == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
