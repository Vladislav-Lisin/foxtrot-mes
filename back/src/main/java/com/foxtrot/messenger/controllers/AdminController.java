package com.foxtrot.messenger.controllers;

import com.foxtrot.messenger.entity.User;
import com.foxtrot.messenger.repository.*;
import com.foxtrot.messenger.security.AdminAccessService;
import com.foxtrot.messenger.security.UserPrincipal;
import com.foxtrot.messenger.integration.MediaServiceClient;
import com.foxtrot.messenger.services.LoginAttemptService;
import com.foxtrot.messenger.exception.custom.TooManyRequestsException;
import com.foxtrot.messenger.logging.Activity;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@RestController
@RequestMapping("/admin")
public class AdminController {
    private final AdminAccessService access;
    private final UserRepository users;
    private final CommunityRepository communities;
    private final CommunityChannelRepository channels;
    private final CommunityMessageRepository messages;
    private final JdbcTemplate jdbc;
    private final MediaServiceClient media;
    private final LoginAttemptService attempts;
    public AdminController(AdminAccessService access, UserRepository users, CommunityRepository communities, CommunityChannelRepository channels, CommunityMessageRepository messages, JdbcTemplate jdbc, MediaServiceClient media, LoginAttemptService attempts) {
        this.access=access; this.users=users; this.communities=communities; this.channels=channels; this.messages=messages; this.jdbc=jdbc;
        this.media=media;
        this.attempts=attempts;
    }
    private void check(UserPrincipal user, String session) { access.require(user.getId(), session); }
    public record PasswordRequest(String password) {}
    public record AccessResponse(String session) {}
    public record UserRow(UUID id, String username, String email, String tag, String avatarUrl, Instant lastSeen, boolean online, boolean blocked, Instant createdAt, long sentMessages, long conferences) {}
    public record ChannelRow(UUID id, UUID communityId, String communityName, UUID ownerId, String name, String type, boolean publicAccess, boolean blocked) {}

    @PostMapping("/access")
    public AccessResponse access(@AuthenticationPrincipal UserPrincipal user, @RequestBody PasswordRequest request) {
        String key = "admin:" + user.getId(); attempts.check(key);
        try { String token = access.open(user.getId(), request.password()); attempts.reset(key); return new AccessResponse(token); }
        catch (AccessDeniedException e) { if (attempts.failed(key) >= 4) throw new TooManyRequestsException("Слишком много попыток. Повторите вход позже."); throw e; }
    }
    @GetMapping("/overview")
    public Map<String,Object> overview(@AuthenticationPrincipal UserPrincipal user, @RequestHeader("X-Admin-Session") String session) {
        check(user, session); Instant cutoff = Instant.now().minusSeconds(60);
        Integer total = jdbc.queryForObject("select count(*) from users", Integer.class);
        Integer online = jdbc.queryForObject("select count(*) from users where last_seen >= ? and coalesce(platform_blocked,false)=false", Integer.class, java.sql.Timestamp.from(cutoff));
        return Map.of("totalUsers", total == null ? 0 : total, "onlineUsers", online == null ? 0 : online);
    }
    @GetMapping("/users")
    public Map<String,Object> userList(@AuthenticationPrincipal UserPrincipal user, @RequestHeader("X-Admin-Session") String session, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="30") int size, @RequestParam(defaultValue="") String q) {
        check(user, session); int safePage=Math.max(0,page), safeSize=Math.min(100,Math.max(1,size)); String term="%"+q.trim().toLowerCase()+"%";
        List<UserRow> rows=jdbc.query("select u.id,u.username,u.email,u.tag,u.avatar_url,u.last_seen,coalesce(u.last_seen >= ?,false) online,coalesce(u.platform_blocked,false) blocked,u.created_at, (select count(*) from messages m where m.sender_id=u.id and coalesce(m.is_deleted,false)=false) + (select count(*) from community_messages cm where cm.sender_id=u.id) + (select count(*) from call_messages cmsg where cmsg.sender_id=u.id) sent_messages, (select count(distinct cp.call_id) from call_participants cp where cp.user_id=u.id) conferences from users u where lower(u.username) like ? or lower(u.email) like ? or lower(coalesce(u.tag,'')) like ? order by u.created_at desc limit ? offset ?", (rs,i)->new UserRow((UUID)rs.getObject("id"),rs.getString("username"),rs.getString("email"),rs.getString("tag"),rs.getString("avatar_url"),rs.getTimestamp("last_seen")==null?null:rs.getTimestamp("last_seen").toInstant(),rs.getBoolean("online"),rs.getBoolean("blocked"),rs.getTimestamp("created_at")==null?null:rs.getTimestamp("created_at").toInstant(),rs.getLong("sent_messages"),rs.getLong("conferences")),java.sql.Timestamp.from(Instant.now().minusSeconds(60)),term,term,term,safeSize,safePage*safeSize);
        Integer total=jdbc.queryForObject("select count(*) from users where lower(username) like ? or lower(email) like ? or lower(coalesce(tag,'')) like ?",Integer.class,term,term,term);
        return Map.of("items",rows,"total",total==null?0:total,"page",safePage,"size",safeSize);
    }
    @PutMapping("/users/{id}/block") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void blockUser(@AuthenticationPrincipal UserPrincipal user,@RequestHeader("X-Admin-Session") String session,@PathVariable UUID id,@RequestBody Map<String,Boolean> body) {
        check(user,session); if(id.equals(user.getId()) && Boolean.TRUE.equals(body.get("blocked"))) throw new AccessDeniedException("Нельзя заблокировать свой аккаунт");
        User target=users.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)); target.setPlatformBlocked(Boolean.TRUE.equals(body.get("blocked"))); if(target.isPlatformBlocked()) target.setSessionsRevokedAt(Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(1)); users.save(target);
        if(target.isPlatformBlocked()) jdbc.update("delete from refresh_token where user_id = ?", id);
        if(target.isPlatformBlocked()) {
            for(UUID callId : jdbc.query("select distinct call_id from call_participants where user_id=? and left_at is null",(rs,i)->(UUID)rs.getObject(1),id)) media.kickParticipant(callId,id);
            jdbc.update("update call_participants set left_at=now() where user_id=? and left_at is null",id);
        }
        Activity.log("ADMIN_USER_BLOCK_CHANGED", "admin", user.getId(), "user", id, "blocked", target.isPlatformBlocked());
    }
    @GetMapping("/activity")
    public List<Map<String,Object>> activity(@AuthenticationPrincipal UserPrincipal user,@RequestHeader("X-Admin-Session") String session,@RequestParam(defaultValue="day") String range) {
        check(user,session); Duration duration=switch(range){case "week"->Duration.ofDays(7);case "month"->Duration.ofDays(30);default->Duration.ofDays(1);};
        Instant end=Instant.now().truncatedTo(ChronoUnit.HOURS).plus(1,ChronoUnit.HOURS); Instant start=end.minus(duration);
        return jdbc.query("select hour_start, count(distinct user_id) active_users from hourly_activity where hour_start >= ? and hour_start < ? group by hour_start order by hour_start",(rs,i)->Map.<String,Object>of("hour",rs.getTimestamp(1).toInstant().toString(),"activeUsers",rs.getInt(2)),java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));
    }
    @GetMapping("/users/{id}/channels")
    public List<ChannelRow> ownedChannels(@AuthenticationPrincipal UserPrincipal user,@RequestHeader("X-Admin-Session") String session,@PathVariable UUID id) {
        check(user,session); if(!users.existsById(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return jdbc.query("select ch.id,ch.community_id,c.name,c.owner_id,ch.name,ch.type,c.public_access,coalesce(ch.platform_blocked,false) from community_channels ch join communities c on c.id=ch.community_id where c.owner_id=? order by c.created_at desc,ch.created_at",(rs,i)->new ChannelRow((UUID)rs.getObject(1),(UUID)rs.getObject(2),rs.getString(3),(UUID)rs.getObject(4),rs.getString(5),rs.getString(6),rs.getBoolean(7),rs.getBoolean(8)),id);
    }
    @PutMapping("/channels/{id}/block") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void blockChannel(@AuthenticationPrincipal UserPrincipal user,@RequestHeader("X-Admin-Session") String session,@PathVariable UUID id,@RequestBody Map<String,Boolean> body) {
        check(user,session); var channel=channels.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)); channel.setPlatformBlocked(Boolean.TRUE.equals(body.get("blocked"))); channels.save(channel);
        if(channel.isPlatformBlocked()) {
            for(UUID callId : jdbc.query("select id from calls where community_channel_id=? and status in ('ACTIVE','RINGING')",(rs,i)->(UUID)rs.getObject(1),id)) media.closeRoom(callId);
            jdbc.update("update call_participants set left_at=now() where left_at is null and call_id in (select id from calls where community_channel_id=?)",id);
            jdbc.update("update calls set status='ENDED', ended_at=now() where community_channel_id=? and status in ('ACTIVE','RINGING')",id);
        }
        Activity.log("ADMIN_CHANNEL_BLOCK_CHANGED", "admin", user.getId(), "channel", id, "blocked", channel.isPlatformBlocked());
    }
    @GetMapping("/channels/{id}/messages")
    public List<?> channelMessages(@AuthenticationPrincipal UserPrincipal user,@RequestHeader("X-Admin-Session") String session,@PathVariable UUID id,@RequestParam(defaultValue="0") int page) {
        check(user,session); if(!channels.existsById(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Activity.log("ADMIN_CHANNEL_MESSAGES_VIEWED", "admin", user.getId(), "channel", id, "page", page);
        return messages.findByChannelIdOrderByCreatedAtDesc(id,org.springframework.data.domain.PageRequest.of(Math.max(page,0),100));
    }
}
