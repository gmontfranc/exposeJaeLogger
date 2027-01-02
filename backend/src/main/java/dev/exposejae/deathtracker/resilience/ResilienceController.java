package dev.exposejae.deathtracker.resilience;

import java.time.DateTimeException;
import java.time.ZoneId;

import dev.exposejae.deathtracker.reports.FetchContext;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ResilienceController {

    private final ResilienceService service;

    public ResilienceController(ResilienceService service) {
        this.service = service;
    }

    /**
     * @param timeZone IANA time zone of the user (e.g. "Europe/Paris"), used to count "days played"
     */
    @GetMapping("/characters/{region}/{realm}/{name}/resilience")
    public ResilienceResponse resilience(
            @PathVariable @Pattern(regexp = "(?i)us|eu|kr|tw|cn", message = "must be one of us, eu, kr, tw, cn") String region,
            @PathVariable @NotBlank String realm,
            @PathVariable @NotBlank String name,
            @RequestParam(defaultValue = "UTC") String timeZone,
            @RequestParam(defaultValue = "false") boolean storedOnly) {
        return service.resilience(name, realm, region, parseZone(timeZone),
                storedOnly ? FetchContext.storedOnly() : FetchContext.live());
    }

    private static ZoneId parseZone(String timeZone) {
        try {
            return ZoneId.of(timeZone);
        } catch (DateTimeException e) {
            // ResponseStatusException is rendered as a 400 ProblemDetail by ApiExceptionHandler's base class.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown time zone: " + timeZone);
        }
    }
}
