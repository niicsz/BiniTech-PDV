package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.model.ErrorDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.TwoFactorErrorDTO;
import com.binitech.pdv.domain.exception.AuthenticationUnavailableException;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import com.binitech.pdv.domain.exception.SessionRejectedException;
import com.binitech.pdv.domain.exception.TooManyRequestsException;
import com.binitech.pdv.domain.exception.TwoFactorException;
import com.binitech.pdv.utils.LogSanitizer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private static final String BAD_REQUEST_CODE = "BAD_REQUEST";
  private static final Set<String> SENSITIVE_FIELDS =
      Set.of(
          "password",
          "currentpassword",
          "newpassword",
          "confirmpassword",
          "token",
          "refreshtoken",
          "code",
          "secret",
          "accesstoken",
          "webhooksecret");

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ErrorDTO> handleValidation(MethodArgumentNotValidException ex) {
    String message =
        ex.getBindingResult().getFieldErrors().stream()
            .map(
                fe -> {
                  String field = fe.getField();
                  Object rejected = fe.getRejectedValue();
                  String fieldLabel = getFieldLabel(field);
                  if (rejected == null || rejected.toString().isBlank()) {
                    return fieldLabel + " é obrigatório(a).";
                  }
                  if (SENSITIVE_FIELDS.contains(field.toLowerCase(Locale.ROOT))) {
                    return fieldLabel + ": valor inválido.";
                  }
                  return fieldLabel
                      + ": valor inválido ("
                      + LogSanitizer.neutralize(rejected.toString())
                      + ").";
                })
            .collect(Collectors.joining(" "));
    if (message.isBlank()) {
      message = "Dados inválidos. Verifique os campos e tente novamente.";
    }
    log.warn("Erro de validação: {}", message);
    ErrorDTO error = new ErrorDTO();
    error.setCode("VALIDATION_ERROR");
    error.setMessage(message);
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ErrorDTO> handleMalformedJson(HttpMessageNotReadableException ex) {
    log.warn("Corpo JSON inválido: {}", ex.getMostSpecificCause().getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode("MALFORMED_JSON");
    error.setMessage("JSON inválido. Verifique a sintaxe dos dados enviados.");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ErrorDTO> handleMissingParameter(
      MissingServletRequestParameterException ex) {
    if (log.isWarnEnabled()) {
      log.warn("Parâmetro obrigatório ausente: {}", LogSanitizer.neutralize(ex.getParameterName()));
    }
    ErrorDTO error = new ErrorDTO();
    error.setCode(BAD_REQUEST_CODE);
    error.setMessage("Parâmetro obrigatório ausente: " + ex.getParameterName() + ".");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ErrorDTO> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
    if (log.isWarnEnabled()) {
      log.warn("Parâmetro com formato inválido: {}", LogSanitizer.neutralize(ex.getName()));
    }
    ErrorDTO error = new ErrorDTO();
    error.setCode(BAD_REQUEST_CODE);
    String hint = ex.getRequiredType() == LocalDate.class ? " Use o formato aaaa-mm-dd." : "";
    error.setMessage("Valor inválido para " + ex.getName() + "." + hint);
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
  }

  @ExceptionHandler(ResourceNotFoundException.class)
  public ResponseEntity<ErrorDTO> handleNotFound(ResourceNotFoundException ex) {
    log.warn("Recurso não encontrado: {}", ex.getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode("NOT_FOUND");
    error.setMessage(ex.getMessage());
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
  }

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ErrorDTO> handleBusiness(BusinessException ex) {
    log.warn("Erro de negócio: {}", ex.getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode("BUSINESS_ERROR");
    error.setMessage(ex.getMessage());
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
  }

  @ExceptionHandler(TooManyRequestsException.class)
  public ResponseEntity<ErrorDTO> handleTooManyRequests(TooManyRequestsException ex) {
    log.warn("Requisição recusada por excesso de concorrência: {}", ex.getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode("TOO_MANY_REQUESTS");
    error.setMessage(ex.getMessage());
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header("Retry-After", "5")
        .body(error);
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ResponseEntity<ErrorDTO> handleUploadSize(MaxUploadSizeExceededException ex) {
    log.warn("Arquivo enviado passou do limite: {}", ex.getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode("PAYLOAD_TOO_LARGE");
    error.setMessage("O arquivo passa do tamanho máximo permitido. Envie um arquivo menor.");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(error);
  }

  @ExceptionHandler(SessionRejectedException.class)
  public ResponseEntity<ErrorDTO> handleSessionRejected(SessionRejectedException ex) {
    ErrorDTO error = new ErrorDTO();
    error.setCode("SESSION_REJECTED");
    error.setMessage(ex.getMessage());
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
  }

  @ExceptionHandler(TwoFactorException.class)
  public ResponseEntity<TwoFactorErrorDTO> handleTwoFactor(TwoFactorException ex) {
    log.warn("Erro de verificação em duas etapas: {}", ex.code());
    TwoFactorErrorDTO error = new TwoFactorErrorDTO();
    error.setCode(ex.code());
    error.setMessage(ex.getMessage());
    error.setRemainingAttempts(ex.remainingAttempts());
    if (ex.lockedUntil() != null) {
      error.setLockedUntil(ex.lockedUntil().atOffset(ZoneOffset.UTC));
    }
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(ex.status()).body(error);
  }

  @ExceptionHandler(AuthenticationUnavailableException.class)
  public ResponseEntity<ErrorDTO> handleAuthenticationUnavailable(
      AuthenticationUnavailableException ex) {
    ErrorDTO error = new ErrorDTO();
    error.setCode("AUTH_UNAVAILABLE");
    error.setMessage(ex.getMessage());
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ErrorDTO> handleIllegalArgument(IllegalArgumentException ex) {
    log.warn("Argumento inválido: {}", ex.getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode(BAD_REQUEST_CODE);
    error.setMessage(ex.getMessage());
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
  }

  @ExceptionHandler({AccessDeniedException.class, PermissionDeniedException.class})
  public ResponseEntity<ErrorDTO> handleAccessDenied(RuntimeException ex) {
    log.warn("Acesso negado: {}", ex.getMessage());
    ErrorDTO error = new ErrorDTO();
    error.setCode("FORBIDDEN");
    error.setMessage("Acesso negado. Você não tem permissão para esta operação.");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
  }

  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<ErrorDTO> handleNoResource(NoResourceFoundException ex) {
    log.debug("Rota inexistente: {}", LogSanitizer.neutralize(ex.getResourcePath()));
    ErrorDTO error = new ErrorDTO();
    error.setCode("NOT_FOUND");
    error.setMessage("Recurso não encontrado.");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<ErrorDTO> handleMethodNotSupported(
      HttpRequestMethodNotSupportedException ex) {
    ErrorDTO error = new ErrorDTO();
    error.setCode("METHOD_NOT_ALLOWED");
    error.setMessage("Método não permitido para este recurso.");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    Set<HttpMethod> allowed = ex.getSupportedHttpMethods();
    return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
        .allow(allowed == null ? new HttpMethod[0] : allowed.toArray(HttpMethod[]::new))
        .body(error);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorDTO> handleGeneric(Exception ex) {
    log.error("Erro interno inesperado: {}", ex.getMessage(), ex);
    ErrorDTO error = new ErrorDTO();
    error.setCode("INTERNAL_ERROR");
    error.setMessage("Erro interno do servidor. Tente novamente mais tarde.");
    error.setTimestamp(OffsetDateTime.now(ZoneOffset.UTC));
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
  }

  private String getFieldLabel(String field) {
    return switch (field) {
      case "barcode" -> "Código de barras";
      case "description" -> "Descrição";
      case "price" -> "Preço de venda";
      case "costPrice" -> "Preço de custo";
      case "stockQuantity" -> "Estoque";
      case "category" -> "Categoria";
      case "username" -> "Nome de usuário";
      case "password" -> "Senha";
      default -> field;
    };
  }
}
