package api.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// ответ на депозит в preprod_version: вместо списка transactions пришли depositAmount и transactionId
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class DepositMoneyResponsePreprodModel extends BaseModel {
    private long id;
    private String accountNumber;
    private double balance;
    private double depositAmount;
    private Long transactionId;
}
