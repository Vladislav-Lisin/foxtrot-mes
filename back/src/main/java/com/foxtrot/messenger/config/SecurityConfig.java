package com.foxtrot.messenger.config;

import com.foxtrot.messenger.security.InternalServiceAuthFilter;
import com.foxtrot.messenger.security.JwtAuthenticationFilter;
import com.foxtrot.messenger.security.RestAccessDeniedHandler;
import com.foxtrot.messenger.security.RestAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;


@Configuration
@EnableWebSecurity
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtAuthFilter;
    private final InternalServiceAuthFilter internalServiceAuthFilter;
    private final RestAuthenticationEntryPoint restAuthenticationEntryPoint;
    private final RestAccessDeniedHandler restAccessDeniedHandler;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthFilter,
                           InternalServiceAuthFilter internalServiceAuthFilter,
                           RestAuthenticationEntryPoint restAuthenticationEntryPoint,
                           RestAccessDeniedHandler restAccessDeniedHandler) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.internalServiceAuthFilter = internalServiceAuthFilter;
        this.restAuthenticationEntryPoint = restAuthenticationEntryPoint;
        this.restAccessDeniedHandler = restAccessDeniedHandler;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.cors(cors -> {})
            .sessionManagement(sm -> sm.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
            // Only refresh/logout accept cookies for writes, both require X-Foxtrot and strict CORS.
            .csrf(csrf -> csrf.disable())
            .exceptionHandling(eh -> eh
                    .authenticationEntryPoint(restAuthenticationEntryPoint)
                    .accessDeniedHandler(restAccessDeniedHandler)
            )
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/auth/register/start", "/auth/register/confirm", "/auth/authorization", "/auth/refresh", "/auth/logout").permitAll()
                    // UploadController checks ownership and membership, including for anonymous avatars.
                    .requestMatchers(org.springframework.http.HttpMethod.GET, "/uploads/*").permitAll()
                    .requestMatchers(org.springframework.http.HttpMethod.HEAD, "/uploads/*").permitAll()
                    // Гости: смотреть конференцию и войти в неё без учётной записи
                    .requestMatchers("/calls/*/info", "/calls/*/guest-join", "/calls/*/names", "/calls/*/keys").permitAll()
                    // SockJS performs HTTP requests to /ws/** before STOMP CONNECT (no Authorization header yet).
                    // Actual auth happens in WebSocketAuthInterceptor on STOMP CONNECT with Bearer token.
                    .requestMatchers("/ws", "/ws/**").permitAll()
                    // Вебхуки от media-service - не пользовательский JWT, см. InternalServiceAuthFilter.
                    .requestMatchers("/internal/**").hasRole("INTERNAL_SERVICE")
                    .requestMatchers("/admin/**").hasRole("ADMIN")
                    .anyRequest().authenticated()
            )
                    .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                    .addFilterBefore(internalServiceAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
