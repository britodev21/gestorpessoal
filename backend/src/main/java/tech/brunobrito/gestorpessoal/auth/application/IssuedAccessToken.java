package tech.brunobrito.gestorpessoal.auth.application;

public record IssuedAccessToken(String token, long expiresInSeconds) {
}
