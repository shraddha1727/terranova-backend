package com.terranova.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Optional e-mail delivery. Spring Boot only creates a {@link JavaMailSender} when MAIL_HOST
 * (spring.mail.host) is set; otherwise every send is skipped with a log line. Sending is async
 * and failures are only logged, so e-mail can never break a request.
 */
@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;

    public EmailService(ObjectProvider<JavaMailSender> mailSender,
                        @Value("${app.mail.from:no-reply@terranova.local}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    public boolean isEnabled() {
        return mailSender.getIfAvailable() != null;
    }

    @Async
    public void send(String to, String subject, String message) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || to == null || to.isBlank()) {
            log.info("Email skipped (mail not configured): '{}' to {}", subject, to);
            return;
        }
        try {
            MimeMessage mime = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject("Terranova - " + subject);
            helper.setText(html(subject, message), true);
            sender.send(mime);
            log.info("Email sent: '{}' to {}", subject, to);
        } catch (Exception e) {
            log.warn("Email to {} failed: {}", to, e.getMessage());
        }
    }

    static String html(String title, String message) {
        return """
                <div style="font-family:Arial,Helvetica,sans-serif;max-width:560px;margin:auto;border:1px solid #e5e7eb;border-radius:10px;overflow:hidden">
                  <div style="background:#0f766e;color:#fff;padding:18px 24px;font-size:20px;font-weight:bold">TERRANOVA</div>
                  <div style="padding:24px;color:#111827">
                    <h2 style="margin:0 0 12px;font-size:18px">%s</h2>
                    <p style="font-size:15px;line-height:1.5">%s</p>
                  </div>
                  <div style="background:#f3f4f6;padding:12px 24px;font-size:12px;color:#6b7280">
                    Smart EV Charging &amp; Station Management. This is an automated message.
                  </div>
                </div>
                """.formatted(HtmlUtils.htmlEscape(title), HtmlUtils.htmlEscape(message));
    }
}
