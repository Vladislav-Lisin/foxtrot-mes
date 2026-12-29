package com.foxtrot.messenger.services;

import com.foxtrot.messenger.dto.mapping.UserMapper;
import com.foxtrot.messenger.dto.request.SendMessageRequest;
import com.foxtrot.messenger.entity.*;
import com.foxtrot.messenger.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MessageReferencesTest {
    @Mock HiddenMessageRepository hiddenMessageRepository;
    @Mock ChatInviteRepository inviteRepository;
    @Mock TransactionTemplate transactionTemplate;
    @Mock ChatMemberRepository chatMemberRepository;
    @Mock ChatMessageRepository chatMessageRepository;
    @Mock UserRepository userRepository;
    @Mock ChatsRepository chatsRepository;
    @Mock UserMapper userMapper;
    @Mock MessageRepository messageRepository;
    @Mock BlockService blockService;
    @Mock FileStorageService fileStorageService;
    @Mock PendingUploadRepository pending;
    @InjectMocks ChatService service;
    final UUID user = UUID.randomUUID(), chat = UUID.randomUUID(), sourceId = UUID.randomUUID();
    Message source;
    SendMessageRequest request;
    @BeforeEach void setup() {
        source = new Message();
        ReflectionTestUtils.setField(source, "id", sourceId);
        source.setChatId(chat); source.setSenderId(user); source.setContent("Привет, мир!".getBytes(StandardCharsets.UTF_8));
        source.setCreatedAt(Instant.now()); source.setIsDeleted(false);
        request = new SendMessageRequest(); request.setChatId(chat.toString()); request.setContent("Ответ");
    }
    void writable() {
        when(chatMemberRepository.findByChatIdAndUserId(chat,user)).thenReturn(Optional.of(new ChatMember()));
        when(chatsRepository.findById(chat)).thenReturn(Optional.of(new Chats()));
        when(chatMemberRepository.findByChatId(chat)).thenReturn(List.of());
    }
    void visibleSource() {
        when(messageRepository.findById(sourceId)).thenReturn(Optional.of(source));
        when(chatMemberRepository.existsByChatIdAndUserId(source.getChatId(),user)).thenReturn(true);
    }
    void persist() {
        when(chatMessageRepository.save(any())).thenAnswer(invocation -> {
            Message m = invocation.getArgument(0); ReflectionTestUtils.setField(m,"id",UUID.randomUUID()); return m;
        });
    }
    @Test void savesExactQuoteAndReturnsItInHistory() {
        writable(); visibleSource(); persist(); request.setReplyToId(sourceId); request.setQuoteText("мир");
        var result = service.processMessage(request,user);
        assertThat(result.getReply().text()).isEqualTo("мир");
        assertThat(result.getReply().quote()).isTrue();
        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(chatMessageRepository).save(saved.capture());
        assertThat(saved.getValue().getQuoteText()).isEqualTo("мир");
        assertThat(service.toChatMessage(saved.getValue()).getReply()).isEqualTo(result.getReply());
    }
    @Test void rejectsFabricatedQuote() {
        writable(); visibleSource(); request.setReplyToId(sourceId); request.setQuoteText("Другой текст");
        assertThatThrownBy(() -> service.processMessage(request,user)).isInstanceOf(IllegalArgumentException.class);
        verify(chatMessageRepository,never()).save(any());
    }
    @Test void rejectsReplyFromAnotherChat() {
        writable(); source.setChatId(UUID.randomUUID()); visibleSource(); request.setReplyToId(sourceId);
        assertThatThrownBy(() -> service.processMessage(request,user)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void rejectsForwardWithoutSourceMembership() {
        writable(); when(messageRepository.findById(sourceId)).thenReturn(Optional.of(source)); request.setForwardMessageId(sourceId);
        assertThatThrownBy(() -> service.processMessage(request,user)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(fileStorageService);
    }
    @Test void rejectsHiddenSource() {
        writable(); visibleSource(); when(hiddenMessageRepository.existsByMessageIdAndUserId(sourceId,user)).thenReturn(true);
        request.setForwardMessageId(sourceId);
        assertThatThrownBy(() -> service.processMessage(request,user)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void copiesForwardedMediaAndPreservesOriginalAuthor() {
        writable(); visibleSource(); persist(); source.setForwardAuthor("Алиса"); source.setAttachmentUrl("/uploads/source.jpg"); source.setAttachmentType("IMAGE");
        when(fileStorageService.copyAttachment("/uploads/source.jpg")).thenReturn("/uploads/copy.jpg");
        request.setForwardMessageId(sourceId); request.setContent("Подменённый текст");
        var result = service.processMessage(request,user);
        assertThat(result.getContent()).isEqualTo("Привет, мир!");
        assertThat(result.getForwardAuthor()).isEqualTo("Алиса");
        assertThat(result.getAttachmentUrl()).isEqualTo("/uploads/copy.jpg");
    }
    @Test void canHideForwardAuthor() {
        writable(); visibleSource(); persist(); source.setForwardAuthor("Алиса"); request.setForwardMessageId(sourceId); request.setHideForwardAuthor(true);
        var result = service.processMessage(request,user);
        assertThat(result.getForwardAuthor()).isNull();
        assertThat(result.isForwardProfile()).isFalse();
        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(chatMessageRepository).save(saved.capture());
        assertThat(saved.getValue().getForwardAuthorId()).isNull();
    }
    @Test void forwardUsesTheSourceAuthorIdAndResolvesTheCurrentProfile() {
        writable(); visibleSource(); persist();
        User person = new User();
        ReflectionTestUtils.setField(person, "id", user);
        person.setUsername("Старое имя");
        when(userRepository.findById(user)).thenReturn(Optional.of(person));
        request.setForwardMessageId(sourceId);
        assertThat(service.processMessage(request, user).isForwardProfile()).isTrue();
        ArgumentCaptor<Message> saved = ArgumentCaptor.forClass(Message.class);
        verify(chatMessageRepository).save(saved.capture());
        Message forward = saved.getValue();
        assertThat(forward.getForwardAuthorId()).isEqualTo(user);
        person.setUsername("Новое имя");
        when(messageRepository.findById(forward.getId())).thenReturn(Optional.of(forward));
        assertThat(service.getForwardAuthorProfile(chat, forward.getId(), user).username()).isEqualTo("Новое имя");
    }

    @Test void legacyForwardNameDoesNotGrantProfileAccess() {
        visibleSource();
        when(chatMemberRepository.findByChatIdAndUserId(chat,user)).thenReturn(Optional.of(new ChatMember()));
        source.setForwardAuthor("Пользователь");
        assertThatThrownBy(() -> service.getForwardAuthorProfile(chat, sourceId, user))
                .isInstanceOf(com.foxtrot.messenger.exception.custom.EntityNotFoundException.class);
        verifyNoInteractions(userRepository);
    }

    @Test void deletedOriginalDoesNotExposeQuote() {
        Message reply = new Message(); ReflectionTestUtils.setField(reply,"id",UUID.randomUUID()); reply.setChatId(chat); reply.setSenderId(user);
        reply.setContent("Ответ".getBytes(StandardCharsets.UTF_8)); reply.setReplyToId(sourceId); reply.setQuoteText("мир");
        source.setIsDeleted(true); when(messageRepository.findById(sourceId)).thenReturn(Optional.of(source));
        assertThat(service.toChatMessage(reply).getReply().unavailable()).isTrue();
        assertThat(service.toChatMessage(reply).getReply().text()).isEqualTo("Сообщение удалено");
    }
    @Test void cannotWriteToInactiveChat() {
        ChatMember member = new ChatMember(); member.setLeftAt(Instant.now());
        when(chatMemberRepository.findByChatIdAndUserId(chat,user)).thenReturn(Optional.of(member));
        assertThat(service.processMessage(request,user)).isNull();
        verifyNoInteractions(messageRepository,fileStorageService);
    }
}
