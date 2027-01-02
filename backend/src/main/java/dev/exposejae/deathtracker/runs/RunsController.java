package dev.exposejae.deathtracker.runs;

import dev.exposejae.deathtracker.reports.FetchContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Constraint annotations directly on parameters trigger Spring MVC's built-in method validation (6.1+):
 * invalid input becomes a 400 ProblemDetail without any extra code.
 * <p>
 * {@code storedOnly=true} answers instantly from the database without calling Warcraft Logs; the UI shows that
 * first and then asks again without it ("stale-while-revalidate").
 */
@RestController
@RequestMapping("/api")
public class RunsController {

    private final DeathTrackerService service;

    public RunsController(DeathTrackerService service) {
        this.service = service;
    }

    @GetMapping("/characters/{region}/{realm}/{name}/runs")
    public RunsResponse runs(
            @PathVariable @Pattern(regexp = "(?i)us|eu|kr|tw|cn", message = "must be one of us, eu, kr, tw, cn") String region,
            @PathVariable @NotBlank String realm,
            @PathVariable @NotBlank String name,
            @RequestParam(defaultValue = "10") @Min(2) @Max(40) int minKeyLevel,
            @RequestParam(defaultValue = "10") @Min(1) @Max(25) int limit,
            @RequestParam(defaultValue = "false") boolean storedOnly) {
        return service.findRuns(name, realm, region, minKeyLevel, limit,
                storedOnly ? FetchContext.storedOnly() : FetchContext.live());
    }
}
