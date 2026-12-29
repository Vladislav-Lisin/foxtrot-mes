package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.entity.*;
import com.foxtrot.messenger.repository.*;
import com.foxtrot.messenger.security.UserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.foxtrot.messenger.services.FileStorageService;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import com.foxtrot.messenger.integration.MediaServiceClient;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/communities")
public class CommunityController {
    private final CommunityRepository communities;
    private final CommunityMemberRepository members;
    private final CommunityChannelRepository channels;
    private final CommunityMessageRepository messages;
    private final UserRepository users;
    private final FileStorageService files;
    private final JdbcTemplate jdbc;
    private final MediaServiceClient media;
    public CommunityController(CommunityRepository communities, CommunityMemberRepository members, CommunityChannelRepository channels, CommunityMessageRepository messages, UserRepository users, FileStorageService files, JdbcTemplate jdbc, MediaServiceClient media) {
        this.communities = communities; this.members = members; this.channels = channels; this.messages = messages; this.users = users;
        this.files = files;
        this.jdbc = jdbc;
        this.media = media;
    }
    public record CreateCommunity(@NotBlank @Size(max = 100) String name, boolean publicAccess) {}
    public record CreateChannel(@NotBlank @Size(max = 100) String name, @NotBlank String type) {}
    public record SendMessage(@NotBlank @Size(max = 4000) String content) {}
    public record AddMember(@NotBlank @Size(max = 50) String tag) {}
    public record ChangeRole(@NotBlank String role) {}
    public record MemberView(UUID id, String username, String tag, String avatarUrl, String role) {}
    public record ChannelStatus(UUID channelId, UUID communityId, long unreadCount, boolean muted) {}
    public record ReadRequest(UUID messageId) {}
    public record MuteRequest(boolean muted) {}
    public record UpdateCommunity(@NotBlank @Size(max = 100) String name) {}

    @GetMapping("/muted")
    public List<UUID> mutedCommunities(@AuthenticationPrincipal UserPrincipal user) {
        return members.findByUserId(user.getId()).stream()
                .filter(CommunityMember::isNotificationsMuted)
                .map(CommunityMember::getCommunityId).toList();
    }

    @PutMapping("/{id}/mute")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void muteCommunity(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id,
            @RequestBody MuteRequest request) {
        CommunityMember member = requireMember(id, user.getId());
        member.setNotificationsMuted(request.muted());
        members.save(member);
    }

    @PostMapping("/{id}/channels/{channelId}/cover")
    public CommunityChannel setChannelCover(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id,
            @PathVariable UUID channelId, @RequestParam("file") MultipartFile file) {
        return updateChannelCover(id, channelId, user.getId(), file);
    }

    @DeleteMapping("/{id}/channels/{channelId}/cover")
    public CommunityChannel resetChannelCover(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id,
            @PathVariable UUID channelId) {
        return updateChannelCover(id, channelId, user.getId(), null);
    }

    private CommunityChannel updateChannelCover(UUID id, UUID channelId, UUID userId, MultipartFile file) {
        requireAdmin(id, userId);
        CommunityChannel channel = channels.findById(channelId)
                .filter(item -> item.getCommunityId().equals(id) && !item.isPlatformBlocked())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        channel.setCoverUrl(file == null ? null : files.store(file));
        return channels.save(channel);
    }

    @GetMapping("/channel-status")
    public List<ChannelStatus> channelStatus(@AuthenticationPrincipal UserPrincipal user) {
        return jdbc.query("""
            select c.id,c.community_id,coalesce(s.muted,false) muted,
              count(m.id) filter (where m.sender_id <> ? and (s.last_read_at is null or m.created_at > s.last_read_at)) unread
            from community_channels c join community_members cm on cm.community_id=c.community_id and cm.user_id=?
            left join community_channel_states s on s.channel_id=c.id and s.user_id=cm.user_id
            left join community_messages m on m.channel_id=c.id
            where c.type='TEXT' and not coalesce(c.platform_blocked,false)
            group by c.id,c.community_id,s.muted
            """, (rs,i) -> new ChannelStatus((UUID)rs.getObject("id"),(UUID)rs.getObject("community_id"),rs.getLong("unread"),rs.getBoolean("muted")), user.getId(),user.getId());
    }

    @PostMapping("/{id}/channels/{channelId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID channelId, @RequestBody ReadRequest request) {
        requireTextChannel(id, channelId, user.getId());
        if (request.messageId() == null) return;
        CommunityMessage message = messages.findById(request.messageId()).filter(m -> channelId.equals(m.getChannelId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        jdbc.update("""
            insert into community_channel_states(id,channel_id,user_id,last_read_at,muted) values (?,?,?,?,false)
            on conflict (channel_id,user_id) do update set last_read_at=greatest(community_channel_states.last_read_at,excluded.last_read_at)
            """, UUID.randomUUID(), channelId, user.getId(), java.sql.Timestamp.from(message.getCreatedAt()));
    }

    @PutMapping("/{id}/channels/{channelId}/mute")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mute(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID channelId, @RequestBody MuteRequest request) {
        requireTextChannel(id, channelId, user.getId());
        jdbc.update("""
            insert into community_channel_states(id,channel_id,user_id,muted) values (?,?,?,?)
            on conflict (channel_id,user_id) do update set muted=excluded.muted
            """,UUID.randomUUID(),channelId,user.getId(),request.muted());
    }

    @GetMapping
    public List<Community> list(@AuthenticationPrincipal UserPrincipal user) {
        return communities.findAllById(members.findByUserId(user.getId()).stream().map(CommunityMember::getCommunityId).toList());
    }
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Community create(@AuthenticationPrincipal UserPrincipal user, @Valid @RequestBody CreateCommunity request) {
        Community community = new Community();
        community.setName(request.name().trim()); community.setPublicAccess(request.publicAccess());
        community.setOwnerId(user.getId()); community.setCreatedAt(Instant.now());
        community = communities.save(community);
        CommunityMember member = new CommunityMember();
        member.setCommunityId(community.getId()); member.setUserId(user.getId()); member.setRole("OWNER"); members.save(member);
        createChannelInternal(community.getId(), "общий", "TEXT");
        createChannelInternal(community.getId(), "Общая", "VOICE");
        return community;
    }
    @GetMapping("/{id}/channels")
    public List<CommunityChannel> channels(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id) {
        requireMember(id, user.getId());
        return channels.findByCommunityIdOrderByCreatedAtAsc(id).stream().filter(channel -> !channel.isPlatformBlocked()).toList();
    }
    @GetMapping("/{id}/members")
    public List<MemberView> members(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id) {
        requireMember(id, user.getId());
        return members.findByCommunityId(id).stream().map(member -> {
            User person = users.findById(member.getUserId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            return new MemberView(person.getId(), person.getUsername(), person.getTag(), person.getAvatarUrl(), member.getRole());
        }).toList();
    }
    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public MemberView addMember(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @Valid @RequestBody AddMember request) {
        requireAdmin(id, user.getId());
        String tag = request.tag().trim().replaceFirst("^@", "");
        User person = users.findByTag(tag).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
        if ("NOBODY".equals(person.getGroupInvitePolicy())) throw new AccessDeniedException("Пользователь запретил приглашения");
        if (members.findByCommunityIdAndUserId(id, person.getId()).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Пользователь уже состоит на сервере");
        CommunityMember member = new CommunityMember(); member.setCommunityId(id); member.setUserId(person.getId()); member.setRole("MEMBER");
        members.save(member);
        return new MemberView(person.getId(), person.getUsername(), person.getTag(), person.getAvatarUrl(), member.getRole());
    }
    @PutMapping("/{id}")
    @Transactional
    public Community updateCommunity(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @Valid @RequestBody UpdateCommunity request) {
        requireOwner(id, user.getId());
        Community community = communities.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String name = request.name().trim();
        if (name.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите название сервера");
        community.setName(name);
        return communities.save(community);
    }
    @PostMapping(value = "/{id}/avatar", consumes = "multipart/form-data")
    @Transactional
    public Community updateAvatar(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        requireOwner(id, user.getId());
        Community community = communities.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        community.setAvatarUrl(files.store(file));
        return communities.save(community);
    }
    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void removeMember(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID memberId) {
        requireOwner(id, user.getId());
        CommunityMember target = requireMember(id, memberId);
        if ("OWNER".equals(target.getRole())) throw new AccessDeniedException("Нельзя удалить владельца");
        List<UUID> activeCalls = jdbc.queryForList("""
                select cp.call_id from call_participants cp join calls c on c.id=cp.call_id
                join community_channels ch on ch.id=c.community_channel_id
                where ch.community_id=? and cp.user_id=? and cp.left_at is null and c.status in ('ACTIVE','RINGING')
                """, UUID.class, id, memberId);
        for (UUID callId : activeCalls) media.kickParticipant(callId, memberId);
        jdbc.update("update call_participants set left_at=now() where user_id=? and left_at is null and call_id in (select c.id from calls c join community_channels ch on ch.id=c.community_channel_id where ch.community_id=?)", memberId, id);
        jdbc.update("delete from community_channel_states where user_id=? and channel_id in (select id from community_channels where community_id=?)", memberId, id);
        members.delete(target);
    }
    @PutMapping("/{id}/members/{memberId}/role")
    @Transactional
    public void changeRole(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID memberId, @Valid @RequestBody ChangeRole request) {
        CommunityMember owner = requireMember(id, user.getId());
        if (!"OWNER".equals(owner.getRole())) throw new AccessDeniedException("Только владелец может менять роли");
        if (!List.of("ADMIN", "MEMBER").contains(request.role())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Недопустимая роль");
        CommunityMember target = requireMember(id, memberId);
        if ("OWNER".equals(target.getRole())) throw new AccessDeniedException("Нельзя изменить роль владельца");
        target.setRole(request.role()); members.save(target);
    }
    @PostMapping("/{id}/channels")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CommunityChannel createChannel(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @Valid @RequestBody CreateChannel request) {
        requireAdmin(id, user.getId());
        if (!List.of("TEXT", "VOICE").contains(request.type())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неверный тип канала");
        return createChannelInternal(id, request.name().trim(), request.type());
    }
    @GetMapping("/{id}/channels/{channelId}/messages")
    public List<CommunityMessage> messages(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID channelId) {
        requireTextChannel(id, channelId, user.getId());
        var result = new java.util.ArrayList<>(messages.findByChannelIdOrderByCreatedAtDesc(channelId, PageRequest.of(0, 100)));
        java.util.Collections.reverse(result);
        return result;
    }
    @PostMapping("/{id}/channels/{channelId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public CommunityMessage send(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID channelId, @Valid @RequestBody SendMessage request) {
        requireTextChannel(id, channelId, user.getId());
        CommunityMessage message = new CommunityMessage();
        message.setChannelId(channelId); message.setSenderId(user.getId()); message.setContent(request.content().trim()); message.setCreatedAt(Instant.now());
        return messages.save(message);
    }
    @PostMapping(value = "/{id}/channels/{channelId}/messages/attachment", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public CommunityMessage sendAttachment(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, @PathVariable UUID channelId,
            @RequestParam("file") MultipartFile file, @RequestParam(defaultValue = "") String content) {
        requireTextChannel(id, channelId, user.getId());
        if (content.length() > 4000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Сообщение слишком длинное");
        var stored = files.storeAttachment(file);
        CommunityMessage message = new CommunityMessage();
        message.setChannelId(channelId); message.setSenderId(user.getId()); message.setContent(content.trim()); message.setCreatedAt(Instant.now());
        message.setAttachmentUrl(stored.url()); message.setAttachmentType(stored.type()); message.setAttachmentName(file.getOriginalFilename());
        return messages.save(message);
    }
    @PostMapping(value = "/{id}/channels/{channelId}/messages/voice", consumes = {"audio/webm", "audio/ogg", "audio/mp4"})
    @ResponseStatus(HttpStatus.CREATED)
    public CommunityMessage sendVoice(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id,
            @PathVariable UUID channelId, jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        requireTextChannel(id, channelId, user.getId());
        var stored = files.storeVoice(request);
        CommunityMessage message = new CommunityMessage();
        message.setChannelId(channelId);
        message.setSenderId(user.getId());
        message.setContent("");
        message.setCreatedAt(Instant.now());
        message.setAttachmentUrl(stored.url());
        message.setAttachmentType(stored.type());
        try {
            return messages.save(message);
        } catch (RuntimeException e) {
            files.deleteAttachments(List.of(stored.url()));
            throw e;
        }
    }

    private void requireTextChannel(UUID communityId, UUID channelId, UUID userId) {
        requireMember(communityId, userId);
        CommunityChannel channel = channels.findById(channelId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (channel.isPlatformBlocked()) throw new AccessDeniedException("Канал заблокирован");
        if (!channel.getCommunityId().equals(communityId) || !channel.getType().equals("TEXT")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    private CommunityMember requireMember(UUID communityId, UUID userId) {
        return members.findByCommunityIdAndUserId(communityId, userId).orElseThrow(() -> new AccessDeniedException("Нет доступа к серверу"));
    }
    private void requireAdmin(UUID id, UUID userId) {
        if (!List.of("OWNER", "ADMIN").contains(requireMember(id, userId).getRole())) throw new AccessDeniedException("Недостаточно прав");
    }
    private void requireOwner(UUID id, UUID userId) {
        if (!"OWNER".equals(requireMember(id, userId).getRole())) throw new AccessDeniedException("Только владелец может менять настройки сервера");
    }
    private CommunityChannel createChannelInternal(UUID id, String name, String type) {
        CommunityChannel channel = new CommunityChannel();
        channel.setCommunityId(id); channel.setName(name); channel.setType(type); channel.setCreatedAt(Instant.now());
        return channels.save(channel);
    }
}
