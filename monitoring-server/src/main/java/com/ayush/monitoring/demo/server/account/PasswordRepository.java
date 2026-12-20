package com.ayush.monitoring.demo.server.account;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The password of the logged-in user. */
@Repository
@RequiredArgsConstructor
class PasswordRepository {

    private final JdbcTemplate jdbc;

    String findHash(String email) {
        return jdbc.queryForObject("SELECT hashed_password FROM users WHERE email = ?", String.class, email);
    }

    /** Also logs the user out everywhere except in the given session. */
    @Transactional
    void change(String email, String hashedPassword, String sessionId) {
        jdbc.update("UPDATE users SET hashed_password = ? WHERE email = ? AND NOT service_account", hashedPassword, email);
        jdbc.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME = ? AND SESSION_ID <> ?", email, sessionId);
    }
}
