package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;

/** Saldo atual de uma conta e o saldo inicial dela, nulo se não houver (RN-03). Nunca é gravado. */
public record AccountPosition(BigDecimal balance, OpeningBalance opening) {

    /** Conta sem movimentações. */
    static final AccountPosition NONE = new AccountPosition(BigDecimal.ZERO.setScale(2), null);
}
