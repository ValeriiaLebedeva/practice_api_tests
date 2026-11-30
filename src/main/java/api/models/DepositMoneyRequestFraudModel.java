package api.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// запрос депозита для образа with_fraud_check: поля accountId и amount (в старых образах были id и balance)
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class DepositMoneyRequestFraudModel extends BaseModel {
    private long accountId;
    private double amount;
}
