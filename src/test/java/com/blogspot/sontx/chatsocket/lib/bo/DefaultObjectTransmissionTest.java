package com.blogspot.sontx.chatsocket.lib.bo;

import com.blogspot.sontx.chatsocket.lib.bean.ChatMessage;
import com.blogspot.sontx.chatsocket.lib.bean.LoginInfo;
import com.blogspot.sontx.chatsocket.lib.bean.Request;
import com.blogspot.sontx.chatsocket.lib.bean.RequestCode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DefaultObjectTransmissionTest {
    private final FragmentingPipe pipe = new FragmentingPipe();
    private final ObjectTransmission transmission = new DefaultObjectTransmission(new JsonObjectAdapter(), pipe);

    @Test
    void returnsNullWhenTheStreamEndsBeforeAFrame() throws IOException {
        assertNull(transmission.receiveObject());
    }

    @Test
    void readsAPayloadLargerThanAnyReadBuffer() throws IOException {
        String content = "x".repeat(200_000);

        transmission.sendObject(chatMessage(content));

        Request received = (Request) transmission.receiveObject();
        assertEquals(content, ((ChatMessage) received.getExtra()).getContent());
    }

    @Test
    void keepsConsecutiveMessagesSeparate() throws IOException {
        transmission.sendObject(new Request(RequestCode.Login, new LoginInfo("bob", "secret")));
        transmission.sendObject(new Request(RequestCode.FriendList, null));

        assertEquals(RequestCode.Login, ((Request) transmission.receiveObject()).getCode());
        assertEquals(RequestCode.FriendList, ((Request) transmission.receiveObject()).getCode());
        assertNull(transmission.receiveObject());
    }

    @Test
    void failsWhenAFrameIsTruncated() throws IOException {
        transmission.sendObject(chatMessage("a message that will be cut"));
        pipe.drop(5);

        IOException error = assertThrows(IOException.class, transmission::receiveObject);
        assertNotNull(error.getMessage());
    }

    @Test
    void rejectsAnInvalidLengthPrefix() {
        pipe.write(new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF});

        assertThrows(IOException.class, transmission::receiveObject);
    }

    private static Request chatMessage(String content) {
        return new Request(RequestCode.ChatMessage, new ChatMessage("friend", content));
    }

    /**
     * Byte channel handing out at most {@link #CHUNK} bytes per read, like a real socket does.
     */
    private static final class FragmentingPipe implements ByteTransmission {
        private static final int CHUNK = 97;

        private final Deque<Byte> queue = new ArrayDeque<>();

        @Override
        public void sendBytes(byte[] bytes) {
            write(bytes);
        }

        @Override
        public int receiveBytes(byte[] out, int offset, int length) {
            if (queue.isEmpty()) {
                return -1;
            }
            int count = Math.min(Math.min(length, CHUNK), queue.size());
            for (int i = 0; i < count; i++) {
                out[offset + i] = queue.poll();
            }
            return count;
        }

        @Override
        public void close() {
        }

        void write(byte[] bytes) {
            for (byte b : bytes) {
                queue.add(b);
            }
        }

        void drop(int count) {
            for (int i = 0; i < count; i++) {
                queue.poll();
            }
        }
    }
}
