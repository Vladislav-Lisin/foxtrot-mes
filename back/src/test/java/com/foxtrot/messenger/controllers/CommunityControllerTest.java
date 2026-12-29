package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.entity.CommunityChannel;
import com.foxtrot.messenger.entity.CommunityMember;
import com.foxtrot.messenger.repository.*;
import com.foxtrot.messenger.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommunityControllerTest {
    private CommunityRepository communities;
    private CommunityMemberRepository members;
    private CommunityChannelRepository channels;
    private CommunityMessageRepository messages;
    private CommunityController controller;
    private UserPrincipal user;
    private UUID userId;
    private UUID communityId;

    @BeforeEach void setup() {
        communities = mock(CommunityRepository.class); members = mock(CommunityMemberRepository.class);
        channels = mock(CommunityChannelRepository.class); messages = mock(CommunityMessageRepository.class);
        controller = new CommunityController(communities, members, channels, messages, mock(UserRepository.class), mock(com.foxtrot.messenger.services.FileStorageService.class), mock(org.springframework.jdbc.core.JdbcTemplate.class), mock(com.foxtrot.messenger.integration.MediaServiceClient.class));
        user = mock(UserPrincipal.class); userId = UUID.randomUUID(); communityId = UUID.randomUUID();
        when(user.getId()).thenReturn(userId);
    }
    @Test void nonMemberCannotListChannels() {
        assertThrows(AccessDeniedException.class, () -> controller.channels(user, communityId));
        verifyNoInteractions(channels);
    }
    @Test void ordinaryMemberCannotCreateChannel() {
        CommunityMember member = new CommunityMember(); member.setRole("MEMBER");
        when(members.findByCommunityIdAndUserId(communityId, userId)).thenReturn(Optional.of(member));
        assertThrows(AccessDeniedException.class, () -> controller.createChannel(user, communityId, new CommunityController.CreateChannel("test", "TEXT")));
        verifyNoInteractions(channels);
    }
    @Test void messagesCannotCrossCommunityBoundary() {
        CommunityMember member = new CommunityMember(); member.setRole("MEMBER");
        when(members.findByCommunityIdAndUserId(communityId, userId)).thenReturn(Optional.of(member));
        UUID channelId = UUID.randomUUID(); CommunityChannel channel = new CommunityChannel();
        channel.setCommunityId(UUID.randomUUID()); channel.setType("TEXT");
        when(channels.findById(channelId)).thenReturn(Optional.of(channel));
        assertThrows(ResponseStatusException.class, () -> controller.messages(user, communityId, channelId));
        verifyNoInteractions(messages);
    }
    @Test void nonMemberCannotMarkChannelReadOrMute() {
        UUID channelId = UUID.randomUUID();
        assertThrows(AccessDeniedException.class, () -> controller.markRead(user, communityId, channelId, new CommunityController.ReadRequest(UUID.randomUUID())));
        assertThrows(AccessDeniedException.class, () -> controller.mute(user, communityId, channelId, new CommunityController.MuteRequest(true)));
        verifyNoInteractions(channels, messages);
    }
    @Test void nonOwnerCannotChangeSettingsOrRemoveMembers() {
        CommunityMember member = new CommunityMember(); member.setRole("ADMIN");
        when(members.findByCommunityIdAndUserId(communityId, userId)).thenReturn(Optional.of(member));
        assertThrows(AccessDeniedException.class, () -> controller.updateCommunity(user, communityId, new CommunityController.UpdateCommunity("new name")));
        assertThrows(AccessDeniedException.class, () -> controller.removeMember(user, communityId, UUID.randomUUID()));
        verifyNoInteractions(communities);
    }
}
