package com.binitech.pdv.domain;

import com.binitech.pdv.domain.exception.BusinessException;
import java.time.Instant;
import java.util.regex.Pattern;

public record Customer(
    String id,
    String tenantId,
    String name,
    String phone,
    String document,
    String notes,
    Instant createdAt,
    Instant updatedAt) {

  public static final int MAX_NAME = 120;
  public static final int MAX_NOTES = 300;
  private static final Pattern DOCUMENT_FORMAT = Pattern.compile("\\d{11}|[0-9A-Z]{12}\\d{2}");

  public Customer validated() {
    if (name == null || name.length() < 2 || name.length() > MAX_NAME) {
      throw new BusinessException("Informe o nome do cliente, com 2 a " + MAX_NAME + " letras.");
    }
    if (phone != null && phone.length() != 10 && phone.length() != 11) {
      throw new BusinessException("Telefone inválido. Informe o DDD e o número.");
    }
    if (document != null && !DOCUMENT_FORMAT.matcher(document).matches()) {
      throw new BusinessException("CPF ou CNPJ inválido.");
    }
    if (notes != null && notes.length() > MAX_NOTES) {
      throw new BusinessException("A observação pode ter no máximo " + MAX_NOTES + " caracteres.");
    }
    return this;
  }

  public boolean isSamePerson(String otherName, String otherPhone) {
    if (phone == null || otherPhone == null) {
      return phone == null
          && otherPhone == null
          && CustomerName.normalize(name).equals(CustomerName.normalize(otherName));
    }
    return phone.equals(otherPhone) && CustomerName.matches(name, otherName);
  }
}
