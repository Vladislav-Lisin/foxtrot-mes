package com.foxtrot.messenger.services;

import com.foxtrot.messenger.logging.Activity;
import com.foxtrot.messenger.dto.response.CallResponse;
import com.foxtrot.messenger.dto.ws.CallNotification;
import com.foxtrot.messenger.entity.Call;
import com.foxtrot.messenger.entity.Message;
import com.foxtrot.messenger.entity.CallParticipant;
import com.foxtrot.messenger.entity.CallStatus;
import com.foxtrot.messenger.entity.ChatMember;
import com.foxtrot.messenger.exception.custom.EntityAlreadyExistsException;
import com.foxtrot.messenger.exception.custom.EntityNotFoundException;
import com.foxtrot.messenger.integration.MediaServiceClient;
import com.foxtrot.messenger.repository.CallParticipantRepository;
import com.foxtrot.messenger.repository.CallRepository;
import com.foxtrot.messenger.repository.ChatMemberRepository;
import com.foxtrot.messenger.repository.CommunityChannelRepository;
import com.foxtrot.messenger.repository.CommunityMemberRepository;
import com.foxtrot.messenger.security.CallTokenService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

@Service
public class CallService {

    private static final List<CallStatus> ACTIVE_STATUSES = List.of(CallStatus.RINGING, CallStatus.ACTIVE);

    private final CallRepository callRepository;
    private final CallParticipantRepository callParticipantRepository;
    private final ChatMemberRepository chatMemberRepository;
    private final MediaServiceClient mediaServiceClient;
    private final CallTokenService callTokenService;
    private final SimpMessagingTemplate messagingTemplate;
    private final CallRateLimiter rateLimiter;
    private final BlockService blockService;
    private final ChatService chatService;
    private final ChatBroadcaster chatBroadcaster;
    private final PasswordAttemptLimiter passwordAttemptLimiter;
    private final CommunityChannelRepository communityChannels;
    private final CommunityMemberRepository communityMembers;
    private final String mediaServiceUrl;

    public CallService(CallRepository callRepository,
                        CallParticipantRepository callParticipantRepository,
                        ChatMemberRepository chatMemberRepository,
                        MediaServiceClient mediaServiceClient,
                        CallTokenService callTokenService,
                        SimpMessagingTemplate messagingTemplate,
                        CallRateLimiter rateLimiter,
                        BlockService blockService,
                        ChatService chatService,
                        ChatBroadcaster chatBroadcaster,
                        PasswordAttemptLimiter passwordAttemptLimiter,
                        CommunityChannelRepository communityChannels,
                        CommunityMemberRepository communityMembers,
                        @Value("${media-service.public-url}") String mediaServiceUrl) {
        this.communityChannels = communityChannels;
        this.communityMembers = communityMembers;
        this.passwordAttemptLimiter = passwordAttemptLimiter;
        this.chatService = chatService;
        this.chatBroadcaster = chatBroadcaster;
        this.callRepository = callRepository;
        this.callParticipantRepository = callParticipantRepository;
        this.chatMemberRepository = chatMemberRepository;
        this.mediaServiceClient = mediaServiceClient;
        this.callTokenService = callTokenService;
        this.messagingTemplate = messagingTemplate;
        this.rateLimiter = rateLimiter;
        this.blockService = blockService;
        this.mediaServiceUrl = mediaServiceUrl;
    }

    // ---------- запуск звонка ----------

    @Transactional
    public CallResponse joinCommunityChannel(UUID communityId, UUID channelId, UUID userId) {
        requireCommunityMember(communityId, userId);
        var channel = communityChannels.lockById(channelId)
                .orElseThrow(() -> new EntityNotFoundException("Channel not found"));
        if (channel.isPlatformBlocked()) throw new AccessDeniedException("Канал заблокирован");
        if (!communityId.equals(channel.getCommunityId()) || !"VOICE".equals(channel.getType())) {
            throw new EntityNotFoundException("Voice channel not found");
        }
        var existing = callRepository.findFirstByCommunityChannelIdAndStatusIn(channelId, ACTIVE_STATUSES);
        if (existing.isPresent()) return joinCall(existing.get().getId(), userId);
        Call call = createCallRecord(userId, null, CallStatus.ACTIVE);
        call.setCommunityChannelId(channelId);
        callRepository.save(call);
        addParticipant(call.getId(), userId);
        return toResponse(call, callTokenService.generate(userId, call.getId()));
    }

    @Transactional(readOnly = true)
    public List<UUID> communityVoiceParticipants(UUID communityId, UUID channelId, UUID userId) {
        requireCommunityMember(communityId, userId);
        var channel = communityChannels.findById(channelId)
                .orElseThrow(() -> new EntityNotFoundException("Channel not found"));
        if (channel.isPlatformBlocked()) throw new AccessDeniedException("Канал заблокирован");
        if (!communityId.equals(channel.getCommunityId()) || !"VOICE".equals(channel.getType())) {
            throw new EntityNotFoundException("Voice channel not found");
        }
        return callRepository.findFirstByCommunityChannelIdAndStatusIn(channelId, ACTIVE_STATUSES)
                .map(call -> callParticipantRepository.findByCallId(call.getId()).stream()
                        .filter(participant -> participant.getLeftAt() == null)
                        .map(CallParticipant::getUserId).toList())
                .orElseGet(List::of);
    }

    private void requireCommunityMember(UUID communityId, UUID userId) {
        if (userId == null || communityMembers.findByCommunityIdAndUserId(communityId, userId).isEmpty()) {
            throw new AccessDeniedException("Нет доступа к серверу");
        }
    }

    public void assertCommunityCallAccess(UUID callId, UUID userId) {
        Call call = getActiveOrAnyCall(callId);
        if (call.getChatId() != null || call.getCommunityChannelId() != null) {
            assertCanJoin(call, userId);
        }
    }

    public void requireParticipant(UUID callId, UUID userId, String guestGrant) {
        Call call = getActiveOrAnyCall(callId);
        if (call.getStatus() == CallStatus.ENDED) throw new AccessDeniedException("Звонок завершён");
        if (userId == null) {
            if (guestGrant == null || call.getChatId() != null || call.getCommunityChannelId() != null
                    || !callParticipantRepository.existsByCallIdAndGuestGrantAndLeftAtIsNull(callId, guestGrant)) {
                throw new AccessDeniedException("Войдите в конференцию");
            }
            return;
        }
        assertCanJoin(call, userId);
        if (!callParticipantRepository.existsByCallIdAndUserIdAndLeftAtIsNull(callId, userId)) {
            throw new AccessDeniedException("Вы не в конференции");
        }
    }

    public void checkMediaAdmission(UUID callId, UUID userId, long issuedAt) {
        requireParticipant(callId, userId, null);
        var participant = callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, userId)
                .orElseThrow(() -> new AccessDeniedException("Допуск отозван"));
        if (Boolean.TRUE.equals(participant.getKicked()) || participant.getJoinedAt().getEpochSecond() > issuedAt) {
            throw new AccessDeniedException("Допуск отозван");
        }
    }

    @Transactional
    public CallResponse startChatCall(UUID chatId, UUID ownerId) {
        if (!chatMemberRepository.existsByChatIdAndUserId(chatId, ownerId)) {
            throw new AccessDeniedException("Not a member of this chat: " + chatId);
        }
        assertNotBlockedInChat(chatId, ownerId);
        callRepository.findFirstByChatIdAndStatusIn(chatId, ACTIVE_STATUSES).ifPresent(existing -> {
            throw new EntityAlreadyExistsException("A call is already active in this chat");
        });

        Call call = createCallRecord(ownerId, chatId, CallStatus.RINGING);
        addParticipant(call.getId(), ownerId);
        Activity.log("CALL_STARTED", "user", ownerId, "call", call.getId(), "chat", chatId);
        notifyChatMembers(call, call.getStatus());

        return toResponse(call, callTokenService.generate(ownerId, call.getId()));
    }

    @Transactional
    public CallResponse startStandaloneCall(UUID ownerId) {
        // v1: открытая модель - любой залогиненный пользователь с callId/joinCode может
        // войти, без списка приглашённых и без гостевого доступа без аккаунта. Если позже
        // понадобится закрытая встреча - проверка приглашений добавляется в assertCanJoin.
        Call call = createCallRecord(ownerId, null, CallStatus.ACTIVE);
        addParticipant(call.getId(), ownerId);
        Activity.log("CALL_STARTED", "user", ownerId, "call", call.getId(), "chat", "standalone");

        return toResponse(call, callTokenService.generate(ownerId, call.getId()));
    }

    private Call createCallRecord(UUID ownerId, UUID chatId, CallStatus initialStatus) {
        rateLimiter.checkStartAllowed(ownerId);

        Call call = new Call();
        call.setOwnerId(ownerId);
        call.setChatId(chatId);
        call.setJoinCode(generateUniqueJoinCode());
        call.setStatus(initialStatus);
        call.setStartedAt(Instant.now());
        Call saved = callRepository.save(call); // нужен id до вызова media-service

        String roomId = mediaServiceClient.createRoom(saved.getId());
        saved.setMediaRoomId(roomId);
        return callRepository.save(saved);
    }

    private String generateUniqueJoinCode() {
        String code;
        do {
            code = String.valueOf(100_000_000 + new Random().nextInt(900_000_000));
        } while (callRepository.existsByJoinCode(code));
        return code;
    }

    // ---------- просмотр / вход / выход ----------

    public CallResponse getCall(UUID callId, UUID userId) {
        Call call = getActiveOrAnyCall(callId);
        assertCanJoin(call, userId);
        return toResponse(call, null); // без токена - его выдаём только на реальном join
    }

    // Для кнопки "переподключиться к звонку" в чате - вышел из звонка, но он ещё идёт,
    // не нужно отдельного POST /calls (он упадёт EntityAlreadyExistsException).
    public CallResponse getActiveCallForChat(UUID chatId, UUID userId) {
        if (!chatMemberRepository.existsByChatIdAndUserId(chatId, userId)) {
            throw new AccessDeniedException("Not a member of this chat: " + chatId);
        }
        return callRepository.findFirstByChatIdAndStatusIn(chatId, ACTIVE_STATUSES)
                .map(call -> toResponse(call, null))
                .orElse(null);
    }

    /** Публичная информация о конференции для страницы входа: без неё гость не знает, нужен ли пароль. */
    public record CallInfo(boolean active, boolean standalone, boolean requiresPassword, UUID ownerId) {}

    public CallInfo getCallInfo(UUID callId, UUID userId) {
        assertCommunityCallAccess(callId, userId);
        Call call = callRepository.findById(callId)
                .orElseThrow(() -> new EntityNotFoundException("Call not found: " + callId));
        return new CallInfo(
                call.getStatus() != CallStatus.ENDED,
                call.getChatId() == null && call.getCommunityChannelId() == null,
                call.getPasswordHash() != null,
                userId != null && userId.equals(call.getOwnerId()) ? userId : null
        );
    }

    /** Вход гостем: без учётной записи, по ссылке. Гостю выдаётся временный id только на эту конференцию. */
    @Transactional
    public CallResponse guestJoin(UUID callId, String password, String name, String clientIp) {
        Call call = requireOpenStandaloneCall(callId);
        assertPassword(call, password, clientIp);

        UUID guestId = UUID.randomUUID();
        if (call.getStatus() == CallStatus.RINGING) {
            call.setStatus(CallStatus.ACTIVE);
            callRepository.save(call);
        }
        addParticipant(callId, guestId);
        String displayName = name == null || name.isBlank() ? "Гость" : name.trim();
        if (displayName.length() > 40) displayName = displayName.substring(0, 40);
        final String guestName = displayName;
        callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, guestId).ifPresent(p -> {
            p.setDisplayName(guestName);
            p.setGuestGrant(UUID.randomUUID().toString());
            callParticipantRepository.save(p);
        });
        Activity.log("CALL_GUEST_JOINED", "call", callId);
        CallResponse response = toResponse(call, callTokenService.generate(guestId, callId));
        response.setGuestGrant(callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, guestId)
                .orElseThrow().getGuestGrant());
        return response;
    }

    /** Публичные ключи личности участников конференции, которые сейчас внутри. Гости ключей не имеют. */
    public List<UUID> activeAccountIds(UUID callId) {
        return callParticipantRepository.findByCallId(callId).stream()
                .filter(p -> p.getLeftAt() == null && p.getDisplayName() == null && !Boolean.TRUE.equals(p.getKicked()))
                .map(CallParticipant::getUserId).toList();
    }

    public java.util.Map<String, String> getParticipantIdentityKeys(UUID callId) {
        List<UUID> inside = callParticipantRepository.findByCallId(callId).stream()
                .filter(p -> p.getLeftAt() == null && p.getDisplayName() == null)
                .map(CallParticipant::getUserId)
                .toList();
        java.util.Map<String, String> keys = new java.util.HashMap<>();
        chatService.identityKeysOf(inside).forEach((userId, key) -> keys.put(userId.toString(), key));
        return keys;
    }

    public record ParticipantProfile(String name, String avatarUrl) {}

    public java.util.Map<String, ParticipantProfile> getParticipantProfiles(UUID callId) {
        var participants = callParticipantRepository.findByCallId(callId);
        var profiles = chatService.callProfilesOf(participants.stream()
                .filter(p -> p.getDisplayName() == null).map(CallParticipant::getUserId).distinct().toList());
        var result = new java.util.HashMap<String, ParticipantProfile>();
        for (var p : participants) {
            var profile = p.getDisplayName() == null ? profiles.get(p.getUserId())
                    : new ParticipantProfile(p.getDisplayName() + " (гость)", null);
            if (profile == null) continue;
            String id = p.getUserId().toString();
            if (p.getLeftAt() == null && !Boolean.TRUE.equals(p.getKicked())) result.put(id, profile);
            else result.putIfAbsent(id, new ParticipantProfile(profile.name(), null));
        }
        return result;
    }

    public java.util.Map<String, String> getParticipantNames(UUID callId) {
        var names = new java.util.HashMap<String, String>();
        getParticipantProfiles(callId).forEach((id, profile) -> names.put(id, profile.name()));
        return names;
    }

    /** Пароль конференции: задаёт и снимает только создатель (пустой пароль - снять). */
    @Transactional
    public void setCallPassword(UUID callId, UUID ownerId, String password) {
        Call call = callRepository.findById(callId)
                .orElseThrow(() -> new EntityNotFoundException("Call not found: " + callId));
        if (!ownerId.equals(call.getOwnerId())) {
            throw new AccessDeniedException("Пароль может поставить только создатель конференции.");
        }
        String trimmed = password == null ? "" : password.trim();
        if (trimmed.isEmpty()) {
            call.setPasswordHash(null);
        } else {
            if (trimmed.length() > 72) {
                throw new IllegalArgumentException("Пароль - не больше 72 символов.");
            }
            call.setPasswordHash(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(trimmed));
        }
        callRepository.save(call);
        Activity.log("CALL_PASSWORD_CHANGED", "user", ownerId, "call", callId, "set", call.getPasswordHash() != null);
    }

    private Call requireOpenStandaloneCall(UUID callId) {
        Call call = callRepository.findById(callId)
                .orElseThrow(() -> new EntityNotFoundException("Call not found: " + callId));
        if (call.getStatus() == CallStatus.ENDED) {
            throw new EntityNotFoundException("Call has already ended: " + callId);
        }
        if (call.getChatId() != null || call.getCommunityChannelId() != null) {
            // Звонки из чатов - только для участников чата, гостей туда не пускаем
            throw new AccessDeniedException("Гостям доступны только конференции по ссылке.");
        }
        return call;
    }

    private void assertPassword(Call call, String password, String clientIp) {
        if (call.getPasswordHash() == null) return;
        passwordAttemptLimiter.ensureAllowed(call.getId(), clientIp);
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Для входа нужен пароль конференции.");
        }
        if (!new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().matches(password, call.getPasswordHash())) {
            passwordAttemptLimiter.recordFailure(call.getId(), clientIp);
            throw new IllegalArgumentException("Неверный пароль конференции.");
        }
    }

    /** Удалить участника из конференции (только создатель). Повторный вход по той же учётной записи закрыт. */
    @Transactional
    public void kickParticipant(UUID callId, UUID ownerId, UUID targetId) {
        Call call = callRepository.findById(callId)
                .orElseThrow(() -> new EntityNotFoundException("Call not found: " + callId));
        if (!ownerId.equals(call.getOwnerId())) {
            throw new AccessDeniedException("Удалять участников может только создатель конференции.");
        }
        if (ownerId.equals(targetId)) {
            throw new IllegalArgumentException("Нельзя удалить самого себя.");
        }
        CallParticipant target = callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, targetId)
                .orElseThrow(() -> new EntityNotFoundException("Этого участника нет в конференции."));
        target.setLeftAt(Instant.now());
        target.setKicked(true);
        target.setGuestGrant(null);
        callParticipantRepository.save(target);

        try {
            mediaServiceClient.kickParticipant(callId, targetId);
        } catch (RuntimeException e) {
            // Соединение не закрылось, но участник уже помечен удалённым и не сможет вернуться
            org.slf4j.LoggerFactory.getLogger(CallService.class).warn("Не удалось отключить участника на медиасервере", e);
        }
        Activity.log("CALL_PARTICIPANT_KICKED", "user", ownerId, "call", callId, "target", targetId);
    }

    @Transactional
    public CallResponse joinCall(UUID callId, UUID userId) {
        return joinCall(callId, userId, null, null);
    }

    @Transactional
    public CallResponse joinCall(UUID callId, UUID userId, String password, String clientIp) {
        Call call = callRepository.findById(callId)
                .orElseThrow(() -> new EntityNotFoundException("Call not found: " + callId));

        if (call.getStatus() == CallStatus.ENDED) {
            throw new EntityNotFoundException("Call has already ended: " + callId);
        }

        assertCanJoin(call, userId);

        // Пароль нужен тем, кто ещё не в конференции; создатель и уже находящиеся внутри - без него
        boolean alreadyInside = callParticipantRepository.existsByCallIdAndUserIdAndLeftAtIsNull(callId, userId);
        boolean wasKicked = callParticipantRepository.findByCallId(callId).stream()
                .anyMatch(p -> userId.equals(p.getUserId()) && Boolean.TRUE.equals(p.getKicked()));
        if (wasKicked) {
            throw new AccessDeniedException("Вы удалены из этой конференции.");
        }
        if (!alreadyInside && !userId.equals(call.getOwnerId())) {
            assertPassword(call, password, clientIp);
        }

        if (call.getStatus() == CallStatus.RINGING) {
            call.setStatus(CallStatus.ACTIVE);
            callRepository.save(call);
        }

        if (!alreadyInside) {
            addParticipant(callId, userId);
        }
        Activity.log("CALL_JOINED", "user", userId, "call", callId);

        return toResponse(call, callTokenService.generate(userId, callId));
    }

    private void assertCanJoin(Call call, UUID userId) {
        if (call.getCommunityChannelId() != null) {
            var channel = communityChannels.findById(call.getCommunityChannelId())
                    .orElseThrow(() -> new AccessDeniedException("Канал недоступен"));
            if (channel.isPlatformBlocked()) throw new AccessDeniedException("Канал заблокирован");
            requireCommunityMember(channel.getCommunityId(), userId);
        }
        if (call.getChatId() != null) {
            if (userId == null || !chatMemberRepository.existsByChatIdAndUserId(call.getChatId(), userId)) {
                throw new AccessDeniedException("Not a member of this chat: " + call.getChatId());
            }
            assertNotBlockedInChat(call.getChatId(), userId);
        }
        // standalone (chatId == null): открытая модель v1, дополнительной проверки нет -
        // см. комментарий в startStandaloneCall.
    }

    // Чат 1:1 - значит у звонящего/входящего ровно один собеседник в этом чате.
    // Заблокированные друг другом не могут ни начать, ни присоединиться к звонку этого чата.
    private void assertNotBlockedInChat(UUID chatId, UUID userId) {
        if (chatService.isGroup(chatId)) return;
        UUID partnerId = chatMemberRepository.findByChatId(chatId).stream()
                .map(ChatMember::getUserId)
                .filter(id -> !id.equals(userId))
                .findFirst()
                .orElse(null);
        if (partnerId != null && blockService.isBlocked(userId, partnerId)) {
            throw new AccessDeniedException("Call blocked between these users");
        }
    }

    private Call getActiveOrAnyCall(UUID callId) {
        return callRepository.findById(callId)
                .orElseThrow(() -> new EntityNotFoundException("Call not found: " + callId));
    }

    @Transactional
    public void leaveCall(UUID callId, UUID userId) {
        Call call = getActiveOrAnyCall(callId);

        if (call.getCommunityChannelId() != null) assertCanJoin(call, userId);

        callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, userId)
                .ifPresent(p -> {
                    p.setLeftAt(Instant.now());
                    p.setGuestGrant(null);
                    callParticipantRepository.save(p);
                });
        Activity.log("CALL_LEFT", "user", userId, "call", callId);

        if (callParticipantRepository.countByCallIdAndLeftAtIsNull(callId) == 0) {
            finishCall(call);
        }
    }

    @Transactional
    public void endCall(UUID callId, UUID userId) {
        Call call = getActiveOrAnyCall(callId);

        if (!call.getOwnerId().equals(userId)) {
            throw new AccessDeniedException("Only the call owner can end it for everyone");
        }

        Instant now = Instant.now();
        for (CallParticipant participant : callParticipantRepository.findByCallId(callId)) {
            if (participant.getLeftAt() == null) {
                participant.setLeftAt(now);
                participant.setGuestGrant(null);
                callParticipantRepository.save(participant);
            }
        }

        finishCall(call);
        Activity.log("CALL_ENDED_FOR_ALL", "user", userId, "call", callId);
        mediaServiceClient.closeRoom(callId);
    }

    // A failed inventory request is not evidence that a room disappeared.
    @org.springframework.scheduling.annotation.Scheduled(initialDelay = 15000, fixedDelay = 30000)
    @Transactional
    public void reconcileRooms() {
        List<Call> candidates = callRepository.findByStatusIn(ACTIVE_STATUSES);
        if (candidates.isEmpty()) return;
        var rooms = mediaServiceClient.activeRooms();
        for (Call call : candidates) {
            if (!rooms.contains(call.getId())) onRoomEmpty(call.getId());
        }
    }

    private void finishCall(Call call) {
        if (call.getStatus() == CallStatus.ENDED) return;

        call.setStatus(CallStatus.ENDED);
        call.setEndedAt(Instant.now());
        recordChatCallMessage(call);
        callRepository.save(call);

        if (call.getChatId() != null) {
            notifyChatMembers(call, CallStatus.ENDED);
        }
    }

    // В чате остаётся запись о звонке: "Звонок, 12:34" если кто-то ответил, иначе "пропущенный/отменённый"
    private void recordChatCallMessage(Call call) {
        if (call.getChatId() == null || call.getEndedAt() == null) return;
        Optional<Instant> firstAnswer = callParticipantRepository.findByCallId(call.getId()).stream()
                .filter(p -> !p.getUserId().equals(call.getOwnerId()))
                .map(CallParticipant::getJoinedAt)
                .min(Comparator.naturalOrder());
        boolean answered = firstAnswer.isPresent();
        int duration = answered
                ? (int) Math.max(0, Duration.between(firstAnswer.get(), call.getEndedAt()).getSeconds())
                : 0;
        Message message = chatService.postCallMessage(call.getChatId(), call.getOwnerId(), answered, duration);
        chatBroadcaster.messageCreated(call.getChatId(), message);
    }

    private void addParticipant(UUID callId, UUID userId) {
        CallParticipant participant = new CallParticipant();
        participant.setCallId(callId);
        participant.setUserId(userId);
        participant.setJoinedAt(Instant.now());
        callParticipantRepository.save(participant);
    }

    // ---------- вебхуки от media-service ----------

    @Transactional
    public void onParticipantJoined(UUID callId, UUID userId) {
        requireParticipant(callId, userId, null);
    }

    @Transactional
    public void onParticipantLeft(UUID callId, UUID userId) {
        callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, userId)
                .ifPresent(p -> {
                    p.setLeftAt(Instant.now());
                    p.setGuestGrant(null);
                    callParticipantRepository.save(p);
                });
    }

    @Transactional
    public void onRoomEmpty(UUID callId) {
        callRepository.findById(callId).ifPresent(call -> {
            if (call.getStatus() == CallStatus.ENDED) return;
            Instant now = Instant.now();
            for (var participant : callParticipantRepository.findByCallId(callId)) {
                if (participant.getLeftAt() == null) {
                    participant.setLeftAt(now);
                    participant.setGuestGrant(null);
                }
            }
            finishCall(call);
        });
    }

    // group может быть null ("без группы") - исторический снимок в БД, не источник истины
    // для живой маршрутизации звука (та в памяти media-service, см. Foxtrot Calls - Roadmap §6.4)
    @Transactional
    public void onGroupChanged(UUID callId, UUID userId, String group) {
        callParticipantRepository.findByCallIdAndUserIdAndLeftAtIsNull(callId, userId)
                .ifPresent(p -> {
                    p.setGroupTag(group);
                    callParticipantRepository.save(p);
                });
    }

    // ---------- вспомогательное ----------

    private void notifyChatMembers(Call call, CallStatus status) {
        CallNotification notification = new CallNotification(call.getId(), call.getChatId(), call.getOwnerId(), status);
        for (ChatMember member : chatMemberRepository.findByChatId(call.getChatId())) {
            if (member.getLeftAt() != null) continue;
            if (status == CallStatus.RINGING && member.getUserId().equals(call.getOwnerId())) {
                continue; // хосту, который сам начал звонок, уведомление о входящем не нужно
            }
            messagingTemplate.convertAndSendToUser(member.getUserId().toString(), "/queue/calls", notification);
        }
    }

    private CallResponse toResponse(Call call, String callToken) {
        CallResponse response = new CallResponse();
        response.setCallId(call.getId());
        response.setChatId(call.getChatId());
        response.setStandalone(call.getChatId() == null && call.getCommunityChannelId() == null);
        response.setOwnerId(call.getOwnerId());
        response.setJoinCode(call.getJoinCode());
        response.setStatus(call.getStatus());
        response.setStartedAt(call.getStartedAt());
        response.setCallToken(callToken);
        response.setMediaServiceUrl(mediaServiceUrl);
        response.setRoomId(call.getMediaRoomId());
        return response;
    }
}
