package com.stagecontrol.identity.security;

import com.stagecontrol.identity.PlatformRole;
import java.util.UUID;

/**
 * Authenticated principal extracted from a verified JWT access token.
 */
public record AuthenticatedUser(
        UUID userId,
        String email,
        String gamerTag,
        PlatformRole platformRole
) {
}
