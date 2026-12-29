package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.repository.CallParticipantRepository;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.services.CallService;
import com.foxtrot.messenger.services.VoiceMessageStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.file.*;
import java.util.*;

@RestController
public class UploadController {
    private final Path directory;
    private final JdbcTemplate db;
    private final VoiceMessageStorage voices;
    private final CallService calls;
    private final CallParticipantRepository participants;

    public UploadController(@Value("${app.uploads.dir:./uploads}") String root, JdbcTemplate db,
                            CallService calls, CallParticipantRepository participants, VoiceMessageStorage voices) {
        this.voices = voices;
        directory = Path.of(root).toAbsolutePath().normalize();
        this.db = db;
        this.calls = calls;
        this.participants = participants;
    }

    private boolean allowed(String url, UserPrincipal principal) {
        // Voice messages always require authenticated membership.
        if (VoiceMessageStorage.contentType(url) != null && principal == null) return false;
        // Only current profile avatars and public community avatars are public.
        if (VoiceMessageStorage.contentType(url) == null) {
            if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from users where avatar_url=?)",
                    Boolean.class, url))) return true;
            if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from communities where avatar_url=? and public_access=true)", Boolean.class, url))) return true;
        }
        if (principal == null) return false;
        UUID user = principal.getId();
        if (Boolean.TRUE.equals(db.queryForObject("""
                select exists (
                    select 1 from users where id=? and default_background_url=?
                    union all
                    select 1 from communities c join community_members cm on cm.community_id=c.id where cm.user_id=? and c.avatar_url=?
                    union all
                    select 1 from chat_members cm join chats c on c.id=cm.chat_id
                    where cm.user_id=? and cm.left_at is null and (cm.background_url=? or c.avatar_url=? or c.cover_url=?)
                    union all
                    select 1 from community_channels c join community_members cm on cm.community_id=c.community_id
                    where cm.user_id=? and c.cover_url=? and not coalesce(c.platform_blocked,false)
                    union all
                    select 1 from messages m join chat_members cm on cm.chat_id=m.chat_id
                    where m.attachment_url=? and cm.user_id=? and cm.left_at is null and not coalesce(m.is_deleted,false)
                    and not exists (select 1 from hidden_messages h where h.message_id=m.id and h.user_id=cm.user_id)
                    union all
                    select 1 from community_messages m join community_channels c on c.id=m.channel_id
                    join community_members cm on cm.community_id=c.community_id
                    where m.attachment_url=? and cm.user_id=? and c.type='TEXT' and not coalesce(c.platform_blocked,false)
                )
                """, Boolean.class, user, url, user, url, user, url, url, url, user, url, url, user, url, user))) return true;

        for (UUID call : db.queryForList("select call_id from call_messages where attachment_url=?", UUID.class, url)) {
            if (!participants.existsByCallIdAndUserIdAndLeftAtIsNull(call, user)) continue;
            calls.getCall(call, user);
            calls.assertCommunityCallAccess(call, user);
            return true;
        }
        return false;
    }

    @GetMapping("/uploads/{name}")
    public ResponseEntity<Resource> get(@PathVariable String name, @AuthenticationPrincipal UserPrincipal principal) {
        if (!name.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}[.][a-z0-9]{2,5}")
                || !allowed("/uploads/" + name, principal)) return ResponseEntity.notFound().build();
        Path file = directory.resolve(name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return ResponseEntity.notFound().build();
        String voiceType = VoiceMessageStorage.contentType(name);
        String type = voiceType != null ? voiceType : switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "jpg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "mp4" -> "video/mp4";
            case "mov" -> "video/quicktime";
            case "webm" -> "video/webm";
            default -> "application/octet-stream";
        };
        var response = ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Cross-Origin-Resource-Policy", "same-site")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .contentType(MediaType.parseMediaType(type));
        if (type.equals("application/octet-stream")) response.header("Content-Disposition", "attachment");
        if (voiceType != null) return response.body(new ByteArrayResource(voices.read(name)));
        return response.body(new FileSystemResource(file));
    }
}
