package api.models;

/**
 * Статусы перевода с проверкой на фрод в ответе бэкенда. Имя элемента совпадает со значением поля status,
 * у каждого статуса есть своё сообщение (поле message).
 */
public enum TransferStatus {
    APPROVED("Transfer approved and processed immediately"),
    BLOCKED("Transfer blocked due to fraud detection"),
    MANUAL_REVIEW_REQUIRED("Transfer requires manual review"),
    VERIFICATION_REQUIRED("Additional verification required");

    private final String message;

    TransferStatus(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }
}
