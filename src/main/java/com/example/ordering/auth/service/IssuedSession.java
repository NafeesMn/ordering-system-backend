package com.example.ordering.auth.service;

import com.example.ordering.auth.dto.AuthResponse;

public record IssuedSession(AuthResponse response, String refreshToken) {
}
