package com.binitech.pdv.adapters.outbound;

import com.binitech.pdv.domain.CashClosingEmail;
import com.binitech.pdv.domain.EmailEvent;
import com.binitech.pdv.utils.LogSanitizer;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnExpression("T(org.springframework.util.StringUtils).hasText('${RESEND_API_KEY:}')")
public class ResendEmailServiceAdapter {

  private static final Logger log = LoggerFactory.getLogger(ResendEmailServiceAdapter.class);
  private static final Locale BRAZIL = Locale.forLanguageTag("pt-BR");
  private static final String ROW_END = "</td></tr>";
  private static final String EMAIL_LAYOUT =
      """
          <!DOCTYPE html>
          <html lang="pt-BR">
          <body style="margin:0;padding:0;background:#f0f4f8;font-family:Arial,Helvetica,sans-serif;">
            <table width="100%%" cellpadding="0" cellspacing="0" border="0" style="background:#f0f4f8;"><tr><td align="center" style="padding:40px 20px;">
              <table width="580" cellpadding="0" cellspacing="0" border="0" style="max-width:580px;background:#ffffff;border-radius:16px;overflow:hidden;box-shadow:0 8px 24px rgba(15,23,42,0.08);">
                %s
                <tr><td style="padding:32px 40px;color:#1e293b;">
                  %s
                </td></tr>
                <tr><td style="padding:20px 40px;background:#f8fafc;text-align:center;color:#94a3b8;font-size:12px;">© BiniTech PDV — este é um e-mail automático, não responda.</td></tr>
              </table>
            </td></tr></table>
          </body>
          </html>
          """;

  private final RestClient resendClient;
  private final String fromAddress;
  private final String frontendUrl;

  public ResendEmailServiceAdapter(
      RestClient.Builder restClientBuilder,
      @Value("${resend.api-key}") String apiKey,
      @Value("${resend.from}") String fromAddress,
      @Value("${app.frontend-url}") String frontendUrl) {
    this.resendClient =
        restClientBuilder
            .baseUrl("https://api.resend.com")
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
            .defaultHeader(HttpHeaders.USER_AGENT, "BiniTech-PDV/1.0")
            .build();
    this.fromAddress = fromAddress;
    this.frontendUrl = frontendUrl;
  }

  public void send(EmailEvent event) {
    EmailContent content = emailContentFor(event);
    resendClient
        .post()
        .uri("/emails")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new ResendEmailRequest(fromAddress, event.to(), content.subject(), content.html()))
        .retrieve()
        .toBodilessEntity();
    String recipient = LogSanitizer.maskUsername(event.to());
    log.info("E-mail {} enviado pelo Resend para: {}", event.type(), recipient);
  }

  private EmailContent emailContentFor(EmailEvent event) {
    if (event.type() == EmailEvent.EmailType.PASSWORD_RESET) {
      return new EmailContent("🔑 Redefinição de senha — BiniTech PDV", buildResetHtml(event));
    }
    if (event.type() == EmailEvent.EmailType.CASH_SESSION_CLOSED && event.cashClosing() != null) {
      return new EmailContent(cashClosingSubject(event.cashClosing()), buildCashClosingHtml(event));
    }
    if (event.type() == EmailEvent.EmailType.WELCOME) {
      return new EmailContent("Sua conta BiniTech PDV está pronta", buildWelcomeHtml(event));
    }
    TrialEmailContent trial = TrialEmailContent.of(event.type(), frontendUrl);
    if (trial != null) {
      return new EmailContent(trial.subject(), buildTrialHtml(event, trial));
    }
    return new EmailContent("✅ Sua conta BiniTech PDV foi aprovada!", buildApprovalHtml(event));
  }

  private String buildResetHtml(EmailEvent event) {
    String content =
        """
            <p style="font-size:15px;line-height:1.6;color:#475569;">Recebemos um pedido para redefinir a senha do usuário <strong>%s</strong>. Clique no botão abaixo para criar uma nova senha. Este link expira em 1 hora.</p>
            <table cellpadding="0" cellspacing="0" border="0" align="center" style="margin:24px 0;"><tr><td style="border-radius:10px;background:#7c3aed;"><a href="%s" target="_blank" style="display:inline-block;padding:14px 32px;color:#ffffff;text-decoration:none;font-weight:bold;font-size:15px;">Redefinir senha</a></td></tr></table>
            <p style="font-size:13px;color:#94a3b8;line-height:1.6;">Se você não solicitou esta alteração, ignore este e-mail — sua senha continua a mesma.</p>
            """
            .formatted(escape(event.username()), escape(event.actionLink()));
    return emailLayout(
        "<tr><td style=\"background:linear-gradient(135deg,#7c3aed,#4f46e5);padding:32px 40px;text-align:center;\"><h1 style=\"margin:0;color:#ffffff;font-size:22px;\">Redefinição de senha</h1></td></tr>",
        content);
  }

  private String buildApprovalHtml(EmailEvent event) {
    String loginUrl = frontendUrl + "/login";
    String content =
        """
            <p style="font-size:16px;">Olá, <strong>%s</strong>!</p>
            <p style="font-size:15px;line-height:1.6;color:#475569;">A conta da sua empresa foi aprovada e já está ativa. Use as credenciais abaixo para acessar o sistema. Recomendamos alterar a senha no primeiro acesso.</p>
            <table width="100%%" cellpadding="0" cellspacing="0" border="0" style="background:#f8fafc;border-radius:12px;margin:24px 0;"><tr><td style="padding:16px 20px;color:#475569;font-size:14px;"><strong>Usuário:</strong> %s<br /><strong>Senha temporária:</strong> %s</td></tr></table>
            <table cellpadding="0" cellspacing="0" border="0" align="center"><tr><td style="border-radius:10px;background:#7c3aed;"><a href="%s" target="_blank" style="display:inline-block;padding:14px 32px;color:#ffffff;text-decoration:none;font-weight:bold;font-size:15px;">Acessar o sistema</a></td></tr></table>
            """
            .formatted(
                escape(event.tenantName()),
                escape(event.username()),
                escape(event.tempPassword()),
                escape(loginUrl));
    return emailLayout(
        "<tr><td style=\"background:linear-gradient(135deg,#7c3aed,#4f46e5);padding:32px 40px;text-align:center;\"><h1 style=\"margin:0;color:#ffffff;font-size:24px;\">BiniTech PDV</h1><p style=\"margin:8px 0 0;color:#e0e7ff;font-size:14px;\">Sua conta foi aprovada</p></td></tr>",
        content);
  }

  private String buildWelcomeHtml(EmailEvent event) {
    String loginUrl = frontendUrl + "/login";
    String content =
        """
            <p style="font-size:16px;">Olá, <strong>%s</strong>!</p>
            <p style="font-size:15px;line-height:1.6;color:#475569;">Sua conta no BiniTech PDV está ativa e o teste grátis de 7 dias já começou. Entre com o seu e-mail e a senha que você criou no cadastro.</p>
            <table width="100%%" cellpadding="0" cellspacing="0" border="0" style="background:#f8fafc;border-radius:12px;margin:24px 0;"><tr><td style="padding:16px 20px;color:#475569;font-size:14px;"><strong>Usuário:</strong> %s</td></tr></table>
            <table cellpadding="0" cellspacing="0" border="0" align="center"><tr><td style="border-radius:10px;background:#d4391a;"><a href="%s" target="_blank" style="display:inline-block;padding:14px 32px;color:#ffffff;text-decoration:none;font-weight:bold;font-size:15px;">Abrir o caixa</a></td></tr></table>
            <p style="font-size:13px;color:#94a3b8;line-height:1.6;">Esqueceu a senha? Use a opção Esqueci minha senha na tela de login.</p>
            """
            .formatted(escape(event.tenantName()), escape(event.username()), escape(loginUrl));
    return emailLayout(
        "<tr><td style=\"background:#241a12;padding:32px 40px;text-align:center;\"><h1 style=\"margin:0;color:#f3ede1;font-size:24px;\">BiniTech PDV</h1><p style=\"margin:8px 0 0;color:#f3ede1;font-size:14px;\">Sua conta está pronta</p></td></tr>",
        content);
  }

  private String buildTrialHtml(EmailEvent event, TrialEmailContent trial) {
    String content =
        """
            <p style="font-size:16px;">Olá, <strong>%s</strong>!</p>
            %s
            <table cellpadding="0" cellspacing="0" border="0" align="center" style="margin:24px 0;"><tr><td style="border-radius:10px;background:#d4391a;"><a href="%s" target="_blank" style="display:inline-block;padding:14px 32px;color:#ffffff;text-decoration:none;font-weight:bold;font-size:15px;">%s</a></td></tr></table>
            <p style="font-size:13px;color:#94a3b8;line-height:1.6;">%s Fale com a gente no <a href="https://wa.me/5511921829979" style="color:#d4391a;">WhatsApp (11) 92182-9979</a>.</p>
            """
            .formatted(
                escape(event.tenantName()),
                trial.body(),
                trial.link(),
                trial.button(),
                trial.help());
    return emailLayout(
        "<tr><td style=\"background:#241a12;padding:32px 40px;text-align:center;\"><h1 style=\"margin:0;color:#f3ede1;font-size:24px;\">BiniTech PDV</h1><p style=\"margin:8px 0 0;color:#f3ede1;font-size:14px;\">"
            + trial.tagline()
            + "</p></td></tr>",
        content);
  }

  private static String cashClosingSubject(CashClosingEmail closing) {
    String operator = closing.operatorName() == null ? "operador" : closing.operatorName();
    return "Fechamento de caixa — " + operator + " — " + closing.closedAt();
  }

  private String buildCashClosingHtml(EmailEvent event) {
    CashClosingEmail closing = event.cashClosing();
    StringBuilder rows = new StringBuilder();
    rows.append(row("Abertura", escape(closing.openedAt())))
        .append(row("Fechamento", escape(closing.closedAt())))
        .append(row("Vendas", String.valueOf(closing.salesCount())))
        .append(row("Total vendido", money(closing.salesTotal())));
    closing
        .receivedByMethod()
        .forEach((method, amount) -> rows.append(subRow(methodLabel(method), money(amount))));
    rows.append(sectionRow("Dinheiro na gaveta"))
        .append(row("Troco inicial", money(closing.openingAmount())))
        .append(subRow("Suprimentos", "+ " + money(closing.supplies())))
        .append(subRow("Sangrias", "- " + money(closing.withdrawals())));
    if (closing.creditReceivedCash() > 0) {
      rows.append(subRow("Fiado recebido em dinheiro", "+ " + money(closing.creditReceivedCash())));
    }
    if (closing.cashRefunds() > 0) {
      rows.append(subRow("Devoluções em dinheiro", "- " + money(closing.cashRefunds())));
    }
    rows.append(
        row("<strong>Esperado</strong>", "<strong>" + money(closing.expectedCash()) + "</strong>"));
    if (closing.countedAmount() != null) {
      rows.append(row("Contado", money(closing.countedAmount())));
    }
    String content =
        """
            <p style="font-size:16px;">Olá, <strong>%s</strong>!</p>
            <p style="font-size:15px;line-height:1.6;color:#475569;">O caixa de <strong>%s</strong> foi fechado. Este é o resumo do turno.</p>
            <table width="100%%" cellpadding="0" cellspacing="0" border="0" style="background:#f8fafc;border-radius:12px;margin:24px 0;font-size:14px;color:#334155;">%s</table>
            %s
            %s
            <table cellpadding="0" cellspacing="0" border="0" align="center" style="margin:24px 0;"><tr><td style="border-radius:10px;background:#d4391a;"><a href="%s" target="_blank" style="display:inline-block;padding:14px 32px;color:#ffffff;text-decoration:none;font-weight:bold;font-size:15px;">Ver os turnos</a></td></tr></table>
            """
            .formatted(
                escape(event.tenantName()),
                escape(closing.operatorName() == null ? "operador" : closing.operatorName()),
                rows,
                differenceBlock(closing),
                closing.notes() == null
                    ? ""
                    : "<p style=\"font-size:14px;color:#475569;\"><strong>Observação:</strong> "
                        + escape(closing.notes())
                        + "</p>",
                escape(frontendUrl + "/cash-sessions"));
    return emailLayout(
        "<tr><td style=\"background:#241a12;padding:32px 40px;text-align:center;\"><h1 style=\"margin:0;color:#f3ede1;font-size:24px;\">BiniTech PDV</h1><p style=\"margin:8px 0 0;color:#f3ede1;font-size:14px;\">Fechamento de caixa</p></td></tr>",
        content);
  }

  private static String differenceBlock(CashClosingEmail closing) {
    if (closing.countedAmount() == null || closing.difference() == null) {
      return "<p style=\"font-size:15px;padding:12px 16px;border-radius:10px;background:#f1f5f9;color:#475569;text-align:center;\">Caixa fechado sem conferência do dinheiro.</p>";
    }
    double difference = closing.difference();
    if (Math.abs(difference) < 0.005) {
      return "<p style=\"font-size:15px;padding:12px 16px;border-radius:10px;background:#ecfdf5;color:#047857;text-align:center;font-weight:bold;\">Caixa conferido: sem diferença.</p>";
    }
    String label = difference < 0 ? "Falta " : "Sobra ";
    String colors =
        difference < 0 ? "background:#fef2f2;color:#b91c1c;" : "background:#fffbeb;color:#92400e;";
    return "<p style=\"font-size:16px;padding:12px 16px;border-radius:10px;"
        + colors
        + "text-align:center;font-weight:bold;\">"
        + label
        + money(Math.abs(difference))
        + " no caixa.</p>";
  }

  private static String row(String label, String value) {
    return "<tr><td style=\"padding:8px 20px;\">"
        + label
        + "</td><td style=\"padding:8px 20px;text-align:right;\">"
        + value
        + ROW_END;
  }

  private static String subRow(String label, String value) {
    return "<tr><td style=\"padding:4px 20px 4px 36px;color:#64748b;\">"
        + escape(label)
        + "</td><td style=\"padding:4px 20px;text-align:right;color:#64748b;\">"
        + value
        + ROW_END;
  }

  private static String sectionRow(String title) {
    return "<tr><td colspan=\"2\" style=\"padding:14px 20px 6px;font-weight:bold;border-top:1px solid #e2e8f0;\">"
        + escape(title)
        + ROW_END;
  }

  private static String methodLabel(String method) {
    return switch (method) {
      case "CASH" -> "Dinheiro";
      case "CREDIT_CARD" -> "Crédito";
      case "DEBIT_CARD" -> "Débito";
      case "PIX" -> "Pix";
      case "CREDIARIO" -> "Fiado";
      case "STORE_CREDIT" -> "Crédito na loja";
      default -> method;
    };
  }

  private static String money(double value) {
    return "R$ " + String.format(BRAZIL, "%,.2f", value);
  }

  private static String escape(String value) {
    if (value == null) {
      return "";
    }
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }

  private String emailLayout(String header, String content) {
    return EMAIL_LAYOUT.formatted(header, content);
  }

  private record EmailContent(String subject, String html) {}

  private record ResendEmailRequest(String from, String to, String subject, String html) {}
}
