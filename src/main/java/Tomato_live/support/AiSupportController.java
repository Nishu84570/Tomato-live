package Tomato_live.support;

import Tomato_live.support.dto.SupportAskRequest;
import Tomato_live.support.dto.SupportAskResponse;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.security.core.annotation
        .AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;


@RestController
public class AiSupportController {

    private final AiSupportService aiSupportService;

    private final SupportToolRegistry toolRegistry;


    public AiSupportController(

            AiSupportService aiSupportService,

            SupportToolRegistry toolRegistry

    ) {

        this.aiSupportService = aiSupportService;

        this.toolRegistry = toolRegistry;
    }


    // =====================================================
    // MANDATORY AI SUPPORT ENDPOINT
    // =====================================================

    @PostMapping("/api/support/ask")
    @PreAuthorize("hasRole('CUSTOMER')")
    public SupportAskResponse ask(

            @Valid
            @RequestBody SupportAskRequest request,

            @AuthenticationPrincipal Jwt jwt

    ) {

        return aiSupportService.ask(

                request,

                jwt
        );
    }


    // =====================================================
    // OPERATIONS DELAY CLASSIFICATION
    // =====================================================

    @GetMapping("/api/ops/orders/{orderId}/delay")
    @PreAuthorize("hasRole('ADMIN')")
    public SupportToolRegistry.ToolResult classifyDelay(

            @PathVariable UUID orderId,

            @AuthenticationPrincipal Jwt jwt

    ) {

        return toolRegistry.execute(

                SupportToolRegistry.CLASSIFY_ORDER_DELAY,

                orderId,

                jwt
        );
    }
}