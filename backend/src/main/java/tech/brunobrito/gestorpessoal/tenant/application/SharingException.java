package tech.brunobrito.gestorpessoal.tenant.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio do compartilhamento (docs/architecture.md §10.14, RN-120 a RN-125). */
public class SharingException extends ApiException {

    private SharingException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    private static SharingException of(HttpStatus status, String title, String detail) {
        return new SharingException(status, title, detail, Map.of());
    }

    static SharingException notManager() {
        return of(HttpStatus.FORBIDDEN, "Sem permissão", "Só o dono e os administradores gerenciam as pessoas do espaço.");
    }

    static SharingException notOwner() {
        return of(HttpStatus.FORBIDDEN, "Sem permissão", "Só o dono troca o papel das pessoas.");
    }

    static SharingException adminRemovesOnlyMembers() {
        return of(HttpStatus.FORBIDDEN, "Sem permissão", "Administradores removem só membros.");
    }

    static SharingException ownerStays() {
        return of(HttpStatus.CONFLICT, "Dono do espaço", "O dono não sai do espaço.");
    }

    static SharingException ownerNotRemoved() {
        return of(HttpStatus.CONFLICT, "Dono do espaço", "O dono não pode ser removido.");
    }

    static SharingException ownerRoleFixed() {
        return of(HttpStatus.CONFLICT, "Dono do espaço", "O dono não muda de papel.");
    }

    static SharingException memberNotFound() {
        return of(HttpStatus.NOT_FOUND, "Pessoa não encontrada", "Esta pessoa não faz parte do espaço.");
    }

    static SharingException alreadyMember() {
        return of(HttpStatus.CONFLICT, "Já faz parte", "Esta pessoa já faz parte do espaço.");
    }

    static SharingException invitationNotFound() {
        return of(HttpStatus.NOT_FOUND, "Convite não encontrado", "O link do convite não vale mais. Peça um novo.");
    }

    static SharingException notPending() {
        return of(HttpStatus.CONFLICT, "Convite encerrado", "Este convite não está mais pendente.");
    }

    static SharingException revoked() {
        return of(HttpStatus.CONFLICT, "Convite cancelado", "O convite foi cancelado.");
    }

    static SharingException used() {
        return of(HttpStatus.CONFLICT, "Convite usado", "Este convite já foi usado.");
    }

    static SharingException expired() {
        return of(HttpStatus.CONFLICT, "Convite vencido", "O convite venceu. Peça um novo.");
    }

    static SharingException spaceClosed() {
        return of(HttpStatus.CONFLICT, "Espaço indisponível", "O espaço deste convite não está mais ativo.");
    }

    static SharingException otherEmail() {
        return of(HttpStatus.FORBIDDEN, "Convite para outro e-mail",
                "Este convite é para outro e-mail. Entre com a conta do e-mail convidado.");
    }

    static SharingException invalidRole() {
        return new SharingException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                Map.of("role", "Escolha administrador ou membro."));
    }
}
