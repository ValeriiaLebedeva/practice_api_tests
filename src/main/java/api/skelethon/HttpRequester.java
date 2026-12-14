package api.skelethon;

import api.configs.Config;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

public abstract class HttpRequester {
    protected RequestSpecification requestSpecification;
    protected Endpoint endpoint;
    protected ResponseSpecification responseSpecification;

    public HttpRequester(RequestSpecification requestSpecification, Endpoint endpoint, ResponseSpecification responseSpecification) {
        this.requestSpecification = requestSpecification;
        this.endpoint = endpoint;
        this.responseSpecification = responseSpecification;
    }

    // Swagger Coverage сравнивает полный путь, поэтому префикс API (/api/v1) добавляем к пути запроса, а не к baseUri
    protected String path() {
        String prefix = Config.getProperty("apiVersion");
        if (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix + endpoint.getUrl();
    }
}
