package com.binitech.pdv.adapters.inbound.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.binitech.pdv.adapters.inbound.web.mapper.WebMapperImpl;
import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.domain.ProductSalesSummary;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.ProductUnit;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class SaleControllerProductsSummaryTest {

  private static final String URL = "/api/sales/products-summary";

  @Mock private SaleUseCasePort saleUseCase;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    UsernamePasswordAuthenticationToken principal =
        new UsernamePasswordAuthenticationToken("user1", "loja", List.of());
    principal.setDetails("tenant1");
    SecurityContextHolder.getContext().setAuthentication(principal);
    mockMvc =
        MockMvcBuilders.standaloneSetup(
                new SaleController(
                    saleUseCase, new WebMapperImpl(), new AuthenticatedUserProvider()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void returnsOneRowPerProductForTheUserStore() throws Exception {
    when(saleUseCase.summarizeProductSales(
            LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 7), "tenant1"))
        .thenReturn(
            List.of(
                new ProductSalesSummary(
                    "p01", "Coca-Cola 2L", Quantity.of(41), ProductUnit.UN, 512.50, 12.50)));

    mockMvc
        .perform(get(URL).param("startDate", "2026-11-01").param("endDate", "2026-11-07"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].productId").value("p01"))
        .andExpect(jsonPath("$[0].productDescription").value("Coca-Cola 2L"))
        .andExpect(jsonPath("$[0].quantity").value(41))
        .andExpect(jsonPath("$[0].totalAmount").value(512.50))
        .andExpect(jsonPath("$[0].averagePrice").value(12.50));
  }

  @Test
  void invalidPeriodReturns400WithMessage() throws Exception {
    when(saleUseCase.summarizeProductSales(any(), any(), any()))
        .thenThrow(new BusinessException("O período pode ter no máximo 31 dias."));

    mockMvc
        .perform(get(URL).param("startDate", "2026-01-01").param("endDate", "2026-02-01"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("O período pode ter no máximo 31 dias."));
  }

  @Test
  void missingDateReturns400() throws Exception {
    mockMvc
        .perform(get(URL).param("startDate", "2026-11-01"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

    verifyNoInteractions(saleUseCase);
  }

  @Test
  void malformedDateReturns400() throws Exception {
    mockMvc
        .perform(get(URL).param("startDate", "01/11/2026").param("endDate", "2026-11-07"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

    verifyNoInteractions(saleUseCase);
  }
}
