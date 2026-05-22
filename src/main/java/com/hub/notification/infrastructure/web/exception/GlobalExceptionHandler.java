package com.hub.notification.infrastructure.web.exception;

import com.hub.notification.domain.exception.InvalidNotificationException;
import com.hub.notification.domain.exception.NotificationNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import jakarta.validation.ConstraintViolationException;
import org.springframework.security.access.AccessDeniedException;
import com.hub.notification.domain.exception.InvalidRecipientFormatException;

import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Captura errores de validación de Jakarta (Nivel 1: Sintácticos)
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
        List<FieldError> fieldErrors = ex.getBindingResult().getFieldErrors();
        String detail = fieldErrors.stream()
                .map(error -> String.format("'%s': %s", error.getField(), error.getDefaultMessage()))
                .collect(Collectors.joining("; "));

        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Sintaxis inválida en el payload enviado."
        );
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle("Validación fallida (Nivel 1)");
        problemDetail.setProperty("invalid_fields", detail);
        return problemDetail;
    }

    /**
     * Captura errores semánticos/negocio de Dominio (Nivel 2)
     */
    @ExceptionHandler(InvalidNotificationException.class)
    public ProblemDetail handleDomainValidationException(InvalidNotificationException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                ex.getMessage()
        );
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle("Violación de reglas de negocio (Nivel 2)");
        return problemDetail;
    }

    /**
     * Captura errores de recurso no encontrado
     */
    @ExceptionHandler(NotificationNotFoundException.class)
    public ProblemDetail handleNotFoundException(NotificationNotFoundException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle("Recurso no encontrado");
        return problemDetail;
    }

    /**
     * Captura errores de parseo de JSON o enums incorrectos
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleNotReadableException(HttpMessageNotReadableException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "El cuerpo de la solicitud no pudo ser leído o contiene valores incorrectos para los tipos de datos requeridos."
        );
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle("Mensaje HTTP no legible");
        problemDetail.setProperty("error_log", ex.getMostSpecificCause().getMessage());
        return problemDetail;
    }

    /**
     * Captura errores de validación de paths y request params (Nivel 1)
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex) {
        List<String> violations = ex.getConstraintViolations().stream()
            .map(v -> "'" + v.getPropertyPath() + "': " + v.getMessage())
            .toList();

        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST,
            "Parámetros de la petición inválidos."
        );
        pd.setType(URI.create("about:blank"));
        pd.setTitle("Violación de restricción de validación");
        pd.setProperty("violations", violations);
        return pd;
    }

    /**
     * Captura errores de formato de destinatario asignándoles un código semántico 422 (NFR-07)
     */
    @ExceptionHandler(InvalidRecipientFormatException.class)
    public ProblemDetail handleInvalidRecipient(InvalidRecipientFormatException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
            HttpStatus.UNPROCESSABLE_ENTITY,
            ex.getMessage()
        );
        pd.setType(URI.create("about:blank"));
        pd.setTitle("Formato de destinatario inválido (Nivel 2)");
        return pd;
    }

    /**
     * Captura errores de seguridad (Access Denied / 403 Forbidden) (NFR-06)
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDeniedException(AccessDeniedException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                "No tiene permisos para acceder a este recurso."
        );
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle("Acceso denegado");
        return problemDetail;
    }

    /**
     * Captura cualquier otra excepción no controlada del sistema
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGenericException(Exception ex) {
        log.error("Excepción interna no controlada capturada en GlobalExceptionHandler: ", ex);

        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Ha ocurrido un error inesperado en el servidor. Por favor, intente de nuevo más tarde."
        );
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle("Error interno del servidor");
        return problemDetail;
    }
}
