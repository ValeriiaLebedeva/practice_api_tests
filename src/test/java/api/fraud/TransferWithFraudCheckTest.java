package api.fraud;

import api.iteration1.BaseTest;
import api.models.CreateAccountResponseModel;
import api.models.CreateUserRequestModel;
import api.models.FraudFallbackReason;
import api.models.TransferMoneyResponseFraudModel;
import api.models.TransferStatus;
import api.models.assertions.ModelAssertions;
import api.steps.UserSteps;
import common.annotations.APIVersion;
import common.annotations.FraudCheckMock;
import common.annotations.FraudCheckMock.Decision;
import common.annotations.FraudReason;
import common.annotations.UserSession;
import common.annotations.WithAccount;
import common.extensions.FraudCheckWireMockExtension;
import common.extensions.UserSessionExtension;
import common.extensions.WithAccountExtension;
import common.helpers.BackendVersion;
import common.storage.SessionStorage;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;

/**
 * Все сценарии перевода с проверкой на фрод. Ответ фрод-сервиса подменяет WireMock (@FraudCheckMock).
 *
 * Предусловия делают расширения: @UserSession создаёт двух пользователей (auth = false: браузер не нужен),
 * @WithAccount создаёт аккаунт отправителя. Случайный депозит на него и аккаунт получателя создаются в @BeforeEach.
 *
 * Все тесты поднимают WireMock на одном порту, поэтому класс помечен @ResourceLock: тесты идут по одному.
 *
 * Поведение сверено с реальными ответами образов with_fraud_check и with_fraud_check_with_transfer_fix.
 * Если тест описывает ожидаемое по заданию поведение, которое бэкенд не выполняет, его помечают @Disabled с описанием бага.
 */
@APIVersion({BackendVersion.WITH_FRAUD_CHECK, BackendVersion.WITH_FRAUD_CHECK_WITH_TRANSFER_FIX, BackendVersion.PREPROD})
@ExtendWith({UserSessionExtension.class, WithAccountExtension.class, FraudCheckWireMockExtension.class})
@ResourceLock("fraud-check-wiremock")
public class TransferWithFraudCheckTest extends BaseTest {

    // границы сумм: депозит до 5000 (лимит бэкенда), перевод не больше баланса; в БД копейки, поэтому два знака
    private static final double MIN_DEPOSIT = 1.0;
    private static final double MAX_DEPOSIT = 5000.0;
    private static final double MIN_TRANSFER = 0.01;

    // значения, которые вернёт мок фрод-сервиса: используются и в @FraudCheckMock, и в проверках ответа
    private static final double LOW_RISK_SCORE = 0.2;
    private static final double HIGH_RISK_SCORE = 0.95;
    private static final double REVIEW_RISK_SCORE = 0.6;
    private static final double VERIFICATION_RISK_SCORE = 0.7;
    private static final double FLAG_RISK_SCORE = 0.5;
    // оценка риска, которую бэкенд сам ставит при сбое фрод-сервиса
    private static final double FALLBACK_RISK_SCORE = 0.5;
    private static final int SERVER_ERROR_STATUS = 500;
    private static final int LONG_DELAY_MS = 70_000;

    private CreateAccountResponseModel receiverAccount;
    private double deposit;
    private double transfer;

    // суммы случайные, но всегда в допустимых границах; сумма перевода меньше депозита
    @BeforeEach
    public void prepareAmountsAndReceiver() {
        deposit = randomBetween(MIN_DEPOSIT, MAX_DEPOSIT);
        transfer = randomBetween(MIN_TRANSFER, deposit - MIN_TRANSFER);

        UserSteps.deposit(sender(), senderAccount().getId(), deposit);
        receiverAccount = UserSteps.createAccount(receiver());
    }

    // ---------- 1. APPROVED: перевод обрабатывается сразу ----------

    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.APPROVED, riskScore = LOW_RISK_SCORE, reason = FraudReason.LOW_RISK)
    @Test
    public void approvedTransferIsProcessedImmediatelyTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        TransferMoneyResponseFraudModel expected = expectedResponse(
                TransferStatus.APPROVED, LOW_RISK_SCORE, FraudReason.LOW_RISK, false, false);
        ModelAssertions.assertThatModels(expected, response).match(softly);

        assertBalances(round2(deposit - transfer), transfer);
    }

    // ---------- 2. BLOCKED: перевод блокируется ----------

    // В образе with_fraud_check блокировка отвечала 500 (дефект), в with_fraud_check_with_transfer_fix отвечает 200
    // со статусом BLOCKED; деньги не двигаются.
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.BLOCKED, riskScore = HIGH_RISK_SCORE, reason = FraudReason.HIGH_RISK)
    @Test
    public void blockedTransferIsRejectedTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.BLOCKED, HIGH_RISK_SCORE, FraudReason.HIGH_RISK, false, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // ---------- 3. REVIEW_REQUIRED: ручная проверка ----------

    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.REVIEW_REQUIRED, riskScore = REVIEW_RISK_SCORE, reason = FraudReason.MANUAL_REVIEW)
    @Test
    public void reviewRequiredDecisionSendsTransferToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.MANUAL_REVIEW_REQUIRED, REVIEW_RISK_SCORE, FraudReason.MANUAL_REVIEW, false, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // решение APPROVED, но фрод-сервис попросил ручную проверку флагом
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.APPROVED, riskScore = FLAG_RISK_SCORE, reason = FraudReason.MANUAL_REVIEW_FLAG,
            requiresManualReview = true)
    @Test
    public void manualReviewFlagSendsTransferToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.MANUAL_REVIEW_REQUIRED, FLAG_RISK_SCORE, FraudReason.MANUAL_REVIEW_FLAG, true, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // ---------- 4. VERIFICATION_REQUIRED: нужна дополнительная верификация ----------

    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.VERIFICATION_REQUIRED, riskScore = VERIFICATION_RISK_SCORE, reason = FraudReason.VERIFICATION)
    @Test
    public void verificationRequiredDecisionAsksForVerificationTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.VERIFICATION_REQUIRED, VERIFICATION_RISK_SCORE, FraudReason.VERIFICATION, false, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // Дефект: при additionalVerificationRequired=true бэкенд возвращает APPROVED и проводит перевод,
    // а по заданию нужна дополнительная верификация и перевод проводиться не должен. Не исправлен и в transfer_fix.
    @Disabled("баг (with_fraud_check и with_fraud_check_with_transfer_fix): additionalVerificationRequired=true, "
            + "а перевод проведён со статусом APPROVED")
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.APPROVED, riskScore = FLAG_RISK_SCORE, reason = FraudReason.VERIFICATION_FLAG,
            additionalVerificationRequired = true)
    @Test
    public void verificationFlagDoesNotProcessTransferTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.VERIFICATION_REQUIRED, FLAG_RISK_SCORE, FraudReason.VERIFICATION_FLAG, false, true),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // ---------- 5. Ошибки фрод-сервиса: fallback в ручную проверку ----------

    // Дефект: бэкенд не прерывает ожидание фрод-сервиса (проверено на 30 и 70 с) и проводит перевод,
    // а по заданию на таймаут должен быть fallback в ручную проверку.
    @Disabled("баг: фрод-сервис отвечает через 70 с, а бэкенд ждёт и проводит перевод (APPROVED), fallback по таймауту нет")
    @Timeout(180)
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(delayMs = LONG_DELAY_MS)
    @Test
    public void fraudServiceTimeoutFallsBackToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        // причина при таймауте неизвестна (бэкенд до сих пор не отдаёт такой ответ), поэтому берём её из ответа
        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.MANUAL_REVIEW_REQUIRED, FALLBACK_RISK_SCORE,
                        response.getFraudReason(), true, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // сервис обрывает соединение
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(fault = FraudCheckMock.Fault.CONNECTION_RESET)
    @Test
    public void fraudServiceConnectionErrorFallsBackToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.MANUAL_REVIEW_REQUIRED, FALLBACK_RISK_SCORE,
                        FraudFallbackReason.SERVICE_UNAVAILABLE.getText(), true, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // сервис отвечает не 200
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(httpStatus = SERVER_ERROR_STATUS)
    @Test
    public void fraudServiceNon200FallsBackToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        // бэкенд добавляет к причине тело ответа сервиса, поэтому проверяем только начало
        softly.assertThat(response.getFraudReason()).as("fraudReason")
                .startsWith(FraudFallbackReason.UNEXPECTED_ERROR.getText())
                .contains(String.valueOf(SERVER_ERROR_STATUS));
        // остальные поля сравниваем моделью; причину берём из самого ответа, она уже проверена выше
        ModelAssertions.assertThatModels(
                expectedResponse(TransferStatus.MANUAL_REVIEW_REQUIRED, FALLBACK_RISK_SCORE,
                        response.getFraudReason(), true, false),
                response).match(softly);
        assertBalancesUnchanged();
    }

    // ---------- данные теста ----------

    // случайная сумма в [min, max] с двумя знаками после запятой
    private static double randomBetween(double min, double max) {
        return round2(min + Math.random() * (max - min));
    }


    private CreateUserRequestModel sender() {
        return SessionStorage.getUser(1);
    }

    private CreateUserRequestModel receiver() {
        return SessionStorage.getUser(2);
    }

    private CreateAccountResponseModel senderAccount() {
        return SessionStorage.getAccount();
    }

    // ---------- действие ----------

    // выполняет перевод, проверяет код 200 и разбирает тело ответа
    private TransferMoneyResponseFraudModel transferAndParse() {
        Response response = UserSteps.transferWithFraudCheck(
                sender(), senderAccount().getId(), receiverAccount.getId(), transfer);
        softly.assertThat(response.statusCode()).as("HTTP-статус перевода").isEqualTo(200);
        return response.as(TransferMoneyResponseFraudModel.class);
    }

    // ---------- проверки ----------

    // ожидаемый ответ: статус, текст и флаги задаёт сценарий, суммы и счета берутся из теста
    private TransferMoneyResponseFraudModel expectedResponse(TransferStatus status, double riskScore,
                                                             FraudReason reason, boolean requiresManualReview,
                                                             boolean requiresVerification) {
        return expectedResponse(status, riskScore, reason.getText(), requiresManualReview, requiresVerification);
    }

    private TransferMoneyResponseFraudModel expectedResponse(TransferStatus status, double riskScore,
                                                             String reasonText, boolean requiresManualReview,
                                                             boolean requiresVerification) {
        return TransferMoneyResponseFraudModel.builder()
                .status(status.name())
                .message(status.getMessage())
                .amount(transfer)
                .senderAccountId(senderAccount().getId())
                .receiverAccountId(receiverAccount.getId())
                .fraudRiskScore(riskScore)
                .fraudReason(reasonText)
                .requiresManualReview(requiresManualReview)
                .requiresVerification(requiresVerification)
                .build();
    }

    private void assertBalancesUnchanged() {
        assertBalances(deposit, 0.0);
    }

    private void assertBalances(double expectedSender, double expectedReceiver) {
        softly.assertThat(balanceOf(sender(), senderAccount().getId())).as("баланс отправителя")
                .isEqualTo(expectedSender);
        softly.assertThat(balanceOf(receiver(), receiverAccount.getId())).as("баланс получателя")
                .isEqualTo(expectedReceiver);
    }

    private double balanceOf(CreateUserRequestModel user, long accountId) {
        return UserSteps.getAccountById(UserSteps.getAccountsList(user), accountId).getBalance();
    }
}
