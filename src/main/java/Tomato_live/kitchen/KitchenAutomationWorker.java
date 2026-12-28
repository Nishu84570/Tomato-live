package Tomato_live.kitchen;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class KitchenAutomationWorker {

    private static final Logger log =

            LoggerFactory.getLogger(
                    KitchenAutomationWorker.class
            );

    private static final int BATCH_SIZE = 50;

    private final KitchenAutomationService
            kitchenAutomationService;

    @org.springframework.beans.factory.annotation.Value(
            "${tomato.kitchen.idle-prefilter-enabled:true}"
    )
    private boolean idlePrefilterEnabled = true;

    private volatile boolean idlePrefilterHealthy = true;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private KitchenWorkPrefilter sharedPrefilter;

    @org.springframework.beans.factory.annotation.Value(
            "${tomato.kitchen.shared-prefilter-enabled:false}"
    )
    private boolean sharedPrefilterEnabled = false;

    private volatile boolean sharedPrefilterHealthy = true;

    public KitchenAutomationWorker(

            KitchenAutomationService
                    kitchenAutomationService
    ) {

        this.kitchenAutomationService =
                kitchenAutomationService;
    }

    @Scheduled(fixedDelay = 1000)
    public void processKitchenOrders() {

        if (idlePrefilterEnabled && idlePrefilterHealthy) {
            try {
                if (!hasDueKitchenWork()) {
                    return;
                }
            } catch (Exception exception) {
                idlePrefilterHealthy = false;
                log.warn(
                        "Kitchen idle prefilter failed; using original processing",
                        exception
                );
            }
        }

        completePreparedOrders();

        acceptNewPaidOrders();
    }

    private void acceptNewPaidOrders() {

        try {

            int acceptedCount =

                    kitchenAutomationService
                            .acceptPaidOrders(BATCH_SIZE);

            if (acceptedCount > 0) {

                log.info(

                        "Kitchen automatically accepted {} orders",

                        acceptedCount
                );
            }

        } catch (Exception ex) {

            log.error(

                    "Automatic order acceptance failed",

                    ex
            );
        }
    }

    private void completePreparedOrders() {

        try {

            int readyCount =

                    kitchenAutomationService
                            .completePreparedOrders(BATCH_SIZE);

            if (readyCount > 0) {

                log.info(

                        "{} orders are ready and queued for dispatch",

                        readyCount
                );
            }

        } catch (Exception ex) {

            log.error(

                    "Automatic food preparation processing failed",

                    ex
            );
        }
    }

    private boolean hasDueKitchenWork() {

        if (sharedPrefilterEnabled
                && sharedPrefilterHealthy
                && sharedPrefilter != null) {

            try {

                return sharedPrefilter.hasSingleRestaurantWork();

            } catch (RuntimeException exception) {

                sharedPrefilterHealthy = false;

                log.warn(
                        "Shared kitchen prefilter failed; using individual prefilter",
                        exception
                );
            }
        }

        return kitchenAutomationService.hasDueKitchenWork();
    }
}