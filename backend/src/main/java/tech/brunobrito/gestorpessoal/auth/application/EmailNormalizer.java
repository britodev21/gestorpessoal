package tech.brunobrito.gestorpessoal.auth.application;

import java.util.Locale;

/** E-mail sem espaços nas pontas e em minúsculas (RN-63). */
public final class EmailNormalizer {

    private EmailNormalizer() {
    }

    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
