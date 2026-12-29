package com.foxtrot.messenger.services;

import com.foxtrot.messenger.logging.Activity;
import com.foxtrot.messenger.dto.mapping.UserMapper;
import com.foxtrot.messenger.dto.request.ChatFinderRequest;
import com.foxtrot.messenger.dto.request.SendMessageRequest;
import com.foxtrot.messenger.dto.response.ChatPreviewDTO;
import com.foxtrot.messenger.dto.response.ChatFinderResponse;
import com.foxtrot.messenger.dto.response.GetChatHistoryResponse;
import com.foxtrot.messenger.dto.response.ForwardAuthorProfile;
import com.foxtrot.messenger.dto.response.MessageResponse;
import com.foxtrot.messenger.dto.response.UserResponse;
import com.foxtrot.messenger.entity.ChatMember;
import com.foxtrot.messenger.entity.HiddenMessage;
import com.foxtrot.messenger.dto.response.GroupMemberDTO;
import com.foxtrot.messenger.entity.ChatInvite;
import com.foxtrot.messenger.repository.ChatInviteRepository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.stream.Collectors;

import com.foxtrot.messenger.entity.Chats;
import com.foxtrot.messenger.entity.Message;
import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.repository.HiddenMessageRepository;
import com.foxtrot.messenger.exception.custom.EntityAlreadyExistsException;
import com.foxtrot.messenger.exception.custom.EntityNotFoundException;
import com.foxtrot.messenger.model.ChatMessage;
import com.foxtrot.messenger.model.MessageStatus;
import com.foxtrot.messenger.repository.*;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

import static com.foxtrot.messenger.entity.ChatType.GROUP;
import static com.foxtrot.messenger.entity.ChatType.PRIVATE;

@Service
public class ChatService {

    // "В сети", если lastSeen свежее этого порога - см. JwtAuthenticationFilter.touchLastSeen,
    // который и поддерживает lastSeen свежим на каждый аутентифицированный запрос.
    // Пинги приходят каждые 20 секунд, lastSeen пишется не реже чем раз в 15 секунд - так статус
    // не мигает, а человек переходит в "был(а)" примерно через минуту после выхода.
    private static final Duration ONLINE_THRESHOLD = Duration.ofMinutes(1);
    // Редактировать сообщение можно в течение этого срока после отправки
    private static final Duration EDIT_WINDOW = Duration.ofHours(24);
    private static final String EMPTY_CHAT_PREVIEW = "здесь пока ничего нет";

    private final ChatMemberRepository chatMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final ChatsRepository chatsRepository;
    private final UserMapper userMapper;
    private final MessageRepository messageRepository;
    private final BlockService blockService;
    private final PendingUploadRepository pending;
    @org.springframework.beans.factory.annotation.Value("${app.private.require-encryption:true}")
    private boolean requireEncryption;

    private void requireLegacyWrite() {
        if (requireEncryption) throw new AccessDeniedException("Для отправки требуется сквозное шифрование");
    }
    @org.springframework.beans.factory.annotation.Autowired
    private PrivateMessages privateMessages;
    private final FileStorageService fileStorageService;
    private final HiddenMessageRepository hiddenMessageRepository;
    private final ChatInviteRepository inviteRepository;
    private final TransactionTemplate transactionTemplate;

    public ChatService(HiddenMessageRepository hiddenMessageRepository,
                       ChatInviteRepository inviteRepository,
                       TransactionTemplate transactionTemplate,
                       ChatMemberRepository chatMemberRepository,
                       ChatMessageRepository chatMessageRepository,
                       UserRepository userRepository,
                       ChatsRepository chatsRepository,
                       UserMapper userMapper,
                       MessageRepository messageRepository,
                       BlockService blockService,
                       FileStorageService fileStorageService, PendingUploadRepository pending) {
        this.pending = pending;
        this.hiddenMessageRepository = hiddenMessageRepository;
        this.inviteRepository = inviteRepository;
        this.transactionTemplate = transactionTemplate;
        this.chatMemberRepository = chatMemberRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.chatsRepository = chatsRepository;
        this.userMapper = userMapper;
        this.messageRepository = messageRepository;
        this.blockService = blockService;
        this.fileStorageService = fileStorageService;
    }



    public GetChatHistoryResponse getChatHistory(UUID chatId, int page, int size, UUID senderId){
        chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));

        if (!chatMemberRepository.existsByChatIdAndUserId(chatId, senderId)) {
            throw new AccessDeniedException("Access denied to this chat");
        }

        PageRequest pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(100, Math.max(size, 1)),
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        Page<MessageResponse> history = messageRepository.findVisibleByChatId(chatId, senderId, pageable)
                .map(this::toMessageResponse);

        GetChatHistoryResponse response = new GetChatHistoryResponse();
        response.setHistory(history);
        return response;
    }

    public GetChatHistoryResponse searchMessages(UUID chatId, String term, int page, int size, UUID senderId) {
        if (!chatMemberRepository.existsByChatIdAndUserId(chatId, senderId)) {
            throw new AccessDeniedException("Access denied to this chat");
        }

        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(100, Math.max(size, 1)));

        Page<MessageResponse> results = messageRepository
                .searchByChatIdAndTerm(chatId, term, senderId, pageable)
                .map(this::toMessageResponse);

        GetChatHistoryResponse response = new GetChatHistoryResponse();
        response.setHistory(results);
        return response;
    }

    private MessageResponse toMessageResponse(Message message) {
        MessageResponse response = new MessageResponse();
        response.setId(message.getId());
        response.setSenderId(message.getSenderId());
        byte[] raw = message.getContent();
        response.setContent(displayContent(message));
        response.setSystemKind(message.getSystemKind());
        response.setCallAnswered(message.getCallAnswered());
        response.setCallDurationSec(message.getCallDurationSec());
        response.setCreatedAt(message.getCreatedAt());
        response.setStatus(message.getStatus());
        response.setIsDeleted(message.getIsDeleted());
        response.setAttachmentUrl(message.getAttachmentUrl());
        response.setAttachmentType(message.getAttachmentType());
        response.setEditedAt(message.getEditedAt());
        response.setReply(replyOf(message));
        response.setForwardAuthor(message.getForwardAuthor());
        response.setForwardProfile(canOpenForward(message));
        return response;
    }

    // ---------- вложения: фото и видео ----------

    @Transactional
    public FileStorageService.StoredAttachment uploadEncrypted(UUID chatId, UUID userId, MultipartFile file, String type) {
        requireMembership(chatId, userId);
        var stored = fileStorageService.storeEncrypted(file, type);
        try {
            pending.saveAndFlush(new com.foxtrot.messenger.entity.PendingUpload(stored.url(), chatId, userId, stored.type()));
            return stored;
        } catch (RuntimeException e) {
            fileStorageService.deleteAttachments(List.of(stored.url()));
            throw e;
        }
    }

    @Transactional
    public FileStorageService.StoredAttachment uploadVoice(UUID chatId, UUID userId,
            jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        requireMembership(chatId, userId);
        requireLegacyWrite();
        FileStorageService.StoredAttachment stored = fileStorageService.storeVoice(request);
        try {
            pending.saveAndFlush(new com.foxtrot.messenger.entity.PendingUpload(stored.url(), chatId, userId, stored.type()));
        } catch (RuntimeException e) {
            fileStorageService.deleteAttachments(List.of(stored.url()));
            throw e;
        }
        return stored;
    }

    @Transactional
    public FileStorageService.StoredAttachment uploadAttachment(UUID chatId, UUID userId, MultipartFile file) {
        requireMembership(chatId, userId);
        requireLegacyWrite();
        FileStorageService.StoredAttachment stored = fileStorageService.storeAttachment(file);
        pending.save(new com.foxtrot.messenger.entity.PendingUpload(stored.url(), chatId, userId, stored.type()));
        Activity.log("ATTACHMENT_UPLOADED", "user", userId, "chat", chatId, "type", stored.type());
        return stored;
    }

    public GetChatHistoryResponse getChatMedia(UUID chatId, String type, int page, int size, UUID userId) {
        requireMembership(chatId, userId);
        if (!"IMAGE".equals(type) && !"VIDEO".equals(type)) {
            throw new IllegalArgumentException("type должен быть IMAGE или VIDEO");
        }
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(100, Math.max(size, 1)));
        Page<MessageResponse> result = messageRepository
                .findMediaByChatIdAndType(chatId, type, userId, pageable)
                .map(this::toMessageResponse);

        GetChatHistoryResponse response = new GetChatHistoryResponse();
        response.setHistory(result);
        return response;
    }

    public GetChatHistoryResponse getChatLinks(UUID chatId, int page, int size, UUID userId) {
        requireMembership(chatId, userId);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(100, Math.max(size, 1)));
        Page<MessageResponse> result = messageRepository
                .findLinkMessagesByChatId(chatId, userId, pageable)
                .map(this::toMessageResponse);

        GetChatHistoryResponse response = new GetChatHistoryResponse();
        response.setHistory(result);
        return response;
    }


    // поиск чата по тегу пользователя
    public ChatFinderResponse findChatByTag(ChatFinderRequest request, UUID senderId){
        User targetUser = userRepository.findByTag(request.getTag())
                .orElseThrow(() -> new EntityNotFoundException("This tag does not exist."));

        UUID targetId = targetUser.getId();

        ChatFinderResponse chatFinderResponse = new ChatFinderResponse();
        chatFinderResponse.setPartner(userMapper.toDto(targetUser));

        Optional<Chats> chatOpt = chatsRepository.findDirectChatBetweenUsers(senderId, targetId);
        if (chatOpt.isEmpty()){
            chatFinderResponse.setChatId(null);
            chatFinderResponse.setAlreadyExists(false);
            chatFinderResponse.setLastMessage(EMPTY_CHAT_PREVIEW);
            chatFinderResponse.setLastMessageAt(null);
            return chatFinderResponse;
        }

        Chats chat = chatOpt.get();
        chatFinderResponse.setChatId(chat.getId().toString());
        chatFinderResponse.setAlreadyExists(true);

        if (chat.getLastMessageId() != null) {
            Optional<Message> lastMessageOpt = chatMessageRepository.findById(chat.getLastMessageId());
            String lastMessageText = lastMessageOpt
                    .map(this::previewText)
                    .orElse(EMPTY_CHAT_PREVIEW);
            chatFinderResponse.setLastMessage(lastMessageText);
            chatFinderResponse.setLastMessageAt(chat.getLastMessageAt());
        } else {
            chatFinderResponse.setLastMessage(EMPTY_CHAT_PREVIEW);
            chatFinderResponse.setLastMessageAt(null);
        }

        return chatFinderResponse;
    }

    //Создание приавтного чата на 2 пользователей
    @Transactional
    public UUID createPrivateChat(UUID firstUserId, UUID secondUserId){

        if (chatsRepository.findDirectChatBetweenUsers(firstUserId, secondUserId).isPresent()){
            throw new EntityAlreadyExistsException("Direct chat between users already exists");
        }
        if (firstUserId.equals(secondUserId)) {
            throw new IllegalArgumentException("Cannot create a private chat with yourself");
        }

        // создаем новый чат
        Chats chat = new Chats();
        chat.setCreatedAt(Instant.now());
        chat.setType(PRIVATE);
        chatsRepository.save(chat);

        // добавляем пользователей в чат
        addUserToChat(chat.getId(), firstUserId);
        addUserToChat(chat.getId(), secondUserId);
        Activity.log("CHAT_CREATED", "chat", chat.getId(), "users", firstUserId + "," + secondUserId);

        return chat.getId();
    }

    public ChatFinderResponse createOrGetPrivateChatPreview(UUID senderId, UUID partnerId) {
        if (senderId.equals(partnerId)) {
            throw new IllegalArgumentException("Cannot create a private chat with yourself");
        }

        User partner = userRepository.findById(partnerId)
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + partnerId));

        Optional<Chats> existingChat = chatsRepository.findDirectChatBetweenUsers(senderId, partnerId);
        boolean alreadyExisted = existingChat.isPresent();
        UUID chatId = existingChat.map(Chats::getId)
                .orElseGet(() -> createPrivateChat(senderId, partnerId));

        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));

        ChatFinderResponse resp = new ChatFinderResponse();
        resp.setChatId(chat.getId().toString());
        resp.setAlreadyExists(alreadyExisted);
        resp.setPartner(userMapper.toDto(partner));

        if (chat.getLastMessageId() != null) {
            String lastMessageText = chatMessageRepository.findById(chat.getLastMessageId())
                    .map(this::previewText)
                    .orElse(EMPTY_CHAT_PREVIEW);
            resp.setLastMessage(lastMessageText);
            resp.setLastMessageAt(chat.getLastMessageAt());
        } else {
            resp.setLastMessage(EMPTY_CHAT_PREVIEW);
            resp.setLastMessageAt(null);
        }

        return resp;
    }

    // добавление пользователя в чат
    private void addUserToChat(UUID chatId, UUID userId){
        ChatMember chatMember = new ChatMember();
        chatMember.setChatId(chatId);
        chatMember.setUserId(userId);
        chatMember.setRole("user");
        chatMemberRepository.save(chatMember);
    }

    // Получение всех чатов пользователя по его Id
    private List<Chats> getAllUserChats(UUID userId){
        return chatsRepository.findAllByMemberUserId(userId);
    }

    // Получение превью для всех чатов пользователя - пропускает чаты, скрытые через
    // "удалить у меня" (см. deleteChatForMe), пока в них не придёт новое сообщение.
    public List<ChatPreviewDTO> getAllUsersChatsPreview(UUID userId){
        // Избранное создаём лениво, чтобы у старых пользователей оно появилось без миграции
        ensureSavedChat(userId);

        List<ChatPreviewDTO> previewDTOList = new ArrayList<>();
        for (Chats chat : getAllUserChats(userId)) {
            if (isHiddenForUser(chat.getId(), userId)) continue;
            previewDTOList.add(buildChatPreviewForUser(chat.getId(), userId));
        }
        // Сверху закреплённые (по времени закрепления), дальше - по времени последнего сообщения
        previewDTOList.sort(
                Comparator.comparing(ChatPreviewDTO::getPinnedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(ChatPreviewDTO::getLastMessageAt, Comparator.nullsLast(Comparator.reverseOrder()))
        );
        return previewDTOList;
    }

    /**
     * Возвращает id "Избранного" пользователя, создавая его при первом обращении.
     * Гарантия "не больше одного" обеспечена уникальным saved_owner_id в базе, а не проверкой в коде:
     * если два запроса создают чат одновременно, второй падает на уникальности и берёт уже созданный.
     */
    public UUID ensureSavedChat(UUID userId) {
        Optional<Chats> existing = chatsRepository.findBySavedOwnerId(userId);
        if (existing.isPresent()) return existing.get().getId();

        try {
            return transactionTemplate.execute(status -> createSavedChat(userId));
        } catch (DataAccessException | TransactionException e) {
            return chatsRepository.findBySavedOwnerId(userId)
                    .map(Chats::getId)
                    .orElseThrow(() -> e);
        }
    }

    private UUID createSavedChat(UUID userId) {
        Chats chat = new Chats();
        chat.setType(PRIVATE);
        chat.setCreatedAt(Instant.now());
        chat.setSavedOwnerId(userId);
        chatsRepository.saveAndFlush(chat);

        ChatMember member = new ChatMember();
        member.setChatId(chat.getId());
        member.setUserId(userId);
        member.setRole("user");
        // Избранное закреплено по умолчанию - как в Telegram, его видно первым
        member.setPinnedAt(Instant.now());
        chatMemberRepository.save(member);

        Activity.log("SAVED_CHAT_CREATED", "user", userId, "chat", chat.getId());
        return chat.getId();
    }

    public MessageResponse getReferencedMessage(UUID chatId, UUID messageId, UUID userId) {
        Message message = referencedMessage(messageId, userId);
        if (!message.getChatId().equals(chatId)) throw new AccessDeniedException("Сообщение из другого чата");
        return toMessageResponse(message);
    }

    private boolean canOpenForward(Message message) {
        UUID id = message.getForwardAuthorId();
        return id != null && userRepository.findById(id).filter(u -> !u.isHideForwardProfile() && !u.isPlatformBlocked()).isPresent();
    }

    public ForwardAuthorProfile getForwardAuthorProfile(UUID chatId, UUID messageId, UUID viewerId) {
        requireMembership(chatId, viewerId);
        Message message = referencedMessage(messageId, viewerId);
        UUID authorId = message.getForwardAuthorId();
        if (!message.getChatId().equals(chatId) || message.getForwardAuthor() == null || authorId == null) {
            throw new EntityNotFoundException("Профиль автора недоступен");
        }
        if (!authorId.equals(viewerId) && blockService.isBlocked(viewerId, authorId)) {
            throw new AccessDeniedException("Профиль автора недоступен");
        }
        User author = userRepository.findById(authorId).filter(person -> !person.isPlatformBlocked() && !person.isHideForwardProfile())
                .orElseThrow(() -> new EntityNotFoundException("Профиль автора недоступен"));
        return new ForwardAuthorProfile(author.getId(), author.getUsername(), author.getTag(),
                author.getAvatarUrl(), author.getStatusText(), author.getBio());
    }

    private Message referencedMessage(UUID id, UUID userId) {
        Message source = messageRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Исходное сообщение недоступно"));
        if (Boolean.TRUE.equals(source.getIsDeleted()) || source.getSystemKind() != null
                || !chatMemberRepository.existsByChatIdAndUserId(source.getChatId(), userId)
                || hiddenMessageRepository.existsByMessageIdAndUserId(id, userId)) {
            throw new AccessDeniedException("Исходное сообщение недоступно");
        }
        return source;
    }

    private com.foxtrot.messenger.dto.response.MessageReply replyOf(Message message) {
        if (message.getReplyToId() == null) return null;
        Message source = messageRepository.findById(message.getReplyToId()).orElse(null);
        if (source == null || Boolean.TRUE.equals(source.getIsDeleted()) || !source.getChatId().equals(message.getChatId())) {
            return new com.foxtrot.messenger.dto.response.MessageReply(message.getReplyToId().toString(), "", "Сообщение удалено", false, true);
        }
        String author = userRepository.findById(source.getSenderId()).map(User::getUsername).orElse("Пользователь");
        String text = message.getQuoteText() != null ? message.getQuoteText() : displayContent(source);
        if (text == null || text.isBlank()) {
            text = "AUDIO".equals(source.getAttachmentType()) ? "Голосовое сообщение"
                    : "VIDEO".equals(source.getAttachmentType()) ? "Видео" : "Вложение";
        }
        if (text.length() > 1000) text = text.substring(0, 1000);
        return new com.foxtrot.messenger.dto.response.MessageReply(source.getId().toString(), author, text, message.getQuoteText() != null, false);
    }

    @Transactional
    public ChatMessage processMessage(SendMessageRequest request, UUID userId) {

        UUID chatId = UUID.fromString(request.getChatId());

        // проверка участия: писать может только действующий участник
        if (chatMemberRepository.findByChatIdAndUserId(chatId, userId).map(this::isActive).orElse(false) == false) {
            return null;
        }

        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));

        UUID partnerId = chat.getType() == GROUP ? null : findPartnerId(chatId, userId);
        if (partnerId != null && blockService.isBlocked(userId, partnerId)) {
            return null; // заблокированные не пишут друг другу - см. ChatWebSocketController, null просто не рассылается
        }

        boolean encrypted = request.getContent() != null && request.getContent().startsWith(PrivateMessages.PREFIX);
        if (encrypted) privateMessages.validate(chatId, userId, request);
        else requireLegacyWrite();
        // текст может отсутствовать, если отправляется только фото/видео
        String text = request.getContent() == null ? "" : request.getContent();
        String attachmentUrl = request.getAttachmentUrl() == null || request.getAttachmentUrl().isBlank()
                ? null
                : request.getAttachmentUrl();
        String attachmentType = null;
        Message reply = request.getReplyToId() == null ? null : referencedMessage(request.getReplyToId(), userId);
        if (reply != null && !reply.getChatId().equals(chatId)) throw new AccessDeniedException("Ответ доступен только в исходном чате");
        String quote = request.getQuoteText();
        if (quote != null && (reply == null || quote.isBlank() || quote.length() > 1000
                || !displayContent(reply).contains(quote))) throw new IllegalArgumentException("Выберите фрагмент исходного сообщения, до 1000 символов");
        Message forwarded = request.getForwardMessageId() == null ? null : referencedMessage(request.getForwardMessageId(), userId);
        if (!encrypted && forwarded != null && (reply != null || attachmentUrl != null)) throw new IllegalArgumentException("Пересылка не совмещается с ответом или новым вложением");
        if (!encrypted && forwarded != null) text = displayContent(forwarded);
        if (text.length() > (text.startsWith(PrivateMessages.PREFIX) ? 1000000 : 10000)) throw new IllegalArgumentException("Сообщение слишком длинное");
        if (attachmentUrl != null) {
            var upload = pending.findByUrlAndChatIdAndUserId(attachmentUrl, chatId, userId)
                    .orElseThrow(() -> new AccessDeniedException("Недоступное вложение"));
            attachmentType = upload.getType();
            pending.delete(upload);
        }

        if (!encrypted && forwarded != null && forwarded.getAttachmentUrl() != null) {
            if ("AUDIO".equals(forwarded.getAttachmentType())) requireMembership(forwarded.getChatId(), userId);
            attachmentUrl = fileStorageService.copyAttachment(forwarded.getAttachmentUrl());
            attachmentType = forwarded.getAttachmentType();
            final String copiedUrl = attachmentUrl;
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) fileStorageService.deleteAttachments(List.of(copiedUrl));
                    }
                });
            }
        }
        if (text.isBlank() && attachmentUrl == null) {
            return null;
        }

        // сохраняем
        Message entity = new Message();
        entity.setChatId(chatId);
        entity.setSenderId(userId);
        entity.setContent(text.getBytes(StandardCharsets.UTF_8));
        entity.setCreatedAt(Instant.now());
        entity.setStatus("SENT");
        entity.setIsDeleted(false);
        entity.setAttachmentUrl(attachmentUrl);
        entity.setAttachmentType(attachmentType);
        entity.setReplyToId(reply == null ? null : reply.getId());
        entity.setQuoteText(quote);
        if (forwarded != null && !request.isHideForwardAuthor()) {
            if (forwarded.getForwardAuthor() != null) {
                entity.setForwardAuthor(forwarded.getForwardAuthor());
                if (canOpenForward(forwarded)) entity.setForwardAuthorId(forwarded.getForwardAuthorId());
            } else {
                userRepository.findById(forwarded.getSenderId()).ifPresentOrElse(author -> {
                    entity.setForwardAuthor(author.getUsername());
                    if (!author.isHideForwardProfile()) entity.setForwardAuthorId(author.getId());
                }, () -> entity.setForwardAuthor("Пользователь"));
            }
        }

        Message saved = chatMessageRepository.save(entity);
        Activity.log("MESSAGE_SENT", "user", userId, "chat", chatId, "len", text.length(),
                "attachment", attachmentType == null ? "none" : attachmentType);
        // Иначе bulk-update chat_members может выполниться до INSERT в messages → FK fk_last_message
        chatMessageRepository.flush();

        // обновляем last message для превью (и у членов, и у чата)
        chatMemberRepository.updateLastMessage(
                chatId,
                saved.getId(),
                saved.getCreatedAt()
        );

        chat.setLastMessageId(saved.getId());
        chat.setLastMessageAt(saved.getCreatedAt());
        chatsRepository.save(chat);

        // возвращаем DTO (используем именно сохранённое время, чтобы REST-история и live-пуш
        // по WebSocket показывали один и тот же timestamp для одного и того же сообщения)
        return ChatMessage.builder()
                .id(saved.getId().toString())
                .chatId(saved.getChatId().toString())
                .senderId(saved.getSenderId().toString())
                .content(text)
                .timestamp(saved.getCreatedAt())
                .status(MessageStatus.SENT)
                .attachmentUrl(attachmentUrl)
                .attachmentType(attachmentType)
                .reply(replyOf(saved))
                .forwardAuthor(saved.getForwardAuthor())
                .forwardProfile(canOpenForward(saved))
                .build();
    }

    public void markAsRead(UUID messageId) {
        chatMessageRepository.updateStatus(messageId, "READ");
    }

    public void markChatAsRead(UUID chatId, UUID userId) {
        chatMessageRepository.markChatMessagesAsRead(chatId, userId);
    }


    // Получение данных для получения превью конкретного чата.
    public ChatPreviewDTO buildChatPreviewForUser(UUID chatId, UUID viewerId) {
        List<ChatMember> members = chatMemberRepository.findByChatId(chatId);

        ChatMember myMembership = members.stream()
                .filter(this::isActive).filter(m -> m.getUserId().equals(viewerId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("User is not a member of chat: " + chatId));

        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));

        Message lastMessage = chat.getLastMessageId() != null
                ? chatMessageRepository.findById(chat.getLastMessageId()).orElse(null)
                : null;
        // Если последнее сообщение скрыто у этого пользователя, превью показывает предыдущее видимое
        if (lastMessage != null && hiddenMessageRepository.existsByMessageIdAndUserId(lastMessage.getId(), viewerId)) {
            lastMessage = messageRepository.findLatestVisibleForUser(chatId, viewerId, PageRequest.of(0, 1))
                    .stream().findFirst().orElse(null);
        }
        Instant lastMessageAt = lastMessage != null ? lastMessage.getCreatedAt() : null;
        String lastMessageText = previewText(lastMessage);
        long unread = chatMessageRepository.countUnread(chatId, viewerId);
        String lastSenderId = lastMessage != null ? lastMessage.getSenderId().toString() : null;

        if (chat.getType() == GROUP) {
            List<ChatMember> active = members.stream().filter(this::isActive).toList();
            Map<UUID, User> users = userRepository.findAllById(active.stream().map(ChatMember::getUserId).toList())
                    .stream()
                    .collect(Collectors.toMap(User::getId, u -> u));
            List<GroupMemberDTO> memberDtos = active.stream()
                    .filter(m -> users.containsKey(m.getUserId()))
                    .sorted(Comparator.comparingInt((ChatMember m) -> roleRank(m.getRole()))
                            .thenComparing(m -> users.get(m.getUserId()).getUsername(), String.CASE_INSENSITIVE_ORDER))
                    .map(m -> {
                        User u = users.get(m.getUserId());
                        return new GroupMemberDTO(u.getId().toString(), u.getUsername(), u.getTag(), u.getAvatarUrl(), m.getRole(),
                                isOnline(u), lastSeenIso(u));
                    })
                    .toList();
            User lastSender = lastMessage != null ? users.get(lastMessage.getSenderId()) : null;
            boolean left = !isActive(myMembership);

            return new ChatPreviewDTO(
                    chatId.toString(),
                    null,
                    lastMessageText,
                    lastMessageAt,
                    unread,
                    lastSenderId,
                    myMembership.getBackgroundUrl(),
                    false,
                    false,
                    false,
                    myMembership.getPinnedAt(),
                    true,
                    chat.getTitle(),
                    memberDtos,
                    lastSender != null ? lastSender.getUsername() : null,
                    chat.getAvatarUrl(),
                    left ? null : myMembership.getRole(),
                    left,
                    myMembership.isNotificationsMuted(),
                    chat.getCoverUrl()
            );
        }

        boolean saved = Boolean.TRUE.equals(chat.getSaved());

        // В "Избранном" единственный участник - сам пользователь
        UUID partnerId = saved
                ? viewerId
                : members.stream()
                    .map(ChatMember::getUserId)
                    .filter(id -> !id.equals(viewerId))
                    .findFirst()
                    .orElseThrow(() -> new EntityNotFoundException("Partner not found for chat: " + chatId));

        User partner = userRepository.findById(partnerId)
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + partnerId));

        boolean blockedByMe = !saved && blockService.isBlockedByMe(viewerId, partnerId);
        boolean blockedByPartner = !saved && blockService.isBlockedByMe(partnerId, viewerId);

        UserResponse partnerDto = userMapper.toDto(partner);
        // Заблокированные не видят статус онлайн друг друга ни в одну сторону; в "Избранном" статуса нет.
        partnerDto.online = (saved || blockedByMe || blockedByPartner) ? null : isOnline(partner);
        // Время последнего входа - тоже скрываем, если есть блокировка или это "Избранное"
        partnerDto.lastSeenAt = (saved || blockedByMe || blockedByPartner) ? null : lastSeenIso(partner);

        return new ChatPreviewDTO(
                chatId.toString(),
                partnerDto,
                lastMessageText,
                lastMessageAt,
                unread,
                lastSenderId,
                myMembership.getBackgroundUrl(),
                blockedByMe,
                blockedByPartner,
                saved,
                myMembership.getPinnedAt(),
                false,
                null,
                null,
                null,
                null,
                null,
                false,
                myMembership.isNotificationsMuted(),
                null
        );
    }

    private String previewText(Message message) {
        if (message == null) return EMPTY_CHAT_PREVIEW;
        if (message.getSystemKind() != null) return displayContent(message);
        String text = message.getContent() == null ? "" : new String(message.getContent(), StandardCharsets.UTF_8);
        if (text.startsWith(PrivateMessages.PREFIX)) return "Зашифрованное сообщение";
        if (!text.isBlank()) return text;
        if ("AUDIO".equals(message.getAttachmentType())) return "Голосовое сообщение";
        if ("VIDEO".equals(message.getAttachmentType())) return "Видео";
        if ("IMAGE".equals(message.getAttachmentType())) return "Фото";
        return EMPTY_CHAT_PREVIEW;
    }

    // Время последнего входа в ISO-8601 (тот же часовой пояс, что и при записи lastSeen)
    private String lastSeenIso(User user) {
        LocalDateTime lastSeen = user.getLastSeen();
        return lastSeen == null ? null : lastSeen.atZone(java.time.ZoneId.systemDefault()).toInstant().toString();
    }

    private boolean isOnline(User user) {
        LocalDateTime lastSeen = user.getLastSeen();
        return lastSeen != null && Duration.between(lastSeen, LocalDateTime.now()).compareTo(ONLINE_THRESHOLD) < 0;
    }

    private boolean isHiddenForUser(UUID chatId, UUID userId) {
        return chatMemberRepository.findByChatIdAndUserId(chatId, userId)
                .map(member -> {
                    if (member.getHiddenAt() == null) return false;
                    Instant lastMessageAt = member.getLastMessageAt();
                    return lastMessageAt == null || !lastMessageAt.isAfter(member.getHiddenAt());
                })
                .orElse(false);
    }

    public boolean isGroup(UUID chatId) {
        return chatsRepository.findById(chatId).map(chat -> chat.getType() == GROUP).orElse(false);
    }

    private UUID findPartnerId(UUID chatId, UUID viewerId) {
        return chatMemberRepository.findByChatId(chatId).stream()
                .map(ChatMember::getUserId)
                .filter(id -> !id.equals(viewerId))
                .findFirst()
                .orElse(null);
    }

    private ChatMember requireMembership(UUID chatId, UUID userId) {
        return chatMemberRepository.findByChatIdAndUserId(chatId, userId).filter(this::isActive)
                .orElseThrow(() -> new AccessDeniedException("Access denied to this chat"));
    }

    @Transactional
    public void setNotificationsMuted(UUID chatId, UUID userId, boolean muted) {
        ChatMember member = requireMembership(chatId, userId);
        member.setNotificationsMuted(muted);
        chatMemberRepository.save(member);
    }

    @Transactional
    public String setGroupCover(UUID chatId, UUID userId, MultipartFile file) {
        requireGroupAdmin(chatId, userId);
        Chats chat = chatsRepository.findById(chatId).orElseThrow();
        String url = file == null ? null : fileStorageService.store(file);
        chat.setCoverUrl(url);
        chatsRepository.save(chat);
        return url;
    }

    // ---------- фон чата (персональный, см. ChatMember.backgroundUrl) ----------

    @Transactional
    public String uploadChatBackground(UUID chatId, UUID userId, MultipartFile file) {
        ChatMember membership = requireMembership(chatId, userId);
        String url = fileStorageService.store(file);
        membership.setBackgroundUrl(url);
        chatMemberRepository.save(membership);
        Activity.log("BACKGROUND_UPLOADED", "user", userId, "chat", chatId);
        return url;
    }

    @Transactional
    public void resetChatBackground(UUID chatId, UUID userId) {
        ChatMember membership = requireMembership(chatId, userId);
        membership.setBackgroundUrl(null);
        chatMemberRepository.save(membership);
        Activity.log("BACKGROUND_RESET", "user", userId, "chat", chatId);
    }

    // ---------- блокировка собеседника чата ----------

    @Transactional
    public void blockChatPartner(UUID chatId, UUID userId) {
        requirePrivateChat(chatId);
        requireMembership(chatId, userId);
        UUID partnerId = findPartnerId(chatId, userId);
        if (partnerId == null) throw new EntityNotFoundException("Partner not found for chat: " + chatId);
        blockService.block(userId, partnerId);
        Activity.log("USER_BLOCKED", "user", userId, "target", partnerId, "chat", chatId);
    }

    @Transactional
    public void unblockChatPartner(UUID chatId, UUID userId) {
        requirePrivateChat(chatId);
        requireMembership(chatId, userId);
        UUID partnerId = findPartnerId(chatId, userId);
        if (partnerId == null) throw new EntityNotFoundException("Partner not found for chat: " + chatId);
        blockService.unblock(userId, partnerId);
        Activity.log("USER_UNBLOCKED", "user", userId, "target", partnerId, "chat", chatId);
    }

    // ---------- удаление чата ----------

    /** Удалить чат только у себя - собеседник ничего не теряет, см. ChatMember.hiddenAt. */
    // Группа без участников: удаляем чат, сообщения, приглашения и файлы
    private void purgeEmptyGroup(UUID chatId) {
        Chats chat = chatsRepository.findById(chatId).orElse(null);
        if (chat == null) return;

        List<String> files = new ArrayList<>(chatMessageRepository.findAttachmentUrlsByChatId(chatId));
        if (chat.getAvatarUrl() != null) files.add(chat.getAvatarUrl());

        // Сначала отвязываем последнее сообщение: на него ссылается сам чат
        chat.setLastMessageId(null);
        chat.setLastMessageAt(null);
        chatsRepository.saveAndFlush(chat);

        hiddenMessageRepository.deleteByChatId(chatId);
        inviteRepository.deleteByChatId(chatId);
        chatMessageRepository.deleteAllByChatIdHard(chatId);
        chatsRepository.delete(chat);

        if (!files.isEmpty()) deleteFilesAfterCommit(files);
        Activity.log("GROUP_PURGED", "chat", chatId);
    }

    @Transactional
    public void deleteChatForMe(UUID chatId, UUID userId) {
        ChatMember membership = chatMemberRepository.findByChatIdAndUserId(chatId, userId)
                .orElseThrow(() -> new AccessDeniedException("Нет доступа к чату"));
        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        if (Boolean.TRUE.equals(chat.getSaved())) {
            throw new IllegalArgumentException("Это действие недоступно для «Избранного».");
        }
        if (chat.getType() == GROUP) {
            if (isActive(membership)) {
                throw new IllegalArgumentException("Чтобы выйти из группы, используйте «Выйти из группы».");
            }
            // Вышедший удаляет группу у себя: строка уходит, у остальных группа остаётся
            chatMemberRepository.delete(membership);
            Activity.log("GROUP_DELETED_FOR_ME", "user", userId, "chat", chatId);
            // Если так удалили все - группа никому не нужна, стираем её полностью, чтобы не занимать место
            if (chatMemberRepository.findByChatId(chatId).isEmpty()) {
                purgeEmptyGroup(chatId);
            }
            return;
        }
        membership.setHiddenAt(Instant.now());
        chatMemberRepository.save(membership);
        Activity.log("CHAT_HIDDEN_FOR_ME", "user", userId, "chat", chatId);
    }

    /** Удалить чат для всех - необратимо стирает переписку у обоих. */
    @Transactional
    public void deleteChatForEveryone(UUID chatId, UUID userId) {
        requirePrivateChat(chatId);
        requireMembership(chatId, userId);
        List<String> attachmentUrls = chatMessageRepository.findAttachmentUrlsByChatId(chatId);
        chatMessageRepository.softDeleteAllByChatId(chatId);
        chatMemberRepository.deleteByChatId(chatId);
        // Файлы стираем только после коммита: если транзакция откатится, вложения должны остаться на месте
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                fileStorageService.deleteAttachments(attachmentUrls);
            }
        });
        Activity.log("CHAT_DELETED_FOR_ALL", "user", userId, "chat", chatId, "files", attachmentUrls.size());
    }

    // ---------- закрепление чатов ----------

    @Transactional
    public void pinChat(UUID chatId, UUID userId) {
        ChatMember membership = requireMembership(chatId, userId);
        membership.setPinnedAt(Instant.now());
        chatMemberRepository.save(membership);
        Activity.log("CHAT_PINNED", "user", userId, "chat", chatId);
    }

    @Transactional
    public void unpinChat(UUID chatId, UUID userId) {
        ChatMember membership = requireMembership(chatId, userId);
        membership.setPinnedAt(null);
        chatMemberRepository.save(membership);
        Activity.log("CHAT_UNPINNED", "user", userId, "chat", chatId);
    }

    // Блокировка и "удалить для всех" - только для личных чатов. "Избранное" и группы в них не участвуют.
    private void requirePrivateChat(UUID chatId) {
        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        if (Boolean.TRUE.equals(chat.getSaved())) {
            throw new IllegalArgumentException("Это действие недоступно для «Избранного».");
        }
        if (chat.getType() == GROUP) {
            throw new IllegalArgumentException("Это действие недоступно для групп. Чтобы выйти, используйте «Выйти из группы».");
        }
    }

    // ---------- групповые чаты ----------

    private static final int MAX_GROUP_MEMBERS = 50;
    private static final String ROLE_OWNER = "owner";
    private static final String ROLE_ADMIN = "admin";
    private static final String ROLE_MEMBER = "member";
    private static final String POLICY_NOBODY = "NOBODY";
    private static final Duration INVITE_TTL = Duration.ofDays(7);

    // Виды системных сообщений. Текст строится при выдаче по текущим именам (см. renderSystem).
    public static final String SYSTEM_CREATED = "CREATED";
    public static final String SYSTEM_ADDED = "ADDED";
    public static final String SYSTEM_JOINED = "JOINED";
    public static final String SYSTEM_LEFT = "LEFT";
    public static final String SYSTEM_REMOVED = "REMOVED";
    public static final String SYSTEM_ADMIN_ON = "ADMIN_ON";
    public static final String SYSTEM_ADMIN_OFF = "ADMIN_OFF";
    public static final String SYSTEM_AVATAR_SET = "AVATAR_SET";
    public static final String SYSTEM_AVATAR_RESET = "AVATAR_RESET";
    public static final String SYSTEM_CALL = "CALL";

    /** Превью приглашения: что за группа и можно ли в неё войти. */
    public record GroupInvitePreview(UUID chatId, String title, String avatarUrl, int memberCount, boolean alreadyMember) {}

    private int roleRank(String role) {
        if (ROLE_OWNER.equals(role)) return 0;
        if (ROLE_ADMIN.equals(role)) return 1;
        return 2;
    }

    private boolean isAdminRole(String role) {
        return ROLE_OWNER.equals(role) || ROLE_ADMIN.equals(role);
    }

    private boolean isActive(ChatMember membership) {
        return membership.getLeftAt() == null;
    }

    // Права: любой действующий участник - добавлять и звать по ссылке; админ - фото группы и удаление;
    // создатель - ещё назначать админов.
    private ChatMember requireGroupMember(UUID chatId, UUID userId) {
        requireGroup(chatId);
        ChatMember membership = requireMembership(chatId, userId);
        if (!isActive(membership)) {
            throw new AccessDeniedException("Вы больше не участник этой группы.");
        }
        return membership;
    }

    private ChatMember requireGroupAdmin(UUID chatId, UUID userId) {
        ChatMember membership = requireGroupMember(chatId, userId);
        if (!isAdminRole(membership.getRole())) {
            throw new AccessDeniedException("Это действие доступно только администраторам группы.");
        }
        return membership;
    }

    private ChatMember requireGroupOwner(UUID chatId, UUID userId) {
        ChatMember membership = requireGroupMember(chatId, userId);
        if (!ROLE_OWNER.equals(membership.getRole())) {
            throw new AccessDeniedException("Назначать администраторов может только создатель группы.");
        }
        return membership;
    }

    /** Действующие участники группы (без тех, кто вышел или был удалён). */
    private List<ChatMember> activeMembers(UUID chatId) {
        return chatMemberRepository.findByChatId(chatId).stream().filter(this::isActive).toList();
    }

    private String nameOf(UUID userId) {
        if (userId == null) return "";
        return userRepository.findById(userId).map(User::getUsername).orElse("Участник");
    }

    // Текст системного сообщения по текущим именам участников
    private String renderSystem(String kind, UUID actorId, UUID targetId) {
        String actor = nameOf(actorId);
        String target = nameOf(targetId);
        return switch (kind) {
            case SYSTEM_CREATED -> actor + " создал(а) группу";
            case SYSTEM_ADDED -> actor + " добавил(а) " + target;
            case SYSTEM_JOINED -> actor + " присоединился(-ась) по ссылке-приглашению";
            case SYSTEM_LEFT -> actor + " покинул(а) группу";
            case SYSTEM_REMOVED -> actor + " удалил(а) " + target;
            case SYSTEM_ADMIN_ON -> actor + " назначил(а) " + target + " администратором";
            case SYSTEM_ADMIN_OFF -> actor + " снял(а) права администратора с " + target;
            case SYSTEM_AVATAR_SET -> actor + " изменил(а) фото группы";
            case SYSTEM_AVATAR_RESET -> actor + " удалил(а) фото группы";
            case SYSTEM_CALL -> "Звонок";
            default -> "";
        };
    }

    /** Текст сообщения для выдачи клиенту: для системных - собираем заново, чтобы имена были актуальными. */
    public String displayContent(Message message) {
        if (message.getSystemKind() != null) {
            return renderSystem(message.getSystemKind(), message.getSenderId(), message.getSystemTargetId());
        }
        byte[] raw = message.getContent();
        return raw == null ? "" : new String(raw, StandardCharsets.UTF_8);
    }

    // Системное сообщение: сохраняем как обычное, но с видом и участниками - клиент покажет его по центру
    private Message postSystemMessage(UUID chatId, UUID actorId, String kind, UUID targetId) {
        Message message = new Message();
        message.setChatId(chatId);
        message.setSenderId(actorId);
        message.setContent(renderSystem(kind, actorId, targetId).getBytes(StandardCharsets.UTF_8));
        message.setCreatedAt(Instant.now());
        message.setStatus("SENT");
        message.setIsDeleted(false);
        message.setSystemKind(kind);
        message.setSystemTargetId(targetId);
        Message saved = chatMessageRepository.saveAndFlush(message);

        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        chat.setLastMessageId(saved.getId());
        chat.setLastMessageAt(saved.getCreatedAt());
        chatsRepository.save(chat);
        chatMemberRepository.updateLastMessage(chatId, saved.getId(), saved.getCreatedAt());
        return saved;
    }

    /** Сообщение о звонке в чате: ответили ли и сколько длился разговор. Пишется, когда звонок завершён. */
    @Transactional
    public Message postCallMessage(UUID chatId, UUID initiatorId, boolean answered, int durationSec) {
        Message message = new Message();
        message.setChatId(chatId);
        message.setSenderId(initiatorId);
        message.setContent("Звонок".getBytes(StandardCharsets.UTF_8));
        message.setCreatedAt(Instant.now());
        message.setStatus("SENT");
        message.setIsDeleted(false);
        message.setSystemKind(SYSTEM_CALL);
        message.setCallAnswered(answered);
        message.setCallDurationSec(durationSec);
        Message saved = chatMessageRepository.saveAndFlush(message);

        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        chat.setLastMessageId(saved.getId());
        chat.setLastMessageAt(saved.getCreatedAt());
        chatsRepository.save(chat);
        chatMemberRepository.updateLastMessage(chatId, saved.getId(), saved.getCreatedAt());
        return saved;
    }

    /** Сообщение в формате WebSocket-события (для рассылки участникам). */
    public ChatMessage toChatMessage(Message message) {
        return ChatMessage.builder()
                .id(message.getId().toString())
                .chatId(message.getChatId().toString())
                .senderId(message.getSenderId().toString())
                .content(displayContent(message))
                .timestamp(message.getCreatedAt())
                .status(MessageStatus.SENT)
                .attachmentUrl(message.getAttachmentUrl())
                .attachmentType(message.getAttachmentType())
                .reply(replyOf(message))
                .forwardAuthor(message.getForwardAuthor())
                .forwardProfile(canOpenForward(message))
                .systemKind(message.getSystemKind())
                .callAnswered(message.getCallAnswered())
                .callDurationSec(message.getCallDurationSec())
                .build();
    }

    /** Публичные ключи личности пользователей (для шифрования звонков). */
    public java.util.Map<UUID, String> identityKeysOf(java.util.Collection<UUID> userIds) {
        return userRepository.findAllById(userIds).stream()
                .filter(u -> u.getIdentityPublicKey() != null)
                .collect(Collectors.toMap(User::getId, User::getIdentityPublicKey));
    }

    /** Имена пользователей по id (для подписей участников конференции). */
    public java.util.Map<UUID, CallService.ParticipantProfile> callProfilesOf(java.util.Collection<UUID> userIds) {
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> new CallService.ParticipantProfile(u.getUsername(), u.getAvatarUrl())));
    }

    /** Рассылка только действующим участникам. */
    public List<UUID> memberIds(UUID chatId) {
        return chatMemberRepository.findByChatId(chatId).stream().filter(this::isActive).map(ChatMember::getUserId).toList();
    }

    private void ensureAcceptsGroupInvites(User user) {
        if (POLICY_NOBODY.equals(user.getGroupInvitePolicy())) {
            throw new IllegalArgumentException("Пользователь @" + user.getTag() + " запретил добавлять себя в группы.");
        }
    }

    // Файлы стираем только после коммита - при откате старое фото должно остаться на месте
    private void deleteFilesAfterCommit(List<String> urls) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                fileStorageService.deleteAttachments(urls);
            }
        });
    }

    @Transactional
    public UUID createGroup(UUID ownerId, String title, List<String> memberTags) {
        String groupTitle = title == null ? "" : title.trim();
        if (groupTitle.isEmpty()) {
            throw new IllegalArgumentException("Укажите название группы.");
        }

        Map<UUID, User> invited = new LinkedHashMap<>();
        List<String> notFound = new ArrayList<>();
        for (String raw : memberTags) {
            String tag = normalizeTag(raw);
            if (tag.isEmpty()) continue;
            userRepository.findByTag(tag).ifPresentOrElse(
                    user -> invited.putIfAbsent(user.getId(), user),
                    () -> notFound.add("@" + tag)
            );
        }
        if (!notFound.isEmpty()) {
            throw new IllegalArgumentException("Не найдены пользователи: " + String.join(", ", notFound));
        }
        invited.remove(ownerId);
        if (invited.size() + 1 > MAX_GROUP_MEMBERS) {
            throw new IllegalArgumentException("В группе может быть не больше " + MAX_GROUP_MEMBERS + " участников.");
        }
        for (User user : invited.values()) {
            ensureAcceptsGroupInvites(user);
        }

        Chats chat = new Chats();
        chat.setType(GROUP);
        chat.setCreatedAt(Instant.now());
        chat.setTitle(groupTitle);
        chatsRepository.saveAndFlush(chat);

        addMember(chat.getId(), ownerId, ROLE_OWNER);
        postSystemMessage(chat.getId(), ownerId, SYSTEM_CREATED, null);
        for (User user : invited.values()) {
            addMember(chat.getId(), user.getId(), ROLE_MEMBER);
            postSystemMessage(chat.getId(), ownerId, SYSTEM_ADDED, user.getId());
        }

        Activity.log("GROUP_CREATED", "user", ownerId, "chat", chat.getId(), "members", invited.size() + 1);
        return chat.getId();
    }

    /** Добавить участника по тегу. Любой участник группы может добавлять; пользователь может запретить это в настройках. */
    @Transactional
    public Message addGroupMember(UUID chatId, UUID actorId, String tag) {
        requireGroupMember(chatId, actorId);

        String normalized = normalizeTag(tag);
        User target = userRepository.findByTag(normalized)
                .orElseThrow(() -> new EntityNotFoundException("Пользователь с тегом @" + normalized + " не найден."));

        Optional<ChatMember> existing = chatMemberRepository.findByChatIdAndUserId(chatId, target.getId());
        if (existing.isPresent() && isActive(existing.get())) {
            throw new IllegalArgumentException("Этот пользователь уже в группе.");
        }
        if (activeMembers(chatId).size() >= MAX_GROUP_MEMBERS) {
            throw new IllegalArgumentException("В группе может быть не больше " + MAX_GROUP_MEMBERS + " участников.");
        }
        ensureAcceptsGroupInvites(target);

        restoreOrAddMember(chatId, target.getId(), existing.orElse(null));
        Activity.log("GROUP_MEMBER_ADDED", "user", actorId, "chat", chatId, "target", target.getId());
        return postSystemMessage(chatId, actorId, SYSTEM_ADDED, target.getId());
    }

    // Вернуть вышедшего в группу (та же строка, история уже есть) или добавить нового участника
    private void restoreOrAddMember(UUID chatId, UUID userId, ChatMember former) {
        if (former == null) {
            addMember(chatId, userId, ROLE_MEMBER);
            return;
        }
        former.setLeftAt(null);
        former.setRole(ROLE_MEMBER);
        chatMemberRepository.save(former);
    }

    /** Выход из группы: строка остаётся (история видна), права переходят админу или первому участнику. */
    @Transactional
    public Message leaveGroup(UUID chatId, UUID userId) {
        requireGroup(chatId);
        ChatMember membership = requireMembership(chatId, userId);
        if (!isActive(membership)) {
            throw new IllegalArgumentException("Вы уже не в этой группе.");
        }
        boolean wasOwner = ROLE_OWNER.equals(membership.getRole());
        membership.setLeftAt(Instant.now());
        membership.setRole(ROLE_MEMBER);
        chatMemberRepository.save(membership);

        if (wasOwner) {
            List<ChatMember> rest = activeMembers(chatId);
            rest.stream()
                    .filter(m -> ROLE_ADMIN.equals(m.getRole()))
                    .findFirst()
                    .or(() -> rest.stream().findFirst())
                    .ifPresent(next -> {
                        next.setRole(ROLE_OWNER);
                        chatMemberRepository.save(next);
                    });
        }
        Activity.log("GROUP_LEFT", "user", userId, "chat", chatId);
        return postSystemMessage(chatId, userId, SYSTEM_LEFT, null);
    }

    /** Удалить участника (только админ). Владельца нельзя; админа может удалить только создатель. */
    @Transactional
    public Message removeGroupMember(UUID chatId, UUID actorId, UUID targetId) {
        ChatMember actor = requireGroupAdmin(chatId, actorId);
        if (actorId.equals(targetId)) {
            throw new IllegalArgumentException("Чтобы выйти, используйте «Выйти из группы».");
        }
        ChatMember target = chatMemberRepository.findByChatIdAndUserId(chatId, targetId)
                .filter(this::isActive)
                .orElseThrow(() -> new EntityNotFoundException("Этого участника нет в группе."));
        if (ROLE_OWNER.equals(target.getRole())) {
            throw new AccessDeniedException("Нельзя удалить создателя группы.");
        }
        if (ROLE_ADMIN.equals(target.getRole()) && !ROLE_OWNER.equals(actor.getRole())) {
            throw new AccessDeniedException("Администратора может удалить только создатель группы.");
        }

        // Строку не удаляем: удалённый видит группу и историю, пока сам не удалит чат
        target.setLeftAt(Instant.now());
        target.setRole(ROLE_MEMBER);
        chatMemberRepository.save(target);
        Activity.log("GROUP_MEMBER_REMOVED", "user", actorId, "chat", chatId, "target", targetId);
        return postSystemMessage(chatId, actorId, SYSTEM_REMOVED, targetId);
    }

    /** Назначить или снять администратора (только создатель). */
    @Transactional
    public Message setGroupAdmin(UUID chatId, UUID actorId, UUID targetId, boolean admin) {
        requireGroupOwner(chatId, actorId);
        ChatMember target = chatMemberRepository.findByChatIdAndUserId(chatId, targetId)
                .filter(this::isActive)
                .orElseThrow(() -> new EntityNotFoundException("Этого участника нет в группе."));
        if (ROLE_OWNER.equals(target.getRole())) {
            throw new IllegalArgumentException("Создатель группы и так администратор.");
        }
        target.setRole(admin ? ROLE_ADMIN : ROLE_MEMBER);
        chatMemberRepository.save(target);
        return postSystemMessage(chatId, actorId, admin ? SYSTEM_ADMIN_ON : SYSTEM_ADMIN_OFF, targetId);
    }

    /** Новое фото группы (только админ). */
    @Transactional
    public Message setGroupAvatar(UUID chatId, UUID actorId, MultipartFile file) {
        requireGroupAdmin(chatId, actorId);
        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        String oldUrl = chat.getAvatarUrl();
        chat.setAvatarUrl(fileStorageService.store(file));
        chatsRepository.save(chat);
        if (oldUrl != null) deleteFilesAfterCommit(List.of(oldUrl));
        return postSystemMessage(chatId, actorId, SYSTEM_AVATAR_SET, null);
    }

    /** Убрать фото группы (только админ). */
    @Transactional
    public Message resetGroupAvatar(UUID chatId, UUID actorId) {
        requireGroupAdmin(chatId, actorId);
        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        String oldUrl = chat.getAvatarUrl();
        chat.setAvatarUrl(null);
        chatsRepository.save(chat);
        if (oldUrl != null) deleteFilesAfterCommit(List.of(oldUrl));
        return postSystemMessage(chatId, actorId, SYSTEM_AVATAR_RESET, null);
    }

    // ---------- ссылки-приглашения (одноразовые) ----------

    /** Создать новую одноразовую ссылку. Любой действующий участник группы может позвать людей. */
    @Transactional
    public String createInvite(UUID chatId, UUID userId) {
        requireGroupMember(chatId, userId);
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);

        Instant now = Instant.now();
        ChatInvite invite = new ChatInvite();
        invite.setToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
        invite.setChatId(chatId);
        invite.setCreatedBy(userId);
        invite.setCreatedAt(now);
        invite.setExpiresAt(now.plus(INVITE_TTL));
        inviteRepository.save(invite);

        Activity.log("GROUP_INVITE_CREATED", "user", userId, "chat", chatId);
        return invite.getToken();
    }

    private ChatInvite findInvite(String token) {
        return inviteRepository.findByToken(token)
                .orElseThrow(() -> new EntityNotFoundException("Ссылка-приглашение не найдена."));
    }

    private void ensureInviteUsable(ChatInvite invite) {
        if (invite.getUsedAt() != null) {
            throw new IllegalArgumentException("Эта ссылка-приглашение уже использована.");
        }
        if (!invite.getExpiresAt().isAfter(Instant.now())) {
            throw new IllegalArgumentException("Срок действия ссылки-приглашения истёк.");
        }
    }

    public UUID chatIdOfInvite(String token) {
        return findInvite(token).getChatId();
    }

    public GroupInvitePreview previewInvite(String token, UUID userId) {
        ChatInvite invite = findInvite(token);
        ensureInviteUsable(invite);
        Chats chat = chatsRepository.findById(invite.getChatId())
                .orElseThrow(() -> new EntityNotFoundException("Chat not found"));
        boolean alreadyMember = chatMemberRepository.findByChatIdAndUserId(chat.getId(), userId)
                .map(this::isActive).orElse(false);
        return new GroupInvitePreview(
                chat.getId(),
                chat.getTitle(),
                chat.getAvatarUrl(),
                activeMembers(chat.getId()).size(),
                alreadyMember
        );
    }

    /**
     * Вступление по ссылке. Возвращает системное сообщение, либо null, если пользователь уже в группе.
     * Ссылку занимаем атомарно: при двух одновременных переходах войдёт только один.
     */
    @Transactional
    public Message joinByInvite(String token, UUID userId) {
        ChatInvite invite = findInvite(token);
        UUID chatId = invite.getChatId();
        Optional<ChatMember> existing = chatMemberRepository.findByChatIdAndUserId(chatId, userId);
        if (existing.isPresent() && isActive(existing.get())) {
            return null;
        }
        ensureInviteUsable(invite);
        if (activeMembers(chatId).size() >= MAX_GROUP_MEMBERS) {
            throw new IllegalArgumentException("В группе уже максимум участников.");
        }
        if (inviteRepository.markUsed(token, userId, Instant.now()) == 0) {
            throw new IllegalArgumentException("Эта ссылка-приглашение уже использована.");
        }

        restoreOrAddMember(chatId, userId, existing.orElse(null));
        Activity.log("GROUP_JOINED_BY_INVITE", "user", userId, "chat", chatId);
        return postSystemMessage(chatId, userId, SYSTEM_JOINED, null);
    }

    private void addMember(UUID chatId, UUID userId, String role) {
        ChatMember member = new ChatMember();
        member.setChatId(chatId);
        member.setUserId(userId);
        member.setRole(role);
        chatMemberRepository.save(member);
    }

    private void requireGroup(UUID chatId) {
        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        if (chat.getType() != GROUP) {
            throw new IllegalArgumentException("Это действие доступно только для групповых чатов.");
        }
    }

    // Тег можно вводить с @ и пробелами - приводим к виду, в котором он хранится
    private String normalizeTag(String raw) {
        if (raw == null) return "";
        String tag = raw.replaceAll("\\s+", "").trim();
        return tag.startsWith("@") ? tag.substring(1) : tag;
    }

    // ---------- удаление сообщений ----------

    /** Удалить у всех: может только автор. Возвращает участников - их превью надо обновить. */
    @Transactional
    public List<UUID> deleteMessageForEveryone(UUID chatId, UUID messageId, UUID userId) {
        requireMembership(chatId, userId);
        Message message = findMessageInChat(chatId, messageId);
        if (!userId.equals(message.getSenderId())) {
            throw new AccessDeniedException("Удалить у всех можно только свои сообщения.");
        }

        String attachmentUrl = message.getAttachmentUrl();
        message.setIsDeleted(true);
        message.setContent(new byte[0]);
        message.setQuoteText(null);
        message.setReplyToId(null);
        message.setForwardAuthor(null);
        message.setForwardAuthorId(null);
        chatMessageRepository.clearQuotesOf(chatId, messageId);
        message.setAttachmentUrl(null);
        message.setAttachmentType(null);
        messageRepository.save(message);

        // Если удалили последнее сообщение, в превью должно стать предыдущее видимое
        Chats chat = chatsRepository.findById(chatId)
                .orElseThrow(() -> new EntityNotFoundException("Chat not found: " + chatId));
        if (messageId.equals(chat.getLastMessageId())) {
            List<Message> latest = messageRepository.findLatestVisible(chatId, PageRequest.of(0, 1));
            if (latest.isEmpty()) {
                chat.setLastMessageId(null);
                chat.setLastMessageAt(null);
            } else {
                Message previous = latest.get(0);
                chat.setLastMessageId(previous.getId());
                chat.setLastMessageAt(previous.getCreatedAt());
                chatMemberRepository.updateLastMessage(chatId, previous.getId(), previous.getCreatedAt());
            }
            chatsRepository.save(chat);
        }

        // Файл вложения стираем только после коммита - при откате сообщение должно остаться рабочим
        if (attachmentUrl != null) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    fileStorageService.deleteAttachments(List.of(attachmentUrl));
                }
            });
        }

        Activity.log("MESSAGE_DELETED_FOR_ALL", "user", userId, "chat", chatId, "message", messageId);
        return chatMemberRepository.findByChatId(chatId).stream().filter(this::isActive).map(ChatMember::getUserId).toList();
    }

    /** Удалить у себя: сообщение скрывается только для этого пользователя. */
    @Transactional
    public void deleteMessageForMe(UUID chatId, UUID messageId, UUID userId) {
        requireMembership(chatId, userId);
        findMessageInChat(chatId, messageId);
        if (!hiddenMessageRepository.existsByMessageIdAndUserId(messageId, userId)) {
            HiddenMessage hidden = new HiddenMessage();
            hidden.setMessageId(messageId);
            hidden.setUserId(userId);
            hidden.setCreatedAt(Instant.now());
            hiddenMessageRepository.save(hidden);
        }
        Activity.log("MESSAGE_HIDDEN_FOR_ME", "user", userId, "chat", chatId, "message", messageId);
    }

    private Message findMessageInChat(UUID chatId, UUID messageId) {
        return messageRepository.findById(messageId)
                .filter(m -> chatId.equals(m.getChatId()))
                .orElseThrow(() -> new EntityNotFoundException("Message not found in chat: " + messageId));
    }

    // ---------- редактирование сообщений ----------

    /** Правка текста своего сообщения в течение EDIT_WINDOW. Возвращает участников - их превью надо обновить. */
    @Transactional
    public List<UUID> editMessage(UUID chatId, UUID messageId, UUID userId, String content) {
        requireMembership(chatId, userId);
        Message message = findMessageInChat(chatId, messageId);
        if (!userId.equals(message.getSenderId())) {
            throw new AccessDeniedException("Редактировать можно только свои сообщения.");
        }
        if (Boolean.TRUE.equals(message.getIsDeleted())) {
            throw new IllegalArgumentException("Сообщение удалено и не может быть изменено.");
        }
        if (message.getCreatedAt().plus(EDIT_WINDOW).isBefore(Instant.now())) {
            throw new IllegalArgumentException("Редактировать можно только в течение 24 часов после отправки.");
        }

        String text = content == null ? "" : content.trim();
        if (text.isEmpty() && message.getAttachmentUrl() == null) {
            throw new IllegalArgumentException("Текст сообщения не может быть пустым.");
        }

        if (message.getSystemKind() != null) throw new AccessDeniedException("Системное сообщение");
        if (text.startsWith(PrivateMessages.PREFIX)) privateMessages.validate(chatId, userId, text);
        else {
            requireLegacyWrite();
            if (displayContent(message).startsWith(PrivateMessages.PREFIX)) throw new AccessDeniedException("Требуется шифрование");
        }
        message.setContent(text.getBytes(StandardCharsets.UTF_8));
        message.setEditedAt(Instant.now());
        messageRepository.save(message);

        Activity.log("MESSAGE_EDITED", "user", userId, "chat", chatId, "message", messageId);
        return chatMemberRepository.findByChatId(chatId).stream().filter(this::isActive).map(ChatMember::getUserId).toList();
    }
}
