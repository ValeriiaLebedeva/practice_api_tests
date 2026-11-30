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
@APIVersion({BackendVersion.WITH_FRAUD_CHECK, BackendVersion.WITH_FRAUD_CHECK_WITH_TRANSFER_FIX})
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

        TransferMoneyResponseFraudModel expected = TransferMoneyResponseFraudModel.builder()
                .status(TransferStatus.APPROVED.name())
                .message(TransferStatus.APPROVED.getMessage())
                .amount(transfer)
                .senderAccountId(senderAccount().getId())
                .receiverAccountId(receiverAccount.getId())
                .fraudRiskScore(LOW_RISK_SCORE)
                .fraudReason(FraudReason.LOW_RISK.getText())
                .requiresManualReview(false)
                .requiresVerification(false)
                .build();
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

        assertFraudResponse(response, TransferStatus.BLOCKED);
        assertMockedFraudResult(response, HIGH_RISK_SCORE, FraudReason.HIGH_RISK);
        assertBalancesUnchanged();
    }

    // ---------- 3. REVIEW_REQUIRED: ручная проверка ----------

    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.REVIEW_REQUIRED, riskScore = REVIEW_RISK_SCORE, reason = FraudReason.MANUAL_REVIEW)
    @Test
    public void reviewRequiredDecisionSendsTransferToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        assertFraudResponse(response, TransferStatus.MANUAL_REVIEW_REQUIRED);
        assertMockedFraudResult(response, REVIEW_RISK_SCORE, FraudReason.MANUAL_REVIEW);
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

        assertFraudResponse(response, TransferStatus.MANUAL_REVIEW_REQUIRED);
        softly.assertThat(response.isRequiresManualReview()).as("requiresManualReview").isTrue();
        assertMockedFraudResult(response, FLAG_RISK_SCORE, FraudReason.MANUAL_REVIEW_FLAG);
        assertBalancesUnchanged();
    }

    // ---------- 4. VERIFICATION_REQUIRED: нужна дополнительная верификация ----------

    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.VERIFICATION_REQUIRED, riskScore = VERIFICATION_RISK_SCORE, reason = FraudReason.VERIFICATION)
    @Test
    public void verificationRequiredDecisionAsksForVerificationTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        assertFraudResponse(response, TransferStatus.VERIFICATION_REQUIRED);
        assertMockedFraudResult(response, VERIFICATION_RISK_SCORE, FraudReason.VERIFICATION);
        assertBalancesUnchanged();
    }

    // решение APPROVED, но фрод-сервис попросил верификацию флагом: флаг доходит до ответа
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(decision = Decision.APPROVED, riskScore = FLAG_RISK_SCORE, reason = FraudReason.VERIFICATION_FLAG,
            additionalVerificationRequired = true)
    @Test
    public void verificationFlagIsReturnedInResponseTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        softly.assertThat(response.isRequiresVerification()).as("requiresVerification").isTrue();
        assertMockedFraudResult(response, FLAG_RISK_SCORE, FraudReason.VERIFICATION_FLAG);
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

        assertFraudResponse(response, TransferStatus.VERIFICATION_REQUIRED);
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
        assertFallbackToManualReview(transferAndParse());
    }

    // сервис обрывает соединение
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(fault = FraudCheckMock.Fault.CONNECTION_RESET)
    @Test
    public void fraudServiceConnectionErrorFallsBackToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        assertFallbackToManualReview(response);
        softly.assertThat(response.getFraudReason()).as("fraudReason")
                .isEqualTo(FraudFallbackReason.SERVICE_UNAVAILABLE.getText());
    }

    // сервис отвечает не 200
    @UserSession(users = 2, auth = false)
    @WithAccount
    @FraudCheckMock(httpStatus = SERVER_ERROR_STATUS)
    @Test
    public void fraudServiceNon200FallsBackToManualReviewTest() {
        TransferMoneyResponseFraudModel response = transferAndParse();

        assertFallbackToManualReview(response);
        // бэкенд добавляет к причине тело ответа сервиса, поэтому проверяем только начало
        softly.assertThat(response.getFraudReason()).as("fraudReason")
                .startsWith(FraudFallbackReason.UNEXPECTED_ERROR.getText())
                .contains(String.valueOf(SERVER_ERROR_STATUS));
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

    private Response transfer() {
        return UserSteps.transferWithFraudCheck(
                sender(), senderAccount().getId(), receiverAccount.getId(), transfer);
    }

    // выполняет перевод, проверяет код 200 и разбирает тело ответа
    private TransferMoneyResponseFraudModel transferAndParse() {
        Response response = transfer();
        softly.assertThat(response.statusCode()).as("HTTP-статус перевода").isEqualTo(200);
        return response.as(TransferMoneyResponseFraudModel.class);
    }

    // ---------- проверки ----------

    // общие поля ответа: статус и участники перевода
    private void assertFraudResponse(TransferMoneyResponseFraudModel response, TransferStatus status) {
        softly.assertThat(response.getStatus()).as("status").isEqualTo(status.name());
        softly.assertThat(response.getMessage()).as("message").isEqualTo(status.getMessage());
        softly.assertThat(response.getSenderAccountId()).as("senderAccountId").isEqualTo(senderAccount().getId());
        softly.assertThat(response.getReceiverAccountId()).as("receiverAccountId").isEqualTo(receiverAccount.getId());
        softly.assertThat(response.getAmount()).as("amount").isEqualTo(transfer);
    }

    // riskScore и reason бэкенд берёт из ответа фрод-сервиса, то есть из мока
    private void assertMockedFraudResult(TransferMoneyResponseFraudModel response, double riskScore, FraudReason reason) {
        softly.assertThat(response.getFraudRiskScore()).as("fraudRiskScore").isEqualTo(riskScore);
        softly.assertThat(response.getFraudReason()).as("fraudReason").isEqualTo(reason.getText());
    }

    // при недоступном фрод-сервисе перевод уходит на ручную проверку и не проводится
    // причина зависит от типа сбоя, поэтому её проверяет вызывающий тест
    private void assertFallbackToManualReview(TransferMoneyResponseFraudModel response) {
        assertFraudResponse(response, TransferStatus.MANUAL_REVIEW_REQUIRED);
        softly.assertThat(response.isRequiresManualReview()).as("requiresManualReview").isTrue();
        assertBalancesUnchanged();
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
