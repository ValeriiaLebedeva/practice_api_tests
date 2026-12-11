package api.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// ответ на изменение профиля в preprod_version: плоский объект без customer и message
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UpdateCustomerProfileResponsePreprodModel extends BaseModel {
    private long id;
    private String username;
    private String name;
    private String role;
}
