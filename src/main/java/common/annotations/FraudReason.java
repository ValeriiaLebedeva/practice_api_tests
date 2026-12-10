package common.annotations;

/**
 * Причины решения фрод-сервиса. Один и тот же элемент используется и в моке (@FraudCheckMock),
 * и в проверках теста, поэтому текст не повторяется в разных местах.
 */
public enum FraudReason {
    LOW_RISK("Low risk transaction"),
    HIGH_RISK("High risk transaction"),
    MANUAL_REVIEW("Needs manual review"),
    MANUAL_REVIEW_FLAG("Manual review flag"),
    VERIFICATION("Needs verification"),
    VERIFICATION_FLAG("Verification flag");

    private final String text;

    FraudReason(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }
}
