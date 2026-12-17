package com.binitech.pdv.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.binitech.pdv.domain.exception.BusinessException;
import com.binitech.pdv.utils.enums.PaymentMethod;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CustomerTest {

  private static Customer customer(String name, String phone, String document, String notes) {
    return new Customer("c1", "t1", name, phone, document, notes, null, null);
  }

  @ParameterizedTest
  @DisplayName("Só é a mesma pessoa com o mesmo telefone e um nome em comum")
  @CsvSource(
      nullValues = "-",
      value = {
        "Dona Maria, 11988887777, Maria Souza, 11988887777, true",
        "MARÍA, 11988887777, maria, 11988887777, true",
        "Maria, 11988887777, João, 11988887777, false",
        "Maria da Silva, 11988887777, João da Cruz, 11988887777, false",
        "Maria, 11988887777, Maria, 11977776666, false",
        "Maria, -, maria, -, true",
        "Maria, -, Maria Souza, -, false",
        "Maria, -, Maria, 11988887777, false",
        "Dona, 11988887777, Seu, 11988887777, false",
        "Dona, 11988887777, dona, 11988887777, true"
      })
  void recognizesTheSamePerson(
      String name, String phone, String otherName, String otherPhone, boolean same) {
    assertThat(customer(name, phone, null, null).isSamePerson(otherName, otherPhone))
        .isEqualTo(same);
  }

  @Test
  @DisplayName("Nome ausente nunca é a mesma pessoa")
  void missingNameNeverMatches() {
    assertThat(CustomerName.same(null, null)).isFalse();
    assertThat(CustomerName.same("Ana", null)).isFalse();
    assertThat(CustomerName.matches(null, "Ana")).isFalse();
    assertThat(CustomerName.matches("Ana", null)).isFalse();
    assertThat(CustomerName.same(" ana ", "ANA")).isTrue();
    assertThat(CustomerName.normalize("  Conceição  D'Ávila ")).isEqualTo("conceicao d avila");
  }

  @Test
  @DisplayName("Recusa nome curto, telefone sem DDD, documento e observação inválidos")
  void validates() {
    assertThat(customer("Ana", "1133334444", "12ABC34501DE35", null).validated()).isNotNull();
    assertThat(customer("Ana", null, "52998224725", null).validated()).isNotNull();
    for (Customer invalid :
        List.of(
            customer(null, null, null, null),
            customer("A", null, null, null),
            customer("Ana", "988887777", null, null),
            customer("Ana", null, "123", null),
            customer("Ana", null, null, "x".repeat(301)))) {
      assertThatThrownBy(invalid::validated).isInstanceOf(BusinessException.class);
    }
  }

  @ParameterizedTest
  @DisplayName("Telefone é guardado só com DDD e número e mostrado formatado")
  @CsvSource(
      nullValues = "-",
      value = {
        "(11) 98888-7777, 11988887777, (11) 98888-7777",
        "+55 11 98888-7777, 11988887777, (11) 98888-7777",
        "11 3333 4444, 1133334444, (11) 3333-4444",
        "55 3333-4444, 5533334444, (55) 3333-4444",
        "123, 123, 123",
        "abc, -, -"
      })
  void normalizesPhone(String typed, String digits, String formatted) {
    assertThat(PhoneNumber.digits(typed)).isEqualTo(digits);
    assertThat(PhoneNumber.format(PhoneNumber.digits(typed))).isEqualTo(formatted);
  }

  @Test
  @DisplayName("O fiado em aberto é só a parte no crediário, menos o que foi devolvido")
  void openCreditIsOnlyTheCreditPart() {
    Sale sale = new Sale();
    sale.setPayments(
        List.of(new Payment(PaymentMethod.CASH, 30.0), new Payment(PaymentMethod.CREDIARIO, 70.5)));
    sale.setTotalAmount(100.5);
    assertThat(sale.creditAmount()).isEqualTo(70.5);
    assertThat(sale.getOpenCredit()).isEqualTo(70.5);
    sale.setReturnedAmount(20);
    assertThat(sale.getOpenCredit()).isEqualTo(50.5);
    sale.setReturnedAmount(90);
    assertThat(sale.getOpenCredit()).isZero();
    sale.setReturnedAmount(0);
    sale.setPaid(true);
    assertThat(sale.getOpenCredit()).isZero();
  }
}
