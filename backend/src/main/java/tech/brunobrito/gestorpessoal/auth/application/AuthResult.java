package tech.brunobrito.gestorpessoal.auth.application;

import tech.brunobrito.gestorpessoal.user.application.UserView;

public record AuthResult(UserView user, IssuedAccessToken access, IssuedRefreshToken refresh) {
}
