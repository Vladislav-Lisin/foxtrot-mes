package com.foxtrot.messenger.config;

import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.repository.*;
import com.foxtrot.messenger.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="server.address=127.0.0.1")
class SocketDeliveryTest {
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired RefreshTokenService sessions;
    @Autowired JwtService jwt;
    @Autowired JdbcTemplate db;
    @Autowired SimpMessagingTemplate broker;

    @Test void deliversToAuthenticatedSubscriber() throws Exception {
        UUID chat = UUID.randomUUID();
        User user = new User();
        user.setUsername("socket-" + chat);
        user.setEmail(chat.toString().substring(0,12) + "@example.invalid");
        user.setPasswordHash("disabled");
        user.setRole(roles.findByName("USER").orElseThrow());
        users.saveAndFlush(user);
        var frames = new LinkedBlockingQueue<String>();
        WebSocket socket = null;
        try {
            var session = sessions.create(user);
            db.update("insert into chats(id,type,created_at) values (?,'GROUP',now())", chat);
            db.update("insert into chat_members(id,chat_id,user_id) values (?,?,?)", UUID.randomUUID(),chat,user.getId());
            socket = HttpClient.newHttpClient().newWebSocketBuilder()
                    .header("Origin", "http://localhost:3000")
                    .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/websocket"), new WebSocket.Listener() {
                        @Override public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
                            frames.add(text.toString());
                            ws.request(1);
                            return null;
                        }
                    }).get(5, TimeUnit.SECONDS);
            socket.sendText("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer "
                    + jwt.generateToken(user.getEmail(),session.getId()) + "\n\n\0",true).join();
            assertThat(frames.poll(5,TimeUnit.SECONDS)).startsWith("CONNECTED");
            String topic = "/topic/chat/" + chat;
            socket.sendText("SUBSCRIBE\nid:0\ndestination:" + topic + "\n\n\0", true).join();
            String frame = null;
            for (int i=0; i<20 && frame==null; i++) {
                broker.convertAndSend(topic,Map.of("content","delivery-check"));
                frame = frames.poll(100,TimeUnit.MILLISECONDS);
            }
            assertThat(frame).startsWith("MESSAGE").contains("delivery-check");
        } finally {
            if (socket != null) socket.abort();
            db.update("delete from chat_members where chat_id=?",chat);
            db.update("delete from chats where id=?",chat);
            db.update("delete from refresh_token where user_id=?",user.getId());
            users.deleteById(user.getId());
        }
    }
}
