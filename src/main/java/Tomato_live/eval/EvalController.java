package Tomato_live.eval;

import jakarta.validation.Valid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/eval")
@ConditionalOnProperty(
        prefix = "tomato.evaluation",
        name = "enabled",
        havingValue = "true"
)
public class EvalController {

    private final EvalService evalService;

    public EvalController(EvalService evalService) {
        this.evalService = evalService;
    }

    @PostMapping("/actors")
    public ResponseEntity<EvalService.ActorsResponse> createActors(
            @Valid
            @RequestBody EvalService.ActorsRequest request
    ) {

        return ResponseEntity.ok(
                evalService.createActors(request)
        );
    }
}