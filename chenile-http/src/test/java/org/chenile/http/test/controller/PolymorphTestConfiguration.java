package org.chenile.http.test.controller;

import org.chenile.core.transform.SubclassRegistry;
import org.chenile.http.test.polymorph.Circle;
import org.chenile.http.test.polymorph.PolymorphService;
import org.chenile.http.test.polymorph.Shape;
import org.chenile.http.test.polymorph.Square;
import org.chenile.http.test.polymorph.TicketEventBodyTypeSelector;
import org.chenile.http.test.polymorph.VariantRecorder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Beans for {@link PolymorphController}. */
@Configuration
public class PolymorphTestConfiguration {
    @Bean public PolymorphService polymorphService(SubclassRegistry subclassRegistry) {
        // Subclasses are registered before the polymorph variants are computed at startup.
        subclassRegistry.addSubclass(Shape.class, "circle", Circle.class);
        subclassRegistry.addSubclass(Shape.class, "square", Square.class);
        return new PolymorphService();
    }

    @Bean public TicketEventBodyTypeSelector ticketEventBodyTypeSelector() {
        return new TicketEventBodyTypeSelector();
    }

    @Bean public VariantRecorder variantRecorder() {
        return new VariantRecorder();
    }
}
