package org.example.minisaga.load;

import java.util.Map;

/**
 * Русские подписи для сценариев и служебных идентификаторов в отчётах.
 */
public final class LoadTestLabels {

    public static final String SCENARIO_SUCCESS = "success_booking_shipment";
    public static final String SCENARIO_FAILURE = "failure_payment";

    private static final Map<String, String> SCENARIOS = Map.of(
            SCENARIO_SUCCESS, "Успех: бронирование → доставка",
            SCENARIO_FAILURE, "Сбой: оплата → компенсация"
    );

    private LoadTestLabels() {
    }

    public static String scenario(String id) {
        return SCENARIOS.getOrDefault(id, id);
    }
}
