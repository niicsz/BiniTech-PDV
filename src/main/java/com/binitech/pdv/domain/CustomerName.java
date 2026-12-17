package com.binitech.pdv.domain;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public final class CustomerName {

  private static final Set<String> IGNORED =
      Set.of(
          "dona", "seu", "sr", "sra", "senhor", "senhora", "dr", "dra", "da", "de", "do", "das",
          "dos", "e");

  private CustomerName() {}

  public static String normalize(String value) {
    return Normalizer.normalize(value, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9]++", " ")
        .trim();
  }

  public static boolean same(String first, String second) {
    return first != null && second != null && normalize(first).equals(normalize(second));
  }

  public static boolean matches(String first, String second) {
    if (first == null || second == null) {
      return false;
    }
    Set<String> firstWords = words(first);
    Set<String> secondWords = words(second);
    if (firstWords.isEmpty() || secondWords.isEmpty()) {
      return normalize(first).equals(normalize(second));
    }
    return !Collections.disjoint(firstWords, secondWords);
  }

  private static Set<String> words(String value) {
    return Arrays.stream(normalize(value).split(" "))
        .filter(word -> word.length() > 1 && !IGNORED.contains(word))
        .collect(Collectors.toSet());
  }
}
