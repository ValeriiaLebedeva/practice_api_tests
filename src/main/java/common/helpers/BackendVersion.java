package common.helpers;

import api.configs.Config;

/**
 * Версия бэкенда, на которой идёт прогон: -DbackendVersion=... или backendVersion из config.properties.
 * Единственное место, где версия читается: её используют и APIVersionExtension, и шаги, которым
 * нужен другой запрос для новой версии образа.
 */
public final class BackendVersion {
    public static final String WITH_FRAUD_CHECK = "with_fraud_check";
    public static final String WITH_FRAUD_CHECK_WITH_TRANSFER_FIX = "with_fraud_check_with_transfer_fix";
    public static final String PREPROD = "preprod_version";

    private BackendVersion() {
    }

    public static String current() {
        String fromSystem = System.getProperty("backendVersion");
        return fromSystem != null && !fromSystem.isBlank() ? fromSystem : Config.getProperty("backendVersion");
    }

    public static boolean is(String version) {
        return version.equals(current());
    }

    // образы с проверкой на фрод (исходный, исправленный) и preprod_version: у них общий формат запросов
    public static boolean isFraudCheckImage() {
        return is(WITH_FRAUD_CHECK) || is(WITH_FRAUD_CHECK_WITH_TRANSFER_FIX) || is(PREPROD);
    }
}
