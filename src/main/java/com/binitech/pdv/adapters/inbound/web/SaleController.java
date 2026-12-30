package com.binitech.pdv.adapters.inbound.web;

import com.binitech.pdv.adapters.inbound.web.generated.api.SalesApi;
import com.binitech.pdv.adapters.inbound.web.generated.model.CancelSaleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CreateSaleDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.CreateSaleReturnDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.ProductSalesSummaryDTO;
import com.binitech.pdv.adapters.inbound.web.generated.model.SaleDTO;
import com.binitech.pdv.adapters.inbound.web.mapper.WebMapper;
import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.domain.ProductSalesSummary;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.utils.LogSanitizer;
import com.binitech.pdv.utils.enums.RefundMethod;
import com.binitech.pdv.utils.enums.Role;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SaleController implements SalesApi {

  private static final Logger log = LoggerFactory.getLogger(SaleController.class);

  private final SaleUseCasePort saleUseCase;
  private final WebMapper webMapper;
  private final AuthenticatedUserProvider userProvider;

  public SaleController(
      SaleUseCasePort saleUseCase, WebMapper webMapper, AuthenticatedUserProvider userProvider) {
    this.saleUseCase = saleUseCase;
    this.webMapper = webMapper;
    this.userProvider = userProvider;
  }

  @Override
  public ResponseEntity<SaleDTO> createSale(CreateSaleDTO createSaleDTO) {
    int itemCount = createSaleDTO.getItems() != null ? createSaleDTO.getItems().size() : 0;
    log.debug("Criando venda com {} item(ns)", itemCount);
    Sale sale = webMapper.toDomain(createSaleDTO);
    Sale created =
        saleUseCase.createSale(
            sale, userProvider.getUserId(), userProvider.getTenantId(), userProvider.getUserRole());
    log.debug(
        "Venda criada com sucesso: id={} total={}",
        LogSanitizer.maskId(created.getId()),
        created.getTotalAmount());
    return ResponseEntity.status(HttpStatus.CREATED).body(toDto(created));
  }

  @Override
  public ResponseEntity<List<SaleDTO>> listSales(
      LocalDate date, LocalDate startDate, LocalDate endDate, Integer page, Integer size) {
    String tenantId = userProvider.getTenantId();
    List<Sale> sales;

    if (date != null) {
      log.debug("Listando vendas por dia: date={}", date);
      sales = saleUseCase.listSalesByDay(date, tenantId);
    } else if (startDate != null && endDate != null) {
      log.debug("Listando vendas por período: startDate={} endDate={}", startDate, endDate);
      sales = saleUseCase.listSalesByPeriod(startDate, endDate, tenantId);
    } else {
      log.debug("Listando todas as vendas");
      sales = saleUseCase.listAll(tenantId, page, size);
    }

    log.debug("Retornando {} venda(s)", sales.size());
    return ResponseEntity.ok(toDtos(sales));
  }

  @Override
  public ResponseEntity<List<ProductSalesSummaryDTO>> listProductSalesSummary(
      LocalDate startDate, LocalDate endDate) {
    log.debug("Resumindo saída por produto: startDate={} endDate={}", startDate, endDate);
    List<ProductSalesSummary> summary =
        saleUseCase.summarizeProductSales(startDate, endDate, userProvider.getTenantId());
    log.debug("Retornando {} produto(s) no resumo", summary.size());
    return ResponseEntity.ok(webMapper.toProductSalesSummaryDtoList(summary));
  }

  @Override
  public ResponseEntity<SaleDTO> getSaleById(String id) {
    log.debug("Buscando venda por id={}", LogSanitizer.maskId(id));
    Sale sale = saleUseCase.findById(id, userProvider.getTenantId());
    log.debug(
        "Venda encontrada: id={} total={}",
        LogSanitizer.maskId(sale.getId()),
        sale.getTotalAmount());
    return ResponseEntity.ok(toDto(sale));
  }

  @Override
  public ResponseEntity<List<SaleDTO>> listDebtors() {
    log.debug("Listando devedores");
    List<Sale> debtors = saleUseCase.listDebtors(userProvider.getTenantId());
    if (log.isInfoEnabled()) {
      log.info("Retornando {} venda(s) em débito", debtors.size());
    }
    return ResponseEntity.ok(toDtos(debtors));
  }

  @Override
  public ResponseEntity<SaleDTO> registerSaleReturn(String id, CreateSaleReturnDTO dto) {
    if (log.isInfoEnabled()) {
      log.info("Registrando devolução: venda={}", LogSanitizer.maskId(id));
    }
    Sale updated =
        saleUseCase.registerReturn(
            id,
            webMapper.toDomain(dto),
            userProvider.getUserId(),
            userProvider.getTenantId(),
            userProvider.getUserRole());
    return ResponseEntity.status(HttpStatus.CREATED).body(toDto(updated));
  }

  @Override
  public ResponseEntity<SaleDTO> getLastSale() {
    return saleUseCase
        .findLastSale(userProvider.getUserId(), userProvider.getTenantId())
        .map(sale -> ResponseEntity.ok(toDto(sale)))
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @Override
  public ResponseEntity<SaleDTO> cancelLastSale(String id, CancelSaleDTO dto) {
    if (log.isInfoEnabled()) {
      log.info("Cancelando a última venda do caixa: venda={}", LogSanitizer.maskId(id));
    }
    Sale cancelled =
        saleUseCase.cancelLastSale(
            id,
            new SaleUseCasePort.SaleCancellation(
                RefundMethod.valueOf(dto.getRefundMethod().getValue()),
                dto.getApprovalId(),
                dto.getCustomerId()),
            userProvider.getUserId(),
            userProvider.getTenantId(),
            userProvider.getUserRole());
    return ResponseEntity.ok(toDto(cancelled));
  }

  @Override
  public ResponseEntity<SaleDTO> reviewSale(String id) {
    return ResponseEntity.ok(
        toDto(
            saleUseCase.reviewSale(
                id,
                userProvider.getTenantId(),
                userProvider.getUsername(),
                userProvider.getUserRole())));
  }

  @Override
  public ResponseEntity<SaleDTO> markSaleAsPaid(String id) {
    if (log.isInfoEnabled()) {
      log.info("Marcando venda como paga: id={}", LogSanitizer.maskId(id));
    }
    Sale updated =
        saleUseCase.markAsPaid(
            id, userProvider.getUserId(), userProvider.getTenantId(), userProvider.getUserRole());
    if (log.isInfoEnabled()) {
      log.info("Venda marcada como paga com sucesso: id={}", LogSanitizer.maskId(updated.getId()));
    }
    return ResponseEntity.ok(toDto(updated));
  }

  private SaleDTO toDto(Sale sale) {
    return SaleCosts.visibleTo(userProvider.getUserRole(), webMapper.toDto(sale));
  }

  private List<SaleDTO> toDtos(List<Sale> sales) {
    Role role = userProvider.getUserRole();
    return webMapper.toSaleDtoList(sales).stream()
        .map(sale -> SaleCosts.visibleTo(role, sale))
        .toList();
  }
}
