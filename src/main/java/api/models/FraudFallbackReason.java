package api.models;

/**
 * Причины (поле fraudReason), с которыми бэкенд отправляет перевод на ручную проверку,
 * когда фрод-сервис не смог проверить перевод.
 */
public enum FraudFallbackReason {
    // сервис недоступен: оборвано соединение
    SERVICE_UNAVAILABLE("Fraud detection service is currently unavailable"),
    // сервис ответил ошибкой: к тексту бэкенд дописывает код и тело ответа
    UNEXPECTED_ERROR("Unexpected error during fraud check");

    private final String text;

    FraudFallbackReason(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }
}
