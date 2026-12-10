package api.iteration2;

import api.dao.UserDao;
import api.generators.RandomModelGenerator;
import api.iteration1.BaseTest;
import api.models.CreateUserRequestModel;
import api.models.Customer;
import api.models.UpdateCustomerProfileRequestModel;
import api.models.UpdateCustomerProfileResponsePreprodModel;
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

import java.util.stream.Stream;

// Те же сценарии, что в ChangeUserNameTest, под контракт preprod_version:
// ответ на изменение профиля плоский (без customer и message), ошибки приходят JSON-ом {"message": "..."}.
@APIVersion(BackendVersion.PREPROD)
public class ChangeUserNamePreprodTest extends BaseTest {

    @Test
    public void userCanChangeProfileNamePositiveTest() {
        CreateUserRequestModel user = AdminSteps.createUser();
        UpdateCustomerProfileRequestModel request =
                RandomModelGenerator.generate(UpdateCustomerProfileRequestModel.class);

        UpdateCustomerProfileResponsePreprodModel response = UserSteps.updateProfilePreprod(user, request);

        // ответ плоский: id, username, name, role
        softly.assertThat(response.getName()).isEqualTo(request.getName());
        softly.assertThat(response.getUsername()).isEqualTo(user.getUsername());
        softly.assertThat(response.getRole()).isEqualTo("USER");

        // имя сохранилось: и в профиле из API, и в БД
        Customer customer = UserSteps.getProfile(user);
        softly.assertThat(customer.getName()).isEqualTo(request.getName());
        UserDao userDao = DataBaseSteps.getUserByUsername(user.getUsername());
        softly.assertThat(userDao.getName()).isEqualTo(request.getName());
    }

    public static Stream<Arguments> userInvalidData() {
        return Stream.of(Arguments.of(""), Arguments.of(" "), Arguments.of("New"),
                Arguments.of("1234 5353"), Arguments.of("*%^#$@!()-_+="));
    }

    @MethodSource("userInvalidData")
    @ParameterizedTest
    public void userCanChangeProfileNameNegativeTest(String profileName) {
        CreateUserRequestModel user = AdminSteps.createUser();
        UpdateCustomerProfileRequestModel request = UpdateCustomerProfileRequestModel.builder()
                .name(profileName)
                .build();

        String message = UserSteps.updateProfileExpecting(user, request,
                        new ResponseSpecBuilder().expectStatusCode(HttpStatus.SC_BAD_REQUEST).build())
                .extract().path("message");
        // точный текст уточним по реальному ответу preprod
        softly.assertThat(message).as("message для имени '%s'", profileName).isNotBlank();

        // имя не изменилось
        Customer customer = UserSteps.getProfile(user);
        softly.assertThat(customer.getName()).isNotEqualTo(profileName);
        UserDao userDao = DataBaseSteps.getUserByUsername(user.getUsername());
        softly.assertThat(userDao.getName()).isNotEqualTo(profileName);
    }
}
