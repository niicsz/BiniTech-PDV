package com.binitech.pdv.adapters.inbound.web;

import static org.junit.jupiter.api.Assertions.*;

import com.binitech.pdv.adapters.inbound.web.generated.model.ErrorDTO;
import com.binitech.pdv.domain.exception.AuthenticationUnavailableException;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.domain.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

  private GlobalExceptionHandler handler;

  @BeforeEach
  void setUp() {
    handler = new GlobalExceptionHandler();
  }

  @Test
  @DisplayName("ResourceNotFoundException deve retornar 404")
  void handleNotFound_shouldReturn404() {
    ResourceNotFoundException ex = new ResourceNotFoundException("Produto", "id", "123");

    ResponseEntity<ErrorDTO> response = handler.handleNotFound(ex);

    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    assertEquals("NOT_FOUND", response.getBody().getCode());
    assertNotNull(response.getBody().getMessage());
    assertNotNull(response.getBody().getTimestamp());
  }

  @Test
  @DisplayName("Rota inexistente deve retornar 404 sem expor o caminho")
  void handleNoResource_shouldReturn404() {
    NoResourceFoundException ex =
        new NoResourceFoundException(HttpMethod.GET, "/nao-existe", "nao-existe");

    ResponseEntity<ErrorDTO> response = handler.handleNoResource(ex);

    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    assertEquals("NOT_FOUND", response.getBody().getCode());
    assertFalse(response.getBody().getMessage().contains("nao-existe"));
  }

  @Test
  @DisplayName("Método não suportado deve retornar 405 com o cabeçalho Allow")
  void handleMethodNotSupported_shouldReturn405() {
    HttpRequestMethodNotSupportedException ex =
        new HttpRequestMethodNotSupportedException("DELETE", List.of("GET", "POST"));

    ResponseEntity<ErrorDTO> response = handler.handleMethodNotSupported(ex);

    assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
    assertEquals("METHOD_NOT_ALLOWED", response.getBody().getCode());
    assertEquals(Set.of(HttpMethod.GET, HttpMethod.POST), response.getHeaders().getAllow());
  }

  @Test
  @DisplayName("BusinessException deve retornar 400")
  void handleBusiness_shouldReturn400() {
    BusinessException ex = new BusinessException("Erro de negócio");

    ResponseEntity<ErrorDTO> response = handler.handleBusiness(ex);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals("BUSINESS_ERROR", response.getBody().getCode());
    assertEquals("Erro de negócio", response.getBody().getMessage());
  }

  @Test
  @DisplayName("IllegalArgumentException deve retornar 400")
  void handleIllegalArgument_shouldReturn400() {
    IllegalArgumentException ex = new IllegalArgumentException("Argumento inválido");

    ResponseEntity<ErrorDTO> response = handler.handleIllegalArgument(ex);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals("BAD_REQUEST", response.getBody().getCode());
    assertEquals("Argumento inválido", response.getBody().getMessage());
  }

  @Test
  @DisplayName("AccessDeniedException deve retornar 403")
  void handleAccessDenied_shouldReturn403() {
    AccessDeniedException ex = new AccessDeniedException("Acesso negado");

    ResponseEntity<ErrorDTO> response = handler.handleAccessDenied(ex);

    assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    assertEquals("FORBIDDEN", response.getBody().getCode());
    assertTrue(response.getBody().getMessage().contains("permissão"));
  }

  @Test
  @DisplayName("PermissionDeniedException do domínio deve retornar 403")
  void handlePermissionDenied_shouldReturn403() {
    ResponseEntity<ErrorDTO> response =
        handler.handleAccessDenied(new PermissionDeniedException("Sem permissão"));

    assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
    assertEquals("FORBIDDEN", response.getBody().getCode());
    assertTrue(response.getBody().getMessage().contains("permissão"));
  }

  @Test
  @DisplayName("Exception genérica deve retornar 500")
  void handleGeneric_shouldReturn500() {
    Exception ex = new Exception("Erro genérico");

    ResponseEntity<ErrorDTO> response = handler.handleGeneric(ex);

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    assertEquals("INTERNAL_ERROR", response.getBody().getCode());
    assertTrue(response.getBody().getMessage().contains("Erro interno"));
  }

  @Test
  void authenticationUnavailable_shouldReturn503() {
    var response =
        handler.handleAuthenticationUnavailable(new AuthenticationUnavailableException());
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    assertEquals("AUTH_UNAVAILABLE", response.getBody().getCode());
  }

  @Test
  @DisplayName("Parâmetro obrigatório ausente deve retornar 400 com o nome do parâmetro")
  void handleMissingParameter_shouldReturn400() {
    MissingServletRequestParameterException ex =
        new MissingServletRequestParameterException("startDate", "LocalDate");

    ResponseEntity<ErrorDTO> response = handler.handleMissingParameter(ex);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals("BAD_REQUEST", response.getBody().getCode());
    assertTrue(response.getBody().getMessage().contains("startDate"));
  }

  @Test
  @DisplayName("Data em formato inválido deve retornar 400 com o formato esperado")
  void handleTypeMismatch_withDate_shouldReturn400WithFormat() throws Exception {
    MethodParameter parameter =
        new MethodParameter(
            SaleController.class.getMethod(
                "listProductSalesSummary", LocalDate.class, LocalDate.class),
            0);
    MethodArgumentTypeMismatchException ex =
        new MethodArgumentTypeMismatchException(
            "01/11/2026", LocalDate.class, "startDate", parameter, null);

    ResponseEntity<ErrorDTO> response = handler.handleTypeMismatch(ex);

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertTrue(response.getBody().getMessage().contains("startDate"));
    assertTrue(response.getBody().getMessage().contains("aaaa-mm-dd"));
  }
}
