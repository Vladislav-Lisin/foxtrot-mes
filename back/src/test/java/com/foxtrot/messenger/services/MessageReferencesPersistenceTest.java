package com.foxtrot.messenger.services;

import com.foxtrot.messenger.dto.request.SendMessageRequest;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.repository.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.uploads.dir=target/references-test", "server.port=0", "app.private.require-encryption=false"})
@Transactional
class MessageReferencesPersistenceTest {
    @Autowired ChatService service;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired JdbcTemplate db;
    @Autowired EntityManager entityManager;
    @Test void replyAndForwardSurviveReload() {
        User user = new User(); user.setUsername("Reference test"); user.setEmail("ref-test@example.invalid");
        user.setRole(roles.findByName("USER").orElseThrow()); user.setPasswordHash("test-not-a-login"); users.saveAndFlush(user);
        UUID sourceChat=UUID.randomUUID(), targetChat=UUID.randomUUID();
        for (UUID chat : new UUID[]{sourceChat,targetChat}) {
            db.update("insert into chats(id,type,created_at) values (?,'GROUP',now())",chat);
            db.update("insert into chat_members(id,chat_id,user_id) values (?,?,?)",UUID.randomUUID(),chat,user.getId());
        }
        SendMessageRequest send = new SendMessageRequest(); send.setChatId(sourceChat.toString()); send.setContent("Завтра в шесть");
        var original=service.processMessage(send,user.getId());
        send.setReplyToId(UUID.fromString(original.getId())); send.setQuoteText("в шесть"); send.setContent("Договорились");
        var reply=service.processMessage(send,user.getId());
        send=new SendMessageRequest(); send.setChatId(targetChat.toString()); send.setForwardMessageId(UUID.fromString(original.getId()));
        var forwarded=service.processMessage(send,user.getId());
        entityManager.flush(); entityManager.clear();
        var loaded=service.getReferencedMessage(sourceChat,UUID.fromString(reply.getId()),user.getId());
        assertThat(loaded.getReply().text()).isEqualTo("в шесть");
        assertThat(loaded.getReply().messageId()).isEqualTo(original.getId());
        assertThat(service.getReferencedMessage(targetChat,UUID.fromString(forwarded.getId()),user.getId()).getForwardAuthor()).isEqualTo("Reference test");
        assertThat(service.getChatHistory(sourceChat,0,50,user.getId()).getHistory().getContent()).hasSize(2);
    }
}
