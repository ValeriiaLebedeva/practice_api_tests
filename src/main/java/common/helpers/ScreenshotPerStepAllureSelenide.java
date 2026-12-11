package common.helpers;

import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.logevents.LogEvent;
import io.qameta.allure.Allure;
import io.qameta.allure.selenide.AllureSelenide;
import org.openqa.selenium.OutputType;

import java.io.ByteArrayInputStream;

/**
 * Обычный AllureSelenide снимает скриншот только на упавшем шаге.
 * Этот листенер прикрепляет скриншот к каждому шагу Selenide (клик, ввод, проверка).
 * Скриншот делаем до super.afterEvent: он закрывает шаг, а вложение должно попасть именно в него.
 */
public class ScreenshotPerStepAllureSelenide extends AllureSelenide {

    @Override
    public void afterEvent(LogEvent event) {
        attachScreenshot();
        super.afterEvent(event);
    }

    private void attachScreenshot() {
        try {
            if (WebDriverRunner.hasWebDriverStarted()) {
                byte[] png = Selenide.screenshot(OutputType.BYTES);
                if (png != null) {
                    Allure.addAttachment("Screenshot", "image/png", new ByteArrayInputStream(png), "png");
                }
            }
        } catch (Exception e) {
            // ошибка скриншота не должна ломать тест
            System.out.println("Cannot attach screenshot: " + e.getMessage());
        }
    }
}
