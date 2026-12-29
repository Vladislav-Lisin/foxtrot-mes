package com.foxtrot.messenger.security;

import com.foxtrot.messenger.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.List;
import java.util.UUID;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import com.foxtrot.messenger.entity.User;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final RefreshTokenService sessions;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository, JdbcTemplate jdbc, RefreshTokenService sessions) {
        this.sessions = sessions;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.jdbc = jdbc;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        boolean media = request.getRequestURI().startsWith("/uploads/") &&
                ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()));
        if (media && authHeader == null && request.getCookies() != null) {
            for (var cookie : request.getCookies()) {
                if ("ft_media".equals(cookie.getName())) authHeader = "Bearer " + cookie.getValue();
            }
        }

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String token = authHeader.substring(7);

        var claims = jwtService.extractAllClaimsIfValid(token);
        if (claims == null || claims.getId() == null || claims.getExpiration() == null) {
            filterChain.doFilter(request, response);
            return;
        }
        final String email = claims.getSubject();
        final UUID sessionId;
        try {
            sessionId = UUID.fromString(claims.getId());
        } catch (IllegalArgumentException ex) {
            filterChain.doFilter(request, response);
            return;
        }

        if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {

            var userOpt = userRepository.findByEmail(email);

            if (userOpt.isEmpty()) {
                filterChain.doFilter(request, response);
                return;
            }

            var user = userOpt.get();

            if (user.isPlatformBlocked() || !sessions.active(sessionId, user.getId())) {
                filterChain.doFilter(request, response);
                return;
            }

            if (jwtService.issuedAfter(claims, user.getSessionsRevokedAt())) {
                request.setAttribute("sessionId", sessionId);
                if (!media) {

                    touchLastSeen(user);
                    jdbc.update("insert into hourly_activity(id,user_id,hour_start) values (?,?,?) on conflict (user_id,hour_start) do nothing", UUID.randomUUID(), user.getId(), java.sql.Timestamp.from(java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.HOURS)));

                }
                var authorities = List.of(
                        new SimpleGrantedAuthority("ROLE_" + user.getPlatformRole().name())
                );
                // создаём роли ТОЛЬКО после проверки пользователя

                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(
                                new UserPrincipal(user),   // principal
                                null,
                                authorities
                        );

                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }

        filterChain.doFilter(request, response);
    }

    // "В сети" (см. ChatService) показывается по свежести lastSeen - обновляем её на
    // каждый аутентифицированный запрос, а не только на логин, иначе статус был бы
    // по сути "последний вход", а не реальное присутствие. Троттлинг на минуту - иначе
    // почти каждый REST-запрос фронта писал бы в БД.
    private static final Duration LAST_SEEN_UPDATE_THRESHOLD = Duration.ofSeconds(15);

    private void touchLastSeen(User user) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = user.getLastSeen();
        if (last == null || Duration.between(last, now).compareTo(LAST_SEEN_UPDATE_THRESHOLD) > 0) {
            jdbc.update("update users set last_seen=? where id=? and coalesce(platform_blocked,false)=false", java.sql.Timestamp.valueOf(now), user.getId());
        }
    }
}
