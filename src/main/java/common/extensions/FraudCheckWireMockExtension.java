package common.extensions;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import common.annotations.FraudCheckMock;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.platform.commons.support.AnnotationSupport;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

/**
 * Поднимает WireMock вместо фрод-сервиса, если на тесте (или на классе) есть @FraudCheckMock,
 * и останавливает его после теста. Поведение мока целиком описано параметрами аннотации.
 */
public class FraudCheckWireMockExtension implements BeforeEachCallback, AfterEachCallback {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WireMockServer wireMockServer;

    @Override
    public void beforeEach(ExtensionContext context) {
        AnnotationSupport.findAnnotation(context.getTestMethod(), FraudCheckMock.class)
                .or(() -> AnnotationSupport.findAnnotation(context.getTestClass(), FraudCheckMock.class))
                .ifPresent(this::startMock);
    }

    @Override
    public void afterEach(ExtensionContext context) {
        if (wireMockServer != null) {
            wireMockServer.stop();
            wireMockServer = null;
        }
    }

    private void startMock(FraudCheckMock config) {
        wireMockServer = new WireMockServer(wireMockConfig().port(config.port()));
        wireMockServer.start();
        // правило записываем в тот сервер, который только что запустили
        wireMockServer.stubFor(post(urlPathMatching(config.endpoint())).willReturn(buildResponse(config)));
    }

    private ResponseDefinitionBuilder buildResponse(FraudCheckMock config) {
        ResponseDefinitionBuilder response = aResponse();
        switch (config.fault()) {
            case CONNECTION_RESET -> response.withFault(Fault.CONNECTION_RESET_BY_PEER);
            case EMPTY_RESPONSE -> response.withFault(Fault.EMPTY_RESPONSE);
            case NONE -> response
                    .withStatus(config.httpStatus())
                    .withHeader("Content-Type", "application/json")
                    .withBody(buildBody(config));
        }
        if (config.delayMs() > 0) {
            response.withFixedDelay(config.delayMs());
        }
        return response;
    }

    // тело ответа фрод-сервиса собирается Jackson-ом: не зависит от локали и сам экранирует текст
    private String buildBody(FraudCheckMock config) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", config.status());
        body.put("decision", config.decision().name());
        body.put("riskScore", config.riskScore());
        body.put("reason", config.reason().getText());
        body.put("requiresManualReview", config.requiresManualReview());
        body.put("additionalVerificationRequired", config.additionalVerificationRequired());
        try {
            return MAPPER.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Не удалось собрать ответ мока фрод-сервиса", e);
        }
    }
}
