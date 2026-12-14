package api.iteration2;

import static org.assertj.core.api.Assertions.within;

import api.dao.TransactionDao;
import api.iteration1.BaseTest;
import api.models.*;
import api.steps.AdminSteps;
import api.steps.DataBaseSteps;
import api.steps.UserSteps;
import common.annotations.APIVersion;
import common.helpers.BackendVersion;
import io.restassured.builder.ResponseSpecBuilder;
import org.apache.http.HttpStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

// Те же сценарии, что в TransferMoneyTest, под контракт preprod_version:
// ошибки приходят JSON-ом {"message": "..."}, списка транзакций в API нет — их проверяем по БД.
@APIVersion(BackendVersion.PREPROD)
public class TransferMoneyPreprodTest extends BaseTest {

    public static Stream<Arguments> transferAmountValidData() {
        return Stream.of(Arguments.of(100.5, 100),
                Arguments.of(100.5, 100.5),
                Arguments.of(200, 100),
                Arguments.of(100, 0.1234),
                Arguments.of(100.5, 10.6),
                Arguments.of(100.77, 10.66));
    }

    // перевод между двумя счетами одного пользователя
    @MethodSource("transferAmountValidData")
    @ParameterizedTest
    public void transferFromUserAccount1ToUserAccount2Test(double deposit, double transferAmount) {
        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel sender = UserSteps.createAccount(user);
        UserSteps.deposit(user, sender.getId(), deposit);
        CreateAccountResponseModel receiver = UserSteps.createAccount(user);

        TransferMoneyResponseModel response =
                UserSteps.transfer(user, transferRequest(sender.getId(), receiver.getId(), transferAmount));

        softly.assertThat(response.getSenderAccountId()).isEqualTo(sender.getId());
        softly.assertThat(response.getReceiverAccountId()).isEqualTo(receiver.getId());
        softly.assertThat(response.getAmount()).isCloseTo(transferAmount, within(0.01));

        List<Account> accounts = UserSteps.getAccountsList(user);
        softly.assertThat(accounts.size()).isEqualTo(2);
        assertBalance(UserSteps.getAccountById(accounts, sender.getId()), deposit - transferAmount);
        assertBalance(UserSteps.getAccountById(accounts, receiver.getId()), transferAmount);

        assertTransferTransactionsInDb(sender, receiver, deposit, transferAmount);
    }

    // перевод на счёт другого пользователя
    @Test
    public void transferFromUser1Account1ToUser2Account2Test() {
        double deposit = 100.5;
        double transferAmount = 100.0;

        CreateUserRequestModel user1 = AdminSteps.createUser();
        CreateAccountResponseModel sender = UserSteps.createAccount(user1);
        UserSteps.deposit(user1, sender.getId(), deposit);
        CreateUserRequestModel user2 = AdminSteps.createUser();
        CreateAccountResponseModel receiver = UserSteps.createAccount(user2);

        UserSteps.transfer(user1, transferRequest(sender.getId(), receiver.getId(), transferAmount));

        List<Account> accounts1 = UserSteps.getAccountsList(user1);
        softly.assertThat(accounts1.size()).isEqualTo(1);
        assertBalance(UserSteps.getAccountById(accounts1, sender.getId()), deposit - transferAmount);

        List<Account> accounts2 = UserSteps.getAccountsList(user2);
        softly.assertThat(accounts2.size()).isEqualTo(1);
        assertBalance(UserSteps.getAccountById(accounts2, receiver.getId()), transferAmount);

        assertTransferTransactionsInDb(sender, receiver, deposit, transferAmount);
    }

    // суммы, при которых перевод должен быть отклонён (400 и JSON с message)
    public static Stream<Arguments> transferAmountInvalidData() {
        return Stream.of(Arguments.of(100, 100.5),
                Arguments.of(100, -0.01),
                Arguments.of(100, 0),
                Arguments.of(100, 10000.01));
    }

    @MethodSource("transferAmountInvalidData")
    @ParameterizedTest
    public void transferAmountNegativeCase(double deposit, double transfer) {
        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel sender = UserSteps.createAccount(user);
        UserSteps.deposit(user, sender.getId(), deposit);
        CreateAccountResponseModel receiver = UserSteps.createAccount(user);

        String message = UserSteps.transferExpecting(user,
                        transferRequest(sender.getId(), receiver.getId(), transfer),
                        expectStatus(HttpStatus.SC_BAD_REQUEST))
                .extract().path("message");
        // точный текст уточним по реальному ответу preprod
        softly.assertThat(message).as("message для перевода %s", transfer).isNotBlank();

        List<Account> accounts = UserSteps.getAccountsList(user);
        softly.assertThat(accounts.size()).isEqualTo(2);
        assertBalance(UserSteps.getAccountById(accounts, sender.getId()), deposit);
        assertBalance(UserSteps.getAccountById(accounts, receiver.getId()), 0);

        // ни одной новой транзакции: только DEPOSIT у отправителя
        softly.assertThat(DataBaseSteps.getTransactionsByAccountId(sender.getId())).hasSize(1);
        softly.assertThat(DataBaseSteps.getTransactionsByAccountId(receiver.getId())).isEmpty();
    }

    @Test
    public void transferFromAccountExistToAccountNotExist() {
        double deposit = 100.5;

        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel sender = UserSteps.createAccount(user);
        UserSteps.deposit(user, sender.getId(), deposit);

        String message = UserSteps.transferExpecting(user,
                        transferRequest(sender.getId(), -1L, 100.0),
                        expectStatus(HttpStatus.SC_BAD_REQUEST))
                .extract().path("message");
        softly.assertThat(message).isNotBlank();

        List<Account> accounts = UserSteps.getAccountsList(user);
        softly.assertThat(accounts.size()).isEqualTo(1);
        assertBalance(UserSteps.getAccountById(accounts, sender.getId()), deposit);
        softly.assertThat(DataBaseSteps.getTransactionsByAccountId(sender.getId())).hasSize(1);
    }

    @Test
    public void transferFromAccountDoesNotExistToAccountExist() {
        CreateUserRequestModel user = AdminSteps.createUser();
        CreateAccountResponseModel receiver = UserSteps.createAccount(user);

        String message = UserSteps.transferExpecting(user,
                        transferRequest(receiver.getId() + 1, receiver.getId(), 100.0),
                        expectStatus(HttpStatus.SC_FORBIDDEN))
                .extract().path("message");
        softly.assertThat(message).isEqualTo("Unauthorized access to account");

        List<Account> accounts = UserSteps.getAccountsList(user);
        softly.assertThat(accounts.size()).isEqualTo(1);
        assertBalance(UserSteps.getAccountById(accounts, receiver.getId()), 0);
        softly.assertThat(DataBaseSteps.getTransactionsByAccountId(receiver.getId())).isEmpty();
    }

    // баланс из API с допуском на округление до двух знаков
    private void assertBalance(Account account, double expected) {
        softly.assertThat(account.getBalance()).isCloseTo(expected, within(0.01));
    }

    // в БД: у отправителя DEPOSIT и TRANSFER_OUT, у получателя TRANSFER_IN, связанные счета указаны верно
    private void assertTransferTransactionsInDb(CreateAccountResponseModel sender,
                                                CreateAccountResponseModel receiver,
                                                double deposit, double transferAmount) {
        List<TransactionDao> senderTx = DataBaseSteps.getTransactionsByAccountId(sender.getId());
        softly.assertThat(senderTx).hasSize(2);
        TransactionDao out = findByType(senderTx, TransactionType.TRANSFER_OUT);
        if (out != null) {
            softly.assertThat(out.getAmount()).isCloseTo(transferAmount, within(0.01));
            softly.assertThat(out.getRelatedAccountId()).isEqualTo(receiver.getId());
        }
        TransactionDao dep = findByType(senderTx, TransactionType.DEPOSIT);
        if (dep != null) {
            softly.assertThat(dep.getAmount()).isCloseTo(deposit, within(0.01));
        }

        List<TransactionDao> receiverTx = DataBaseSteps.getTransactionsByAccountId(receiver.getId());
        softly.assertThat(receiverTx).hasSize(1);
        TransactionDao in = findByType(receiverTx, TransactionType.TRANSFER_IN);
        if (in != null) {
            softly.assertThat(in.getAmount()).isCloseTo(transferAmount, within(0.01));
            softly.assertThat(in.getRelatedAccountId()).isEqualTo(sender.getId());
        }
    }

    private TransactionDao findByType(List<TransactionDao> list, TransactionType type) {
        return list.stream().filter(t -> t.getType() == type).findFirst()
                .orElseGet(() -> {
                    softly.fail("Нет транзакции типа " + type);
                    return null;
                });
    }

    private io.restassured.specification.ResponseSpecification expectStatus(int status) {
        return new ResponseSpecBuilder().expectStatusCode(status).build();
    }

    private TransferMoneyRequestModel transferRequest(long senderId, long receiverId, double amount) {
        return TransferMoneyRequestModel.builder()
                .senderAccountId(senderId)
                .receiverAccountId(receiverId)
                .amount(amount)
                .build();
    }
}
