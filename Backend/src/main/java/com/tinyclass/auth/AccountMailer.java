package com.tinyclass.auth;

import com.tinyclass.common.api.ApiException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.util.UUID;

@Service
public class AccountMailer {
    private final ObjectProvider<JavaMailSender> senders;
    private final AccountMailQueue queue;
    private final boolean enabled;
    private final String from;
    private final String baseUrl;
    public AccountMailer(ObjectProvider<JavaMailSender> senders, AccountMailQueue queue,
            @Value("${tinyclass.mail.enabled:false}") boolean enabled,
            @Value("${tinyclass.mail.from}") String from, @Value("${tinyclass.public-url:}") String baseUrl) {
        this.senders = senders; this.queue = queue; this.enabled = enabled; this.from = from;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }
    public String link(String path, String fragment) {
        try {
            var uri = URI.create(baseUrl);
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) throw unavailable();
            return baseUrl + path + "#" + fragment;
        } catch (IllegalArgumentException exception) { throw unavailable(); }
    }
    public void enqueue(AuthToken token, String to, String subject, String body) {
        requireAvailable();
        queue.enqueue(token.getId(), new AccountMailQueue.Message(to, subject, body));
    }
    public boolean notificationAvailable() { return notificationUrl() != null; }
    public void enqueueNotification(UUID notificationId, String recipient, long deliveryVersion) {
        String url = notificationUrl();
        if (url == null) return;
        queue.enqueueNotification(notificationId, deliveryVersion, new AccountMailQueue.Message(recipient, "TinyClass — Có cập nhật mới",
                "Bạn có cập nhật mới trong TinyClass. Đăng nhập để xem chi tiết hoặc đổi tùy chọn nhận email.\n\n" + url));
    }
    private String notificationUrl() {
        if (!enabled || senders.getIfAvailable() == null) return null;
        try {
            return link("/family/updates", "").replaceFirst("#$", "");
        } catch (ApiException unavailable) {
            return null;
        }
    }
    void requireAvailable() {
        if (!enabled || senders.getIfAvailable() == null) throw unavailable();
    }
    void deliver(AccountMailQueue.Message email) {
        var sender = senders.getIfAvailable();
        if (!enabled || sender == null) throw unavailable();
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email.recipient());
        message.setSubject(email.subject());
        message.setText(email.body());
        sender.send(message);
    }
    private ApiException unavailable() { return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
            "MAIL_UNAVAILABLE", "Chưa thể gửi email. Vui lòng thử lại sau hoặc liên hệ người quản lý."); }
}
