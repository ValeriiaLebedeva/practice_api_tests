package common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface FraudCheckMock {

    /**
     * The fraud check status to return
     */
    String status() default "SUCCESS";

    /**
     * The fraud check decision
     */
    Decision decision() default Decision.APPROVED;

    /**
     * The risk score (0.0 to 1.0)
     */
    double riskScore() default 0.2;

    /**
     * The reason for the fraud check result
     */
    FraudReason reason() default FraudReason.LOW_RISK;

    /**
     * Whether manual review is required
     */
    boolean requiresManualReview() default false;

    /**
     * Whether additional verification is required
     */
    boolean additionalVerificationRequired() default false;

    /**
     * The WireMock port to use
     */
    int port() default 8080;

    /**
     * The endpoint path to mock
     */
    String endpoint() default "/fraud-check";

    /**
     * HTTP-статус ответа мока (200 по умолчанию; 500, 503 и т.п. для сценариев ошибки сервиса)
     */
    int httpStatus() default 200;

    /**
     * Задержка ответа в миллисекундах (для сценария timeout)
     */
    int delayMs() default 0;

    /**
     * Сбой соединения вместо обычного ответа (для сценария connection error)
     */
    Fault fault() default Fault.NONE;

    enum Decision {
        APPROVED,
        BLOCKED,
        REVIEW_REQUIRED,
        VERIFICATION_REQUIRED
    }

    enum Fault {
        NONE,
        CONNECTION_RESET,
        EMPTY_RESPONSE
    }
}
