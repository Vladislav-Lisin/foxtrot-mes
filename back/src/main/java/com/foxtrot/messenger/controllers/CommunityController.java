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
import org.springframework.data.domain.PageRequest;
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
    public CommunityController(CommunityRepository communities, CommunityMemberRepository members, CommunityChannelRepository channels, CommunityMessageRepository messages, UserRepository users) {
        this.communities = communities; this.members = members; this.channels = channels; this.messages = messages; this.users = users;
    }
    public record CreateCommunity(@NotBlank @Size(max = 100) String name, boolean publicAccess) {}
    public record CreateChannel(@NotBlank @Size(max = 100) String name, @NotBlank String type) {}
    public record SendMessage(@NotBlank @Size(max = 4000) String content) {}
    public record AddMember(@NotBlank @Size(max = 50) String tag) {}
    public record ChangeRole(@NotBlank String role) {}
    public record MemberView(UUID id, String username, String tag, String avatarUrl, String role) {}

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
        return channels.findByCommunityIdOrderByCreatedAtAsc(id);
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
    private void requireTextChannel(UUID communityId, UUID channelId, UUID userId) {
        requireMember(communityId, userId);
        CommunityChannel channel = channels.findById(channelId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!channel.getCommunityId().equals(communityId) || !channel.getType().equals("TEXT")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    private CommunityMember requireMember(UUID communityId, UUID userId) {
        return members.findByCommunityIdAndUserId(communityId, userId).orElseThrow(() -> new AccessDeniedException("Нет доступа к серверу"));
    }
    private void requireAdmin(UUID id, UUID userId) {
        if (!List.of("OWNER", "ADMIN").contains(requireMember(id, userId).getRole())) throw new AccessDeniedException("Недостаточно прав");
    }
    private CommunityChannel createChannelInternal(UUID id, String name, String type) {
        CommunityChannel channel = new CommunityChannel();
        channel.setCommunityId(id); channel.setName(name); channel.setType(type); channel.setCreatedAt(Instant.now());
        return channels.save(channel);
    }
}
