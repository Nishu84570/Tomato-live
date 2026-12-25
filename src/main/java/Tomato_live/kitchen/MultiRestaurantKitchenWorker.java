package Tomato_live.kitchen;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class MultiRestaurantKitchenWorker {

    private static final Logger log =

            LoggerFactory.getLogger(

                    MultiRestaurantKitchenWorker.class
            );


    private static final int BATCH_SIZE = 50;


    private final MultiRestaurantKitchenService kitchenService;


    private final AtomicBoolean running =

            new AtomicBoolean(false);


    public MultiRestaurantKitchenWorker(

            MultiRestaurantKitchenService kitchenService

    ) {

        this.kitchenService =
                kitchenService;
    }


    // ==========================================
    // BACKGROUND RESTAURANT PROCESSING
    // ==========================================

    @Scheduled(

            fixedDelayString =
                    "${tomato.kitchen.multi-restaurant-tick-millis:1000}"
    )
    public void processKitchenOrders() {

        if (!running.compareAndSet(

                false,

                true

        )) {

            return;
        }

        try {

            int processed =

                    kitchenService.processAutomaticOrders(

                            BATCH_SIZE
                    );

            if (processed > 0) {

                log.debug(

                        "Processed {} multi-restaurant kitchen updates",

                        processed
                );
            }

        } catch (Exception exception) {

            log.error(

                    "Multi-restaurant kitchen processing failed",

                    exception
            );

        } finally {

            running.set(false);
        }
    }
}