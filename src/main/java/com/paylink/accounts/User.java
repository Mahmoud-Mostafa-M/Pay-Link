package com.paylink.accounts;

import java.util.Objects;

public class User {

    protected final String username;
    protected String password;
    boolean isBlocked;
    protected final Role role;

    public User(String username, String password, Role role) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username must not be blank");
        }
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password must not be blank");
        }
        this.username = username;
        this.password = password;
        this.role = Objects.requireNonNull(role, "Role must not be null");
        this.isBlocked = false;
    }

    void block() {
        this.isBlocked = true;
    }

    void unblock() {
        this.isBlocked = false;
    }

    public String getUsername() {
        return username;
    }

    public Role getRole() {
        return role;
    }

    boolean isBlocked() {
        return isBlocked;
    }
}
