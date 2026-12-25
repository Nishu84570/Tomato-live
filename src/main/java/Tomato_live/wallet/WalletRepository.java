package Tomato_live.wallet;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;


@Repository
public class WalletRepository {

    private final JdbcTemplate jdbc;


    public WalletRepository(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }


    // =====================================================
    // CREATE WALLET IF NOT EXISTS
    // =====================================================

    public void createWalletIfAbsent(UUID customerId) {

        jdbc.update(

                """
                INSERT INTO wallets (

                    customer_id,

                    balance
                )

                SELECT id, 0

                FROM users

                WHERE id = ?

                  AND role = 'CUSTOMER'

                  AND enabled = TRUE

                ON CONFLICT (customer_id)

                DO NOTHING
                """,

                customerId
        );
    }


    // =====================================================
    // LOCK CUSTOMER WALLET
    // =====================================================

    public Optional<BigDecimal> findBalanceForUpdate(

            UUID customerId

    ) {

        String sql = """
                SELECT w.balance

                FROM wallets w

                JOIN users u

                    ON u.id = w.customer_id

                WHERE w.customer_id = ?

                  AND u.role = 'CUSTOMER'

                  AND u.enabled = TRUE

                FOR UPDATE OF w
                """;


        return jdbc.query(

                sql,

                (rs, rowNum) ->

                        rs.getBigDecimal("balance"),

                customerId

        ).stream().findFirst();
    }


    // =====================================================
    // CHECK EXISTING TRANSACTION
    // =====================================================

    public Optional<WalletTransaction> findTransaction(

            UUID customerId,

            WalletTransactionReason reason,

            String referenceKey

    ) {

        String sql = """
                SELECT *

                FROM wallet_transactions

                WHERE customer_id = ?

                  AND reason = ?

                  AND reference_key = ?
                """;


        return jdbc.query(

                sql,

                TRANSACTION_MAPPER,

                customerId,

                reason.name(),

                referenceKey

        ).stream().findFirst();
    }


    // =====================================================
    // UPDATE WALLET BALANCE
    // =====================================================

    public void updateBalance(

            UUID customerId,

            BigDecimal balance

    ) {

        int updated = jdbc.update(

                """
                UPDATE wallets

                SET balance = ?,

                    updated_at = clock_timestamp()

                WHERE customer_id = ?
                """,

                balance,

                customerId
        );


        if (updated != 1) {

            throw new IllegalStateException(

                    "Wallet balance update failed"
            );
        }
    }


    // =====================================================
    // STORE TRANSACTION
    // =====================================================

    public WalletTransaction insertTransaction(

            UUID customerId,

            WalletTransactionReason reason,

            BigDecimal amount,

            BigDecimal balanceAfter,

            String referenceKey

    ) {

        String sql = """
                INSERT INTO wallet_transactions (

                    customer_id,

                    transaction_type,

                    reason,

                    amount,

                    balance_after,

                    reference_key
                )

                VALUES (?, ?, ?, ?, ?, ?)

                RETURNING *
                """;


        return jdbc.queryForObject(

                sql,

                TRANSACTION_MAPPER,

                customerId,

                reason.getTransactionType().name(),

                reason.name(),

                amount,

                balanceAfter,

                referenceKey
        );
    }


    // =====================================================
    // GET TRANSACTION HISTORY
    // =====================================================

    public List<WalletTransaction> findTransactions(

            UUID customerId,

            int limit,

            long offset

    ) {

        String sql = """
                SELECT *

                FROM wallet_transactions

                WHERE customer_id = ?

                ORDER BY created_at DESC, id DESC

                LIMIT ?

                OFFSET ?
                """;


        return jdbc.query(

                sql,

                TRANSACTION_MAPPER,

                customerId,

                limit,

                offset
        );
    }


    // =====================================================
    // JDBC ROW MAPPER
    // =====================================================

    private static final RowMapper<WalletTransaction>
            TRANSACTION_MAPPER = (rs, rowNum) ->

            new WalletTransaction(

                    rs.getObject("id", UUID.class),

                    rs.getObject(
                            "customer_id",
                            UUID.class
                    ),

                    WalletTransactionType.valueOf(

                            rs.getString("transaction_type")
                    ),

                    WalletTransactionReason.valueOf(

                            rs.getString("reason")
                    ),

                    rs.getBigDecimal("amount"),

                    rs.getBigDecimal("balance_after"),

                    rs.getString("reference_key"),

                    rs.getObject(

                            "created_at",

                            OffsetDateTime.class

                    ).toInstant()
            );


    // =====================================================
    // WALLET TRANSACTION RECORD
    // =====================================================

    public record WalletTransaction(

            UUID id,

            UUID customerId,

            WalletTransactionType transactionType,

            WalletTransactionReason reason,

            BigDecimal amount,

            BigDecimal balanceAfter,

            String referenceKey,

            Instant createdAt

    ) {
    }
}