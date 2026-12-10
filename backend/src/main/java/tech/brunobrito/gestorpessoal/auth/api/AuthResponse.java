package tech.brunobrito.gestorpessoal.auth.api;

import tech.brunobrito.gestorpessoal.auth.application.AuthResult;
import tech.brunobrito.gestorpessoal.user.application.UserView;

public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserView user) {

    static AuthResponse from(AuthResult result) {
        return new AuthResponse(result.access().token(), "Bearer", result.access().expiresInSeconds(), result.user());
    }
}
