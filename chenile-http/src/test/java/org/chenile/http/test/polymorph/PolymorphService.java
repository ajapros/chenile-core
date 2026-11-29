package org.chenile.http.test.polymorph;

import java.util.HashMap;
import java.util.Map;

/** Reports the Java type each polymorphic operation received. */
public class PolymorphService {
    public Map<String, Object> ticket(String id, String eventId, TicketPayload payload) {
        Map<String, Object> result = new HashMap<>();
        result.put("bodyType", payload.getClass().getSimpleName());
        result.put("eventId", eventId);
        return result;
    }

    public Map<String, Object> shape(Shape shape) {
        Map<String, Object> result = new HashMap<>();
        result.put("bodyType", shape.getClass().getSimpleName());
        return result;
    }

    public String plain(String id) {
        return "plain:" + id;
    }

    public String unnamed(String id) {
        return "unnamed:" + id;
    }
}
