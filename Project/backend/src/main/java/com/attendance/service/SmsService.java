package com.attendance.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
public class SmsService {

    private static final Logger log = LoggerFactory.getLogger(SmsService.class);

    private final String provider;
    private final String msg91AuthKey;
    private final String msg91TemplateId;
    private final String senderId;
    private final String twilioAccountSid;
    private final String twilioAuthToken;
    private final String twilioFromNumber;
    private final String fast2SmsApiKey;
    private final String fast2SmsRoute;
    private final String fast2SmsTemplateId;
    private final RestTemplate restTemplate;

    public SmsService(
            @Value("${SMS_PROVIDER:MOCK}") String provider,
            @Value("${MSG91_AUTH_KEY:}") String msg91AuthKey,
            @Value("${MSG91_TEMPLATE_ID:}") String msg91TemplateId,
            @Value("${SMS_SENDER_ID:BIOFNC}") String senderId,
            @Value("${TWILIO_ACCOUNT_SID:}") String twilioAccountSid,
            @Value("${TWILIO_AUTH_TOKEN:}") String twilioAuthToken,
            @Value("${TWILIO_FROM_NUMBER:}") String twilioFromNumber,
            @Value("${FAST2SMS_API_KEY:}") String fast2SmsApiKey,
            @Value("${FAST2SMS_ROUTE:q}") String fast2SmsRoute,
            @Value("${FAST2SMS_TEMPLATE_ID:}") String fast2SmsTemplateId,
            @Value("${SMS_TIMEOUT_MS:10000}") int timeoutMs) {
        this.provider = provider != null ? provider.trim().toUpperCase() : "MOCK";
        this.msg91AuthKey = msg91AuthKey;
        this.msg91TemplateId = msg91TemplateId;
        this.senderId = senderId;
        this.twilioAccountSid = twilioAccountSid;
        this.twilioAuthToken = twilioAuthToken;
        this.twilioFromNumber = twilioFromNumber;
        this.fast2SmsApiKey = fast2SmsApiKey;
        this.fast2SmsRoute = fast2SmsRoute != null ? fast2SmsRoute.trim().toLowerCase() : "q";
        this.fast2SmsTemplateId = fast2SmsTemplateId;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        this.restTemplate = new RestTemplate(factory);
    }

    /**
     * Dispatches a 6-digit OTP via the configured SMS gateway.
     * Never logs the OTP code. Throws IllegalStateException if delivery fails.
     */
    public boolean sendOtpSms(String mobileNumber, String otpCode, String purpose) {
        String normalized = normalizeForSms(mobileNumber);
        String masked = maskMobile(normalized);

        if ("MSG91".equals(provider)) {
            if (!StringUtils.hasText(msg91AuthKey) || !StringUtils.hasText(msg91TemplateId)) {
                log.warn("[SMS-DEV-MOCK] MSG91 credentials missing; simulating non-production SMS dispatch to {} for {}", masked, purpose);
                return false;
            }
            sendViaMsg91(normalized, otpCode);
            log.info("OTP SMS dispatched via MSG91 to {} ({})", masked, purpose);
            return true;
        }

        if ("TWILIO".equals(provider)) {
            if (!StringUtils.hasText(twilioAccountSid) || !StringUtils.hasText(twilioAuthToken) || !StringUtils.hasText(twilioFromNumber)) {
                log.warn("[SMS-DEV-MOCK] Twilio credentials missing; simulating non-production SMS dispatch to {} for {}", masked, purpose);
                return false;
            }
            sendViaTwilio(normalized, otpCode);
            log.info("OTP SMS dispatched via Twilio to {} ({})", masked, purpose);
            return true;
        }

        if ("FAST2SMS".equals(provider)) {
            if (!StringUtils.hasText(fast2SmsApiKey)) {
                log.warn("[SMS-DEV-MOCK] Fast2SMS API key missing; simulating non-production SMS dispatch to {} for {}", masked, purpose);
                return false;
            }
            sendViaFast2Sms(normalized, otpCode);
            log.info("OTP SMS dispatched via Fast2SMS to {} ({})", masked, purpose);
            return true;
        }

        // Development mock mode (never logs plaintext OTP)
        log.info("[SMS-DEV-MOCK] Simulated OTP SMS dispatch to {} (purpose={})", masked, purpose);
        return false;
    }

    private void sendViaMsg91(String mobileE164OrDigits, String otpCode) {
        String digits = mobileE164OrDigits.replaceAll("\\D", "");
        if (digits.length() == 10) {
            digits = "91" + digits;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("authkey", msg91AuthKey);

        Map<String, Object> payload = Map.of(
                "template_id", msg91TemplateId,
                "sender", senderId,
                "short_url", "0",
                "recipients", List.of(Map.of(
                        "mobiles", digits,
                        "var1", otpCode
                ))
        );

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    "https://control.msg91.com/api/v5/flow/",
                    new HttpEntity<>(payload, headers),
                    String.class
            );
            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new IllegalStateException("MSG91 SMS delivery failed with status " + response.getStatusCode());
            }
        } catch (Exception ex) {
            log.error("MSG91 SMS delivery error: {}", ex.getMessage());
            throw new IllegalStateException("Failed to deliver OTP via SMS gateway.", ex);
        }
    }

    private void sendViaTwilio(String mobileNumber, String otpCode) {
        String to = mobileNumber.startsWith("+") ? mobileNumber : "+91" + mobileNumber.replaceAll("\\D", "");
        String from = twilioFromNumber != null ? twilioFromNumber.replaceAll("\\s+", "") : "";
        String url = "https://api.twilio.com/2010-04-01/Accounts/" + twilioAccountSid.trim() + "/Messages.json";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        String basicAuth = Base64.getEncoder().encodeToString(
                (twilioAccountSid.trim() + ":" + twilioAuthToken.trim()).getBytes(StandardCharsets.UTF_8));
        headers.set("Authorization", "Basic " + basicAuth);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", to);
        form.add("From", from);
        form.add("Body", "Your BioFence verification OTP is " + otpCode + ". Valid for 2 minutes. Do not share it.");

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url,
                    new HttpEntity<>(form, headers),
                    String.class
            );
            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new IllegalStateException("Twilio SMS delivery failed with status " + response.getStatusCode());
            }
        } catch (Exception ex) {
            log.error("Twilio SMS delivery error: {}", ex.getMessage());
            throw new IllegalStateException("Failed to deliver OTP via Twilio: " + ex.getMessage(), ex);
        }
    }

    private void sendViaFast2Sms(String mobileNumber, String otpCode) {
        String digits = mobileNumber != null ? mobileNumber.replaceAll("\\D", "") : "";
        if (digits.length() > 10) {
            digits = digits.substring(digits.length() - 10);
        }
        if (digits.length() != 10) {
            throw new IllegalStateException("Fast2SMS requires a valid 10-digit Indian mobile number.");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("authorization", fast2SmsApiKey.trim());

        Map<String, Object> payload;
        if ("otp".equals(fast2SmsRoute)) {
            payload = Map.of(
                    "route", "otp",
                    "variables_values", otpCode,
                    "numbers", digits
            );
        } else if ("dlt".equals(fast2SmsRoute) && StringUtils.hasText(fast2SmsTemplateId)) {
            payload = Map.of(
                    "route", "dlt",
                    "sender_id", senderId,
                    "message", fast2SmsTemplateId,
                    "variables_values", otpCode,
                    "numbers", digits
            );
        } else {
            payload = Map.of(
                    "route", "q",
                    "message", "Your BioFence verification OTP is " + otpCode + ". Valid for 2 minutes.",
                    "language", "english",
                    "numbers", digits
            );
        }

        try {
            @SuppressWarnings("unchecked")
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    "https://www.fast2sms.com/dev/bulkV2",
                    new HttpEntity<>(payload, headers),
                    Map.class
            );
            Map body = response.getBody();
            boolean ok = response.getStatusCode().is2xxSuccessful()
                    && body != null
                    && Boolean.TRUE.equals(body.get("return"));
            if (!ok) {
                Object msg = body != null ? body.get("message") : response.getStatusCode();
                throw new IllegalStateException("Fast2SMS rejected delivery: " + msg);
            }
        } catch (IllegalStateException ise) {
            throw ise;
        } catch (Exception ex) {
            log.error("Fast2SMS delivery error: {}", ex.getMessage());
            throw new IllegalStateException("Failed to deliver OTP via Fast2SMS: " + ex.getMessage(), ex);
        }
    }

    public static String normalizeForSms(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[\\s\\-()]", "").trim();
    }

    public static String maskMobile(String mobile) {
        String digits = mobile != null ? mobile.replaceAll("\\D", "") : "";
        if (digits.length() < 4) return "****";
        return "******" + digits.substring(digits.length() - 4);
    }
}
