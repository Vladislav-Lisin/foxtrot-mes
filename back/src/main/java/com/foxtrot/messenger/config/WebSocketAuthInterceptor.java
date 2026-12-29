package com.foxtrot.messenger.config;

import com.foxtrot.messenger.repository.ChatMemberRepository;
import com.foxtrot.messenger.repository.UserRepository;
import com.foxtrot.messenger.security.JwtService;
import com.foxtrot.messenger.security.RefreshTokenService;
import com.foxtrot.messenger.security.UserPrincipal;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
@EnableScheduling
public class WebSocketAuthInterceptor implements ChannelInterceptor {
    private static final Set<String> PERSONAL = Set.of("/user/queue/chats", "/user/queue/messages", "/user/queue/calls");
    private static final String TOPIC = "/topic/chat/";
    private final JwtService jwt;
    private final RefreshTokenService sessions;
    private final UserRepository users;
    private final ChatMemberRepository members;
    private record Login(UUID user, UUID session, Instant expiry) {}
    private final ConcurrentHashMap<String, Login> logins = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WebSocketSession> sockets = new ConcurrentHashMap<>();

    public WebSocketAuthInterceptor(JwtService jwt, RefreshTokenService sessions, UserRepository users, ChatMemberRepository members) {
        this.jwt = jwt;
        this.sessions = sessions;
        this.users = users;
        this.members = members;
    }

    WebSocketHandler track(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override public void afterConnectionEstablished(WebSocketSession socket) throws Exception {
                super.afterConnectionEstablished(socket);
                sockets.put(socket.getId(), socket);
            }

            @Override public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) throws Exception {
                sockets.remove(socket.getId(), socket);
                logins.remove(socket.getId());
                super.afterConnectionClosed(socket, status);
            }
        };
    }

    private boolean valid(Login login) {
        return login != null && login.expiry().isAfter(Instant.now()) && sessions.active(login.session(), login.user());
    }

    @Scheduled(fixedDelay = 15000)
    public void expireSockets() {
        logins.forEach((id, login) -> {
            if (valid(login) || !logins.remove(id, login)) return;
            var socket = sockets.get(id);
            if (socket != null) {
                try { socket.close(CloseStatus.POLICY_VIOLATION); }
                catch (java.io.IOException ignored) { /* already disconnected */ }
            }
        });
    }

    private void connect(StompHeaderAccessor headers) {
        String bearer = headers.getFirstNativeHeader("Authorization");
        if (bearer == null || !bearer.startsWith("Bearer ")) throw denied();
        String token = bearer.substring(7);
        var claims = jwt.extractAllClaimsIfValid(token);
        if (claims == null || claims.getId() == null || claims.getExpiration() == null) throw denied();
        var user = users.findByEmail(claims.getSubject()).orElseThrow(WebSocketAuthInterceptor::denied);
        var login = new Login(user.getId(), UUID.fromString(claims.getId()), claims.getExpiration().toInstant());
        if (user.isPlatformBlocked() || !valid(login) || !jwt.issuedAfter(claims, user.getSessionsRevokedAt())) throw denied();
        if (logins.putIfAbsent(headers.getSessionId(), login) != null) throw denied();
        var principal = new UserPrincipal(user);
        headers.setUser(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private static MessagingException denied() { return new MessagingException("Access denied"); }

    private boolean member(String destination, Login login) {
        if (destination == null || !destination.startsWith(TOPIC)) return false;
        String suffix = destination.substring(TOPIC.length());
        try {
            UUID id = UUID.fromString(suffix);
            return id.toString().equals(suffix) && members.existsByChatIdAndUserId(id, login.user());
        } catch (IllegalArgumentException ex) { return false; }
    }

    @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var h = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (h == null || h.getSessionId() == null) throw denied();
        var command = h.getCommand();
        if (command == StompCommand.DISCONNECT) {
            logins.remove(h.getSessionId());
            return message;
        }
        if (h.getMessageType() == SimpMessageType.HEARTBEAT) return message;
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            connect(h);
            return message;
        }
        Login login = logins.get(h.getSessionId());
        if (!valid(login) || h.getUser() == null || !login.user().toString().equals(h.getUser().getName())) throw denied();
        String dest = h.getDestination();
        if (command == StompCommand.UNSUBSCRIBE) return message;
        if (command == StompCommand.SEND && ("/app/chat".equals(dest) || "/app/read".equals(dest))) return message;
        if (command == StompCommand.SUBSCRIBE && dest != null && (PERSONAL.contains(dest) || member(dest, login))) return message;
        throw denied();
    }

    // The broker's outbound user header need not identify the recipient. Use the transport session.
    ChannelInterceptor outbound() {
        return new ChannelInterceptor() {
            @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
                var h = message.getHeaders();
                if (SimpMessageHeaderAccessor.getMessageType(h) != SimpMessageType.MESSAGE) return message;
                String id = SimpMessageHeaderAccessor.getSessionId(h);
                var login = id == null ? null : logins.get(id);
                if (!valid(login)) return null;
                String dest = SimpMessageHeaderAccessor.getDestination(h);
                if (dest == null || !(dest.startsWith("/queue/") || dest.startsWith("/user/queue/") || member(dest, login))) return null;
                return message;
            }
        };
    }
}
