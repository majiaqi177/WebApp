package cn.scut.shop;

import java.time.LocalDateTime;

public record Account(long id, String username, String email, String role, boolean enabled, LocalDateTime createdAt) {}
