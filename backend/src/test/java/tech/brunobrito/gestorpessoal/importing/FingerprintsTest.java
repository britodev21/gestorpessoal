package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.importing.domain.Fingerprints;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;

/** Descrição normalizada e o fingerprint da linha (RN-54). */
class FingerprintsTest {

    private static final UUID ACCOUNT = UUID.fromString("0190c0de-0000-7000-8000-000000000001");

    @Test
    void normalizesSpacesCaseAndAccents() {
        assertThat(Fingerprints.normalize("  PAG*Padaria   São  João ")).isEqualTo("pag*padaria sao joao");
        assertThat(Fingerprints.normalize("Ação\tDébito")).isEqualTo("acao debito");
    }

    @Test
    void hashesAccountDateAmountDirectionDescriptionAndOccurrence() throws NoSuchAlgorithmException {
        String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                (ACCOUNT + "|2026-12-08|10.50|OUT|cafe|0").getBytes(StandardCharsets.UTF_8)));

        assertThat(Fingerprints.of(ACCOUNT, LocalDate.parse("2026-12-08"), new BigDecimal("10.5"),
                ImportRow.Direction.OUT, "Café ", 0)).isEqualTo(expected).hasSize(64);
    }

    @Test
    void theSecondIdenticalCoffeeGetsAnotherFingerprint() {
        String first = Fingerprints.of(ACCOUNT, LocalDate.parse("2026-12-08"), new BigDecimal("5.00"),
                ImportRow.Direction.OUT, "Café", 0);
        String second = Fingerprints.of(ACCOUNT, LocalDate.parse("2026-12-08"), new BigDecimal("5.00"),
                ImportRow.Direction.OUT, "Café", 1);

        assertThat(first).isNotEqualTo(second);
    }
}
