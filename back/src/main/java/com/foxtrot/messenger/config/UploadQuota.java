package com.foxtrot.messenger.config;

import com.foxtrot.messenger.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;

@Configuration
public class UploadQuota implements WebMvcConfigurer, HandlerInterceptor {
    private final JdbcTemplate db;
    private final long dailyLimit;

    public UploadQuota(JdbcTemplate db, @Value("${app.uploads.daily-limit:524288000}") long dailyLimit) {
        this.db = db;
        this.dailyLimit = dailyLimit;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws java.io.IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal user)) return true;

        long size;
        var multipart = WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
        if (multipart != null) {
            size = multipart.getMultiFileMap().values().stream()
                    .flatMap(java.util.Collection::stream).mapToLong(file -> file.getSize()).sum();
        } else if (request.getRequestURI().endsWith("/voice") && "POST".equals(request.getMethod())) {
            size = request.getContentLengthLong();
            if (size < 0) size = 3L * 1024 * 1024;
        } else {
            return true;
        }
        if (size <= 0) return true;
        if (size > dailyLimit || db.update("""
                insert into upload_budgets(user_id, day, bytes) values (?, current_date, ?)
                on conflict (user_id) do update set day = current_date,
                    bytes = case when upload_budgets.day = current_date
                        then upload_budgets.bytes + excluded.bytes else excluded.bytes end
                where upload_budgets.day <> current_date or upload_budgets.bytes + excluded.bytes <= ?
                """, user.getId(), size, dailyLimit) == 0) {
            response.sendError(429, "Daily upload limit exceeded");
            return false;
        }
        return true;
    }
}
