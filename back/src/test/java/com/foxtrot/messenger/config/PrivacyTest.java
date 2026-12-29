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

@SpringBootTest(properties = {"app.uploads.dir=target/privacy-test", "app.cookie.secure=true",
        "app.otp.storage-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.voice.storage-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
@AutoConfigureMockMvc
@Transactional
class PrivacyTest {
    @Autowired MockMvc mvc;
    @Autowired jakarta.persistence.EntityManager entityManager;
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

    @Autowired com.foxtrot.messenger.services.ChatService chats;

    @Test void uploadQuotaAppliesAcrossRequestsAndResetsAtDayBoundary() throws Exception {
        join();
        String access = "Bearer " + jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        String path = "/chats/" + chat + "/encrypted-attachments";
        var file = new org.springframework.mock.web.MockMultipartFile(
                "file", "private.enc", "application/octet-stream", new byte[32]);
        db.update("insert into upload_budgets(user_id, day, bytes) values (?, current_date, ?)",
                user.getId(), 524288000L - 32);
        mvc.perform(multipart(path).file(file).param("type", "IMAGE").header("Authorization", access))
                .andExpect(status().isOk());
        mvc.perform(multipart(path).file(file).param("type", "IMAGE").header("Authorization", access))
                .andExpect(status().isTooManyRequests());
        db.update("update upload_budgets set day=current_date-1 where user_id=?", user.getId());
        mvc.perform(multipart(path).file(file).param("type", "IMAGE").header("Authorization", access))
                .andExpect(status().isOk());
    }

    @Test void encryptedMessagesAreOpaqueAndBoundToTheChatRoster() throws Exception {
        join();
        String access = "Bearer " + jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        mvc.perform(post("/chats/" + chat + "/messages").header("Authorization", access)
                .contentType("application/json").content("{\"content\":\"plain text\"}"))
                .andExpect(status().isForbidden());
        var envelope = json.createObjectNode();
        var encoder = java.util.Base64.getEncoder();
        envelope.put("iv", encoder.encodeToString(new byte[12]));
        envelope.put("data", encoder.encodeToString(new byte[32]));
        envelope.putObject("keys").put(user.getId().toString(), encoder.encodeToString(new byte[113]));
        String ciphertext = "ft1:" + envelope;
        var body = json.createObjectNode().put("content", ciphertext);
        String endpoint = "/chats/" + chat;
        mvc.perform(post(endpoint + "/messages").header("Authorization", access).contentType("application/json")
                .content(body.toString())).andExpect(status().isOk());
        mvc.perform(get(endpoint + "/history?page=0&size=50").header("Authorization", access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.history.content[0].content").value(ciphertext));
        body.put("quoteText", "secret");
        mvc.perform(post(endpoint + "/messages").header("Authorization", access).contentType("application/json")
                .content(body.toString())).andExpect(status().isBadRequest());
        body.remove("quoteText");
        body.put("content", "ft1:broken");
        mvc.perform(post(endpoint + "/messages").header("Authorization", access).contentType("application/json")
                .content(body.toString())).andExpect(status().isBadRequest());
    }

    @org.springframework.boot.test.mock.mockito.MockBean
    com.foxtrot.messenger.services.EmailSender mail;

    @Test void emailCodeIsRequiredAndWorksOnlyOnce() throws Exception {
        String access = "Bearer " + jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        var codes = org.mockito.ArgumentCaptor.forClass(String.class);
        mvc.perform(post("/settings/two-factor/setup").header("Authorization", access)
                .contentType("application/json").content("{\"password\":\"test-only\"}"))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(mail).sendLoginCode(org.mockito.Mockito.eq(user.getEmail()), codes.capture());
        var enable = json.createObjectNode().put("code", codes.getValue());
        mvc.perform(post("/settings/two-factor/enable").header("Authorization", access)
                .contentType("application/json").content(enable.toString())).andExpect(status().isOk());
        var login = json.createObjectNode().put("email", user.getEmail()).put("password", "test-only");
        mvc.perform(post("/auth/authorization").contentType("application/json").content(login.toString()))
                .andExpect(status().isUnauthorized()).andExpect(header().string("X-Two-Factor", "required"));
        org.mockito.Mockito.verify(mail, org.mockito.Mockito.times(2)).sendLoginCode(org.mockito.Mockito.eq(user.getEmail()), codes.capture());
        login.put("code", codes.getValue());
        mvc.perform(post("/auth/authorization").contentType("application/json").content(login.toString()))
                .andExpect(status().isOk());
        mvc.perform(post("/auth/authorization").contentType("application/json").content(login.toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test void hiddenAccountRejectsForwardProfile() throws Exception {
        join();
        String access = "Bearer " + jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        UUID message = UUID.randomUUID();
        db.update("insert into messages(id,chat_id,sender_id,content,created_at,forward_author,forward_author_id) values (?,?,?,?,now(),?,?)",
                message, chat, user.getId(), new byte[]{1}, user.getUsername(), user.getId());
        String profile = "/chats/" + chat + "/messages/" + message + "/forward-author";
        mvc.perform(get(profile).header("Authorization", access)).andExpect(status().isOk());
        mvc.perform(put("/settings/privacy/hidden").header("Authorization", access).contentType("application/json")
                .content("{\"hidden\":true}")).andExpect(status().isOk());
        entityManager.clear();
        mvc.perform(get(profile).header("Authorization", access)).andExpect(status().isNotFound());
        mvc.perform(get("/chats/" + chat + "/messages/" + message).header("Authorization", access))
                .andExpect(jsonPath("$.forwardProfile").value(false));
    }

    @Test void deletingChatErasesTextQuotesAndForwardMetadata() throws Exception {
        join();
        db.update("update chats set type='PRIVATE' where id=?", chat);
        UUID id = UUID.randomUUID();
        db.update("insert into messages(id,chat_id,sender_id,content,created_at,quote_text,forward_author,forward_author_id) values (?,?,?,?,now(),?,?,?)",
                id, chat, user.getId(), new byte[]{1,2,3}, "quote", "name", user.getId());
        chats.deleteChatForEveryone(chat, user.getId());
        assertThat(db.queryForObject("select count(*) from messages where id=? and is_deleted and octet_length(content)=0 and quote_text is null and forward_author is null and forward_author_id is null", Integer.class, id)).isEqualTo(1);
    }

    private void join() {
        db.update("insert into chat_members(id,chat_id,user_id) values (?,?,?)", UUID.randomUUID(), chat, user.getId());
    }

    private void leave() {
        db.update("update chat_members set left_at=now() where chat_id=?", chat);
    }

    @Test void notificationPreferencesStayWithMembership() throws Exception {
        String access = "Bearer " + jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        UUID community = UUID.randomUUID(), channel = UUID.randomUUID();
        db.update("insert into communities(id,name,owner_id,created_at,public_access) values (?,'Mute test',?,now(),false)", community,user.getId());
        db.update("insert into community_channels(id,community_id,name,type,created_at) values (?,?,'general','TEXT',now())",channel,community);
        String chatMute = "/chats/" + chat + "/mute";
        String serverMute = "/communities/" + community + "/mute";
        mvc.perform(put(chatMute).header("Authorization",access).contentType("application/json").content("{\"muted\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(serverMute).header("Authorization",access).contentType("application/json").content("{\"muted\":true}"))
                .andExpect(status().isForbidden());
        join();
        db.update("update chat_members set role='owner' where chat_id=?",chat);
        db.update("insert into community_members(id,community_id,user_id,role) values (?,?,?,'OWNER')",UUID.randomUUID(),community,user.getId());
        mvc.perform(put(chatMute).header("Authorization",access).contentType("application/json").content("{\"muted\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/chats/all-chats-preview").header("Authorization",access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.allChats[?(@.chatId == '" + chat + "')].notificationsMuted").value(org.hamcrest.Matchers.contains(true)));
        mvc.perform(put(serverMute).header("Authorization",access).contentType("application/json").content("{\"muted\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/communities/muted").header("Authorization",access))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value(community.toString()));
        mvc.perform(put(serverMute).header("Authorization",access).contentType("application/json").content("{\"muted\":false}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/communities/muted").header("Authorization",access)).andExpect(content().json("[]"));
    }

    @Test void croppedCoversStayPrivateToMembers() throws Exception {
        join();
        db.update("update chat_members set role='owner' where chat_id=?",chat);
        UUID community = UUID.randomUUID(), channel = UUID.randomUUID();
        db.update("insert into communities(id,name,owner_id,created_at,public_access) values (?,'Cover test',?,now(),false)",community,user.getId());
        db.update("insert into community_members(id,community_id,user_id,role) values (?,?,?,'OWNER')",UUID.randomUUID(),community,user.getId());
        db.update("insert into community_channels(id,community_id,name,type,created_at) values (?,?,'general','TEXT',now())",channel,community);
        String token = jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        var cookie = new jakarta.servlet.http.Cookie("ft_media",token);
        var image = new org.springframework.mock.web.MockMultipartFile("file","crop.png","image/png",new byte[]{1,2,3});
        for (String endpoint : new String[]{"/chats/" + chat + "/cover", "/communities/" + community + "/channels/" + channel + "/cover"}) {
            var response = mvc.perform(multipart(endpoint).file(image).header("Authorization","Bearer " + token))
                    .andExpect(status().isOk()).andReturn().getResponse();
            var payload = json.readTree(response.getContentAsString());
            String url = payload.has("url") ? payload.get("url").asText() : payload.get("coverUrl").asText();
            try {
                entityManager.flush();
                mvc.perform(get(url)).andExpect(status().isNotFound());
                mvc.perform(get(url).cookie(cookie)).andExpect(status().isOk()).andExpect(content().bytes(new byte[]{1,2,3}));
                mvc.perform(delete(endpoint).header("Authorization","Bearer " + token)).andExpect(status().is2xxSuccessful());
                entityManager.flush();
                mvc.perform(get(url).cookie(cookie)).andExpect(status().isNotFound());
            } finally { Files.deleteIfExists(Path.of("target/privacy-test",url.substring("/uploads/".length()))); }
        }
    }

    @Test void voiceMessagesAreEncryptedAndRestrictedToLiveMembership() throws Exception {
        byte[] audio = "voice fixture, raw audio must not be stored".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String token = jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        String access = "Bearer " + token;
        var cookie = new jakarta.servlet.http.Cookie("ft_media", token);
        String endpoint = "/chats/" + chat;
        // Exercise the historical server-side audio format only in this compatibility fixture.
        try {
            org.springframework.test.util.ReflectionTestUtils.setField(chats, "requireEncryption", false);
            mvc.perform(post(endpoint + "/voice").header("Authorization", access).contentType("audio/webm").content(audio))
                    .andExpect(status().isForbidden());

            join();
            var upload = mvc.perform(post(endpoint + "/voice").header("Authorization", access).contentType("audio/webm").content(audio))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.type").value("AUDIO")).andReturn().getResponse();
            String url = json.readTree(upload.getContentAsString()).get("url").asText();
            Path original = Path.of("target/privacy-test", url.substring("/uploads/".length()));
            Path forwarded = null;
            try {
                byte[] stored = Files.readAllBytes(original);
                assertThat(stored).isNotEqualTo(audio);
                assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                        .doesNotContain(new String(audio, java.nio.charset.StandardCharsets.UTF_8));
                mvc.perform(get(url).cookie(cookie)).andExpect(status().isNotFound());

                var sent = mvc.perform(post(endpoint + "/messages").header("Authorization", access).contentType("application/json")
                                .content(json.createObjectNode().put("attachmentUrl", url).toString()))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.attachmentType").value("AUDIO")).andReturn().getResponse();
                String messageId = json.readTree(sent.getContentAsString()).get("id").asText();
                mvc.perform(get(url)).andExpect(status().isNotFound());
                mvc.perform(get(url).cookie(cookie)).andExpect(status().isOk())
                        .andExpect(content().contentType("audio/webm")).andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(content().bytes(audio));
                mvc.perform(get(url).cookie(cookie).header("Range", "bytes=0-4")).andExpect(status().isPartialContent())
                        .andExpect(content().bytes(java.util.Arrays.copyOf(audio, 5)));

                var forward = mvc.perform(post(endpoint + "/messages").header("Authorization", access).contentType("application/json")
                                .content(json.createObjectNode().put("forwardMessageId", messageId).toString()))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.attachmentType").value("AUDIO")).andReturn().getResponse();
                String forwardUrl = json.readTree(forward.getContentAsString()).get("attachmentUrl").asText();
                forwarded = Path.of("target/privacy-test", forwardUrl.substring("/uploads/".length()));
                assertThat(forwardUrl).isNotEqualTo(url);
                assertThat(Files.readAllBytes(forwarded)).isNotEqualTo(stored);
                mvc.perform(get(forwardUrl).cookie(cookie)).andExpect(status().isOk()).andExpect(content().bytes(audio));

                leave();
                mvc.perform(get(url).cookie(cookie)).andExpect(status().isNotFound());
                mvc.perform(get(forwardUrl).cookie(cookie)).andExpect(status().isNotFound());
            } finally {
                Files.deleteIfExists(original);
                if (forwarded != null) Files.deleteIfExists(forwarded);
            }
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(chats, "requireEncryption", true);
        }
    }

    @Test void voiceInAChannelUsesTheSameProtectedStorage() throws Exception {
        UUID community = UUID.randomUUID(), channel = UUID.randomUUID();
        db.update("insert into communities(id,name,owner_id,created_at,public_access) values (?,'Voice test',?,now(),false)", community,user.getId());
        db.update("insert into community_channels(id,community_id,name,type,created_at) values (?,?,'general','TEXT',now())",channel,community);
        String token = jwt.generateToken(user.getEmail(), sessions.create(user).getId());
        var cookie = new jakarta.servlet.http.Cookie("ft_media", token);
        String endpoint = "/communities/" + community + "/channels/" + channel + "/messages/voice";
        byte[] audio = {1, 2, 3, 4};
        mvc.perform(post(endpoint).header("Authorization", "Bearer " + token).contentType("audio/ogg").content(audio))
                .andExpect(status().isForbidden());
        db.update("insert into community_members(id,community_id,user_id,role) values (?,?,?,'MEMBER')",
                UUID.randomUUID(), community, user.getId());
        var response = mvc.perform(post(endpoint).header("Authorization", "Bearer " + token).contentType("audio/ogg").content(audio))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.attachmentType").value("AUDIO")).andReturn().getResponse();
        String url = json.readTree(response.getContentAsString()).get("attachmentUrl").asText();
        Path file = Path.of("target/privacy-test",url.substring("/uploads/".length()));
        try {
            entityManager.flush();
            assertThat(Files.readAllBytes(file)).isNotEqualTo(audio);
            mvc.perform(get(url)).andExpect(status().isNotFound());
            mvc.perform(get(url).cookie(cookie)).andExpect(status().isOk()).andExpect(content().bytes(audio))
                    .andExpect(content().contentType("audio/ogg"));
        } finally { Files.deleteIfExists(file); }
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
