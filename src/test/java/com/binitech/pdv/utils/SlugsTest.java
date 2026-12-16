package com.binitech.pdv.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SlugsTest {

  @ParameterizedTest
  @DisplayName("Transforma o nome da loja no endereço dela")
  @CsvSource(
      delimiter = '|',
      value = {
        "Mercadinho São José | mercadinho-sao-jose",
        "'  Padaria & Cia!!  ' | padaria-cia",
        "---Loja   10--- | loja-10",
        "??? | ''",
        "a | a"
      })
  void makesSlug(String name, String slug) {
    assertEquals(slug, Slugs.of(name));
  }
}
