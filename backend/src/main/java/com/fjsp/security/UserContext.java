package com.fjsp.security;

public class UserContext {
    public record AuthUser(Long userId, String username, String realName, String role) {}

    private static final ThreadLocal<AuthUser> HOLDER = new ThreadLocal<>();

    public static void set(AuthUser user) {
        HOLDER.set(user);
    }

    public static AuthUser get() {
        return HOLDER.get();
    }

    public static String currentUsername() {
        AuthUser u = HOLDER.get();
        return u != null ? u.username() : "system";
    }

    public static String currentRole() {
        AuthUser u = HOLDER.get();
        return u != null ? u.role() : "SYSTEM";
    }

    public static void clear() {
        HOLDER.remove();
    }
}
