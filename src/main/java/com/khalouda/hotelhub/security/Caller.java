package com.khalouda.hotelhub.security;

import com.khalouda.hotelhub.model.entity.User;
import com.khalouda.hotelhub.model.enums.UserRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who is making the current request.
 *
 * <ul>
 *   <li>an end user (JWT): may only touch their own bookings;</li>
 *   <li>an admin (JWT, role ADMIN): unrestricted;</li>
 *   <li>a trusted service (X-Service-Token): reads are unrestricted, but when it sends
 *       {@code X-On-Behalf-Of} it is confined to that user's bookings, and it must send
 *       it for anything that moves money or inventory.</li>
 * </ul>
 */
public record Caller(Long userId, boolean admin, boolean service) {

    public static Caller current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Object principal = authentication == null ? null : authentication.getPrincipal();
        if (principal instanceof User user) {
            return new Caller(user.getId(), user.getRole() == UserRole.ADMIN, false);
        }
        if (principal instanceof ServicePrincipal servicePrincipal) {
            return new Caller(servicePrincipal.onBehalfOf(), false, true);
        }
        throw new AccessDeniedException("authentication required");
    }

    /** May this caller see a resource owned by {@code ownerId}? */
    public boolean canAccess(Long ownerId) {
        if (admin) {
            return true;
        }
        if (userId == null) {
            return service;
        }
        return userId.equals(ownerId);
    }

    public void requireAccess(Long ownerId) {
        if (!canAccess(ownerId)) {
            throw new AccessDeniedException("booking belongs to another user");
        }
    }

    /**
     * The user a state-changing call is made for. {@code null} means "unrestricted" and is
     * only returned for admins; a service must name the user it acts for.
     */
    public Long actingUserId() {
        if (admin) {
            return null;
        }
        if (userId == null) {
            throw new IllegalArgumentException("X-On-Behalf-Of is required for service calls that change a booking");
        }
        return userId;
    }
}
