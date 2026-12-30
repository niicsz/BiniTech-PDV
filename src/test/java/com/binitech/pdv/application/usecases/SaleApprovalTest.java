package com.binitech.pdv.application.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.domain.Approval;
import com.binitech.pdv.domain.ApprovalSettings;
import com.binitech.pdv.domain.Payment;
import com.binitech.pdv.domain.Product;
import com.binitech.pdv.domain.Promotion;
import com.binitech.pdv.domain.Quantity;
import com.binitech.pdv.domain.Sale;
import com.binitech.pdv.domain.SaleItem;
import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.domain.exception.PermissionDeniedException;
import com.binitech.pdv.utils.enums.ApprovalAction;
import com.binitech.pdv.utils.enums.PaymentMethod;
import com.binitech.pdv.utils.enums.PromotionKind;
import com.binitech.pdv.utils.enums.Role;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SaleApprovalTest {

  private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

  private final SaleRepositoryPort sales = mock(SaleRepositoryPort.class);
  private final ProductRepositoryPort products = mock(ProductRepositoryPort.class);
  private final PromotionRepositoryPort promotions = mock(PromotionRepositoryPort.class);
  private final InMemoryApprovals approvals = new InMemoryApprovals();
  private final SaleUseCaseImpl useCase =
      new SaleUseCaseImpl(
          sales,
          products,
          ZONE,
          null,
          null,
          new SaleUseCaseImpl.Extras(
              null, promotions, new SaleApprovalGuard(approvals, Clock.systemUTC())));

  @BeforeEach
  void setUp() {
    Product product = new Product();
    product.setId("p1");
    product.setDescription("Arroz 5kg");
    product.setPrice(50.0);
    product.setStockQuantity(Quantity.of(100));
    product.setActive(true);
    product.setTenantId("t1");
    when(products.findById("p1")).thenReturn(Optional.of(product));
    when(products.decreaseStock(anyString(), anyString(), any(BigDecimal.class))).thenReturn(true);
    when(products.decreaseStockUpTo(anyString(), anyString(), any(BigDecimal.class)))
        .thenAnswer(inv -> inv.getArgument(2));
    when(sales.findByClientSaleId(anyString(), anyString())).thenReturn(Optional.empty());
    when(sales.save(any(Sale.class)))
        .thenAnswer(
            inv -> {
              Sale saved = inv.getArgument(0);
              saved.setId("s1");
              return saved;
            });
    approvals.saveSettings(new ApprovalSettings("t1", true, 10, true, true, true, null));
  }

  private static Sale sale(double discount) {
    Sale sale = new Sale();
    SaleItem item = new SaleItem();
    item.setProductId("p1");
    item.setQuantity(Quantity.of(2));
    sale.setItems(new ArrayList<>(List.of(item)));
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CASH, 100.0))));
    sale.setDiscount(discount);
    return sale;
  }

  private static Sale offline(double discount, double unitPrice) {
    Sale sale = sale(discount);
    sale.getItems().getFirst().setUnitPrice(unitPrice);
    sale.setOffline(true);
    sale.setClientSaleId("c1");
    sale.setTimestamp(LocalDateTime.now(ZoneId.systemDefault()).minusHours(1));
    return sale;
  }

  private Approval approval(double total, double discount, Instant expiresAt) {
    Approval approval =
        new Approval(
            "a1",
            "t1",
            ApprovalAction.DISCOUNT,
            "o1",
            "caixa1",
            "g1",
            "Gabi",
            total,
            discount,
            null,
            Instant.now(),
            expiresAt,
            null,
            null,
            null,
            null);
    approvals.insert(approval);
    return approval;
  }

  private static Instant soon() {
    return Instant.now().plus(5, ChronoUnit.MINUTES);
  }

  @Test
  @DisplayName("Desconto até o limite passa sem gerente; um centavo acima é recusado")
  void limitIsInclusive() {
    assertThat(useCase.createSale(sale(10.00), "o1", "t1", Role.OPERATOR).getApprovedBy()).isNull();

    Sale above = sale(10.01);
    assertThatThrownBy(() -> useCase.createSale(above, "o1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("10%")
        .hasMessageContaining("liberação do gerente");
  }

  @Test
  @DisplayName("Com a liberação a venda entra, guarda quem liberou e a liberação não serve de novo")
  void approvalWorksOnce() {
    approval(100, 30, soon());
    Sale request = sale(30);
    request.setApprovalId("a1");

    Sale created = useCase.createSale(request, "o1", "t1", Role.OPERATOR);

    assertThat(created.getApprovedBy()).isEqualTo("Gabi");
    assertThat(approvals.approvals.get("a1").saleId()).isEqualTo("s1");
    Sale again = sale(30);
    again.setApprovalId("a1");
    assertThatThrownBy(() -> useCase.createSale(again, "o1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName(
      "Liberação vencida, de outro operador, de outro total ou menor que o desconto não vale")
  void approvalMustMatch() {
    approval(100, 30, Instant.now().minusSeconds(1));
    Sale expired = sale(30);
    expired.setApprovalId("a1");
    assertThatThrownBy(() -> useCase.createSale(expired, "o1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);

    approvals.approvals.clear();
    approval(100, 30, soon());
    Sale bigger = sale(31);
    bigger.setApprovalId("a1");
    assertThatThrownBy(() -> useCase.createSale(bigger, "o1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);
    Sale other = sale(30);
    other.setApprovalId("a1");
    assertThatThrownBy(() -> useCase.createSale(other, "o2", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);

    approvals.approvals.clear();
    approval(200, 30, soon());
    Sale otherTotal = sale(30);
    otherTotal.setApprovalId("a1");
    assertThatThrownBy(() -> useCase.createSale(otherTotal, "o1", "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class);
    assertThat(approvals.approvals.get("a1").usedAt()).isNull();
  }

  @Test
  @DisplayName("Se a venda falhar ao gravar, a liberação volta a valer")
  void releasesWhenSaleFails() {
    approval(100, 30, soon());
    when(sales.save(any(Sale.class))).thenThrow(new IllegalStateException("banco fora"));
    Sale request = sale(30);
    request.setApprovalId("a1");

    assertThatThrownBy(() -> useCase.createSale(request, "o1", "t1", Role.OPERATOR))
        .isInstanceOf(IllegalStateException.class);

    assertThat(approvals.approvals.get("a1").usedAt()).isNull();
  }

  @Test
  @DisplayName("Administrador no caixa e loja com a regra desligada não precisam de liberação")
  void managerAndDisabledStoreAreFree() {
    assertThat(useCase.createSale(sale(60), "g1", "t1", Role.TENANT_ADMIN).getTotalAmount())
        .isEqualTo(40.0);

    approvals.saveSettings(ApprovalSettings.defaults("t1"));
    assertThat(useCase.createSale(sale(60), "o1", "t1", Role.OPERATOR).getTotalAmount())
        .isEqualTo(40.0);
  }

  @Test
  @DisplayName("Venda sem internet com desconto acima do limite entra, mas fica para conferir")
  void offlineAboveLimitIsFlagged() {
    Sale byDiscount = useCase.createSale(offline(40, 50), "o1", "t1", Role.OPERATOR);
    assertThat(byDiscount.getReviewReason()).contains("R$ 40,00").contains("10%");

    Sale byPrice = useCase.createSale(offline(0, 30), "o1", "t1", Role.OPERATOR);
    assertThat(byPrice.getReviewReason()).contains("R$ 40,00");
  }

  @Test
  @DisplayName("Sem internet, a liberação pedida antes da queda vale mesmo vencida")
  void offlineAcceptsExpiredApproval() {
    approval(100, 40, Instant.now().minusSeconds(60));
    Sale request = offline(40, 50);
    request.setApprovalId("a1");

    Sale created = useCase.createSale(request, "o1", "t1", Role.OPERATOR);

    assertThat(created.getApprovedBy()).isEqualTo("Gabi");
    assertThat(created.getReviewReason()).isEqualTo(SaleApprovalGuard.OFFLINE_REASON);
  }

  @Test
  @DisplayName("A liberação do desconto não cobre preço rebaixado na venda sem internet")
  void approvalDoesNotHideLowerPrice() {
    approval(60, 20, soon());
    Sale request = offline(20, 30);
    request.setApprovalId("a1");

    Sale created = useCase.createSale(request, "o1", "t1", Role.OPERATOR);

    assertThat(created.getReviewReason()).contains("R$ 40,00");
  }

  @Test
  @DisplayName("Promoção que valia na hora da venda sem internet não conta como desconto")
  void offlinePromotionIsNotSuspicious() {
    Promotion promotion = new Promotion();
    promotion.setId("m1");
    promotion.setKind(PromotionKind.PERCENT_OFF);
    promotion.setPercent(50);
    promotion.setProductIds(List.of("p1"));
    promotion.setStartsAt(Instant.now().minus(2, ChronoUnit.DAYS));
    promotion.setEndsAt(Instant.now().minus(30, ChronoUnit.MINUTES));
    promotion.setActive(true);
    when(promotions.findByTenantId("t1")).thenReturn(List.of(promotion));

    assertThat(useCase.createSale(offline(0, 25), "o1", "t1", Role.OPERATOR).getReviewReason())
        .isEqualTo(SaleApprovalGuard.OFFLINE_REASON);

    approvals.saveSettings(new ApprovalSettings("t1", true, 10, true, false, true, null));
    assertThat(useCase.createSale(offline(0, 25), "o1", "t1", Role.OPERATOR).getReviewReason())
        .isNull();
  }

  private static Sale credit(double amount, String customer, String approvalId) {
    Sale sale = sale(0);
    sale.setPayments(
        new ArrayList<>(
            List.of(
                new Payment(PaymentMethod.CASH, 100.0 - amount),
                new Payment(PaymentMethod.CREDIARIO, amount))));
    sale.setCustomerName(customer);
    sale.setCustomerPhone("11988887777");
    sale.setCreditApprovalId(approvalId);
    return sale;
  }

  private void creditApproval(String id, double amount, String customer, Instant expiresAt) {
    approvals.insert(
        new Approval(
            id,
            "t1",
            ApprovalAction.CREDIT,
            "o1",
            "caixa1",
            "g1",
            "Gabi",
            amount,
            0,
            null,
            Instant.now(),
            expiresAt,
            null,
            null,
            customer,
            null));
  }

  private void refused(Sale sale, String userId) {
    assertThatThrownBy(() -> useCase.createSale(sale, userId, "t1", Role.OPERATOR))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("fiado precisa da liberação do gerente");
  }

  @Test
  @DisplayName("Operador só vende no fiado com a liberação, que vale uma vez e para aquele cliente")
  void creditNeedsApproval() {
    refused(credit(60, "Maria", null), "o1");
    refused(credit(60, "Maria", "nao-existe"), "o1");

    creditApproval("f1", 60, "Maria", soon());
    refused(credit(60.01, "Maria", "f1"), "o1");
    refused(credit(60, "João", "f1"), "o1");
    refused(credit(60, "Maria", "f1"), "o2");

    Sale sold = useCase.createSale(credit(60, "  maria ", "f1"), "o1", "t1", Role.OPERATOR);
    assertThat(sold.getCreditApprovedBy()).isEqualTo("Gabi");
    assertThat(approvals.find("f1", "t1").orElseThrow().saleId()).isEqualTo("s1");
    refused(credit(60, "Maria", "f1"), "o1");
  }

  @Test
  @DisplayName("Liberação de fiado vencida não vale, e a de desconto não serve para fiado")
  void creditApprovalIsSpecific() {
    creditApproval("f1", 60, "Maria", Instant.now().minus(1, ChronoUnit.MINUTES));
    refused(credit(60, "Maria", "f1"), "o1");
    approval(100, 60, soon());
    refused(credit(60, "Maria", "a1"), "o1");
  }

  @Test
  @DisplayName("Administrador, venda à vista e loja com a regra desligada não pedem liberação")
  void creditRuleCanBeOff() {
    assertThat(useCase.createSale(credit(60, "Maria", "x"), "g1", "t1", Role.TENANT_ADMIN))
        .extracting(Sale::getCreditApprovalId)
        .isNull();
    assertThat(useCase.createSale(sale(0), "o1", "t1", Role.OPERATOR)).isNotNull();
    approvals.saveSettings(new ApprovalSettings("t1", true, 10, true, true, false, null));
    assertThat(useCase.createSale(credit(60, "Maria", null), "o1", "t1", Role.OPERATOR))
        .isNotNull();
    approvals.saveSettings(new ApprovalSettings("t1", false, 10, true, true, true, null));
    assertThat(useCase.createSale(credit(60, "Maria", null), "o1", "t1", Role.OPERATOR))
        .isNotNull();
  }

  @Test
  @DisplayName("Fiado recusado devolve a liberação do desconto, sem soltar a do fiado já usada")
  void refusedCreditReleasesOnlyTheDiscount() {
    approval(100, 25, soon());
    creditApproval("f1", 75, "Maria", soon());
    approvals.markUsed("f1", "t1", Instant.now(), false);
    Sale sale = credit(75, "Maria", "f1");
    sale.setPayments(new ArrayList<>(List.of(new Payment(PaymentMethod.CREDIARIO, 75.0))));
    sale.setDiscount(25);
    sale.setApprovalId("a1");

    refused(sale, "o1");

    assertThat(approvals.find("a1", "t1").orElseThrow().usedAt()).isNull();
    assertThat(approvals.find("f1", "t1").orElseThrow().usedAt()).isNotNull();
  }

  @Test
  @DisplayName("Venda sem internet no fiado entra sempre, marcada para conferir sem a liberação")
  void offlineCreditIsReviewed() {
    Sale unapproved = credit(60, "Maria", null);
    unapproved.setOffline(true);
    unapproved.setClientSaleId("c1");
    unapproved.setTimestamp(LocalDateTime.now(ZoneId.systemDefault()).minusHours(1));
    unapproved.getItems().getFirst().setUnitPrice(50);
    assertThat(useCase.createSale(unapproved, "o1", "t1", Role.OPERATOR).getReviewReason())
        .isEqualTo(SaleApprovalGuard.CREDIT_REASON);

    creditApproval("f1", 60, "Maria", Instant.now().minus(1, ChronoUnit.HOURS));
    Sale approved = credit(60, "Maria", "f1");
    approved.setOffline(true);
    approved.setClientSaleId("c2");
    approved.setTimestamp(LocalDateTime.now(ZoneId.systemDefault()).minusHours(1));
    approved.getItems().getFirst().setUnitPrice(50);
    Sale saved = useCase.createSale(approved, "o1", "t1", Role.OPERATOR);
    assertThat(saved.getReviewReason()).isEqualTo(SaleApprovalGuard.OFFLINE_REASON);
    assertThat(saved.getCreditApprovedBy()).isEqualTo("Gabi");
  }

  @Test
  @DisplayName("Só o administrador confere a venda, e uma vez só")
  void reviewsSale() {
    Sale stored = sale(0);
    stored.setId("s1");
    stored.setTenantId("t1");
    when(sales.findById("s1")).thenReturn(Optional.of(stored));
    when(sales.markReviewed(anyString(), anyString(), anyString(), any()))
        .thenReturn(true)
        .thenReturn(false);

    assertThatThrownBy(() -> useCase.reviewSale("s1", "t1", "caixa1", Role.OPERATOR))
        .isInstanceOf(PermissionDeniedException.class);
    assertThat(useCase.reviewSale("s1", "t1", "gabi", Role.TENANT_ADMIN)).isSameAs(stored);
    assertThatThrownBy(() -> useCase.reviewSale("s1", "t1", "gabi", Role.TENANT_ADMIN))
        .hasMessageContaining("não está esperando conferência");
  }
}
