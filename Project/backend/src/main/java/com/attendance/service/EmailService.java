package com.attendance.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;
    private final String mailUsername;
    private final String fromEmail;

    public EmailService(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${spring.mail.username:}") String mailUsername,
            @Value("${spring.mail.from:${ADMIN_EMAIL:}}") String fromEmail) {
        this.mailSender = mailSender;
        this.mailUsername = mailUsername;
        if (fromEmail != null && !fromEmail.isBlank()) {
            this.fromEmail = fromEmail.trim();
        } else if (mailUsername != null && !mailUsername.isBlank() && !mailUsername.contains("@smtp-brevo.com")) {
            this.fromEmail = mailUsername.trim();
        } else {
            this.fromEmail = "noreply@attendance.edu";
        }
    }

    /**
     * Sends a 6-digit OTP to the recipient email.
     * Throws an exception if SMTP credentials are not configured or if email delivery fails.
     */
    public void sendOtpEmail(String toEmail, String otpCode) {
        if (mailSender == null || mailUsername == null || mailUsername.trim().isEmpty()) {
            throw new IllegalStateException(
                "Cannot deliver OTP to mailbox: SMTP credentials are not configured. " +
                "Please add your SPRING_MAIL_USERNAME (your email) and SPRING_MAIL_PASSWORD (a 16-digit Google App Password) to your .env file."
            );
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromEmail, "BioFence Security");
            helper.setTo(toEmail);
            helper.setSubject("BioFence Security - Password Reset OTP Code: " + otpCode);

            String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta charset="utf-8">
                    <title>Password Reset OTP</title>
                </head>
                <body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #0f172a; margin: 0; padding: 24px; color: #f8fafc;">
                    <table align="center" border="0" cellpadding="0" cellspacing="0" width="100%%" style="max-width: 560px; background-color: #1e293b; border-radius: 12px; border: 1px solid #334155; overflow: hidden; margin: 0 auto;">
                        <tr>
                            <td style="padding: 28px 32px; background-color: #0f172a; border-bottom: 1px solid #334155; text-align: center;">
                                <h1 style="color: #38bdf8; font-size: 20px; margin: 0; font-weight: 700; letter-spacing: 0.5px;">BioFence Attendance Portal</h1>
                                <p style="color: #94a3b8; font-size: 12px; margin: 4px 0 0 0;">Biometric & Geofenced Security Management</p>
                            </td>
                        </tr>
                        <tr>
                            <td style="padding: 32px 32px 24px 32px;">
                                <h2 style="font-size: 18px; color: #f1f5f9; margin-top: 0; font-weight: 600;">Password Reset Request</h2>
                                <p style="font-size: 14px; color: #cbd5e1; line-height: 1.6; margin: 12px 0 20px 0;">
                                    We received a request to change the account password associated with <strong>%s</strong>. Use the One-Time Password (OTP) below to authenticate your request:
                                </p>
                                
                                <div style="text-align: center; margin: 24px 0;">
                                    <div style="display: inline-block; background-color: #0284c7; color: #ffffff; padding: 14px 28px; font-size: 30px; font-weight: 700; letter-spacing: 8px; border-radius: 8px; box-shadow: 0 4px 12px rgba(2, 132, 199, 0.3);">
                                        %s
                                    </div>
                                    <p style="color: #94a3b8; font-size: 12px; margin-top: 10px;">
                                        ⏱ This code is valid for <strong>10 minutes</strong>.
                                    </p>
                                </div>
                                
                                <div style="background-color: #0f172a; border-left: 3px solid #eab308; padding: 12px 16px; border-radius: 4px; margin-top: 24px;">
                                    <p style="font-size: 12px; color: #e2e8f0; margin: 0; line-height: 1.5;">
                                        <strong>Security Notice:</strong> Never share this OTP with anyone. If you did not initiate this request, your account may be at risk—please inform your system administrator immediately.
                                    </p>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td style="padding: 20px 32px; background-color: #0f172a; border-top: 1px solid #334155; text-align: center;">
                                <p style="font-size: 11px; color: #64748b; margin: 0;">
                                    This is an automated system notification from BioFence Attendance System.
                                </p>
                            </td>
                        </tr>
                    </table>
                </body>
                </html>
                """.formatted(toEmail, otpCode);

            helper.setText(html, true);
            mailSender.send(message);
            log.info("OTP email successfully delivered to mailbox: {}", toEmail);
        } catch (Exception e) {
            log.error("Failed to send OTP email to {}: {}", toEmail, e.getMessage(), e);
            throw new IllegalStateException("Failed to deliver verification email. Please verify mail server configuration or try again later.");
        }
    }
}
