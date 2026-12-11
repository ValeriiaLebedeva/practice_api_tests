package common.utils;

import common.helpers.StepLogger;

import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Принимаем на вход общего ретрая:
 * 0) название действия (попадает в Allure отчет)
 * 1) что повторяем
 * 2) условие выхода
 * 3) максимальное количество попыток
 * 4) задержка между каждой попыткой
 */
public class RetryUtils {
    public static <T> T retry(
            String title,
            Supplier<T> action,
            Predicate<T> condition,
            int maxAttempts,
            long delayMillis) {

        int attempts = 0;

        while (attempts < maxAttempts) {
            attempts++;

            try {
                T result = StepLogger.log("Attempt " + attempts + ": " + title, () -> action.get());

                if (condition.test(result)) {
                    return result;
                }
            } catch (Throwable e) {
                // неудачная попытка (например, устаревший элемент): пробуем ещё раз
                System.out.println("Exception " + e.getMessage());
            }

            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }

        throw new RuntimeException("Retry failed after " + maxAttempts + " attempts: " + title);
    }
}
