package com.foxtrot.messenger.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.repository.*;
import com.foxtrot.messenger.security.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.*;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.uploads.dir=target/privacy-test", "app.cookie.secure=true"})
@AutoConfigureMockMvc
@Transactional
class PrivacyTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired RefreshTokenService sessions;
    @Autowired JwtService jwt;
    @Autowired WebSocketAuthInterceptor ws;
    @Autowired ObjectMapper json;
    User user;
    UUID chat = UUID.randomUUID();

    @BeforeEach void setup() {
        user = new User();
        user.setUsername("privacy-test");
        user.setEmail("privacy@example.invalid");
        user.setRole(roles.findByName("USER").orElseThrow());
        user.setPasswordHash(new BCryptPasswordEncoder().encode("test-only"));
        users.saveAndFlush(user);
        db.update("insert into chats(id,type,created_at) values (?,'GROUP',now())", chat);
    }

    private void join() {
        db.update("insert into chat_members(id,chat_id,user_id) values (?,?,?)", UUID.randomUUID(), chat, user.getId());
    }

    private void leave() {
        db.update("update chat_members set left_at=now() where chat_id=?", chat);
    }

    @Test void cookiesRotationAndLogout() throws Exception {
        var res = mvc.perform(post("/auth/authorization").contentType("application/json")
                .content("{\"email\":\"privacy@example.invalid\",\"password\":\"test-only\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(cookie().httpOnly("ft_refresh",true)).andExpect(cookie().secure("ft_refresh",true))
                .andReturn().getResponse();
        users.flush();
        var refresh = res.getCookie("ft_refresh");
        String access = "Bearer " + json.readTree(res.getContentAsString()).get("accessToken").asText();
        assertThat(db.queryForObject("select token from refresh_token where user_id=?",String.class,user.getId()))
                .isNotEqualTo(refresh.getValue()).hasSize(64);
        mvc.perform(post("/auth/refresh").cookie(refresh)).andExpect(status().is4xxClientError());
        mvc.perform(post("/auth/refresh").header("X-Foxtrot","1").header("Origin","https://untrusted.invalid")
                .cookie(refresh)).andExpect(status().isForbidden());
        var next = mvc.perform(post("/auth/refresh").header("X-Foxtrot","1").cookie(refresh))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("ft_refresh");
        assertThat(next.getValue()).isNotEqualTo(refresh.getValue());
        mvc.perform(get("/auth/sessions").header("Authorization",access))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].current").value(true));
        mvc.perform(post("/auth/logout").header("X-Foxtrot","1").cookie(next)).andExpect(status().isNoContent());
        mvc.perform(get("/auth/me").header("Authorization",access)).andExpect(status().isUnauthorized());
    }

    @Test void attachmentRequiresCurrentMembership() throws Exception {
        String name = UUID.randomUUID() + ".png";
        String url = "/uploads/" + name;
        var path = Path.of("target/privacy-test", name);
        var cookie = new jakarta.servlet.http.Cookie("ft_media", jwt.generateToken(user.getEmail(), sessions.create(user).getId()));
        Files.write(path, new byte[]{1,2,3});
        try {
            db.update("insert into messages(id,chat_id,sender_id,content,created_at,attachment_url) values (?,?,?,?,now(),?)",
                    UUID.randomUUID(), chat, user.getId(), new byte[]{1}, url);
            mvc.perform(get(url)).andExpect(status().isNotFound());
            mvc.perform(get(url).cookie(cookie)).andExpect(status().isNotFound());
            join();
            mvc.perform(get(url).cookie(cookie)).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control","no-store")).andExpect(content().bytes(new byte[]{1,2,3}));
            mvc.perform(get(url).cookie(cookie).header("Range","bytes=0-1")).andExpect(status().isPartialContent());
            leave();
            mvc.perform(get(url).cookie(cookie)).andExpect(status().isNotFound());
        } finally { Files.deleteIfExists(path); }
    }

    @Test void socketChecksBothSubscriptionAndDelivery() {
        String id = UUID.randomUUID().toString();
        String dest = "/topic/chat/" + chat;
        var connect = StompHeaderAccessor.create(StompCommand.CONNECT);
        connect.setSessionId(id);
        connect.setLeaveMutable(true);
        var frame = MessageBuilder.createMessage(new byte[0],connect.getMessageHeaders());
        assertThatThrownBy(() -> ws.preSend(frame,null)).isInstanceOf(MessagingException.class);
        var session = sessions.create(user);
        connect.setNativeHeader("Authorization","Bearer " + jwt.generateToken(user.getEmail(),session.getId()));
        ws.preSend(frame,null);
        var sub = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        sub.setUser(connect.getUser());
        sub.setSessionId(id);
        sub.setDestination(dest);
        var request = MessageBuilder.createMessage(new byte[0],sub.getMessageHeaders());
        assertThatThrownBy(() -> ws.preSend(request,null)).isInstanceOf(MessagingException.class);
        join();
        assertThat(ws.preSend(request,null)).isNotNull();
        var send = StompHeaderAccessor.create(StompCommand.SEND);
        send.setSessionId(id);
        send.setUser(connect.getUser());
        send.setDestination(dest);
        assertThatThrownBy(() -> ws.preSend(MessageBuilder.createMessage(new byte[0],send.getMessageHeaders()),null))
                .isInstanceOf(MessagingException.class);
        var out = StompHeaderAccessor.create(StompCommand.MESSAGE);
        out.setSessionId(id);
        out.setDestination(dest);
        var delivery = MessageBuilder.createMessage(new byte[0],out.getMessageHeaders());
        assertThat(ws.outbound().preSend(delivery,null)).isNotNull();
        leave();
        assertThat(ws.outbound().preSend(delivery,null)).isNull();
        sessions.end(user.getId(),session.getId());
        assertThatThrownBy(() -> ws.preSend(request,null)).isInstanceOf(MessagingException.class);
    }
}
