package Tomato_live.wallet;

import Tomato_live.wallet.dto.WalletPaymentRequest;
import Tomato_live.wallet.dto.WalletPaymentResponse;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation
        .AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;


@RestController
@RequestMapping("/api/payments/wallet")
public class WalletPaymentController {

    private final WalletPaymentService walletPaymentService;


    public WalletPaymentController(

            WalletPaymentService walletPaymentService

    ) {

        this.walletPaymentService = walletPaymentService;
    }


    // =====================================================
    // PAY USING TOMATO COINS
    // =====================================================

    @PostMapping
    public WalletPaymentResponse pay(

            @Valid
            @RequestBody WalletPaymentRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        return walletPaymentService.pay(

                request.orderId(),

                jwt
        );
    }


    // =====================================================
    // GET PAYMENT RECEIPT
    // =====================================================

    @GetMapping("/{orderId}")
    public WalletPaymentResponse getPayment(

            @PathVariable UUID orderId,

            @AuthenticationPrincipal Jwt jwt

    ) {

        return walletPaymentService.getPayment(

                orderId,

                jwt
        );
    }
}