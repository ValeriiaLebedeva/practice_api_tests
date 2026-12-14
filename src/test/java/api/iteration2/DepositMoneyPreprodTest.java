package api.iteration2;

import static org.assertj.core.api.Assertions.within;

import api.dao.AccountDao;
import api.dao.TransactionDao;
import api.iteration1.BaseTest;
import api.models.*;
import api.steps.AdminSteps;
import api.steps.DataBaseSteps;
import api.steps.UserSteps;
import common.annotations.APIVersion;
import common.helpers.BackendVersion;
import org.apache.http.HttpStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

// Те же сценарии, что в DepositMoneyTest, но под контракт preprod_version:
// запрос {accountId, amount}, ответ {id, accountNumber, balance, depositAmount, transactionId},
// ошибки приходят JSON-ом {"message": "..."}, список транзакций в API отсутствует, поэтому их проверяем по БД.
@APIVersion(BackendVersion.PREPROD)
public class DepositMoneyPreprodTest extends BaseTest {

    private static final String UNAUTHORIZED_MESSAGE = "Unauthorized access to account";

    public static Stream<Arguments> depositAmountValidData() {
        return Stream.of(Arguments.of(0.01), Arguments.of(5000.00), Arguments.of(4999.99), Arguments.of(400.0001), Arguments.of(5000));
    }

    @MethodSource("depositAmountValidData")
    @ParameterizedTest
    public void userCanDepositMoneyAccountExistTest(double deposit) {
        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel createdAccount = UserSteps.createAccount(user);

        DepositMoneyResponsePreprodModel response = UserSteps.depositPreprod(user, createdAccount.getId(), deposit);

        softly.assertThat(response.getId()).isEqualTo(createdAccount.getId());
        softly.assertThat(response.getAccountNumber()).isEqualTo(createdAccount.getAccountNumber());
        softly.assertThat(response.getBalance()).isCloseTo(deposit, within(0.01));
        softly.assertThat(response.getDepositAmount()).isCloseTo(deposit, within(0.01));

        // баланс в списке аккаунтов
        List<Account> accounts = UserSteps.getAccountsList(user);
        softly.assertThat(accounts.size()).isEqualTo(1);
        softly.assertThat(UserSteps.getAccountById(accounts, createdAccount.getId()).getBalance())
                .isCloseTo(deposit, within(0.01));

        // БД: баланс и ровно одна транзакция DEPOSIT, id совпадает с transactionId из ответа
        AccountDao accountDao = DataBaseSteps.getAccountByAccountNumber(createdAccount.getAccountNumber());
        softly.assertThat(accountDao.getBalance()).isCloseTo(deposit, within(0.01));
        List<TransactionDao> transactions = DataBaseSteps.getTransactionsByAccountId(createdAccount.getId());
        softly.assertThat(transactions).hasSize(1);
        if (!transactions.isEmpty()) {
            TransactionDao transaction = transactions.getFirst();
            softly.assertThat(transaction.getId()).isEqualTo(response.getTransactionId());
            softly.assertThat(transaction.getType()).isEqualTo(TransactionType.DEPOSIT);
            softly.assertThat(transaction.getAmount()).isCloseTo(deposit, within(0.01));
        }
    }

    // суммы, которые должны отклоняться (код 400 и JSON с message)
    public static Stream<Arguments> depositAmountInvalidData() {
        return Stream.of(Arguments.of(-0.01, "Invalid account or amount"),
                Arguments.of(5000.01, "Deposit amount exceeds the 5000 limit"));
    }

    @MethodSource("depositAmountInvalidData")
    @ParameterizedTest
    public void userCanNotDepositInvalidMoneyAccountExistTest(double deposit, String expectedMessage) {
        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel createdAccount = UserSteps.createAccount(user);

        String message = UserSteps.depositPreprodExpecting(user, createdAccount.getId(), deposit,
                        HttpStatus.SC_BAD_REQUEST)
                .extract().path("message");
        softly.assertThat(message).as("message в ответе на депозит %s", deposit).isEqualTo(expectedMessage);

        assertAccountUntouched(user, createdAccount);
    }

    @Test
    public void userCanNotDepositMoneyAccountDoesNotExistTest() {
        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel createdAccount = UserSteps.createAccount(user);

        String message = UserSteps.depositPreprodExpecting(user, createdAccount.getId() + 1, 100,
                        HttpStatus.SC_FORBIDDEN)
                .extract().path("message");
        softly.assertThat(message).isEqualTo(UNAUTHORIZED_MESSAGE);

        assertAccountUntouched(user, createdAccount);
    }

    @Test
    public void userCanNotDepositMoneyToAccountAssociatedWithAnotherUserTest() {
        CreateUserRequestModel owner = AdminSteps.createUser();
        CreateAccountResponseModel ownerAccount = UserSteps.createAccount(owner);
        CreateUserRequestModel another = AdminSteps.createUser();

        String message = UserSteps.depositPreprodExpecting(another, ownerAccount.getId(), 100,
                        HttpStatus.SC_FORBIDDEN)
                .extract().path("message");
        softly.assertThat(message).isEqualTo(UNAUTHORIZED_MESSAGE);

        assertAccountUntouched(owner, ownerAccount);
        softly.assertThat(UserSteps.getAccountsList(another)).isEmpty();
    }

    // после отказа баланс 0, транзакций нет
    private void assertAccountUntouched(CreateUserRequestModel user, CreateAccountResponseModel createdAccount) {
        List<Account> accounts = UserSteps.getAccountsList(user);
        softly.assertThat(accounts.size()).isEqualTo(1);
        softly.assertThat(UserSteps.getAccountById(accounts, createdAccount.getId()).getBalance()).isEqualTo(0);
        softly.assertThat(DataBaseSteps.getAccountByAccountNumber(createdAccount.getAccountNumber()).getBalance())
                .isEqualTo(0);
        softly.assertThat(DataBaseSteps.getTransactionsByAccountId(createdAccount.getId())).isEmpty();
    }
}
