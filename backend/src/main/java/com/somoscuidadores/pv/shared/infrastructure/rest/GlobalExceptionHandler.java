package com.somoscuidadores.pv.shared.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.exception.AuthenticationFailedException;
import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;
import com.somoscuidadores.pv.shared.domain.exception.ConflictException;
import com.somoscuidadores.pv.shared.domain.exception.DomainException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Traduce los errores a {@code application/problem+json} (RFC 9457) con un {@code type} estable
 * ({@code urn:pv:problem:<código>}) que el cliente puede usar para decidir qué mostrar.
 * Nunca incluye trazas ni mensajes internos.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    public static final String TYPE_PREFIX = "urn:pv:problem:";

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleDomain(DomainException ex) {
        HttpStatus status = switch (ex) {
            case NotFoundException e -> HttpStatus.NOT_FOUND;
            case ConflictException e -> HttpStatus.CONFLICT;
            case BusinessRuleException e -> HttpStatus.UNPROCESSABLE_CONTENT;
            case InvalidInputException e -> HttpStatus.BAD_REQUEST;
            case AuthenticationFailedException e -> HttpStatus.UNAUTHORIZED;
            default -> HttpStatus.BAD_REQUEST;
        };
        ProblemDetail p = problem(status, ex.code(), ex.getMessage());
        ex.details().forEach(p::setProperty);
        return p;
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleOptimisticLock(OptimisticLockingFailureException ex) {
        return problem(HttpStatus.CONFLICT, "modificacion-concurrente",
            "Otra persona ha modificado estos datos. Vuelve a cargarlos e inténtalo de nuevo.");
    }

    /** Última defensa: restricciones de la base de datos (p. ej. correo duplicado en altas simultáneas). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {
        return problem(HttpStatus.CONFLICT, "conflicto-datos",
            "Los datos entran en conflicto con otros ya guardados (por ejemplo, un valor duplicado).");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "validacion", "Revisa los datos marcados.");
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
            .map(f -> Map.of("field", f.getField(),
                             "message", f.getDefaultMessage() == null ? "No válido" : f.getDefaultMessage()))
            .toList();
        body.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(body);
    }

    public static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setType(URI.create(TYPE_PREFIX + code));
        return p;
    }
}
