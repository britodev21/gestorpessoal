package tech.brunobrito.gestorpessoal.importing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/** A descrição normalizada e o fingerprint de uma linha do extrato (RN-54). */
public final class Fingerprints {

    private Fingerprints() {
    }

    /** Sem acentos, em minúsculas, com os espaços colapsados e aparada. */
    public static String normalize(String description) {
        String plain = Normalizer.normalize(description == null ? "" : description, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }

    /**
     * SHA-256 em hexadecimal de {@code conta|data|valor|direção|descrição normalizada|ocorrência}; a ocorrência conta
     * as linhas idênticas que vieram antes no mesmo arquivo.
     */
    public static String of(UUID accountId, LocalDate date, BigDecimal amount, ImportRow.Direction direction,
                            String description, int occurrence) {
        return sha256(accountId + "|" + date + "|" + amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                + "|" + direction + "|" + normalize(description) + "|" + occurrence);
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }
}
