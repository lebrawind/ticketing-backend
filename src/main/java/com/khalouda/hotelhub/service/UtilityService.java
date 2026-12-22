package com.khalouda.hotelhub.service;

import com.khalouda.hotelhub.model.entity.User;
import org.springframework.security.core.context.SecurityContextHolder;

public interface UtilityService {
    static User getCurrentUser() {
        return (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    /** Returns the authenticated user's id, or null for service-token calls. */
    static Long getCurrentUserIdOrNull() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof User user) {
            return user.getId();
        }
        return null;
    }
}
