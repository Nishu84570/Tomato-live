package Tomato_live.rewards;

import Tomato_live.wallet.WalletService;
import Tomato_live.wallet.WalletRepository;
import Tomato_live.wallet.WalletTransactionReason;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Service;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.util.List;
import java.util.Optional;
import java.util.UUID;


@Service
public class CashbackService {

    private static final Logger log =

            LoggerFactory.getLogger(CashbackService.class);


    private static final BigDecimal CASHBACK_RATE =

            new BigDecimal("0.02");


    private static final BigDecimal MAX_CASHBACK =

            new BigDecimal("50.00");


    private static final int BATCH_SIZE = 20;


    private final JdbcTemplate jdbc;

    private final WalletService walletService;

    private final WalletRepository walletRepository;

    private final TransactionTemplate transactionTemplate;


    public CashbackService(

            JdbcTemplate jdbc,

            WalletService walletService,

            WalletRepository walletRepository,

            PlatformTransactionManager transactionManager

    ) {

        this.jdbc = jdbc;

        this.walletService = walletService;

        this.walletRepository = walletRepository;

        this.transactionTemplate =

                new TransactionTemplate(transactionManager);
    }


    // =====================================================
    // AUTOMATIC CASHBACK WORKER
    // =====================================================

    @Scheduled(fixedDelay = 5000)
    public void processPendingCashbacks() {

        List<UUID> eligibleOrders;


        try {

            eligibleOrders = findPendingCashbackOrders();


        } catch (Exception exception) {

            log.error(

                    "Unable to load cashback orders",

                    exception
            );

            return;
        }


        for (UUID orderId : eligibleOrders) {

            try {

                transactionTemplate.executeWithoutResult(

                        status -> processCashback(orderId)
                );


            } catch (Exception exception) {

                log.error(

                        "Cashback processing failed for order {}",

                        orderId,

                        exception
                );
            }
        }
    }


    // =====================================================
    // FIND ELIGIBLE DELIVERED ORDERS
    // =====================================================

    private List<UUID> findPendingCashbackOrders() {

        return jdbc.query(

                """
                SELECT o.id

                FROM orders o

                JOIN wallet_order_payments p

                    ON p.order_id = o.id

                JOIN users u

                    ON u.id = o.customer_id

                WHERE o.status = 'DELIVERED'

                  AND o.payment_status = 'SUCCEEDED'

                  AND p.refunded_at IS NULL

                  AND p.amount >= 0.50

                  AND u.enabled = TRUE

                  AND u.role = 'CUSTOMER'

                  AND NOT EXISTS (

                      SELECT 1

                      FROM wallet_transactions t

                      WHERE t.customer_id = o.customer_id

                        AND t.reason = 'DELIVERY_CASHBACK'

                        AND t.reference_key = o.id::TEXT
                  )

                ORDER BY o.updated_at, o.id

                LIMIT ?
                """,

                (rs, rowNum) ->

                        rs.getObject("id", UUID.class),

                BATCH_SIZE
        );
    }


    // =====================================================
    // PROCESS SINGLE ORDER CASHBACK
    // =====================================================

    private void processCashback(UUID orderId) {

        Optional<CashbackCandidate> candidate =

                findCandidateForUpdate(orderId);


        if (candidate.isEmpty()) {

            return;
        }


        CashbackCandidate selected = candidate.get();


        BigDecimal cashback = calculateCashback(

                selected.amount()
        );


        if (cashback.signum() <= 0) {

            return;
        }


        walletService.credit(

                selected.customerId(),

                cashback,

                WalletTransactionReason.DELIVERY_CASHBACK,

                selected.orderId().toString()
        );


        log.info(

                "Cashback processed for order {}",

                orderId
        );
    }


    // =====================================================
    // LOCK ELIGIBLE ORDER
    // =====================================================

    private Optional<CashbackCandidate> findCandidateForUpdate(

            UUID orderId

    ) {

        return jdbc.query(

                """
                SELECT

                    o.id,

                    o.customer_id,

                    p.amount

                FROM orders o

                JOIN wallet_order_payments p

                    ON p.order_id = o.id

                JOIN users u

                    ON u.id = o.customer_id

                WHERE o.id = ?

                  AND o.status = 'DELIVERED'

                  AND o.payment_status = 'SUCCEEDED'

                  AND p.refunded_at IS NULL

                  AND u.enabled = TRUE

                  AND u.role = 'CUSTOMER'

                  AND NOT EXISTS (

                      SELECT 1

                      FROM wallet_transactions t

                      WHERE t.customer_id = o.customer_id

                        AND t.reason = 'DELIVERY_CASHBACK'

                        AND t.reference_key = o.id::TEXT
                  )

                FOR UPDATE OF o SKIP LOCKED
                """,

                (rs, rowNum) ->

                        new CashbackCandidate(

                                rs.getObject(

                                        "id",

                                        UUID.class
                                ),

                                rs.getObject(

                                        "customer_id",

                                        UUID.class
                                ),

                                rs.getBigDecimal("amount")
                        ),

                orderId

        ).stream().findFirst();
    }


    // =====================================================
    // CALCULATE CASHBACK
    // =====================================================

    private BigDecimal calculateCashback(

            BigDecimal orderAmount

    ) {

        return orderAmount

                .multiply(CASHBACK_RATE)

                .setScale(

                        2,

                        RoundingMode.DOWN
                )

                .min(MAX_CASHBACK);
    }


    // =====================================================
    // GET CUSTOMER CASHBACK STATUS
    // =====================================================

    @Transactional(readOnly = true)
    public CashbackResponse getCashbackStatus(

            UUID customerId,

            UUID orderId

    ) {

        CashbackOrder order = jdbc.query(

                """
                SELECT

                    o.status,

                    o.payment_status,

                    p.amount,

                    p.refunded_at IS NOT NULL AS refunded

                FROM orders o

                LEFT JOIN wallet_order_payments p

                    ON p.order_id = o.id

                WHERE o.id = ?

                  AND o.customer_id = ?
                """,

                (rs, rowNum) ->

                        new CashbackOrder(

                                rs.getString("status"),

                                rs.getString("payment_status"),

                                rs.getBigDecimal("amount"),

                                rs.getBoolean("refunded")
                        ),

                orderId,

                customerId

        ).stream()

                .findFirst()

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Order not found"
                        )
                );


        var transaction =

                walletRepository.findTransaction(

                        customerId,

                        WalletTransactionReason.DELIVERY_CASHBACK,

                        orderId.toString()
                );


        if (transaction.isPresent()) {

            return new CashbackResponse(

                    orderId,

                    "CREDITED",

                    transaction.get().amount(),

                    transaction.get().id()
            );
        }


        if (order.amount() == null

                || order.refunded()

                || !"SUCCEEDED".equals(

                        order.paymentStatus()
                )

                || "CANCELLED".equals(

                        order.status()
                )) {

            return new CashbackResponse(

                    orderId,

                    "NOT_ELIGIBLE",

                    new BigDecimal("0.00"),

                    null
            );
        }


        BigDecimal estimatedCashback =

                calculateCashback(order.amount());


        if (estimatedCashback.signum() <= 0) {

            return new CashbackResponse(

                    orderId,

                    "NOT_ELIGIBLE",

                    estimatedCashback,

                    null
            );
        }


        String status =

                "DELIVERED".equals(order.status())

                        ? "PENDING"

                        : "AWAITING_DELIVERY";


        return new CashbackResponse(

                orderId,

                status,

                estimatedCashback,

                null
        );
    }


    // =====================================================
    // INTERNAL RECORDS
    // =====================================================

    private record CashbackCandidate(

            UUID orderId,

            UUID customerId,

            BigDecimal amount

    ) {
    }


    private record CashbackOrder(

            String status,

            String paymentStatus,

            BigDecimal amount,

            boolean refunded

    ) {
    }


    public record CashbackResponse(

            UUID orderId,

            String status,

            BigDecimal amount,

            UUID transactionId

    ) {
    }
}