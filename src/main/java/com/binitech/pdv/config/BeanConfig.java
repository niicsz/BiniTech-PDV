package com.binitech.pdv.config;

import com.binitech.pdv.application.ports.inbound.AccessLogUseCasePort;
import com.binitech.pdv.application.ports.inbound.ApprovalUseCasePort;
import com.binitech.pdv.application.ports.inbound.AuthUseCasePort;
import com.binitech.pdv.application.ports.inbound.BillingUseCasePort;
import com.binitech.pdv.application.ports.inbound.CashSessionUseCasePort;
import com.binitech.pdv.application.ports.inbound.CustomerUseCasePort;
import com.binitech.pdv.application.ports.inbound.DataRetentionUseCasePort;
import com.binitech.pdv.application.ports.inbound.DeliveryUseCasePort;
import com.binitech.pdv.application.ports.inbound.NewsUseCasePort;
import com.binitech.pdv.application.ports.inbound.PasswordResetUseCasePort;
import com.binitech.pdv.application.ports.inbound.PixUseCasePort;
import com.binitech.pdv.application.ports.inbound.PosSettingsUseCasePort;
import com.binitech.pdv.application.ports.inbound.PreSaleUseCasePort;
import com.binitech.pdv.application.ports.inbound.ProductImportIntegrationUseCasePort;
import com.binitech.pdv.application.ports.inbound.ProductUseCasePort;
import com.binitech.pdv.application.ports.inbound.PromotionUseCasePort;
import com.binitech.pdv.application.ports.inbound.SaleUseCasePort;
import com.binitech.pdv.application.ports.inbound.SalesResultUseCasePort;
import com.binitech.pdv.application.ports.inbound.StoreNetworkUseCasePort;
import com.binitech.pdv.application.ports.inbound.TenantUseCasePort;
import com.binitech.pdv.application.ports.inbound.TrialNurtureUseCasePort;
import com.binitech.pdv.application.ports.inbound.UserManagementUseCasePort;
import com.binitech.pdv.application.ports.outbound.AccessLogRepositoryPort;
import com.binitech.pdv.application.ports.outbound.AdConversionsPort;
import com.binitech.pdv.application.ports.outbound.ApprovalRepositoryPort;
import com.binitech.pdv.application.ports.outbound.AuthenticationGateway;
import com.binitech.pdv.application.ports.outbound.BillingGatewayPort;
import com.binitech.pdv.application.ports.outbound.CashSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.CheckoutSessionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.CustomerRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryCouponRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryOrderRepositoryPort;
import com.binitech.pdv.application.ports.outbound.DeliveryStoreRepositoryPort;
import com.binitech.pdv.application.ports.outbound.EmailServicePort;
import com.binitech.pdv.application.ports.outbound.InvoiceRepositoryPort;
import com.binitech.pdv.application.ports.outbound.NewsSeenRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PinHashPort;
import com.binitech.pdv.application.ports.outbound.PixChargeRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PixGatewayPort;
import com.binitech.pdv.application.ports.outbound.PixSettingsRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PosSettingsRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PreSaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductImportReceiptRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ProductRepositoryPort;
import com.binitech.pdv.application.ports.outbound.PromotionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SaleEventPublisherPort;
import com.binitech.pdv.application.ports.outbound.SaleRepositoryPort;
import com.binitech.pdv.application.ports.outbound.ScaleSettingsRepositoryPort;
import com.binitech.pdv.application.ports.outbound.StoreCreditRepositoryPort;
import com.binitech.pdv.application.ports.outbound.SubscriptionRepositoryPort;
import com.binitech.pdv.application.ports.outbound.TenantDataPurgePort;
import com.binitech.pdv.application.ports.outbound.TenantRepositoryPort;
import com.binitech.pdv.application.ports.outbound.UserRepositoryPort;
import com.binitech.pdv.application.usecases.AccessLogUseCaseImpl;
import com.binitech.pdv.application.usecases.ApprovalUseCaseImpl;
import com.binitech.pdv.application.usecases.AuthUseCaseImpl;
import com.binitech.pdv.application.usecases.BillingCheckoutSettings;
import com.binitech.pdv.application.usecases.BillingUseCaseImpl;
import com.binitech.pdv.application.usecases.CashSessionUseCaseImpl;
import com.binitech.pdv.application.usecases.CustomerDirectory;
import com.binitech.pdv.application.usecases.CustomerUseCaseImpl;
import com.binitech.pdv.application.usecases.DataRetentionUseCaseImpl;
import com.binitech.pdv.application.usecases.DeliveryUseCaseImpl;
import com.binitech.pdv.application.usecases.NewsUseCaseImpl;
import com.binitech.pdv.application.usecases.PasswordResetUseCaseImpl;
import com.binitech.pdv.application.usecases.PixUseCaseImpl;
import com.binitech.pdv.application.usecases.PosSettingsUseCaseImpl;
import com.binitech.pdv.application.usecases.PreSaleUseCaseImpl;
import com.binitech.pdv.application.usecases.ProductImportIntegrationUseCase;
import com.binitech.pdv.application.usecases.ProductUseCaseImpl;
import com.binitech.pdv.application.usecases.PromotionUseCaseImpl;
import com.binitech.pdv.application.usecases.SaleApprovalGuard;
import com.binitech.pdv.application.usecases.SaleFiscalPublisher;
import com.binitech.pdv.application.usecases.SaleUseCaseImpl;
import com.binitech.pdv.application.usecases.SalesResultUseCaseImpl;
import com.binitech.pdv.application.usecases.StoreCreditLedger;
import com.binitech.pdv.application.usecases.StoreNetworkUseCaseImpl;
import com.binitech.pdv.application.usecases.TenantUseCaseImpl;
import com.binitech.pdv.application.usecases.TrialNurtureUseCaseImpl;
import com.binitech.pdv.application.usecases.UserManagementUseCaseImpl;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BeanConfig {

  private static final String OFF = "desligado";

  private static final Logger log = LoggerFactory.getLogger(BeanConfig.class);

  @Bean
  public AuthUseCasePort authUseCasePort(
      UserRepositoryPort userRepositoryPort,
      TenantRepositoryPort tenantRepositoryPort,
      AuthenticationGateway authenticationGateway) {
    log.info("Configurando AuthUseCasePort com serviço de autenticação externo");
    return new AuthUseCaseImpl(userRepositoryPort, tenantRepositoryPort, authenticationGateway);
  }

  @Bean
  public ProductUseCasePort productUseCasePort(
      ProductRepositoryPort productRepositoryPort,
      TenantRepositoryPort tenantRepositoryPort,
      ScaleSettingsRepositoryPort scaleSettingsRepositoryPort) {
    log.info("Configurando ProductUseCasePort");
    return new ProductUseCaseImpl(
        productRepositoryPort, tenantRepositoryPort, scaleSettingsRepositoryPort);
  }

  @Bean
  public ProductImportIntegrationUseCasePort productImportIntegrationUseCasePort(
      ProductRepositoryPort products,
      UserRepositoryPort users,
      TenantRepositoryPort tenants,
      ProductImportReceiptRepositoryPort receipts) {
    return new ProductImportIntegrationUseCase(products, users, tenants, receipts);
  }

  @Bean
  public SaleUseCasePort saleUseCasePort(
      SaleRepositoryPort saleRepositoryPort,
      ProductRepositoryPort productRepositoryPort,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone,
      SaleFiscalPublisher saleFiscalPublisher,
      CashSessionRepositoryPort cashSessionRepositoryPort,
      PreSaleRepositoryPort preSaleRepositoryPort,
      PromotionRepositoryPort promotionRepositoryPort,
      CustomerDirectory customerDirectory,
      StoreCreditLedger storeCreditLedger,
      ApprovalRepositoryPort approvalRepositoryPort) {
    log.info("Configurando SaleUseCasePort");
    return new SaleUseCaseImpl(
        saleRepositoryPort,
        productRepositoryPort,
        ZoneId.of(businessTimeZone),
        saleFiscalPublisher,
        cashSessionRepositoryPort,
        new SaleUseCaseImpl.Extras(
            preSaleRepositoryPort,
            promotionRepositoryPort,
            new SaleApprovalGuard(approvalRepositoryPort, Clock.systemUTC()),
            customerDirectory,
            storeCreditLedger));
  }

  @Bean
  public CustomerDirectory customerDirectory(CustomerRepositoryPort customerRepositoryPort) {
    return new CustomerDirectory(customerRepositoryPort, Clock.systemUTC());
  }

  @Bean
  public StoreCreditLedger storeCreditLedger(
      StoreCreditRepositoryPort storeCreditRepositoryPort,
      CustomerRepositoryPort customerRepositoryPort) {
    return new StoreCreditLedger(
        storeCreditRepositoryPort, customerRepositoryPort, Clock.systemUTC());
  }

  @Bean
  public CustomerUseCasePort customerUseCasePort(
      CustomerRepositoryPort customerRepositoryPort,
      SaleRepositoryPort saleRepositoryPort,
      CashSessionRepositoryPort cashSessionRepositoryPort,
      CustomerDirectory customerDirectory,
      StoreCreditLedger storeCreditLedger) {
    return new CustomerUseCaseImpl(
        customerRepositoryPort,
        saleRepositoryPort,
        cashSessionRepositoryPort,
        customerDirectory,
        storeCreditLedger,
        Clock.systemUTC());
  }

  @Bean
  public SalesResultUseCasePort salesResultUseCasePort(
      SaleRepositoryPort saleRepositoryPort,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone) {
    return new SalesResultUseCaseImpl(saleRepositoryPort, ZoneId.of(businessTimeZone));
  }

  @Bean
  public StoreNetworkUseCasePort storeNetworkUseCasePort(
      TenantRepositoryPort tenantRepositoryPort,
      UserRepositoryPort userRepositoryPort,
      SubscriptionRepositoryPort subscriptionRepositoryPort,
      ProductRepositoryPort productRepositoryPort,
      TenantUseCasePort tenantUseCasePort,
      SalesResultUseCasePort salesResultUseCasePort,
      AuthenticationGateway authenticationGateway,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone) {
    return new StoreNetworkUseCaseImpl(
        new StoreNetworkUseCaseImpl.Repositories(
            tenantRepositoryPort,
            userRepositoryPort,
            subscriptionRepositoryPort,
            productRepositoryPort),
        tenantUseCasePort,
        salesResultUseCasePort,
        authenticationGateway,
        Clock.system(ZoneId.of(businessTimeZone)));
  }

  @Bean
  public PosSettingsUseCasePort posSettingsUseCasePort(PosSettingsRepositoryPort repository) {
    return new PosSettingsUseCaseImpl(repository, Clock.systemUTC());
  }

  @Bean
  public ApprovalUseCasePort approvalUseCasePort(
      ApprovalRepositoryPort approvalRepositoryPort,
      UserRepositoryPort userRepositoryPort,
      PinHashPort pinHashPort,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone) {
    return new ApprovalUseCaseImpl(
        approvalRepositoryPort,
        userRepositoryPort,
        pinHashPort,
        ZoneId.of(businessTimeZone),
        Clock.systemUTC());
  }

  @Bean
  public PromotionUseCasePort promotionUseCasePort(
      PromotionRepositoryPort promotionRepositoryPort,
      ProductRepositoryPort productRepositoryPort) {
    return new PromotionUseCaseImpl(
        promotionRepositoryPort, productRepositoryPort, Clock.systemUTC());
  }

  @Bean
  public PreSaleUseCasePort preSaleUseCasePort(
      PreSaleRepositoryPort preSaleRepositoryPort, ProductRepositoryPort productRepositoryPort) {
    return new PreSaleUseCaseImpl(preSaleRepositoryPort, productRepositoryPort, Clock.systemUTC());
  }

  @Bean
  public PixUseCasePort pixUseCasePort(
      @Value("${pix.enabled:false}") boolean pixEnabled,
      @Value("${pix.expiration-minutes:15}") long expirationMinutes,
      @Value("${pix.notification-base-url:}") String notificationBaseUrl,
      PixSettingsRepositoryPort pixSettingsRepositoryPort,
      PixChargeRepositoryPort pixChargeRepositoryPort,
      PixGatewayPort pixGatewayPort,
      SaleUseCasePort saleUseCasePort,
      DeliveryOrderRepositoryPort deliveryOrderRepositoryPort) {
    log.info("Configurando PixUseCasePort (Pix integrado {})", pixEnabled ? "ativo" : OFF);
    return new PixUseCaseImpl(
        new PixUseCaseImpl.Options(
            pixEnabled,
            Duration.ofMinutes(Math.max(1, expirationMinutes)),
            Duration.ofSeconds(3),
            notificationBaseUrl,
            Clock.systemUTC()),
        pixSettingsRepositoryPort,
        pixChargeRepositoryPort,
        pixGatewayPort,
        saleUseCasePort,
        deliveryOrderRepositoryPort);
  }

  @Bean
  public CashSessionUseCasePort cashSessionUseCasePort(
      CashSessionRepositoryPort cashSessionRepositoryPort,
      SaleRepositoryPort saleRepositoryPort,
      DeliveryOrderRepositoryPort deliveryOrderRepositoryPort,
      TenantRepositoryPort tenantRepositoryPort,
      EmailServicePort emailServicePort,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone) {
    return new CashSessionUseCaseImpl(
        cashSessionRepositoryPort,
        saleRepositoryPort,
        deliveryOrderRepositoryPort,
        Clock.systemUTC(),
        ZoneId.of(businessTimeZone),
        tenantRepositoryPort,
        emailServicePort);
  }

  @Bean
  public DeliveryUseCasePort deliveryUseCasePort(
      @Value("${delivery.enabled:false}") boolean deliveryEnabled,
      DeliveryStoreRepositoryPort deliveryStoreRepositoryPort,
      DeliveryOrderRepositoryPort deliveryOrderRepositoryPort,
      TenantRepositoryPort tenantRepositoryPort,
      ProductRepositoryPort productRepositoryPort,
      SaleUseCasePort saleUseCasePort,
      PixUseCasePort pixUseCasePort,
      DeliveryCouponRepositoryPort deliveryCouponRepositoryPort,
      PromotionRepositoryPort promotionRepositoryPort,
      @Value("${app.frontend-url:http://localhost:4200}") String frontendUrl) {
    log.info("Configurando DeliveryUseCasePort (delivery {})", deliveryEnabled ? "ativo" : OFF);
    return new DeliveryUseCaseImpl(
        new DeliveryUseCaseImpl.Options(
            deliveryEnabled,
            frontendUrl,
            Clock.systemUTC(),
            deliveryCouponRepositoryPort,
            promotionRepositoryPort),
        deliveryStoreRepositoryPort,
        deliveryOrderRepositoryPort,
        tenantRepositoryPort,
        productRepositoryPort,
        saleUseCasePort,
        pixUseCasePort);
  }

  @Bean
  public SaleFiscalPublisher saleFiscalPublisher(
      ObjectProvider<SaleEventPublisherPort> saleEventPublisherPort,
      SaleRepositoryPort saleRepositoryPort,
      ProductRepositoryPort productRepositoryPort,
      UserRepositoryPort userRepositoryPort,
      @Value("${app.business-time-zone:America/Sao_Paulo}") String businessTimeZone) {
    return new SaleFiscalPublisher(
        saleEventPublisherPort.getIfAvailable(NoOpSaleEventPublisher::new),
        saleRepositoryPort,
        productRepositoryPort,
        userRepositoryPort,
        ZoneId.of(businessTimeZone));
  }

  @Bean
  public TenantUseCasePort tenantUseCasePort(
      TenantRepositoryPort tenantRepositoryPort,
      UserRepositoryPort userRepositoryPort,
      AuthenticationGateway authenticationGateway,
      EmailServicePort emailServicePort,
      @Value("${signup.auto-approve:true}") boolean autoApprove,
      AdConversionsPort adConversionsPort) {
    log.info(
        "Configurando TenantUseCasePort (cadastro automático {})", autoApprove ? "ligado" : OFF);
    return new TenantUseCaseImpl(
        tenantRepositoryPort,
        userRepositoryPort,
        authenticationGateway,
        emailServicePort,
        autoApprove,
        adConversionsPort);
  }

  @Bean
  public UserManagementUseCasePort userManagementUseCasePort(
      UserRepositoryPort userRepositoryPort,
      TenantRepositoryPort tenantRepositoryPort,
      AuthenticationGateway authenticationGateway) {
    log.info("Configurando UserManagementUseCasePort");
    return new UserManagementUseCaseImpl(
        userRepositoryPort, tenantRepositoryPort, authenticationGateway);
  }

  @Bean
  public PasswordResetUseCasePort passwordResetUseCasePort(
      AuthenticationGateway authenticationGateway,
      EmailServicePort emailServicePort,
      @Value("${app.frontend-url}") String frontendUrl) {
    return new PasswordResetUseCaseImpl(authenticationGateway, emailServicePort, frontendUrl);
  }

  @Bean
  public BillingUseCasePort billingUseCasePort(
      SubscriptionRepositoryPort subscriptionRepositoryPort,
      InvoiceRepositoryPort invoiceRepositoryPort,
      TenantRepositoryPort tenantRepositoryPort,
      ProductRepositoryPort productRepositoryPort,
      UserRepositoryPort userRepositoryPort,
      @Value("${app.frontend-url}") String frontendUrl,
      BillingGatewayPort billingGatewayPort,
      CheckoutSessionRepositoryPort checkoutSessionRepositoryPort) {
    log.info("Configurando BillingUseCasePort");
    return new BillingUseCaseImpl(
        subscriptionRepositoryPort,
        invoiceRepositoryPort,
        tenantRepositoryPort,
        productRepositoryPort,
        userRepositoryPort,
        new BillingCheckoutSettings(
            frontendUrl, billingGatewayPort, checkoutSessionRepositoryPort));
  }

  @Bean
  public TrialNurtureUseCasePort trialNurtureUseCasePort(
      TenantRepositoryPort tenantRepositoryPort,
      SubscriptionRepositoryPort subscriptionRepositoryPort,
      SaleRepositoryPort saleRepositoryPort,
      EmailServicePort emailServicePort) {
    return new TrialNurtureUseCaseImpl(
        tenantRepositoryPort, subscriptionRepositoryPort, saleRepositoryPort, emailServicePort);
  }

  @Bean
  public AccessLogUseCasePort accessLogUseCasePort(
      AccessLogRepositoryPort accessLogRepositoryPort) {
    return new AccessLogUseCaseImpl(accessLogRepositoryPort, Clock.systemUTC());
  }

  @Bean
  public DataRetentionUseCasePort dataRetentionUseCasePort(
      TenantRepositoryPort tenantRepositoryPort,
      TenantDataPurgePort tenantDataPurgePort,
      AuthenticationGateway authenticationGateway) {
    return new DataRetentionUseCaseImpl(
        tenantRepositoryPort,
        tenantDataPurgePort,
        authenticationGateway,
        Clock.system(ZoneId.systemDefault()));
  }

  @Bean
  public NewsUseCasePort newsUseCasePort(NewsSeenRepositoryPort repository) {
    return new NewsUseCaseImpl(repository, Clock.systemUTC());
  }
}
