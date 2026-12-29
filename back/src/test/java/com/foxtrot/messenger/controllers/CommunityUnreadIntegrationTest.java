package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.entity.CommunityMessage;
import com.foxtrot.messenger.repository.CommunityMessageRepository;
import com.foxtrot.messenger.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest
@Transactional
class CommunityUnreadIntegrationTest {
    @Autowired CommunityController controller;
    @Autowired CommunityMessageRepository messages;
    @Autowired JdbcTemplate db;

    @Test void tracksUnreadAndMutedPerMember() {
        UUID community=UUID.randomUUID(), channel=UUID.randomUUID(), user=UUID.randomUUID(), sender=UUID.randomUUID();
        db.update("insert into community_channels(id,community_id,name,type,created_at,platform_blocked) values(?,?,?,'TEXT',now(),false)",channel,community,"test");
        db.update("insert into community_members(id,community_id,user_id,role) values(?,?,?,'MEMBER')",UUID.randomUUID(),community,user);
        var principal=mock(UserPrincipal.class); when(principal.getId()).thenReturn(user);
        var message=new CommunityMessage(); message.setChannelId(channel); message.setSenderId(sender); message.setContent("hello"); message.setCreatedAt(Instant.now());
        messages.saveAndFlush(message);
        var status=controller.channelStatus(principal).stream().filter(s -> s.channelId().equals(channel)).findFirst().orElseThrow();
        assertThat(status.unreadCount()).isEqualTo(1); assertThat(status.muted()).isFalse();
        controller.mute(principal,community,channel,new CommunityController.MuteRequest(true));
        controller.markRead(principal,community,channel,new CommunityController.ReadRequest(message.getId()));
        status=controller.channelStatus(principal).stream().filter(s -> s.channelId().equals(channel)).findFirst().orElseThrow();
        assertThat(status.unreadCount()).isZero(); assertThat(status.muted()).isTrue();
        controller.mute(principal,community,channel,new CommunityController.MuteRequest(false));
        assertThat(controller.channelStatus(principal).stream().filter(s -> s.channelId().equals(channel)).findFirst().orElseThrow().muted()).isFalse();
    }
}
