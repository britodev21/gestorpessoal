package tech.brunobrito.gestorpessoal.importing.domain;

/** O arquivo não pôde ser lido; a mensagem é para o usuário. */
public class ImportFileException extends RuntimeException {

    public ImportFileException(String message) {
        super(message);
    }

    public ImportFileException(String message, Throwable cause) {
        super(message, cause);
    }
}
