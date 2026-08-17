package com.example.ordering.auth.dto;

import com.example.ordering.user.domain.Role;
import com.example.ordering.user.domain.User;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record AuthUserResponse(UUID publicId, String email, String name, List<String> roles) {

    public static AuthUserResponse from(User user) {
        return new AuthUserResponse(
            user.getPublicId(),
            user.getEmail(),
            user.getName(),
            user.getRoles().stream()
                .map(Role::getName)
                .map(Enum::name)
                .sorted(Comparator.naturalOrder())
                .toList()
        );
    }
}
