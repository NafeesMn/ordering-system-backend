package com.example.ordering.order.service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Component;

@Component
public class OrderNumberGenerator {

    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private final SecureRandom random = new SecureRandom();

    public String generate() {
        StringBuilder suffix = new StringBuilder(8);
        for (int index = 0; index < 8; index++) {
            suffix.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }
        return "ORD-" + LocalDate.now(ZoneOffset.UTC).toString().replace("-", "") + "-" + suffix;
    }
}
