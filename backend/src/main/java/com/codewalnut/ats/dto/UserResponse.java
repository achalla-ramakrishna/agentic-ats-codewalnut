package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.Role;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record UserResponse(
        UUID id, String email, String name, Set<Role> roles, boolean active, Instant lastLoginAt,
        Instant createdAt, boolean interviewCopies) {}
