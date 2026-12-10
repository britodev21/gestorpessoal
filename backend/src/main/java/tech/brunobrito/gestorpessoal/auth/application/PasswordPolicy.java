package tech.brunobrito.gestorpessoal.auth.application;

import java.nio.charset.StandardCharsets;

/** Mínimo de 8 caracteres e máximo de 72 bytes em UTF-8, o limite do bcrypt (docs/architecture.md §6.1). */
public final class PasswordPolicy {

    static final int MIN_CHARACTERS = 8;
    static final int MAX_UTF8_BYTES = 72;

    private PasswordPolicy() {
    }

    public static void validate(String password) {
        if (password == null || password.codePointCount(0, password.length()) < MIN_CHARACTERS) {
            throw new InvalidPasswordException("A senha deve ter no mínimo 8 caracteres.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_UTF8_BYTES) {
            throw new InvalidPasswordException("A senha é longa demais.");
        }
    }
}
