package com.binitech.pdv.domain;

public record EmailEvent(
    EmailType type,
    String to,
    String tenantName,
    String tenantSlug,
    String username,
    String tempPassword,
    String actionLink,
    CashClosingEmail cashClosing) {

  public enum EmailType {
    TENANT_APPROVAL,
    PASSWORD_RESET,
    WELCOME,
    TRIAL_FIRST_SALE,
    TRIAL_FEATURES,
    TRIAL_ENDING,
    TRIAL_ENDED,
    CASH_SESSION_CLOSED
  }

  public static EmailEvent trial(String to, String tenantName, TrialEmail step) {
    EmailType type =
        switch (step) {
          case FIRST_SALE -> EmailType.TRIAL_FIRST_SALE;
          case FEATURES -> EmailType.TRIAL_FEATURES;
          case ENDING -> EmailType.TRIAL_ENDING;
          case ENDED -> EmailType.TRIAL_ENDED;
        };
    return new EmailEvent(type, to, tenantName, null, null, null, null, null);
  }

  public static EmailEvent approval(
      String to, String tenantName, String tenantSlug, String username, String tempPassword) {
    return new EmailEvent(
        EmailType.TENANT_APPROVAL, to, tenantName, tenantSlug, username, tempPassword, null, null);
  }

  public static EmailEvent welcome(String to, String tenantName, String username) {
    return new EmailEvent(EmailType.WELCOME, to, tenantName, null, username, null, null, null);
  }

  public static EmailEvent passwordReset(
      String to, String tenantName, String username, String actionLink) {
    return new EmailEvent(
        EmailType.PASSWORD_RESET, to, tenantName, null, username, null, actionLink, null);
  }

  public static EmailEvent cashClosing(String to, String tenantName, CashClosingEmail closing) {
    return new EmailEvent(
        EmailType.CASH_SESSION_CLOSED, to, tenantName, null, null, null, null, closing);
  }

  @Override
  public String toString() {
    return "EmailEvent[type="
        + type
        + ", tenantSlug="
        + tenantSlug
        + ", tempPassword="
        + (tempPassword == null ? null : "***")
        + ", actionLink="
        + (actionLink == null ? null : "***")
        + "]";
  }
}
